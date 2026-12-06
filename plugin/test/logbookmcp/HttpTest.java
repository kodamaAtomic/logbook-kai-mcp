package logbookmcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import logbookmcp.mcp.McpHandler;
import logbookmcp.tool.Fixtures;
import logbookmcp.tool.Json;

class HttpTest {

    private HttpServer server;

    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        McpHandler handler = new McpHandler(Fixtures::snapshot, ships -> Fixtures.load("mission_check_list.json"), () -> null);
        this.server = SnapshotServer.start(InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 }), 0, handler);
        this.port = this.server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    private HttpResponse<String> post(String body, String contentType, String origin) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/mcp"))
                .header("Content-Type", contentType).POST(HttpRequest.BodyPublishers.ofString(body));
        if (origin != null) {
            b.header("Origin", origin);
        }
        return this.client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static final String PING = "{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"ping\"}";

    @Test
    void requestGetsJsonResponse() throws Exception {
        HttpResponse<String> r = post(PING, "application/json", null);
        assertEquals(200, r.statusCode());
        assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertEquals(Json.MAPPER.readTree("{}"), Json.MAPPER.readTree(r.body()).get("result"));
    }

    @Test
    void toolCallOverHttp() throws Exception {
        HttpResponse<String> r = post("{\"jsonrpc\": \"2.0\", \"id\": 2, \"method\": \"tools/call\", \"params\": {\"name\": \"get_materials\"}}",
                "application/json; charset=utf-8", null);
        assertEquals(200, r.statusCode());
        String text = Json.MAPPER.readTree(r.body()).get("result").get("content").get(0).get("text").asText();
        assertEquals(1000, Json.MAPPER.readTree(text).get("data").get("資源").get("燃料").asInt());
    }

    @Test
    void notificationIsAccepted() throws Exception {
        assertEquals(202, post("{\"jsonrpc\": \"2.0\", \"method\": \"notifications/initialized\"}", "application/json", null).statusCode());
    }

    @Test
    void getIsNotAllowed() throws Exception {
        HttpResponse<String> r = this.client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/mcp")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(405, r.statusCode());
    }

    @Test
    void foreignOriginIsRejected() throws Exception {
        assertEquals(403, post(PING, "application/json", "http://evil.example").statusCode());
        assertEquals(403, post(PING, "application/json", "http://127.0.0.1.evil.example").statusCode());
        assertEquals(200, post(PING, "application/json", "http://localhost:3000").statusCode());
    }

    @Test
    void nonJsonContentTypeIsRejected() throws Exception {
        assertEquals(415, post(PING, "text/plain", null).statusCode());
    }

    @Test
    void tooLargeBodyIsRejected() throws Exception {
        assertEquals(413, post("[" + " ".repeat(1024 * 1024 + 1) + "]", "application/json", null).statusCode());
    }

    @Test
    void brokenJsonIsParseError() throws Exception {
        HttpResponse<String> r = post("{not json", "application/json", null);
        assertEquals(200, r.statusCode());
        assertEquals(-32700, Json.MAPPER.readTree(r.body()).get("error").get("code").asInt());
    }

    @Test
    void foreignHostIsRejected() throws Exception {
        try (Socket s = new Socket("127.0.0.1", this.port)) {
            OutputStream out = s.getOutputStream();
            out.write(("POST /mcp HTTP/1.1\r\nHost: evil.example:" + this.port + "\r\nContent-Type: application/json\r\nContent-Length: "
                    + PING.length() + "\r\nConnection: close\r\n\r\n" + PING).getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = s.getInputStream();
            String status = new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\r\n")[0];
            assertTrue(status.contains(" 403 "), status);
        }
    }

    @Test
    void oldMissionCheckEndpointIsGone() throws Exception {
        HttpResponse<String> r = this.client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/mission-check")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(404, r.statusCode());
    }

    @Test
    void stalledClientDoesNotBlockOthers() throws Exception {
        try (Socket s = new Socket("127.0.0.1", this.port)) {
            // 本文を送り切らないまま止まる
            s.getOutputStream().write(("POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:" + this.port
                    + "\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{").getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().flush();
            Thread.sleep(200);
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/mcp"))
                    .header("Content-Type", "application/json").timeout(java.time.Duration.ofSeconds(3))
                    .POST(HttpRequest.BodyPublishers.ofString(PING)).build();
            assertEquals(200, this.client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }
}

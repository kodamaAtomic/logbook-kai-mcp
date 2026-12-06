package logbookmcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

class UpdateRecipesTest {

    private static String serve(HttpServer server, byte[] body) {
        server.createContext("/r.json", ex -> {
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/r.json";
    }

    private static HttpServer server() throws IOException {
        return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @Test
    void writesFileNextToPlugins(@TempDir Path tmp) throws Exception {
        HttpServer s = server();
        try {
            byte[] body = ((char) 0xFEFF + "[{\"eq_id\": 1, \"improvement\": []}]").getBytes(StandardCharsets.UTF_8);
            Path dest = tmp.resolve("logbook-mcp/EquipmentUpgrades.json");
            UpdateRecipes.download(serve(s, body), dest, 1024);
            assertEquals(new String(body, StandardCharsets.UTF_8), Files.readString(dest, StandardCharsets.UTF_8));
            assertFalse(Files.exists(dest.resolveSibling("EquipmentUpgrades.json.tmp")));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void rejectsNonArray(@TempDir Path tmp) throws Exception {
        HttpServer s = server();
        try {
            Path dest = tmp.resolve("r.json");
            Files.writeString(dest, "[]");
            String url = serve(s, "{\"a\": 1}".getBytes(StandardCharsets.UTF_8));
            assertThrows(IOException.class, () -> UpdateRecipes.download(url, dest, 1024));
            assertEquals("[]", Files.readString(dest));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void rejectsTooLarge(@TempDir Path tmp) throws Exception {
        HttpServer s = server();
        try {
            Path dest = tmp.resolve("r.json");
            String url = serve(s, ("[" + " ".repeat(100) + "]").getBytes(StandardCharsets.UTF_8));
            assertThrows(IOException.class, () -> UpdateRecipes.download(url, dest, 10));
            assertFalse(Files.exists(dest));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void brokenRecipesKeepTheExistingFile(@TempDir Path tmp) throws Exception {
        for (String body : java.util.List.of("[not json]", "[1]", "[{\"eq_id\": \"1\", \"improvement\": []}]",
                "[{\"eq_id\": 1}]", "[{\"eq_id\": 1, \"improvement\": []},]", "[{\"eq_id\": 1, \"improvement\": []}] x")) {
            HttpServer s = server();
            try {
                Path dest = tmp.resolve("r.json");
                Files.writeString(dest, "[{\"eq_id\": 9, \"improvement\": []}]");
                String url = serve(s, body.getBytes(StandardCharsets.UTF_8));
                assertThrows(IOException.class, () -> UpdateRecipes.download(url, dest, 1024), body);
                assertEquals("[{\"eq_id\": 9, \"improvement\": []}]", Files.readString(dest), body);
            } finally {
                s.stop(0);
            }
        }
    }

    @Test
    void realisticRecipeIsAccepted(@TempDir Path tmp) throws Exception {
        HttpServer s = server();
        try {
            String body = "[{\"eq_id\": 2, \"improvement\": [{\"convert\": null, \"helpers\": [{\"ship_ids\": [1, 2], \"days\": [0]}],"
                    + " \"costs\": {\"fuel\": 10, \"p1\": {\"devmats\": 1, \"equips\": []}}}], \"note\": \"あ\\n\\\"\", \"r\": -1.5e3, \"b\": true}]";
            Path dest = tmp.resolve("r.json");
            UpdateRecipes.download(serve(s, body.getBytes(StandardCharsets.UTF_8)), dest, 4096);
            assertEquals(body, Files.readString(dest));
        } finally {
            s.stop(0);
        }
    }
}

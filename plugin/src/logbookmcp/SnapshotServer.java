package logbookmcp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import logbook.bean.AppCondition;
import logbook.bean.AppQuestCollection;
import logbook.bean.Basic;
import logbook.bean.DeckPortCollection;
import logbook.bean.EquipExslotShipCollection;
import logbook.bean.Mapinfo;
import logbook.bean.MissionCollection;
import logbook.bean.NdockCollection;
import logbook.bean.ShipCollection;
import logbook.bean.ShipMstCollection;
import logbook.bean.ShipUpgradeCollection;
import logbook.bean.SlotItemCollection;
import logbook.bean.SlotitemEquipShipCollection;
import logbook.bean.SlotitemEquiptypeCollection;
import logbook.bean.SlotitemMstCollection;
import logbook.bean.StypeCollection;
import logbook.bean.UseitemCollection;
import logbook.bean.UseitemMstCollection;
import logbook.internal.logger.LoggerHolder;
import logbook.plugin.lifecycle.StartUp;
import logbookmcp.mcp.McpHandler;
import logbookmcp.tool.Json;
import logbookmcp.tool.Recipes;

/**
 * 航海日誌が持っているデータを、127.0.0.1 の MCP サーバー（POST /mcp）として読み取り専用で返す。
 * GET /snapshot は動作確認用。外部への通信は一切しない。
 */
public class SnapshotServer implements StartUp {

    static final int PORT = 8791;

    private static final int MAX_ATTEMPTS = 3;

    private static final long RETRY_WAIT_MILLIS = 50;

    private static final int MAX_BODY_BYTES = 1024 * 1024;

    /** 提督名とコメントはどのツールも使わないので渡さない */
    private static final Set<String> BASIC_EXCLUDED = Set.of("nickname", "comment");

    private static final Set<String> LOCAL_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");

    private final Set<String> allowedHosts;

    private final McpHandler handler;

    private SnapshotServer(int port, McpHandler handler) {
        this.allowedHosts = Set.of("127.0.0.1:" + port, "localhost:" + port);
        this.handler = handler;
    }

    /** StartUp として航海日誌から呼ばれる（コンストラクタは ServiceLoader 用） */
    public SnapshotServer() {
        this(PORT, null);
    }

    @Override
    public void run() {
        try {
            // getLoopbackAddress() は IPv6 優先の設定だと ::1 になるので 127.0.0.1 を直接指定する
            InetAddress loopback = InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 });
            start(loopback, PORT, liveHandler());
            LoggerHolder.get().info("logbook-mcp: 127.0.0.1:" + PORT + " で待ち受けを開始しました");
        } catch (IOException e) {
            LoggerHolder.get().warn("logbook-mcp: 127.0.0.1:" + PORT + " で待ち受けできませんでした", e);
        }
    }

    static HttpServer start(InetAddress address, int port, McpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(address, port), 0);
        SnapshotServer s = new SnapshotServer(server.getAddress().getPort(), handler);
        server.createContext("/", s::handle);
        // 要求ごとに仮想スレッドで処理する（本文を送り切らずに止まった接続があっても、ほかの要求を待たせない）
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        return server;
    }

    /** 航海日誌の実データにつないだ MCP の処理 */
    private static McpHandler liveHandler() {
        return new McpHandler(
                () -> retry(() -> Json.MAPPER.valueToTree(snapshot())),
                ships -> retry(() -> {
                    try {
                        return Json.MAPPER.valueToTree(MissionCheck.check(ships, null));
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                }),
                () -> Recipes.load(Recipes.dataPath(pluginJar())),
                (message, e) -> LoggerHolder.get().warn("logbook-mcp: " + message, e));
    }

    static Path pluginJar() {
        try {
            return Path.of(SnapshotServer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * ゲームのデータを処理するスレッドが Map を書き換えている最中だと ConcurrentModificationException で失敗するので、数回取り直す。
     * それ以外の例外は取り直しても同じなので、そのまま投げる（McpHandler がエラーとして返す）。
     */
    static JsonNode retry(Supplier<JsonNode> source) {
        for (int i = 1; i <= MAX_ATTEMPTS; i++) {
            try {
                return source.get();
            } catch (RuntimeException e) {
                if (!concurrentModification(e)) {
                    throw e;
                }
                LoggerHolder.get().warn("logbook-mcp: データの読み取りに失敗しました (" + i + "/" + MAX_ATTEMPTS + ")", e);
            }
            if (i < MAX_ATTEMPTS) {
                try {
                    Thread.sleep(RETRY_WAIT_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw new McpHandler.Busy();
    }

    /** Jackson は変換中の例外を包んで投げるので、原因をたどって確かめる */
    private static boolean concurrentModification(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConcurrentModificationException) {
                return true;
            }
        }
        return false;
    }

    static Map<String, Object> snapshot() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("servedAt", System.currentTimeMillis());
        map.put("lastPortAt", PortListener.lastPortAt);
        Map<String, Object> basic = Json.MAPPER.convertValue(Basic.get(), new TypeReference<Map<String, Object>>() {});
        basic.keySet().removeAll(BASIC_EXCLUDED);
        map.put("Basic", basic);
        map.put("ShipCollection", ShipCollection.get());
        map.put("SlotItemCollection", SlotItemCollection.get());
        map.put("DeckPortCollection", DeckPortCollection.get());
        map.put("NdockCollection", NdockCollection.get());
        map.put("Mapinfo", Mapinfo.get());
        map.put("UseitemCollection", UseitemCollection.get());
        // AppCondition は戦闘ログなども持っていて大きいので資源だけ
        Map<String, Object> condition = new LinkedHashMap<>();
        condition.put("material", AppCondition.get().getMaterial());
        map.put("AppCondition", condition);
        map.put("ShipMstCollection", ShipMstCollection.get());
        map.put("SlotitemMstCollection", SlotitemMstCollection.get());
        map.put("StypeCollection", StypeCollection.get());
        map.put("UseitemMstCollection", UseitemMstCollection.get());
        map.put("MissionCollection", MissionCollection.get());
        map.put("ShipUpgradeCollection", ShipUpgradeCollection.get());
        map.put("SlotitemEquiptypeCollection", SlotitemEquiptypeCollection.get());
        map.put("SlotitemEquipShipCollection", SlotitemEquipShipCollection.get());
        map.put("EquipExslotShipCollection", EquipExslotShipCollection.get());
        map.put("AppQuestCollection", AppQuestCollection.get());
        Map<String, Object> missionState = new LinkedHashMap<>();
        missionState.put("capturedAt", MissionStateListener.capturedAt);
        missionState.put("states", MissionStateListener.states);
        map.put("MissionState", missionState);
        return map;
    }


    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            // DNS リバインディング対策: ブラウザ経由で別ドメインから読まれないよう Host を限定する
            if (!this.allowedHosts.contains(String.valueOf(ex.getRequestHeaders().getFirst("Host")))) {
                send(ex, 403, "text/plain", "forbidden");
                return;
            }
            // ブラウザで開いた別のサイトからの要求を断る（MCP の仕様で求められている Origin の確認）
            String origin = ex.getRequestHeaders().getFirst("Origin");
            if (origin != null && !isLocalOrigin(origin)) {
                send(ex, 403, "text/plain", "forbidden");
                return;
            }
            switch (ex.getRequestURI().getPath()) {
            case "/mcp" -> this.handleMcp(ex);
            case "/snapshot" -> handleSnapshot(ex);
            default -> send(ex, 404, "text/plain", "not found");
            }
        }
    }

    static boolean isLocalOrigin(String origin) {
        try {
            URI uri = new URI(origin);
            return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null
                    && LOCAL_HOSTS.contains(uri.getHost());
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private void handleMcp(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            ex.getResponseHeaders().set("Allow", "POST");
            send(ex, 405, "text/plain", "method not allowed");
            return;
        }
        String contentType = String.valueOf(ex.getRequestHeaders().getFirst("Content-Type"));
        if (!contentType.toLowerCase().startsWith("application/json")) {
            send(ex, 415, "text/plain", "unsupported media type");
            return;
        }
        byte[] body;
        try (InputStream in = ex.getRequestBody()) {
            body = in.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (body.length > MAX_BODY_BYTES) {
            send(ex, 413, "text/plain", "payload too large");
            return;
        }
        JsonNode request;
        try {
            request = Json.MAPPER.readTree(body);
        } catch (IOException e) {
            send(ex, 200, "application/json", Json.MAPPER.writeValueAsString(
                    Json.obj("jsonrpc", "2.0", "id", null, "error", Json.obj("code", -32700, "message", "Parse error"))));
            return;
        }
        JsonNode response = this.handler.handle(request);
        if (response == null) {
            ex.sendResponseHeaders(202, -1);
            return;
        }
        send(ex, 200, "application/json", Json.MAPPER.writeValueAsString(response));
    }

    private static void handleSnapshot(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) {
            send(ex, 405, "text/plain", "method not allowed");
            return;
        }
        try {
            send(ex, 200, "application/json", Json.MAPPER.writeValueAsString(retry(() -> Json.MAPPER.valueToTree(snapshot()))));
        } catch (McpHandler.Busy e) {
            send(ex, 503, "text/plain", "busy");
        }
    }

    private static void send(HttpExchange ex, int status, String contentType, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType + "; charset=UTF-8");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        }
    }
}

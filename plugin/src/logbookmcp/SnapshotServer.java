package logbookmcp;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import logbook.bean.AppCondition;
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

/**
 * 航海日誌改が持っているデータを 127.0.0.1 の GET /snapshot で読み取り専用で返す。
 * 外部への通信は一切しない。
 */
public class SnapshotServer implements StartUp {

    static final int PORT = 8791;

    private static final Set<String> ALLOWED_HOSTS = Set.of("127.0.0.1:" + PORT, "localhost:" + PORT);

    private static final int MAX_ATTEMPTS = 3;

    private static final long RETRY_WAIT_MILLIS = 50;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 提督名とコメントはどのツールも使わないので渡さない */
    private static final Set<String> BASIC_EXCLUDED = Set.of("nickname", "comment");

    @Override
    public void run() {
        try {
            // getLoopbackAddress() は IPv6 優先の設定だと ::1 になるので 127.0.0.1 を直接指定する
            InetAddress loopback = InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 });
            HttpServer server = HttpServer.create(new InetSocketAddress(loopback, PORT), 0);
            server.createContext("/", this::handle);
            server.start();
            LoggerHolder.get().info("logbook-mcp: 127.0.0.1:" + PORT + " で待ち受けを開始しました");
        } catch (IOException e) {
            LoggerHolder.get().warn("logbook-mcp: 127.0.0.1:" + PORT + " で待ち受けできませんでした", e);
        }
    }

    static Map<String, Object> snapshot() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("servedAt", System.currentTimeMillis());
        map.put("lastPortAt", PortListener.lastPortAt);
        Map<String, Object> basic = MAPPER.convertValue(Basic.get(), new TypeReference<Map<String, Object>>() {});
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
        return map;
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            // DNS リバインディング対策: ブラウザ経由で別ドメインから読まれないよう Host を限定する
            if (!ALLOWED_HOSTS.contains(String.valueOf(ex.getRequestHeaders().getFirst("Host")))) {
                send(ex, 403, "forbidden");
                return;
            }
            if (!"GET".equals(ex.getRequestMethod())) {
                send(ex, 405, "method not allowed");
                return;
            }
            if (!"/snapshot".equals(ex.getRequestURI().getPath())) {
                send(ex, 404, "not found");
                return;
            }
            byte[] body = serialize();
            if (body == null) {
                send(ex, 503, "busy");
                return;
            }
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }

    /** ゲームのデータを処理するスレッドが Map を書き換えている最中だと失敗するので、数回取り直す。 */
    private byte[] serialize() {
        for (int i = 1; i <= MAX_ATTEMPTS; i++) {
            try {
                return this.MAPPER.writeValueAsBytes(snapshot());
            } catch (JsonProcessingException | RuntimeException e) {
                LoggerHolder.get().warn("logbook-mcp: スナップショットの作成に失敗しました (" + i + "/" + MAX_ATTEMPTS + ")", e);
            }
            if (i == MAX_ATTEMPTS) {
                break;
            }
            try {
                Thread.sleep(RETRY_WAIT_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private static void send(HttpExchange ex, int status, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        }
    }
}

package logbookmcp;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;
import logbook.api.API;
import logbook.api.APIListenerSpi;
import logbook.internal.logger.LoggerHolder;
import logbook.net.RequestMetaData;
import logbook.net.ResponseMetaData;

/**
 * 遠征画面を開いたときに航海日誌が受け取る遠征の達成状況を覚えておく（航海日誌本体は保存しない）。
 * 受け取ったデータを読むだけで、ゲームのサーバーには何も送らない。
 */
@API("/kcsapi/api_get_member/mission")
public class MissionStateListener implements APIListenerSpi {

    static volatile Map<Integer, Integer> states = null;

    static volatile Long capturedAt = null;

    @Override
    public void accept(JsonObject json, RequestMetaData req, ResponseMetaData res) {
        try {
            JsonArray list = json.getJsonObject("api_data").getJsonArray("api_list_items");
            Map<Integer, Integer> map = new LinkedHashMap<>();
            for (JsonValue v : list) {
                JsonObject item = v.asJsonObject();
                map.put(item.getInt("api_mission_id"), item.getInt("api_state"));
            }
            states = Collections.unmodifiableMap(map);
            capturedAt = System.currentTimeMillis();
        } catch (RuntimeException e) {
            LoggerHolder.get().warn("logbook-mcp: 遠征の達成状況を読み取れませんでした", e);
        }
    }
}

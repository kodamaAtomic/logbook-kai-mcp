package logbookmcp.tool;

import static logbookmcp.tool.Fixtures.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** server/tests/test_missions.py と同じケース。 */
class MissionsTest {

    private final JsonNode snap = Fixtures.snapshot();

    private final JsonNode listCheck = Fixtures.load("mission_check_list.json");

    private final JsonNode fleetCheck = Fixtures.load("mission_check_fleet.json");

    @Test
    void expeditionList() {
        JsonNode items = Missions.expeditions(snap, listCheck, "海上護衛");
        assertEquals(1, items.size());
        JsonNode e = items.get(0);
        assertEquals(5, e.get("id").asInt());
        assertEquals("05", e.get("no").asText());
        assertEquals(1, e.get("area").asInt());
        assertEquals("1時間30分", e.get("time").asText());
        assertEquals(false, e.get("monthly").asBoolean());
        assertEquals("達成", e.get("state").asText());
        assertEquals(json("{\"燃料\": \"50%\", \"弾薬\": \"0%\"}"), e.get("consumption"));
        assertEquals(json("[{\"name\": \"改装設計図\", \"count\": 1}]"), e.get("rewards"));
        assertEquals(json("{\"燃料\": 1, \"弾薬\": 1}"), e.get("resources"));
        assertEquals(json("[\"軽巡洋艦\", \"駆逐艦\", \"駆逐艦\"]"), e.get("sample_fleet"));
        assertEquals(json("[\"次の条件を全て満たす\", \"  レベル3以上の任意の艦種を旗艦\", \"  駆逐艦\"]"), e.get("conditions"));
        assertEquals(json("[\"艦隊キラキラ6以上\"]"), e.get("great_success"));
        assertTrue(!e.has("battle"));
    }

    @Test
    void expeditionByDispNoAndMonthly() {
        JsonNode e = Missions.expeditions(snap, listCheck, "a5").get(0);
        assertEquals("小笠原沖哨戒線", e.get("name").asText());
        assertEquals(true, e.get("monthly").asBoolean());
        assertEquals("未達成", e.get("state").asText());
        assertEquals("交戦型", e.get("battle").asText());
        assertEquals(2, Missions.expeditions(snap, listCheck, null).size());
    }

    @Test
    void stateUnknownUntilExpeditionScreenOpened() {
        ((ObjectNode) snap).remove("MissionState");
        Missions.expeditions(snap, listCheck, null).forEach(e -> assertTrue(e.get("state").isNull()));
    }

    @Test
    void checkFleetDetail() {
        JsonNode r = Missions.checkFleet(snap, fleetCheck, List.of(102, 999), "海上護衛");
        assertEquals(json("[{\"id\": 102, \"name\": \"長良\", \"lv\": 30}]"), r.get("fleet"));
        assertEquals(json("[999]"), r.get("unknown_ships"));
        JsonNode m = r.get("expeditions").get(0);
        assertEquals(true, m.get("success").asBoolean());
        assertEquals(false, m.get("great_success").asBoolean());
        assertEquals(json("[\"○ 次の条件を全て満たす\", \"  ○ レベル3以上の任意の艦種を旗艦(現在の値:30)\", \"  ○ 駆逐艦\"]"), m.get("conditions"));
        assertEquals(json("[\"× 艦隊キラキラ6以上(現在の値:0)\"]"), m.get("great_success_conditions"));
    }

    @Test
    void checkFleetSummary() {
        JsonNode r = Missions.checkFleet(snap, fleetCheck, List.of(102), null);
        assertEquals(json("[{\"id\": 5, \"no\": \"05\", \"name\": \"海上護衛任務\", \"great_success\": false}]"), r.get("passed"));
        assertEquals(1, r.get("failed_count").asInt());
    }

    @Test
    void fleetShipIds() {
        assertEquals(List.of(102), Missions.fleetShipIds(snap, 2));
        assertThrows(Missions.InvalidArgument.class, () -> Missions.fleetShipIds(snap, 9));
    }
}

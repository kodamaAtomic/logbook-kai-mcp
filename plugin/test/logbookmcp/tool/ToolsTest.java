package logbookmcp.tool;

import static logbookmcp.tool.Fixtures.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

/** server/tests/test_tools.py と同じケース・同じ期待値。 */
class ToolsTest {

    private final JsonNode snap = Fixtures.snapshot();

    static List<Integer> ids(JsonNode items) {
        List<Integer> ids = new ArrayList<>();
        items.forEach(x -> ids.add(x.get("id").asInt()));
        return ids;
    }

    static Map<Integer, JsonNode> byId(JsonNode items) {
        Map<Integer, JsonNode> m = new TreeMap<>();
        items.forEach(x -> m.put(x.get("id").asInt(), x));
        return m;
    }

    @Test
    void listShipsDefaultLockedOnly() {
        assertEquals(List.of(102, 101), ids(Tools.listShips(snap, null, null, null, null, true, null)));
    }

    @Test
    void listShipsFields() {
        JsonNode s = byId(Tools.listShips(snap, null, null, null, null, true, null)).get(101);
        assertEquals("睦月", s.get("name").asText());
        assertEquals("駆逐艦", s.get("type").asText());
        assertEquals(json("[\"12.7cm連装砲★10\", \"61cm四連装(酸素)魚雷★4\"]"), s.get("equipment"));
        assertTrue(s.get("ex_slot").isNull());
        assertEquals(1, s.get("sally_area").asInt());
        assertEquals(json("{\"lv\": 20, \"to\": \"睦月改\"}"), s.get("remodel"));
        assertEquals(json("[12, 49]"), s.get("stats").get("運"));
        assertEquals("13/13", s.get("hp").asText());
    }

    @Test
    void listShipsFilters() {
        assertEquals(List.of(102), ids(Tools.listShips(snap, null, "軽巡", null, null, true, null)));
        assertEquals(List.of(101, 103), ids(Tools.listShips(snap, "睦月", null, null, null, false, null)));
        assertEquals(List.of(102), ids(Tools.listShips(snap, null, null, 26, null, true, null)));
        assertEquals(List.of(101), ids(Tools.listShips(snap, null, null, null, null, true, 1)));
        assertEquals(List.of(101, 103), ids(Tools.listShips(snap, null, null, null, 25, false, null)));
    }

    @Test
    void unknownIdsDoNotCrash() {
        JsonNode s = byId(Tools.listShips(snap, null, null, null, null, true, null)).get(102);
        assertEquals(json("[\"12.7cm連装砲\"]"), s.get("equipment"));
        assertEquals("新型高温高圧缶", s.get("ex_slot").asText());
    }

    @Test
    void nameMatchNfkc() {
        assertEquals(List.of(2), ids(Tools.listEquipment(snap, "１２．７ｃｍ", null, 0, false)));
    }

    @Test
    void listEquipmentAggregate() {
        JsonNode e = byId(Tools.listEquipment(snap, null, null, 0, false)).get(2);
        assertEquals(3, e.get("total").asInt());
        assertEquals(json("{\"0\": 1, \"6\": 1, \"10\": 1}"), e.get("by_level"));
        assertEquals(json("[\"睦月\", \"長良\"]"), e.get("equipped_by"));
        assertEquals("小口径主砲", e.get("type").asText());
    }

    @Test
    void listEquipmentFilters() {
        assertEquals(2, byId(Tools.listEquipment(snap, null, null, 5, false)).get(2).get("total").asInt());
        Map<Integer, JsonNode> unequipped = byId(Tools.listEquipment(snap, null, null, 0, true));
        assertEquals(1, unequipped.get(2).get("total").asInt());
        assertEquals(1, unequipped.get(87).get("total").asInt());
        assertEquals(List.of(87), ids(Tools.listEquipment(snap, null, "機関部", 0, false)));
    }

    @Test
    void materials() {
        JsonNode r = Tools.materials(snap);
        assertEquals(8, r.get("資源").get("改修資材").asInt());
        assertEquals(4000, r.get("資源").get("ボーキサイト").asInt());
        assertEquals(json("{\"改装設計図\": 2}"), r.get("アイテム"));
    }

    @Test
    void fleetSummary() {
        JsonNode r = Tools.fleetSummary(snap);
        assertEquals("海上護衛任務", r.get("fleets").get(1).get("expedition").get("name").asText());
        assertTrue(r.get("fleets").get(0).get("expedition").isNull());
        assertEquals("睦月", r.get("fleets").get(0).get("ships").get(0).get("name").asText());
        assertEquals("睦月改", r.get("docks").get(0).get("ship").asText());
        assertTrue(r.get("docks").get(1).get("ship").isNull());
        assertEquals("3/300", r.get("ships").asText());
        assertEquals("7/1500", r.get("equipment").asText());
        assertEquals(120, r.get("level").asInt());
    }

    @Test
    void airBases() {
        JsonNode b = Tools.airBases(snap).get(0);
        assertEquals(8, b.get("radius").asInt());
        assertEquals("出撃", b.get("action").asText());
        assertEquals("九六式陸攻 熟練7", b.get("squadrons").get(0).get("plane").asText());
        assertEquals("18/18", b.get("squadrons").get(0).get("count").asText());
    }

    @Test
    void remodelCandidates() {
        Map<Integer, JsonNode> r = byId(Tools.remodelCandidates(snap));
        assertEquals(List.of(101, 102), new ArrayList<>(r.keySet()));
        assertEquals("長良改", r.get(102).get("to").asText());
        assertEquals(json("{\"改装設計図\": {\"need\": 1, \"have\": 2}, \"新型高温高圧缶\": {\"need\": 1, \"have\": 2}}"),
                r.get(102).get("requires"));
        assertEquals(json("{}"), r.get(101).get("requires"));
    }

    @Test
    void circledNumberIsTreatedAsName() {
        assertEquals(0, Tools.listEquipment(snap, null, "①", 0, false).size());
        assertEquals(0, Tools.listShips(snap, null, "①", null, null, true, null).size());
    }

    @Test
    void emptyAirBaseSquadronHasNoCount() {
        com.fasterxml.jackson.databind.node.ObjectNode s = (com.fasterxml.jackson.databind.node.ObjectNode) Fixtures.snapshot();
        s.set("Mapinfo", json("{\"airBase\": [{\"areaId\": 7, \"name\": \"第1基地航空隊\", \"actionKind\": 1, \"distance\": {\"base\": 5, \"bonus\": 0},"
                + " \"planeInfo\": [{\"squadronId\": 1, \"state\": 0}]}]}"));
        JsonNode sq = Tools.airBases(s).get(0).get("squadrons").get(0);
        assertTrue(sq.get("count").isNull(), sq.toString());
    }
}

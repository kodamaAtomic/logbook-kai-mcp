package logbookmcp.tool;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/** スナップショットのマスタを引くための索引と名前の扱い。 */
public final class Masters {

    public final Map<Integer, JsonNode> shipMst;
    public final Map<Integer, JsonNode> stype;
    public final Map<Integer, JsonNode> slotMst;
    public final Map<Integer, JsonNode> equiptype;
    public final Map<Integer, JsonNode> useitemMst;
    public final Map<Integer, JsonNode> mission;
    public final Map<Integer, JsonNode> slotitems;
    public final Map<Integer, JsonNode> ships;

    private Masters(JsonNode snap) {
        this.shipMst = bean(snap, "ShipMstCollection", "shipMap");
        this.stype = bean(snap, "StypeCollection", "stypeMap");
        this.slotMst = bean(snap, "SlotitemMstCollection", "slotitemMap");
        this.equiptype = bean(snap, "SlotitemEquiptypeCollection", "equiptypeMap");
        this.useitemMst = bean(snap, "UseitemMstCollection", "useitemMap");
        this.mission = bean(snap, "MissionCollection", "missionMap");
        this.slotitems = bean(snap, "SlotItemCollection", "slotitemMap");
        this.ships = bean(snap, "ShipCollection", "shipMap");
    }

    public static Masters build(JsonNode snap) {
        return new Masters(snap);
    }

    private static Map<Integer, JsonNode> bean(JsonNode snap, String name, String key) {
        return Json.intKeys(snap.path(name).path(key));
    }

    public static String norm(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    private static String name(Map<Integer, JsonNode> table, int id) {
        JsonNode row = table.get(id);
        return row != null ? row.path("name").asText() : "不明(" + id + ")";
    }

    public String shipName(int shipMstId) {
        return name(this.shipMst, shipMstId);
    }

    public String slotName(int slotMstId) {
        return name(this.slotMst, slotMstId);
    }

    /** 「12.7cm連装砲★10 熟練7」の形。持っていない装備 ID なら null。 */
    public String equipLabel(int slotitemId) {
        JsonNode item = this.slotitems.get(slotitemId);
        if (item == null) {
            return null;
        }
        String label = this.slotName(item.path("slotitemId").asInt());
        if (Json.truthy(item.get("level"))) {
            label += "★" + item.get("level").asInt();
        }
        JsonNode alv = item.get("alv");
        if (alv != null && !alv.isNull()) {
            label += " 熟練" + alv.asInt();
        }
        return label;
    }

    /** 数字（全角も含む）なら ID、そうでなければ名前の部分一致で ID を集める。 */
    public static Set<Integer> matchType(String value, Map<Integer, JsonNode> table) {
        if (!value.isEmpty() && value.chars().allMatch(Character::isDigit)) {
            try {
                return Set.of(Integer.parseInt(value));
            } catch (NumberFormatException e) {
                // 桁が大きすぎるものは名前として扱う
            }
        }
        String key = norm(value);
        Set<Integer> ids = new LinkedHashSet<>();
        table.forEach((id, row) -> {
            if (norm(row.path("name").asText("")).contains(key)) {
                ids.add(id);
            }
        });
        return ids;
    }

    public static Integer equipmentTypeId(JsonNode slotMst) {
        JsonNode t = slotMst == null ? null : slotMst.get("type");
        return t != null && t.size() > 2 ? t.get(2).asInt() : null;
    }
}

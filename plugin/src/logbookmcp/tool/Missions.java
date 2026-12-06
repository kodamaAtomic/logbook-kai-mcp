package logbookmcp.tool;

import static logbookmcp.tool.Json.obj;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** 遠征の一覧と、判定結果（航海日誌の［遠征確認］と同じ処理）の整形。 */
public final class Missions {

    /** api_get_member/mission の api_state */
    private static final Map<Integer, String> STATE_NAMES = Map.of(0, "未挑戦", 1, "未達成", 2, "達成");

    private static final String[] RESOURCE_NAMES = { "燃料", "弾薬", "鋼材", "ボーキサイト" };

    private static final Map<Integer, String> BATTLE_TYPES = Map.of(1, "交戦型", 2, "交戦II型");

    public static final int MAX_SHIPS = 7;

    public static class InvalidArgument extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InvalidArgument(String message) {
            super(message);
        }
    }

    private Missions() {
    }

    static String duration(JsonNode minutes) {
        if (minutes == null || minutes.isNull()) {
            return null;
        }
        int min = minutes.asInt();
        StringBuilder sb = new StringBuilder();
        int[] parts = { min / (24 * 60), min % (24 * 60) / 60, min % 60 };
        String[] units = { "日", "時間", "分" };
        for (int i = 0; i < 3; i++) {
            if (parts[i] != 0) {
                sb.append(parts[i]).append(units[i]);
            }
        }
        return sb.length() > 0 ? sb.toString() : "0分";
    }

    static List<String> lines(JsonNode node, int depth) {
        List<String> lines = new ArrayList<>();
        if (node == null || node.isNull() || node.isMissingNode()) {
            return lines;
        }
        JsonNode result = node.get("result");
        String mark = result == null || result.isNull() ? "" : result.asBoolean() ? "○ " : "× ";
        lines.add("  ".repeat(depth) + mark + node.path("text").asText());
        node.path("conditions").forEach(c -> lines.addAll(lines(c, depth + 1)));
        return lines;
    }

    private static JsonNode linesOrNull(JsonNode node) {
        List<String> l = lines(node, 0);
        return l.isEmpty() ? null : Json.MAPPER.valueToTree(l);
    }

    /** 遠征 ID、表示番号（「A5」など）、名前の部分一致の順に探す。 */
    public static List<Integer> findMissions(Masters m, String query) {
        String q = Masters.norm(query).strip();
        if (!q.isEmpty() && q.chars().allMatch(Character::isDigit)) {
            try {
                int id = Integer.parseInt(q);
                return m.mission.containsKey(id) ? List.of(id) : List.of();
            } catch (NumberFormatException e) {
                return List.of();
            }
        }
        List<Integer> ids = new ArrayList<>();
        new TreeMap<>(m.mission).forEach((id, x) -> {
            if (Masters.norm(x.path("dispNo").asText("")).equals(q)) {
                ids.add(id);
            }
        });
        if (ids.isEmpty()) {
            new TreeMap<>(m.mission).forEach((id, x) -> {
                if (Masters.norm(x.path("name").asText("")).contains(q)) {
                    ids.add(id);
                }
            });
        }
        return ids;
    }

    private static Map<Integer, JsonNode> byId(JsonNode check) {
        Map<Integer, JsonNode> m = new LinkedHashMap<>();
        check.path("missions").forEach(x -> m.put(x.get("id").asInt(), x));
        return m;
    }

    public static ArrayNode expeditions(JsonNode snap, JsonNode check, String name) {
        Masters m = Masters.build(snap);
        Map<Integer, JsonNode> conds = byId(check);
        Map<Integer, JsonNode> states = Json.intKeys(snap.path("MissionState").path("states"));
        List<Integer> ids = name != null ? findMissions(m, name) : new ArrayList<>(new TreeMap<>(m.mission).keySet());
        ArrayNode result = Json.arr();
        for (int id : ids) {
            JsonNode x = m.mission.get(id);
            JsonNode c = conds.getOrDefault(id, Json.MAPPER.createObjectNode());
            ArrayNode rewards = Json.arr();
            for (String k : List.of("winItem1", "winItem2")) {
                JsonNode item = x.path(k);
                int itemId = item.path(0).asInt(0);
                if (itemId != 0) {
                    JsonNode mst = m.useitemMst.get(itemId);
                    rewards.add(obj("name", mst != null ? mst.path("name").asText() : "アイテム" + itemId, "count", item.get(1)));
                }
            }
            ObjectNode resources = Json.MAPPER.createObjectNode();
            JsonNode levels = x.path("winMatLevel");
            for (int i = 0; i < Math.min(levels.size(), 4); i++) {
                if (levels.get(i).asInt() != 0) {
                    resources.set(RESOURCE_NAMES[i], levels.get(i));
                }
            }
            ArrayNode sample = Json.arr();
            x.path("sampleFleet").forEach(t -> {
                JsonNode st = m.stype.get(t.asInt());
                if (st != null) {
                    sample.add(st.path("name").asText());
                }
            });
            JsonNode state = states.get(id);
            ObjectNode e = obj(
                    "id", id, "no", x.get("dispNo"), "name", x.get("name"), "area", x.get("mapareaId"),
                    "time", duration(x.get("time")),
                    "monthly", x.path("resetType").asInt(0) == 1,
                    "state", state != null ? STATE_NAMES.get(state.asInt()) : null,
                    "consumption", obj("燃料", Math.round(x.path("useFuel").asDouble(0) * 100) + "%",
                            "弾薬", Math.round(x.path("useBull").asDouble(0) * 100) + "%"),
                    "rewards", rewards, "resources", resources, "sample_fleet", sample,
                    "conditions", linesOrNull(c.get("condition")),
                    "great_success", linesOrNull(c.get("greatSuccessCondition")));
            String battle = BATTLE_TYPES.get(x.path("damageType").asInt(0));
            if (battle != null) {
                e.put("battle", battle);
            }
            result.add(e);
        }
        return result;
    }

    public static List<Integer> fleetShipIds(JsonNode snap, int fleet) {
        JsonNode deck = snap.path("DeckPortCollection").path("deckPortMap").get(String.valueOf(fleet));
        if (deck == null) {
            throw new InvalidArgument("第" + fleet + "艦隊はありません");
        }
        List<Integer> ids = new ArrayList<>();
        deck.path("ship").forEach(i -> {
            if (i.asInt() > 0) {
                ids.add(i.asInt());
            }
        });
        return ids;
    }

    public static ObjectNode checkFleet(JsonNode snap, JsonNode check, List<Integer> shipIds, String name) {
        Masters m = Masters.build(snap);
        ArrayNode fleet = Json.arr();
        for (int i : shipIds) {
            JsonNode s = m.ships.get(i);
            if (s != null) {
                fleet.add(obj("id", i, "name", m.shipName(s.get("shipId").asInt()), "lv", s.get("lv")));
            }
        }
        ObjectNode result = obj("fleet", fleet, "unknown_ships", check.has("unknownShips") ? check.get("unknownShips") : Json.arr());
        Map<Integer, JsonNode> byId = byId(check);
        if (name != null) {
            ArrayNode expeditions = Json.arr();
            for (int i : findMissions(m, name)) {
                JsonNode x = byId.getOrDefault(i, Json.MAPPER.createObjectNode());
                expeditions.add(obj("id", i, "no", m.mission.get(i).get("dispNo"), "name", m.mission.get(i).get("name"),
                        "success", x.get("success"), "great_success", x.get("greatSuccess"),
                        "conditions", linesOrNull(x.get("condition")),
                        "great_success_conditions", linesOrNull(x.get("greatSuccessCondition"))));
            }
            result.set("expeditions", expeditions);
            return result;
        }
        List<JsonNode> passed = new ArrayList<>();
        check.path("missions").forEach(x -> {
            if (x.path("success").asBoolean(false)) {
                passed.add(x);
            }
        });
        passed.sort((a, b) -> Integer.compare(a.get("id").asInt(), b.get("id").asInt()));
        ArrayNode passedOut = Json.arr();
        for (JsonNode x : passed) {
            JsonNode mst = m.mission.getOrDefault(x.get("id").asInt(), Json.MAPPER.createObjectNode());
            passedOut.add(obj("id", x.get("id"), "no", mst.get("dispNo"), "name", mst.get("name"), "great_success", x.get("greatSuccess")));
        }
        result.set("passed", passedOut);
        result.put("failed_count", check.path("missions").size() - passed.size());
        return result;
    }
}

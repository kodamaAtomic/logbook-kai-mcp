package logbookmcp.tool;

import static logbookmcp.tool.Json.obj;
import static logbookmcp.tool.Json.truthy;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** MCP ツールの本体。どれもスナップショットを受け取って結果を返すだけで、何も書き換えない。 */
public final class Tools {

    private static final Map<String, String> SHIP_STATS = ordered(
            "火力", "karyoku", "雷装", "raisou", "対空", "taiku", "装甲", "soukou",
            "回避", "kaihi", "対潜", "taisen", "索敵", "sakuteki", "運", "lucky");

    private static final Map<String, String> EQUIP_STATS = ordered(
            "火力", "houg", "雷装", "raig", "爆装", "baku", "対空", "tyku", "装甲", "souk",
            "対潜", "tais", "索敵", "saku", "命中", "houm", "回避", "houk", "行動半径", "distance");

    private static final Map<Integer, String> MATERIAL_NAMES = Map.of(1, "燃料", 2, "弾薬", 3, "鋼材", 4, "ボーキサイト",
            5, "高速建造材", 6, "高速修復材", 7, "開発資材", 8, "改修資材");

    /** api_type。5 はクォータリーとイヤリーをまとめたもの（どちらかは期限で分かる） */
    private static final Map<Integer, String> QUEST_TYPES = Map.of(1, "デイリー", 2, "ウィークリー", 3, "マンスリー", 4, "単発", 5, "クォータリー・イヤリー");

    private static final Map<Integer, String> QUEST_STATES = Map.of(1, "未受領", 2, "遂行中", 3, "達成");

    private static final Map<Integer, String> QUEST_PROGRESS = Map.of(1, "50%以上", 2, "80%以上");

    /** 任務の期限は日本時間（航海日誌の AppQuestCollection と同じ） */
    private static final DateTimeFormatter QUEST_EXPIRE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Tokyo"));

    private static final Map<Integer, String> AIR_BASE_ACTIONS = Map.of(0, "待機", 1, "出撃", 2, "防空", 3, "退避", 4, "休息");

    /** ShipUpgrade の項目 → 表示名と所持数の出どころ。航海日誌の ShortageShipItem と同じ対応 */
    private record UpgradeItem(String key, String label, boolean useitem, int id) {
    }

    private static final List<UpgradeItem> UPGRADE_ITEMS = List.of(
            new UpgradeItem("drawingCount", "改装設計図", true, 58),
            new UpgradeItem("catapultCount", "試製甲板カタパルト", true, 65),
            new UpgradeItem("reportCount", "戦闘詳報", true, 78),
            new UpgradeItem("aviationMatCount", "新型航空兵装資材", true, 77),
            new UpgradeItem("armsMatCount", "新型兵装資材", true, 94),
            new UpgradeItem("techCount", "海外艦最新技術", true, 100),
            new UpgradeItem("boilerCount", "新型高温高圧缶", false, 87));

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private Tools() {
    }

    private static Map<String, String> ordered(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    public static String fmtTime(long ms) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(TIME);
    }

    private static ObjectNode remodel(JsonNode mst, Masters m) {
        if (mst == null || !truthy(mst.get("afterlv")) || !truthy(mst.get("aftershipid"))) {
            return null;
        }
        return obj("lv", mst.get("afterlv"), "to", m.shipName(mst.get("aftershipid").asInt()));
    }

    private static List<Integer> equippedSlots(JsonNode ship) {
        List<Integer> slots = new ArrayList<>();
        ship.path("slot").forEach(i -> {
            if (i.asInt() > 0) {
                slots.add(i.asInt());
            }
        });
        return slots;
    }

    private static Integer exSlot(JsonNode ship) {
        int ex = ship.path("slotEx").asInt(0);
        return ex > 0 ? ex : null;
    }

    private static String hp(JsonNode s) {
        return s.get("nowhp") + "/" + s.get("maxhp");
    }

    public static ArrayNode listShips(JsonNode snap, String name, String shipType, Integer minLevel, Integer maxLevel,
            boolean lockedOnly, Integer sallyArea) {
        Masters m = Masters.build(snap);
        Set<Integer> types = shipType != null ? Masters.matchType(shipType, m.stype) : null;
        List<ObjectNode> result = new ArrayList<>();
        for (JsonNode s : m.ships.values()) {
            int shipId = s.get("shipId").asInt();
            int lv = s.get("lv").asInt();
            JsonNode mst = m.shipMst.get(shipId);
            if (lockedOnly && !s.path("locked").asBoolean(false)) {
                continue;
            }
            if (name != null && !name.isEmpty() && !Masters.norm(m.shipName(shipId)).contains(Masters.norm(name))) {
                continue;
            }
            if (types != null && (mst == null || !types.contains(mst.path("stype").asInt()))) {
                continue;
            }
            if (minLevel != null && lv < minLevel || maxLevel != null && lv > maxLevel) {
                continue;
            }
            if (sallyArea != null && s.path("sallyArea").asInt(Integer.MIN_VALUE) != sallyArea) {
                continue;
            }
            ObjectNode stats = Json.MAPPER.createObjectNode();
            SHIP_STATS.forEach((k, v) -> stats.set(k, s.get(v)));
            ArrayNode equipment = Json.arr();
            for (int i : equippedSlots(s)) {
                String label = m.equipLabel(i);
                if (label != null) {
                    equipment.add(label);
                }
            }
            Integer ex = exSlot(s);
            result.add(obj(
                    "id", s.get("id"),
                    "name", m.shipName(shipId),
                    "type", mst != null && m.stype.containsKey(mst.path("stype").asInt())
                            ? m.stype.get(mst.path("stype").asInt()).get("name") : null,
                    "lv", lv,
                    "exp", s.path("exp").isArray() && s.get("exp").size() > 0 ? s.get("exp").get(0) : null,
                    "cond", s.get("cond"),
                    "hp", hp(s),
                    "stats", stats,
                    "kyouka", s.get("kyouka"),
                    "equipment", equipment,
                    "ex_slot", ex != null ? m.equipLabel(ex) : null,
                    "sally_area", s.get("sallyArea"),
                    "remodel", remodel(mst, m)));
        }
        result.sort(Comparator.comparingInt((ObjectNode x) -> -x.get("lv").asInt()).thenComparingInt(x -> x.get("id").asInt()));
        return Json.arr().addAll(result);
    }

    /** 装備 ID → 装備している艦 ID */
    private static Map<Integer, Integer> holders(Masters m) {
        Map<Integer, Integer> holders = new LinkedHashMap<>();
        new TreeMap<>(m.ships).values().forEach(s -> {
            List<Integer> slots = equippedSlots(s);
            if (exSlot(s) != null) {
                slots.add(exSlot(s));
            }
            slots.forEach(i -> holders.put(i, s.get("id").asInt()));
        });
        return holders;
    }

    public static ArrayNode listEquipment(JsonNode snap, String name, String type, int minImprovement, boolean unequippedOnly) {
        Masters m = Masters.build(snap);
        Map<Integer, Integer> holders = holders(m);
        Set<Integer> types = type != null ? Masters.matchType(type, m.equiptype) : null;
        Map<Integer, ObjectNode> groups = new LinkedHashMap<>();
        Map<Integer, List<Integer>> holderIds = new LinkedHashMap<>();
        for (JsonNode item : new TreeMap<>(m.slotitems).values()) {
            int mstId = item.get("slotitemId").asInt();
            JsonNode mst = m.slotMst.getOrDefault(mstId, Json.MAPPER.createObjectNode());
            Integer typeId = Masters.equipmentTypeId(mst);
            int level = item.path("level").asInt(0);
            if (name != null && !name.isEmpty() && !Masters.norm(m.slotName(mstId)).contains(Masters.norm(name))) {
                continue;
            }
            if (types != null && (typeId == null || !types.contains(typeId))) {
                continue;
            }
            if (level < minImprovement) {
                continue;
            }
            Integer holder = holders.get(item.get("id").asInt());
            if (unequippedOnly && holder != null) {
                continue;
            }
            ObjectNode g = groups.computeIfAbsent(mstId, id -> {
                ObjectNode stats = Json.MAPPER.createObjectNode();
                EQUIP_STATS.forEach((k, v) -> {
                    if (truthy(mst.get(v))) {
                        stats.set(k, mst.get(v));
                    }
                });
                return obj("id", id, "name", m.slotName(id),
                        "type", typeId != null && m.equiptype.containsKey(typeId) ? m.equiptype.get(typeId).get("name") : null,
                        "stats", stats, "total", 0, "by_level", Json.MAPPER.createObjectNode(), "equipped_by", Json.arr());
            });
            g.put("total", g.get("total").asInt() + 1);
            ObjectNode byLevel = (ObjectNode) g.get("by_level");
            String lv = String.valueOf(level);
            byLevel.put(lv, byLevel.path(lv).asInt(0) + 1);
            List<Integer> ids = holderIds.computeIfAbsent(mstId, id -> new ArrayList<>());
            if (holder != null && !ids.contains(holder)) {
                ids.add(holder);
            }
        }
        groups.forEach((mstId, g) -> {
            ArrayNode by = (ArrayNode) g.get("equipped_by");
            holderIds.get(mstId).stream().sorted().forEach(h -> by.add(m.shipName(m.ships.get(h).get("shipId").asInt())));
        });
        List<ObjectNode> sorted = new ArrayList<>(groups.values());
        sorted.sort(Comparator.comparing(g -> g.get("name").asText()));
        return Json.arr().addAll(sorted);
    }

    private static Map<Integer, Integer> useitems(JsonNode snap) {
        Map<Integer, Integer> counts = new TreeMap<>();
        Json.intKeys(snap.path("UseitemCollection").path("useitemMap")).forEach((id, v) -> counts.put(id, v.path("count").asInt(0)));
        return counts;
    }

    private static ObjectNode resources(JsonNode snap) {
        ObjectNode r = Json.MAPPER.createObjectNode();
        new TreeMap<>(Json.intKeys(snap.path("AppCondition").path("material")))
                .forEach((k, v) -> r.set(MATERIAL_NAMES.getOrDefault(k, "資源" + k), v.get("value")));
        return r;
    }

    public static ObjectNode materials(JsonNode snap) {
        Masters m = Masters.build(snap);
        ObjectNode items = Json.MAPPER.createObjectNode();
        useitems(snap).forEach((id, count) -> {
            if (count > 0) {
                JsonNode mst = m.useitemMst.get(id);
                items.put(mst != null ? mst.path("name").asText() : "アイテム" + id, count);
            }
        });
        return obj("資源", resources(snap), "アイテム", items);
    }

    /**
     * 任務の一覧。acceptedOnly なら受けている任務（遂行中・達成）だけ。name は名前の部分一致か任務の番号。
     * 航海日誌がまだ消していない期限切れの任務は除く。
     */
    public static ArrayNode quests(JsonNode snap, String name, boolean acceptedOnly) {
        String query = name != null ? Masters.norm(name).strip() : "";
        Instant now = Instant.ofEpochMilli(snap.path("servedAt").asLong());
        ArrayNode result = Json.arr();
        new TreeMap<>(Json.intKeys(snap.path("AppQuestCollection").path("quest"))).values().forEach(q -> {
            JsonNode x = q.path("quest");
            String expire = q.path("expire").asText(null);
            if (acceptedOnly && !q.path("active").asBoolean() || expire != null && !Instant.from(QUEST_EXPIRE.parse(expire)).isAfter(now)) {
                return;
            }
            if (!query.isEmpty() && !query.equals(x.path("no").asText()) && !Masters.norm(x.path("title").asText()).contains(query)) {
                return;
            }
            ObjectNode rewards = Json.MAPPER.createObjectNode();
            JsonNode mat = x.path("getMaterial");
            for (int i = 0; i < Math.min(mat.size(), 4); i++) {
                if (mat.get(i).asInt() != 0) {
                    rewards.set(MATERIAL_NAMES.get(i + 1), mat.get(i));
                }
            }
            int type = x.path("type").asInt();
            result.add(obj("no", x.get("no"), "title", x.get("title"), "detail", x.get("detail"),
                    "type", QUEST_TYPES.getOrDefault(type, String.valueOf(type)),
                    "state", QUEST_STATES.get(x.path("state").asInt()),
                    "progress", QUEST_PROGRESS.get(x.path("progressFlag").asInt()),
                    "expire", expire, "rewards", rewards));
        });
        return result;
    }

    public static ObjectNode fleetSummary(JsonNode snap) {
        Masters m = Masters.build(snap);
        JsonNode basic = snap.path("Basic");
        ArrayNode fleets = Json.arr();
        new TreeMap<>(Json.intKeys(snap.path("DeckPortCollection").path("deckPortMap"))).values().forEach(d -> {
            ArrayNode ships = Json.arr();
            d.path("ship").forEach(i -> {
                JsonNode s = m.ships.get(i.asInt());
                if (s != null) {
                    ships.add(obj("name", m.shipName(s.get("shipId").asInt()), "lv", s.get("lv"), "cond", s.get("cond"), "hp", hp(s)));
                }
            });
            JsonNode mission = d.path("mission");
            int missionId = mission.path(1).asInt(0);
            ObjectNode expedition = null;
            if (mission.path(0).asInt(0) != 0 && missionId != 0) {
                JsonNode mst = m.mission.get(missionId);
                expedition = obj("name", mst != null ? mst.path("name").asText() : "遠征" + missionId,
                        "returns_at", fmtTime(mission.path(2).asLong()));
            }
            fleets.add(obj("id", d.get("id"), "name", d.get("name"), "ships", ships, "expedition", expedition));
        });
        ArrayNode docks = Json.arr();
        new TreeMap<>(Json.intKeys(snap.path("NdockCollection").path("ndockMap"))).values().forEach(n -> {
            if (n.path("state").asInt(0) < 0) {
                return; // 未開放
            }
            JsonNode ship = m.ships.get(n.path("shipId").asInt(0));
            docks.add(ship != null
                    ? obj("id", n.get("id"), "ship", m.shipName(ship.get("shipId").asInt()), "completes_at", fmtTime(n.path("completeTime").asLong()))
                    : obj("id", n.get("id"), "ship", null));
        });
        return obj("level", basic.get("level"),
                "ships", m.ships.size() + "/" + basic.get("maxChara"),
                "equipment", m.slotitems.size() + "/" + basic.get("maxSlotitem"),
                "fleets", fleets, "docks", docks, "資源", resources(snap));
    }

    public static ArrayNode airBases(JsonNode snap) {
        Masters m = Masters.build(snap);
        ArrayNode result = Json.arr();
        snap.path("Mapinfo").path("airBase").forEach(b -> {
            JsonNode dist = b.path("distance");
            ArrayNode squadrons = Json.arr();
            b.path("planeInfo").forEach(p -> squadrons.add(obj(
                    "plane", m.equipLabel(p.path("slotid").asInt(0)),
                    "count", p.hasNonNull("count") ? p.get("count") + "/" + p.get("maxCount") : null,
                    "cond", p.get("cond"))));
            int kind = b.path("actionKind").asInt();
            result.add(obj("area", b.get("areaId"), "name", b.get("name"),
                    "action", AIR_BASE_ACTIONS.getOrDefault(kind, String.valueOf(b.get("actionKind"))),
                    "radius", dist.path("base").asInt(0) + dist.path("bonus").asInt(0),
                    "squadrons", squadrons));
        });
        return result;
    }

    public static ArrayNode remodelCandidates(JsonNode snap) {
        Masters m = Masters.build(snap);
        Map<Integer, Integer> useitems = useitems(snap);
        JsonNode upgrades = snap.path("ShipUpgradeCollection").path("shipUpgradeMap");
        List<JsonNode> ships = new ArrayList<>(m.ships.values());
        ships.sort(Comparator.comparingInt((JsonNode x) -> -x.get("lv").asInt()).thenComparingInt(x -> x.get("id").asInt()));
        ArrayNode result = Json.arr();
        for (JsonNode s : ships) {
            int shipId = s.get("shipId").asInt();
            ObjectNode remodel = remodel(m.shipMst.get(shipId), m);
            if (remodel == null || s.get("lv").asInt() < remodel.get("lv").asInt()) {
                continue;
            }
            JsonNode up = upgrades.path(String.valueOf(shipId));
            ObjectNode requires = Json.MAPPER.createObjectNode();
            for (UpgradeItem u : UPGRADE_ITEMS) {
                if (truthy(up.get(u.key()))) {
                    int have = u.useitem() ? useitems.getOrDefault(u.id(), 0)
                            : (int) m.slotitems.values().stream().filter(i -> i.path("slotitemId").asInt() == u.id()).count();
                    requires.set(u.label(), obj("need", up.get(u.key()), "have", have));
                }
            }
            result.add(obj("id", s.get("id"), "name", m.shipName(shipId), "lv", s.get("lv"), "to", remodel.get("to"), "requires", requires));
        }
        return result;
    }
}

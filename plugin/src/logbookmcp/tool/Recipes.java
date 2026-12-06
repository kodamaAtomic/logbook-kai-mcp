package logbookmcp.tool;

import static logbookmcp.tool.Json.obj;
import static logbookmcp.tool.Json.truthy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** 改修レシピ（Electronic Observer の EquipmentUpgrades.json）と手持ちの突き合わせ。 */
public final class Recipes {

    public static final String MISSING_MESSAGE = "改修レシピがありません。航海日誌のフォルダで java -jar plugins/logbook-mcp-plugin.jar update-recipes を実行すると取得できます";

    public static final String BROKEN_MESSAGE = "改修レシピのファイルを読めません。航海日誌のフォルダで java -jar plugins/logbook-mcp-plugin.jar update-recipes を実行し直してください";

    private static final char BOM = 0xFEFF;

    /**
     * days は .NET の System.DayOfWeek（0=日曜）。根拠:
     * https://github.com/ElectronicObserverEN/ElectronicObserver/blob/main/ElectronicObserver.Core/Types/Serialization/EquipmentUpgrade/EquipmentUpgradeHelpersModel.cs
     */
    private static final String[] DAY_NAMES = { "日", "月", "火", "水", "木", "金", "土" };

    private static final Map<String, String> PHASES = new LinkedHashMap<>();
    static {
        PHASES.put("p1", "★0-5");
        PHASES.put("p2", "★6-9");
        PHASES.put("conv", "更新");
    }

    public static class RecipesMissing extends RuntimeException {
        private static final long serialVersionUID = 1L;

        RecipesMissing(String message) {
            super(message);
        }
    }

    private Recipes() {
    }

    /** plugins フォルダには jar 以外を置けないので、その隣の logbook-mcp フォルダに置く。 */
    public static Path dataPath(Path pluginJar) {
        return pluginJar.getParent().getParent().resolve("logbook-mcp").resolve("EquipmentUpgrades.json");
    }

    public static JsonNode load(Path path) {
        String text;
        try {
            text = Files.readString(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            throw new RecipesMissing(MISSING_MESSAGE);
        } catch (IOException e) {
            throw new RecipesMissing(BROKEN_MESSAGE);
        }
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            text = text.substring(1);
        }
        JsonNode data;
        try {
            data = Json.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new RecipesMissing(BROKEN_MESSAGE);
        }
        if (data == null || !data.isArray()) {
            throw new RecipesMissing(BROKEN_MESSAGE);
        }
        for (JsonNode r : data) {
            // このクラスが読む eq_id と improvement の型だけ確かめる
            if (!r.isObject() || !r.path("eq_id").isInt() || !r.path("improvement").isArray()) {
                throw new RecipesMissing(BROKEN_MESSAGE);
            }
        }
        return data;
    }

    private static String useitemName(Masters m, int id) {
        JsonNode mst = m.useitemMst.get(id);
        return mst != null ? mst.path("name").asText() : "アイテム" + id;
    }

    private static ObjectNode phase(Masters m, JsonNode cost) {
        if (cost == null || cost.isNull() || cost.isEmpty()) {
            return null;
        }
        ObjectNode p = Json.MAPPER.createObjectNode();
        for (String k : List.of("devmats", "devmats_sli", "screws", "screws_sli")) {
            p.set(k, cost.get(k));
        }
        ArrayNode equips = Json.arr();
        cost.path("equips").forEach(e -> equips.add(obj("name", m.slotName(e.path("id").asInt()), "count", e.get("eq_count"))));
        ArrayNode consumable = Json.arr();
        cost.path("consumable").forEach(c -> consumable.add(obj("name", useitemName(m, c.path("id").asInt()), "count", c.get("eq_count"))));
        p.set("equips", equips);
        p.set("consumable", consumable);
        return p;
    }

    public static ArrayNode improvementRecipes(JsonNode snap, JsonNode recipes, String equipment) {
        Masters m = Masters.build(snap);
        Set<Integer> ownedShipIds = new HashSet<>();
        m.ships.values().forEach(s -> ownedShipIds.add(s.get("shipId").asInt()));
        Map<Integer, JsonNode> byEq = new LinkedHashMap<>();
        recipes.forEach(r -> byEq.put(r.get("eq_id").asInt(), r));
        ArrayNode result = Json.arr();
        for (int eqId : new TreeSet<>(Masters.matchType(equipment, m.slotMst))) {
            ObjectNode owned = Json.MAPPER.createObjectNode();
            new TreeMap<>(m.slotitems).values().forEach(item -> {
                if (item.path("slotitemId").asInt() == eqId) {
                    String lv = String.valueOf(item.path("level").asInt(0));
                    owned.put(lv, owned.path(lv).asInt(0) + 1);
                }
            });
            List<ObjectNode> recs = new ArrayList<>();
            JsonNode recipe = byEq.get(eqId);
            if (recipe != null) {
                recipe.path("improvement").forEach(imp -> {
                    JsonNode costs = imp.path("costs");
                    ArrayNode helpers = Json.arr();
                    imp.path("helpers").forEach(h -> {
                        ArrayNode days = Json.arr();
                        h.path("days").forEach(d -> days.add(d.asInt() >= 0 && d.asInt() < 7 ? DAY_NAMES[d.asInt()] : d.asText()));
                        ArrayNode ships = Json.arr();
                        h.path("ship_ids").forEach(sid -> ships.add(obj("name", m.shipName(sid.asInt()), "owned", ownedShipIds.contains(sid.asInt()))));
                        helpers.add(obj("days", days, "ships", ships));
                    });
                    ObjectNode cost = Json.MAPPER.createObjectNode();
                    for (String k : List.of("fuel", "ammo", "steel", "baux")) {
                        cost.set(k, costs.get(k));
                    }
                    ObjectNode rec = obj("helpers", helpers, "cost", cost);
                    PHASES.forEach((key, label) -> rec.set(label, phase(m, costs.get(key))));
                    JsonNode convert = imp.get("convert");
                    rec.put("converts_to", truthy(convert) && convert.isObject() ? m.slotName(convert.path("id_after").asInt()) : null);
                    recs.add(rec);
                });
            }
            result.add(obj("id", eqId, "name", m.slotName(eqId), "owned_by_level", owned, "recipes", Json.arr().addAll(recs)));
        }
        return result;
    }
}

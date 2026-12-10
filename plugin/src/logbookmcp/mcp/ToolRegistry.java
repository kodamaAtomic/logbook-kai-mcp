package logbookmcp.mcp;

import static logbookmcp.tool.Json.obj;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import logbookmcp.tool.Json;
import logbookmcp.tool.MissionJudge;
import logbookmcp.tool.Missions;
import logbookmcp.tool.Recipes;
import logbookmcp.tool.Tools;

/** MCP のツール定義（名前・説明・引数）と呼び出し。どのツールも読み取り専用。 */
final class ToolRegistry {

    /** ツール1回の呼び出しに必要なもの。スナップショットは最初に使うときに1回だけ作る。 */
    static final class Call {
        final JsonNode args;
        final MissionJudge judge;
        final Supplier<JsonNode> recipes;
        private final Supplier<JsonNode> snapshotSource;
        private JsonNode snapshot;

        Call(JsonNode args, Supplier<JsonNode> snapshot, MissionJudge judge, Supplier<JsonNode> recipes) {
            this.args = args;
            this.snapshotSource = snapshot;
            this.judge = judge;
            this.recipes = recipes;
        }

        JsonNode snap() {
            if (this.snapshot == null) {
                this.snapshot = this.snapshotSource.get();
            }
            return this.snapshot;
        }

        boolean snapshotLoaded() {
            return this.snapshot != null;
        }

        private JsonNode arg(String name) {
            JsonNode v = this.args.get(name);
            return v == null || v.isNull() ? null : v;
        }

        String str(String name) {
            JsonNode v = this.arg(name);
            if (v == null) {
                return null;
            }
            if (!v.isValueNode()) {
                throw new Missions.InvalidArgument(name + " は文字列で指定してください");
            }
            return v.asText();
        }

        Integer integer(String name) {
            JsonNode v = this.arg(name);
            if (v == null) {
                return null;
            }
            if (v.canConvertToInt() && v.isIntegralNumber()) {
                return v.asInt();
            }
            if (v.isTextual()) {
                try {
                    return Integer.valueOf(v.asText().strip());
                } catch (NumberFormatException e) {
                    // 下で知らせる
                }
            }
            throw new Missions.InvalidArgument(name + " は整数で指定してください");
        }

        int integer(String name, int defaultValue) {
            Integer v = this.integer(name);
            return v != null ? v : defaultValue;
        }

        boolean bool(String name, boolean defaultValue) {
            JsonNode v = this.arg(name);
            if (v == null) {
                return defaultValue;
            }
            if (v.isBoolean()) {
                return v.asBoolean();
            }
            if (v.isTextual() && List.of("true", "false").contains(v.asText())) {
                return Boolean.parseBoolean(v.asText());
            }
            throw new Missions.InvalidArgument(name + " は true か false で指定してください");
        }

        List<Integer> ints(String name) {
            JsonNode v = this.arg(name);
            if (v == null) {
                return null;
            }
            if (!v.isArray()) {
                throw new Missions.InvalidArgument(name + " は整数の配列で指定してください");
            }
            List<Integer> ids = new ArrayList<>();
            for (JsonNode i : v) {
                if (!i.isIntegralNumber() || !i.canConvertToInt()) {
                    throw new Missions.InvalidArgument(name + " は整数の配列で指定してください");
                }
                ids.add(i.asInt());
            }
            return ids;
        }
    }

    record Tool(String name, String description, ObjectNode inputSchema, Function<Call, JsonNode> body) {
    }

    private ToolRegistry() {
    }

    private static ObjectNode schema(ObjectNode... props) {
        ObjectNode properties = Json.MAPPER.createObjectNode();
        for (ObjectNode p : props) {
            properties.set(p.remove("_name").asText(), p);
        }
        return obj("type", "object", "properties", properties);
    }

    private static ObjectNode prop(String name, String type, Object defaultValue) {
        ObjectNode p = obj("_name", name, "type", type);
        if (defaultValue != null) {
            p.set("default", Json.MAPPER.valueToTree(defaultValue));
        }
        return p;
    }

    private static ObjectNode intArray(String name) {
        return obj("_name", name, "type", "array", "items", obj("type", "integer"));
    }

    /** 一覧が AI の文脈に収まるよう件数を絞る（艦娘700隻で約280KBになるため）。 */
    static ObjectNode limited(ArrayNode items, int limit) {
        ArrayNode head = Json.arr();
        for (int i = 0; i < Math.min(Math.max(limit, 0), items.size()); i++) {
            head.add(items.get(i));
        }
        return obj("total", items.size(), "items", head);
    }

    private static JsonNode checkExpedition(Call c) {
        List<Integer> ids = c.ints("ship_ids");
        Integer fleet = c.integer("fleet");
        if (ids == null || ids.isEmpty()) {
            if (fleet == null) {
                throw new Missions.InvalidArgument("ship_ids か fleet を指定してください");
            }
            ids = Missions.fleetShipIds(c.snap(), fleet);
        }
        if (ids.size() > Missions.MAX_SHIPS) {
            throw new Missions.InvalidArgument("1艦隊は最大" + Missions.MAX_SHIPS + "隻です");
        }
        return Missions.checkFleet(c.snap(), c.judge.check(ids), ids, c.str("expedition"));
    }

    static final List<Tool> TOOLS = List.of(
            new Tool("get_fleet_summary",
                    "司令部Lv、艦娘・装備の保有数、第1〜4艦隊の編成と遠征状況（帰還時刻）、入渠ドック、資源をまとめて返す。最初に全体を把握するときに使う。",
                    schema(), c -> Tools.fleetSummary(c.snap())),
            new Tool("list_ships", """
                    艦娘の一覧。名前・艦種（「駆逐艦」「軽巡」など部分一致）・Lv の範囲（min_level〜max_level）・札（出撃海域番号）で絞り込める。
                    各艦の Lv、cond、HP、ステータス[現在,最大]、近代化改修値、装備（★改修値・熟練度）、補強増設、札、改装（必要Lvと改装先）を返す。
                    ステータスの現在値は装備込み。locked_only=True（既定）ではロックしている艦だけを返す。
                    Lv の高い順に最大 limit 件を返し、total に該当数を入れる。total が limit より多いときは結果が欠けているので、
                    艦種や Lv の範囲で絞り込むか limit を増やす（低 Lv の艦を探すときは max_level を使う）。""",
                    schema(prop("name", "string", null), prop("ship_type", "string", null), prop("min_level", "integer", null),
                            prop("max_level", "integer", null), prop("locked_only", "boolean", true), prop("sally_area", "integer", null),
                            prop("limit", "integer", 50)),
                    c -> limited(Tools.listShips(c.snap(), c.str("name"), c.str("ship_type"), c.integer("min_level"), c.integer("max_level"),
                            c.bool("locked_only", true), c.integer("sally_area")), c.integer("limit", 50))),
            new Tool("list_equipment", """
                    所持装備を種類ごとに集計した一覧。名前・装備種別（「小口径主砲」「艦上戦闘機」など部分一致）・最低改修値・未装備のみで絞り込める。
                    総数、改修値ごとの数、主要ステータス、装備している艦を返す。名前順に最大 limit 件を返し、total に該当数を入れる。
                    total が limit より多いときは結果が欠けているので、種別や名前で絞り込むか limit を増やす。""",
                    schema(prop("name", "string", null), prop("type", "string", null), prop("min_improvement", "integer", 0),
                            prop("unequipped_only", "boolean", false), prop("limit", "integer", 100)),
                    c -> limited(Tools.listEquipment(c.snap(), c.str("name"), c.str("type"), c.integer("min_improvement", 0),
                            c.bool("unequipped_only", false)), c.integer("limit", 100))),
            new Tool("get_materials",
                    "資源8種（燃料・弾薬・鋼材・ボーキサイト・高速建造材・高速修復材・開発資材・改修資材）と、所持アイテム（改装設計図・勲章・戦闘詳報など）の数を返す。",
                    schema(), c -> Tools.materials(c.snap())),
            new Tool("get_quests", """
                    任務の一覧。name を省くと受けている任務（遂行中と達成）だけを返す。name（名前の部分一致か任務の番号）を指定すると、
                    受けていない任務（未受領）も含めて探す。accepted_only で受けている任務に限るかどうかを明示できる。任務の番号、名前、説明（達成条件）、種類（デイリー・ウィークリーなど）、
                    状態、ゲームが示す進捗（50%以上・80%以上）、期限、報酬の資源を返す。
                    内容はゲームで任務画面を開いたときのもので、そのあとの戦闘や遠征による進捗の変化は反映されない。
                    受けていない任務は、任務画面で表示されたことのあるものだけが含まれる。""",
                    schema(prop("name", "string", null), prop("accepted_only", "boolean", null)),
                    c -> Tools.quests(c.snap(), c.str("name"), c.bool("accepted_only", c.str("name") == null))),
            new Tool("get_air_bases", "基地航空隊の一覧。海域ごとの各航空隊の行動、行動半径、中隊ごとの装備（★改修値・熟練度）・機数・cond を返す。",
                    schema(), c -> Tools.airBases(c.snap())),
            new Tool("remodel_candidates", "改装できるLvに達している艦娘の一覧。改装先と、必要な改装設計図・カタパルト・戦闘詳報などの必要数と所持数を返す。",
                    schema(), c -> Tools.remodelCandidates(c.snap())),
            new Tool("get_improvement_recipes", """
                    装備の改修レシピ（明石の改修工廠）。装備名の部分一致かマスタIDで指定する。
                    曜日ごとの二番艦（所持しているか）、★0-5／★6-9／更新それぞれの資材・ネジ・消費装備、更新先、手持ちの改修値ごとの数を返す。
                    データは Electronic Observer のもので、利用者が update-recipes で取得したファイルを読む。古い場合がある。二番艦が空のレシピはデータ元に記載がない。
                    装備 ID 順に最大 limit 件を返し、total に該当数を入れる。total が多いときは装備名をより詳しく指定する。""",
                    withRequired(schema(prop("equipment", "string", null), prop("limit", "integer", 10)), "equipment"),
                    c -> {
                        String equipment = c.str("equipment");
                        if (equipment == null) {
                            throw new Missions.InvalidArgument("equipment を指定してください");
                        }
                        JsonNode recipes = c.recipes.get();
                        return limited(Recipes.improvementRecipes(c.snap(), recipes, equipment), c.integer("limit", 10));
                    }),
            new Tool("list_expeditions", """
                    遠征の一覧と成功条件。遠征 ID・表示番号（「A5」など）・名前の部分一致で絞り込める。
                    所要時間、燃料・弾薬の消費、報酬アイテム、獲得資源の目安（画面の表示段階）、サンプル編成、
                    成功条件と大成功条件（航海日誌の［遠征確認］と同じ定義）、月次遠征かどうか、達成状況を返す。
                    state（達成・未達成・未挑戦）は、ゲームで遠征画面を開いたときに取得される。null は航海日誌の起動後にまだ開いていないことを表す。
                    ID 順に最大 limit 件を返し、total に該当数を入れる。編成を考えるときは、条件を満たす艦を list_ships で探し、check_expedition で確かめる。""",
                    schema(prop("name", "string", null), prop("limit", "integer", 20)),
                    c -> limited(Missions.expeditions(c.snap(), c.judge.check(null), c.str("name")), c.integer("limit", 20))),
            new Tool("check_expedition", """
                    艦娘の編成が遠征の成功条件を満たすか、航海日誌の［遠征確認］と同じ処理で判定する。
                    ship_ids に list_ships の id を旗艦から順に指定する（艦隊を組む前の案も判定できる）か、fleet に艦隊番号（2〜4）を指定する。
                    expedition（遠征 ID・表示番号・名前の部分一致）を指定すると、その遠征の条件ごとの判定（○／×）と現在の値を返す。
                    省くと、成功条件を満たす遠征の一覧を返す。判定は航海日誌の定義によるもので、対潜値などは少なめに見積もっている。""",
                    schema(intArray("ship_ids"), prop("fleet", "integer", null), prop("expedition", "string", null)),
                    ToolRegistry::checkExpedition));

    private static ObjectNode withRequired(ObjectNode schema, String... names) {
        ArrayNode required = Json.arr();
        for (String n : names) {
            required.add(n);
        }
        schema.set("required", required);
        return schema;
    }

    static Tool find(String name) {
        return TOOLS.stream().filter(t -> t.name().equals(name)).findFirst().orElse(null);
    }
}

package logbookmcp.tool;

import static logbookmcp.tool.Fixtures.json;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

class QuestsTest {

    @Test
    void acceptedQuestsOnly() {
        JsonNode items = Tools.quests(Fixtures.snapshot(), null, true);
        assertEquals(json("""
                [{"no": 214, "title": "あ号作戦", "detail": "あ号作戦の説明", "type": "ウィークリー", "state": "遂行中",
                  "progress": "50%以上", "expire": "2025-12-08 05:00:00", "rewards": {"燃料": 100, "鋼材": 200}},
                 {"no": 303, "title": "「演習」で練度向上！", "detail": "「演習」で練度向上！の説明", "type": "デイリー", "state": "達成",
                  "progress": null, "expire": "2025-12-07 05:00:00", "rewards": {"燃料": 100, "鋼材": 200}}]"""), items);
    }

    @Test
    void expiredQuestIsDroppedInJapanTime() {
        ObjectNode snap = (ObjectNode) Fixtures.snapshot();
        // 2025-12-06 04:59 (JST) にはまだ 210 の期限前
        snap.put("servedAt", 1764964740000L);
        assertEquals(json("[210, 214, 303]"), nos(Tools.quests(snap, null, true)));
    }

    @Test
    void noQuestDataYet() {
        ObjectNode snap = (ObjectNode) Fixtures.snapshot();
        snap.remove("AppQuestCollection");
        assertEquals(json("[]"), Tools.quests(snap, null, true));
    }

    @Test
    void unacceptedQuestsWithTheirConditions() {
        JsonNode items = Tools.quests(Fixtures.snapshot(), null, false);
        assertEquals(json("[214, 303, 402]"), nos(items));
        assertEquals("未受領", items.get(2).get("state").asText());
        assertEquals("「遠征」を３回成功させよう！の説明", items.get(2).get("detail").asText());
    }

    @Test
    void searchByNameOrNumber() {
        // 全角・半角の違いは問わない
        assertEquals(json("[402]"), nos(Tools.quests(Fixtures.snapshot(), "遠征", false)));
        assertEquals(json("[402]"), nos(Tools.quests(Fixtures.snapshot(), "3回", false)));
        assertEquals(json("[214]"), nos(Tools.quests(Fixtures.snapshot(), "214", false)));
        assertEquals(json("[]"), nos(Tools.quests(Fixtures.snapshot(), "遠征", true)));
    }

    private static JsonNode nos(JsonNode items) {
        var a = Json.arr();
        items.forEach(x -> a.add(x.get("no")));
        return a;
    }
}

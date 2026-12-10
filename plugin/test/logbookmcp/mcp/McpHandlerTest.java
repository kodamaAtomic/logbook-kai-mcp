package logbookmcp.mcp;

import static logbookmcp.tool.Fixtures.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import logbookmcp.tool.Fixtures;
import logbookmcp.tool.Json;
import logbookmcp.tool.Recipes;

/** 旧 Python 版の test_server.py と同じケースに、MCP（JSON-RPC）の扱いを足したもの。 */
class McpHandlerTest {

    private final ObjectNode snap = (ObjectNode) Fixtures.snapshot();

    private final List<List<Integer>> judged = new ArrayList<>();

    private McpHandler handler = new McpHandler(() -> snap, ships -> {
        judged.add(ships);
        return Fixtures.load(ships == null ? "mission_check_list.json" : "mission_check_fleet.json");
    }, () -> Recipes.load(Path.of("test/fixtures/recipes_small.json")));

    private JsonNode request(String method, String params) {
        return handler.handle(json("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"" + method + "\", \"params\": " + params + "}"));
    }

    private JsonNode call(String tool, String args) {
        return request("tools/call", "{\"name\": \"" + tool + "\", \"arguments\": " + args + "}").get("result");
    }

    private String text(JsonNode result) {
        return result.get("content").get(0).get("text").asText();
    }

    private JsonNode data(String tool, String args) {
        return json(text(call(tool, args))).get("data");
    }

    @Test
    void toolsRegistered() {
        JsonNode tools = request("tools/list", "{}").get("result").get("tools");
        Set<String> names = new TreeSet<>();
        tools.forEach(t -> {
            names.add(t.get("name").asText());
            assertTrue(t.get("annotations").get("readOnlyHint").asBoolean());
            assertFalse(t.get("annotations").get("openWorldHint").asBoolean());
            assertEquals("object", t.get("inputSchema").get("type").asText());
        });
        assertEquals(new TreeSet<>(List.of("get_fleet_summary", "list_ships", "list_equipment", "get_materials", "get_air_bases",
                "remodel_candidates", "get_improvement_recipes", "list_expeditions", "check_expedition", "get_quests")), names);
        assertEquals(tools, McpHandler.toolsList().get("tools"));
    }

    @Test
    void listToolsAreLimited() {
        JsonNode ships = data("list_ships", "{\"limit\": 1}");
        assertEquals(2, ships.get("total").asInt());
        assertEquals(json("[102]"), Json.MAPPER.valueToTree(List.of(ships.get("items").get(0).get("id").asInt())));
        JsonNode equipment = data("list_equipment", "{\"limit\": 2}");
        assertEquals(4, equipment.get("total").asInt());
        assertEquals(2, equipment.get("items").size());
    }

    @Test
    void negativeLimitReturnsNoItems() {
        assertEquals(json("{\"total\": 2, \"items\": []}"), data("list_ships", "{\"limit\": -1}"));
    }

    @Test
    void resultIsCompactTextOnly() {
        JsonNode result = call("get_materials", "{}");
        assertNull(result.get("structuredContent"));
        assertFalse(text(result).contains("\n"));
        assertEquals(1000, json(text(result)).get("data").get("資源").get("燃料").asInt());
    }

    @Test
    void staleNoteUntilPortIsOpened() {
        assertEquals(McpHandler.STALE_NOTE, json(text(call("get_materials", "{}"))).get("note").asText());
        snap.put("lastPortAt", 1);
        assertFalse(json(text(call("get_materials", "{}"))).has("note"));
    }

    @Test
    void busyMessage() {
        handler = new McpHandler(() -> {
            throw new McpHandler.Busy();
        }, ships -> null, () -> null);
        JsonNode result = call("get_materials", "{}");
        assertEquals(McpHandler.BUSY_MESSAGE, text(result));
        assertTrue(result.get("isError").asBoolean());
    }

    @Test
    void improvementRecipesAreLimited() {
        JsonNode d = data("get_improvement_recipes", "{\"equipment\": \"\", \"limit\": 2}");
        assertEquals(4, d.get("total").asInt());
        assertEquals(2, d.get("items").size());
    }

    @Test
    void recipesMissing() {
        handler = new McpHandler(() -> snap, ships -> null, () -> Recipes.load(Path.of("test/fixtures/none.json")));
        assertEquals(Recipes.MISSING_MESSAGE, text(call("get_improvement_recipes", "{\"equipment\": \"12.7cm\"}")));
    }

    @Test
    void checkExpeditionNeedsShips() {
        assertTrue(text(call("check_expedition", "{}")).contains("ship_ids"));
        assertTrue(text(call("check_expedition", "{\"ship_ids\": [1, 2, 3, 4, 5, 6, 7, 8]}")).contains("7隻"));
    }

    @Test
    void checkExpeditionUsesFleetShips() {
        JsonNode d = data("check_expedition", "{\"fleet\": 2}");
        assertEquals(List.of(List.of(102)), judged);
        assertEquals("海上護衛任務", d.get("passed").get(0).get("name").asText());
    }

    @Test
    void listExpeditions() {
        JsonNode d = data("list_expeditions", "{\"limit\": 1}");
        assertEquals(2, d.get("total").asInt());
        assertEquals(1, d.get("items").size());
        assertEquals(1, judged.size());
        assertNull(judged.get(0));
    }

    @Test
    void badArgumentIsReportedToTheModel() {
        JsonNode result = call("list_ships", "{\"limit\": \"many\"}");
        assertTrue(result.get("isError").asBoolean());
        assertTrue(text(result).contains("limit"));
    }

    @Test
    void initializeNegotiatesVersion() {
        JsonNode r = request("initialize", "{\"protocolVersion\": \"2024-11-05\", \"capabilities\": {}, \"clientInfo\": {\"name\": \"t\", \"version\": \"1\"}}").get("result");
        assertEquals("2024-11-05", r.get("protocolVersion").asText());
        assertTrue(r.get("capabilities").has("tools"));
        assertEquals("logbook-kai-mcp", r.get("serverInfo").get("name").asText());
        assertEquals("2025-06-18", request("initialize", "{\"protocolVersion\": \"1999-01-01\"}").get("result").get("protocolVersion").asText());
    }

    @Test
    void protocolBasics() {
        assertEquals(json("{}"), request("ping", "{}").get("result"));
        assertEquals(-32601, request("no/such", "{}").get("error").get("code").asInt());
        assertEquals(-32602, request("tools/call", "{\"name\": \"no_such_tool\"}").get("error").get("code").asInt());
        assertNull(handler.handle(json("{\"jsonrpc\": \"2.0\", \"method\": \"notifications/initialized\"}")));
        JsonNode invalid = handler.handle(json("{\"id\": 5, \"method\": \"ping\"}"));
        assertEquals(-32600, invalid.get("error").get("code").asInt());
        assertEquals(5, invalid.get("id").asInt());
        assertEquals(-32600, handler.handle(json("[1, 2]")).get("error").get("code").asInt());
    }

    @Test
    void unexpectedErrorIsReportedAndLogged() {
        List<Throwable> logged = new ArrayList<>();
        handler = new McpHandler(() -> snap, ships -> {
            throw new IllegalStateException("boom");
        }, () -> null, (message, e) -> logged.add(e));
        JsonNode result = call("list_expeditions", "{}");
        assertTrue(result.get("isError").asBoolean());
        assertEquals(McpHandler.INTERNAL_MESSAGE, text(result));
        assertEquals("boom", logged.get(0).getMessage());
    }

    @Test
    void changedLogbookInternalsAreReported() {
        handler = new McpHandler(() -> snap, ships -> {
            throw new NoSuchMethodError("logbook.internal.kancolle.Missions.getMissionCondition");
        }, () -> null, (message, e) -> {
        });
        JsonNode result = call("check_expedition", "{\"fleet\": 2}");
        assertTrue(result.get("isError").asBoolean());
        assertEquals(McpHandler.INCOMPATIBLE_MESSAGE, text(result));
    }

    @Test
    void nonObjectArgumentsAreRejected() {
        for (String args : List.of("\"{}\"", "[1]", "3")) {
            JsonNode r = request("tools/call", "{\"name\": \"list_ships\", \"arguments\": " + args + "}");
            assertEquals(-32602, r.get("error").get("code").asInt(), args);
        }
        assertFalse(request("tools/call", "{\"name\": \"get_materials\", \"arguments\": null}").has("error"));
    }

    @Test
    void questNameSearchIncludesUnaccepted() {
        assertEquals(402, data("get_quests", "{\"name\": \"遠征\"}").get(0).get("no").asInt());
        assertEquals(0, data("get_quests", "{\"name\": \"遠征\", \"accepted_only\": true}").size());
        assertEquals(2, data("get_quests", "{}").size());
    }
}

package logbookmcp.mcp;

import static logbookmcp.tool.Json.obj;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import logbookmcp.tool.Json;
import logbookmcp.tool.MissionJudge;
import logbookmcp.tool.Missions;
import logbookmcp.tool.Recipes;

/** MCP（JSON-RPC 2.0）の要求1件を処理する。通信の方式（HTTP など）には関わらない。 */
public final class McpHandler {

    public static final String SERVER_NAME = "logbook-kai-mcp";

    public static final String VERSION = "0.2.0";

    public static final String STALE_NOTE = "前回終了時のデータです。ゲームを開くと最新になります";

    public static final String BUSY_MESSAGE = "航海日誌がデータを更新中です。少し待ってから再試行してください";

    public static final String INTERNAL_MESSAGE = "ツールの処理中にエラーが起きました。詳しくは航海日誌のログ（logs フォルダ）を見てください";

    public static final String INCOMPATIBLE_MESSAGE = "この航海日誌の版には対応していない可能性があります。遠征のツールは航海日誌の内部の処理を使っているため、航海日誌の更新で使えなくなることがあります";

    private static final String INSTRUCTIONS = "航海日誌が受け取った艦これの艦隊データを読み取り専用で返す。艦隊運用・改修計画・イベント攻略の相談に使う。";

    /** 対応する MCP の版。先頭が最新 */
    private static final List<String> VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");

    /** ゲームのデータを書き換えている最中でスナップショットを作れなかった */
    public static class Busy extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private final Supplier<JsonNode> snapshot;

    private final MissionJudge judge;

    private final Supplier<JsonNode> recipes;

    /** 想定外の例外の記録先（航海日誌のログ） */
    private final BiConsumer<String, Throwable> log;

    public McpHandler(Supplier<JsonNode> snapshot, MissionJudge judge, Supplier<JsonNode> recipes) {
        this(snapshot, judge, recipes, (message, e) -> {
        });
    }

    public McpHandler(Supplier<JsonNode> snapshot, MissionJudge judge, Supplier<JsonNode> recipes, BiConsumer<String, Throwable> log) {
        this.snapshot = snapshot;
        this.judge = judge;
        this.recipes = recipes;
        this.log = log;
    }

    /** 応答を返す。通知（id のない要求）には null を返す。 */
    public JsonNode handle(JsonNode request) {
        if (request == null || !request.isObject() || !"2.0".equals(request.path("jsonrpc").asText())
                || !request.path("method").isTextual()) {
            return error(request != null && request.isObject() ? request.get("id") : null, -32600, "Invalid Request");
        }
        JsonNode id = request.get("id");
        if (id == null) {
            return null;
        }
        JsonNode params = request.path("params");
        return switch (request.get("method").asText()) {
        case "initialize" -> result(id, initialize(params));
        case "ping" -> result(id, Json.MAPPER.createObjectNode());
        case "tools/list" -> result(id, toolsList());
        case "tools/call" -> this.callTool(id, params);
        default -> error(id, -32601, "Method not found");
        };
    }

    private static ObjectNode initialize(JsonNode params) {
        String requested = params.path("protocolVersion").asText("");
        return obj("protocolVersion", VERSIONS.contains(requested) ? requested : VERSIONS.get(0),
                "capabilities", obj("tools", obj("listChanged", false)),
                "serverInfo", obj("name", SERVER_NAME, "version", VERSION),
                "instructions", INSTRUCTIONS);
    }

    /** tools/list の結果。Claude デスクトップアプリ用の中継にも同じものを同梱する。 */
    public static ObjectNode toolsList() {
        ArrayNode tools = Json.arr();
        for (ToolRegistry.Tool t : ToolRegistry.TOOLS) {
            tools.add(obj("name", t.name(), "description", t.description(), "inputSchema", t.inputSchema(),
                    "annotations", obj("readOnlyHint", true, "openWorldHint", false)));
        }
        return obj("tools", tools);
    }

    private JsonNode callTool(JsonNode id, JsonNode params) {
        ToolRegistry.Tool tool = ToolRegistry.find(params.path("name").asText());
        if (tool == null) {
            return error(id, -32602, "Unknown tool: " + params.path("name").asText());
        }
        JsonNode rawArgs = params.get("arguments");
        if (rawArgs != null && !rawArgs.isNull() && !rawArgs.isObject()) {
            return error(id, -32602, "arguments must be an object");
        }
        JsonNode args = rawArgs != null && rawArgs.isObject() ? rawArgs : Json.MAPPER.createObjectNode();
        ToolRegistry.Call call = new ToolRegistry.Call(args, this.snapshot, this.judge, this.recipes);
        try {
            ObjectNode body = obj("data", tool.body().apply(call));
            if (call.snapshotLoaded() && !call.snap().hasNonNull("lastPortAt")) {
                body.put("note", STALE_NOTE);
            }
            return result(id, toolResult(Json.MAPPER.writeValueAsString(body), false));
        } catch (Busy e) {
            return result(id, toolResult(BUSY_MESSAGE, true));
        } catch (Recipes.RecipesMissing | Missions.InvalidArgument e) {
            return result(id, toolResult(e.getMessage(), true));
        } catch (JsonProcessingException e) {
            return error(id, -32603, "Internal error");
        } catch (LinkageError e) {
            // 航海日誌の内部のクラスやメソッドが見つからない（航海日誌の更新で作りが変わった）
            this.log.accept(tool.name() + " で航海日誌の内部の処理を呼べませんでした", e);
            return result(id, toolResult(INCOMPATIBLE_MESSAGE, true));
        } catch (RuntimeException e) {
            // 応答を返さずに接続が切れると、利用者には航海日誌が止まっているように見えるので、エラーとして返す
            this.log.accept(tool.name() + " の処理中にエラーが起きました", e);
            return result(id, toolResult(INTERNAL_MESSAGE, true));
        }
    }

    private static ObjectNode toolResult(String text, boolean isError) {
        ObjectNode r = obj("content", List.of(obj("type", "text", "text", text)));
        if (isError) {
            r.put("isError", true);
        }
        return r;
    }

    private static ObjectNode result(JsonNode id, JsonNode result) {
        return obj("jsonrpc", "2.0", "id", id, "result", result);
    }

    static ObjectNode error(JsonNode id, int code, String message) {
        return obj("jsonrpc", "2.0", "id", id, "error", obj("code", code, "message", message));
    }
}

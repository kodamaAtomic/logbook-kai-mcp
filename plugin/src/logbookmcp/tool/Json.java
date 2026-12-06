package logbookmcp.tool;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** スナップショット（JsonNode）を扱う小さな補助。 */
public final class Json {

    public static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {
    }

    /** キーと値を交互に並べて ObjectNode を作る。値は valueToTree で変換する（null はそのまま null）。 */
    public static ObjectNode obj(Object... keyValues) {
        ObjectNode o = MAPPER.createObjectNode();
        for (int i = 0; i < keyValues.length; i += 2) {
            o.set((String) keyValues[i], MAPPER.valueToTree(keyValues[i + 1]));
        }
        return o;
    }

    public static ArrayNode arr() {
        return MAPPER.createArrayNode();
    }

    /** 数字の文字列をキーにした Map（Java のマップを Jackson で書き出したもの）を、int キーの Map にする。 */
    public static Map<Integer, JsonNode> intKeys(JsonNode map) {
        Map<Integer, JsonNode> result = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = map.fields(); it.hasNext();) {
            Map.Entry<String, JsonNode> e = it.next();
            result.put(Integer.valueOf(e.getKey()), e.getValue());
        }
        return result;
    }

    /** Python の「値がない、または 0」を偽とみなす判定に合わせる。 */
    public static boolean truthy(JsonNode n) {
        return n != null && !n.isNull() && !n.isMissingNode() && !(n.isNumber() && n.asLong() == 0)
                && !(n.isBoolean() && !n.asBoolean()) && !(n.isTextual() && n.asText().isEmpty());
    }
}

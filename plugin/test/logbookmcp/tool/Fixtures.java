package logbookmcp.tool;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;

/** test/fixtures の合成データ（実プレイデータではない）。テストは plugin フォルダで実行する。 */
public final class Fixtures {

    private Fixtures() {
    }

    public static JsonNode load(String name) {
        try {
            return Json.MAPPER.readTree(Path.of("test/fixtures", name).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static JsonNode snapshot() {
        return load("snapshot_small.json");
    }

    public static JsonNode json(String text) {
        try {
            return Json.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

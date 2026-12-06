package logbookmcp.tool;

import static logbookmcp.tool.Fixtures.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;

/** server/tests/test_recipes.py の改修レシピ部分と同じケース。 */
class RecipesTest {

    private final JsonNode snap = Fixtures.snapshot();

    private final JsonNode recipes = Recipes.load(Path.of("test/fixtures/recipes_small.json"));

    @Test
    void recipeForOwned() {
        JsonNode r = Recipes.improvementRecipes(snap, recipes, "12.7cm").get(0);
        assertEquals(json("{\"0\": 1, \"6\": 1, \"10\": 1}"), r.get("owned_by_level"));
        JsonNode rec = r.get("recipes").get(0);
        assertEquals(json("{\"days\": [\"月\", \"水\"], \"ships\": [{\"name\": \"睦月\", \"owned\": true}, {\"name\": \"睦月改\", \"owned\": true}]}"),
                rec.get("helpers").get(0));
        assertEquals(json("[\"日\"]"), rec.get("helpers").get(1).get("days"));
        assertEquals(false, rec.get("helpers").get(1).get("ships").get(0).get("owned").asBoolean());
        assertEquals(json("{\"fuel\": 10, \"ammo\": 30, \"steel\": 60, \"baux\": 0}"), rec.get("cost"));
        assertEquals(json("[{\"name\": \"12.7cm連装砲\", \"count\": 1}]"), rec.get("★6-9").get("equips"));
        assertEquals(1, rec.get("★0-5").get("screws").asInt());
        assertTrue(rec.get("更新").isNull());
        assertTrue(rec.get("converts_to").isNull());
    }

    @Test
    void recipeById() {
        assertEquals(Recipes.improvementRecipes(snap, recipes, "12.7cm"), Recipes.improvementRecipes(snap, recipes, "2"));
    }

    @Test
    void noRecipe() {
        JsonNode r = Recipes.improvementRecipes(snap, recipes, "新型高温高圧缶");
        assertEquals(1, r.size());
        assertEquals(87, r.get(0).get("id").asInt());
        assertEquals(0, r.get(0).get("recipes").size());
    }

    @Test
    void missingFile(@TempDir Path tmp) {
        Recipes.RecipesMissing e = assertThrows(Recipes.RecipesMissing.class, () -> Recipes.load(tmp.resolve("none.json")));
        assertEquals(Recipes.MISSING_MESSAGE, e.getMessage());
    }

    @Test
    void brokenFileAsksToFetchAgain(@TempDir Path tmp) throws IOException {
        for (String body : List.of("{}", "[1]", "[{\"eq_id\": \"2\", \"improvement\": []}]", "not json")) {
            Path f = tmp.resolve("r.json");
            Files.writeString(f, body, StandardCharsets.UTF_8);
            Recipes.RecipesMissing e = assertThrows(Recipes.RecipesMissing.class, () -> Recipes.load(f), body);
            assertEquals(Recipes.BROKEN_MESSAGE, e.getMessage());
        }
    }

    @Test
    void bomIsAccepted(@TempDir Path tmp) throws IOException {
        Path f = tmp.resolve("r.json");
        Files.writeString(f, (char) 0xFEFF + "[{\"eq_id\": 1, \"improvement\": []}]", StandardCharsets.UTF_8);
        assertEquals(1, Recipes.load(f).size());
    }

    @Test
    void dataPathIsNextToPluginsFolder() {
        Path jar = Path.of("logbook", "plugins", "logbook-mcp-plugin.jar");
        assertEquals(Path.of("logbook", "logbook-mcp", "EquipmentUpgrades.json").toAbsolutePath(), Recipes.dataPath(jar));
    }
}

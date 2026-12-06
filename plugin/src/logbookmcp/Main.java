package logbookmcp;

/** java -jar logbook-mcp-plugin.jar で実行したときの入口。航海日誌のプラグインとしては使われない。 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && "update-recipes".equals(args[0])) {
            UpdateRecipes.run();
            return;
        }
        if (args.length == 1 && "tools-json".equals(args[0])) {
            printToolsJson();
            return;
        }
        System.err.println("使い方: java -jar plugins/logbook-mcp-plugin.jar update-recipes");
        System.err.println("  改修レシピを取得して <航海日誌のフォルダ>/logbook-mcp/EquipmentUpgrades.json に保存します。");
        System.exit(2);
    }

    /** .mcpb の作成用（mcpb/build.sh）。Jackson を使うので logbook-kai.jar をクラスパスに入れて実行する */
    private static void printToolsJson() throws Exception {
        System.out.println(logbookmcp.tool.Json.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(logbookmcp.mcp.McpHandler.toolsList()));
    }
}

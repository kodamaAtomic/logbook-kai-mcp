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
        System.err.println("使い方: java -jar plugins/logbook-mcp-plugin.jar update-recipes");
        System.err.println("  改修レシピを取得して <航海日誌のフォルダ>/logbook-mcp/EquipmentUpgrades.json に保存します。");
        System.exit(2);
    }
}

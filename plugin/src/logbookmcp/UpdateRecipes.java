package logbookmcp;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * 改修レシピ（Electronic Observer の EquipmentUpgrades.json）を取得する。利用者が好きなときに手で実行する。
 * 航海日誌とは別のプロセスで動くので、航海日誌のプロセスは外部へ通信しない。
 * java -jar で単体で動かすため、JDK のクラスだけを使う（logbook-kai.jar の Jackson などは使えない）。
 */
public final class UpdateRecipes {

    static final String URL = "https://raw.githubusercontent.com/ElectronicObserverEN/Data/master/Data/EquipmentUpgrades.json";

    /** 実データは 1MB 未満。大きすぎる応答は読まない */
    static final int MAX_BYTES = 20 * 1024 * 1024;

    private UpdateRecipes() {
    }

    /** plugins フォルダには jar 以外を置けないので、その隣の logbook-mcp フォルダに置く。 */
    public static Path dataPath(Path pluginJar) {
        return pluginJar.toAbsolutePath().getParent().getParent().resolve("logbook-mcp").resolve("EquipmentUpgrades.json");
    }

    static Path pluginJar() {
        try {
            return Path.of(UpdateRecipes.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    static void run() throws IOException, InterruptedException {
        Path dest = dataPath(pluginJar());
        long size = download(URL, dest, MAX_BYTES);
        System.out.println("改修レシピを更新しました: " + size + " バイト -> " + dest);
    }

    static long download(String url, Path dest, int maxBytes) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).GET().build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        byte[] body;
        try (InputStream in = response.body()) {
            if (response.statusCode() != 200) {
                throw new IOException("改修レシピを取得できませんでした（HTTP " + response.statusCode() + "）");
            }
            body = in.readNBytes(maxBytes + 1);
        }
        if (body.length > maxBytes) {
            throw new IOException("改修レシピが大きすぎます");
        }
        if (!looksLikeArray(body)) {
            throw new IOException("改修レシピの形式が想定と違います（配列ではありません）");
        }
        Files.createDirectories(dest.toAbsolutePath().getParent());
        Path tmp = dest.resolveSibling(dest.getFileName() + ".tmp");
        Files.write(tmp, body);
        try {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        }
        return body.length;
    }

    /** 先頭（BOM と空白を除く）が [ で末尾が ] か。中身の詳しい検査は読み込むときにプラグインが行う */
    private static boolean looksLikeArray(byte[] body) {
        int start = body.length >= 3 && (body[0] & 0xFF) == 0xEF && (body[1] & 0xFF) == 0xBB && (body[2] & 0xFF) == 0xBF ? 3 : 0;
        while (start < body.length && Character.isWhitespace(body[start])) {
            start++;
        }
        int end = body.length - 1;
        while (end > start && Character.isWhitespace(body[end])) {
            end--;
        }
        return start < end && body[start] == '[' && body[end] == ']';
    }
}

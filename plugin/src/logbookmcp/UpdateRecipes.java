package logbookmcp;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
        // 既存のファイルを壊さないよう、置き換える前に、プラグインが読み込むときと同じ形か確かめる
        validate(body);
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

    /** Recipes.load と同じ検査：eq_id（整数）と improvement（配列）を持つオブジェクトの配列 */
    static void validate(byte[] body) throws IOException {
        String text = new String(body, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == (char) 0xFEFF) {
            text = text.substring(1);
        }
        if (!(JsonCheck.parse(text) instanceof List<?> list)) {
            throw new IOException("改修レシピの形式が想定と違います（配列ではありません）");
        }
        for (Object r : list) {
            if (!(r instanceof Map<?, ?> m) || !(m.get("eq_id") instanceof Long id) || id != id.intValue()
                    || !(m.get("improvement") instanceof List)) {
                throw new IOException("改修レシピの形式が想定と違います（eq_id と improvement がない項目があります）");
            }
        }
    }

    /** java -jar で単体実行するため Jackson を使えないので、形を確かめるだけの小さな JSON パーサーを持つ */
    static final class JsonCheck {

        private static final Pattern NUMBER = Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?");

        private final String s;

        private int i;

        private JsonCheck(String s) {
            this.s = s;
        }

        static Object parse(String s) throws IOException {
            JsonCheck p = new JsonCheck(s);
            Object v = p.value();
            p.ws();
            if (p.i != s.length()) {
                throw p.error();
            }
            return v;
        }

        private IOException error() {
            return new IOException("改修レシピの形式が想定と違います（JSON として読めません: " + (this.i + 1) + " 文字目）");
        }

        private void ws() {
            while (this.i < this.s.length() && " \t\r\n".indexOf(this.s.charAt(this.i)) >= 0) {
                this.i++;
            }
        }

        private boolean eat(char c) {
            this.ws();
            if (this.i < this.s.length() && this.s.charAt(this.i) == c) {
                this.i++;
                return true;
            }
            return false;
        }

        private void expect(char c) throws IOException {
            if (!this.eat(c)) {
                throw this.error();
            }
        }

        private Object value() throws IOException {
            this.ws();
            if (this.i >= this.s.length()) {
                throw this.error();
            }
            switch (this.s.charAt(this.i)) {
            case '{': {
                this.i++;
                Map<String, Object> m = new LinkedHashMap<>();
                if (this.eat('}')) {
                    return m;
                }
                do {
                    this.ws();
                    String key = this.string();
                    this.expect(':');
                    m.put(key, this.value());
                } while (this.eat(','));
                this.expect('}');
                return m;
            }
            case '[': {
                this.i++;
                List<Object> l = new ArrayList<>();
                if (this.eat(']')) {
                    return l;
                }
                do {
                    l.add(this.value());
                } while (this.eat(','));
                this.expect(']');
                return l;
            }
            case '"':
                return this.string();
            case 't':
                return this.literal("true", Boolean.TRUE);
            case 'f':
                return this.literal("false", Boolean.FALSE);
            case 'n':
                return this.literal("null", null);
            default:
                return this.number();
            }
        }

        private Object literal(String word, Object v) throws IOException {
            if (!this.s.startsWith(word, this.i)) {
                throw this.error();
            }
            this.i += word.length();
            return v;
        }

        private Object number() throws IOException {
            Matcher m = NUMBER.matcher(this.s).region(this.i, this.s.length());
            if (!m.lookingAt()) {
                throw this.error();
            }
            this.i = m.end();
            if (m.group(2) == null && m.group(3) == null) {
                try {
                    return Long.valueOf(m.group());
                } catch (NumberFormatException e) {
                    // long に収まらない整数
                }
            }
            return Double.valueOf(m.group());
        }

        private String string() throws IOException {
            if (this.i >= this.s.length() || this.s.charAt(this.i) != '"') {
                throw this.error();
            }
            this.i++;
            StringBuilder sb = new StringBuilder();
            while (this.i < this.s.length()) {
                char c = this.s.charAt(this.i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c < 0x20) {
                    throw this.error();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (this.i >= this.s.length()) {
                    break;
                }
                char e = this.s.charAt(this.i++);
                switch (e) {
                case '"', '\\', '/' -> sb.append(e);
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'u' -> {
                    if (this.i + 4 > this.s.length()) {
                        throw this.error();
                    }
                    try {
                        sb.append((char) Integer.parseInt(this.s.substring(this.i, this.i + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw this.error();
                    }
                    this.i += 4;
                }
                default -> throw this.error();
                }
            }
            throw this.error();
        }
    }
}

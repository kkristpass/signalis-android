package local.signalisport.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Original names, texts and pictures of the achievements. They are not part of this app: it gets them from Steam's public
 * list (no sign-in needed) when the player opens the page, and keeps them on the phone. Plain Java.
 */
final class TrophyInfo {
    static final class One { String name, about, picture; }

    private static final String LIST = "https://api.steampowered.com/IPlayerService/GetGameAchievements/v1/?language=english&appid=" + SteamLink.GAME;
    private static final String PICTURES = "https://shared.fastly.steamstatic.com/community_assets/images/apps/" + SteamLink.GAME + "/";
    private final File dir;

    TrophyInfo(File filesDir) { dir = new File(filesDir, "trophies"); }

    /** By Steam name (ACH_1 ...). Empty until fetch has worked once. */
    Map<String, One> all() {
        File f = new File(dir, "list.json");
        try (InputStream i = new FileInputStream(f)) { return read(SteamLink.utf(bytes(i, 1 << 20))); } catch (IOException e) { return new LinkedHashMap<>(); }
    }

    File picture(One o) { return new File(dir, o.picture); }

    boolean complete() {
        Map<String, One> m = all();
        if (m.size() < Achievements.COUNT) return false;
        for (One o : m.values()) if (!picture(o).isFile()) return false;
        return true;
    }

    void fetch() throws IOException {
        dir.mkdirs();
        if (all().size() < Achievements.COUNT) {
            byte[] b = get(LIST, 1 << 20);
            if (read(SteamLink.utf(b)).size() < Achievements.COUNT) throw new IOException("no list");
            write(new File(dir, "list.json"), b);
        }
        for (One o : all().values()) if (!picture(o).isFile()) write(picture(o), get(PICTURES + o.picture, 1 << 20));
    }

    static Map<String, One> read(String json) {
        Map<String, One> r = new LinkedHashMap<>();
        String t = "\"((?:[^\"\\\\]|\\\\.)*)\"";
        Matcher m = Pattern.compile("\"internal_name\":\"(ACH_\\d{1,2})\",\"localized_name\":" + t + ",\"localized_desc\":" + t + ",\"icon\":\"([0-9a-f]{40}\\.jpg)\"").matcher(json);
        while (m.find()) { One o = new One(); o.name = word(m.group(2)); o.about = word(m.group(3)); o.picture = m.group(4); r.put(m.group(1), o); }
        return r;
    }

    private static String word(String s) {
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { o.append(c); continue; }
            c = s.charAt(++i);
            if (c == 'u' && s.substring(i + 1).matches("(?s)[0-9a-fA-F]{4}.*")) { o.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
            else o.append(c == 'n' ? '\n' : c == 't' ? ' ' : c == 'r' ? ' ' : c);
        }
        return o.toString().trim();
    }

    private static byte[] get(String url, int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false);
        try (InputStream i = c.getInputStream()) { if (c.getResponseCode() != 200) throw new IOException("answer " + c.getResponseCode()); return bytes(i, max); } finally { c.disconnect(); }
    }

    private static byte[] bytes(InputStream i, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = i.read(b)) > 0; ) { if (o.size() + n > max) throw new IOException("too much data"); o.write(b, 0, n); }
        return o.toByteArray();
    }

    private static void write(File f, byte[] b) throws IOException {
        File part = new File(f.getPath() + ".part");
        try (FileOutputStream o = new FileOutputStream(part)) { o.write(b); }
        if (!part.renameTo(f)) throw new IOException("not written");
    }
}

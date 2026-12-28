package local.signalisport.launcher;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayDeque;

/** The text of a problem report. Made only when the player asks for it, and never sent by the app itself. Plain Java, so it can be tested on a PC. */
final class GameReport {
    static final String NAME = "signalis-report.txt";
    private static final int LOG_LINES = 1500;
    private static final String CHECK = "[Check] ";
    private final StringBuilder s = new StringBuilder();

    GameReport part(String title, String text) {
        s.append("==== ").append(title).append('\n').append(text == null || text.trim().isEmpty() ? "(nothing)" : text.trim()).append("\n\n");
        return this;
    }

    /** Game logs, settings and the newest crash note of Unity. No save games. */
    GameReport files(File dir) {
        part("Mobile settings", head(new File(dir, "mobile.ini"), 2000));
        part("Own controls", head(new File(dir, "controls.ini"), 4000));
        part("Game log of the last start", head(new File(dir, "game.log"), 750000));
        String last = head(new File(dir, "game.log"), 600), before = head(new File(dir, "game.old.log"), 200000);
        part("Game log of the start before", before);
        // the other graphics driver, when neither of the two starts used it
        String both = (last == null ? "" : last) + (before == null ? "" : before.substring(0, Math.min(600, before.length())));
        if (!both.contains("OpenGLES")) part("Last game log with OpenGL ES", head(new File(dir, "game.gles.log"), 150000));
        if (!both.contains("Vulkan")) part("Last game log with Vulkan", head(new File(dir, "game.vulkan.log"), 150000));
        // the search for the shader: other starts after it must not push it out of the report
        if (both.isEmpty() || !(head(new File(dir, "game.log"), 750000) + before).contains(CHECK)) part("Last search for the shader", head(new File(dir, "game.check.log"), 200000));
        part("Game settings", head(new File(dir, "save/01/settings.ini"), 4000));
        File newest = null;
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (f.getName().startsWith("tombstone_") && f.length() > 0 && (newest == null || f.lastModified() > newest.lastModified())) newest = f;
        if (newest != null) part("Last crash, " + new java.util.Date(newest.lastModified()), crash(head(newest, 200000)));
        return this;
    }

    /** Before a new start: keeps the log if the game looked for the shader that crashes the graphics driver (PortShaderCheck.cs). */
    static void keepCheck(File dir) {
        String log = head(new File(dir, "game.log"), 750000);
        if (log == null || !log.contains(CHECK)) return;
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dir, "game.check.log"))) { o.write(log.getBytes("UTF-8")); } catch (IOException e) { /* only for reports */ }
    }

    /** True if the game's last start used Vulkan and its crash was inside the graphics driver of the phone (seen: OnePlus CPH2719). An error of the game itself does not count. */
    static boolean vulkanDriverCrash(String crashLog, String gameLog) {
        if (crashLog == null || gameLog == null) return false;
        int line = gameLog.indexOf(", Vulkan, ");
        if (line < 0 || line > 600) return false;
        String last = crashLog.substring(Math.max(0, Math.max(crashLog.lastIndexOf("FATAL EXCEPTION"), crashLog.lastIndexOf("Fatal signal"))));
        int n = 0;
        for (String l : last.split("\n")) {
            if (!l.matches(".*#\\d\\d +pc .*")) continue;
            if (l.matches(".*/vendor/lib(64)?/(egl|hw)/.*")) return true;
            if (++n == 8) break; // deeper frames say nothing about the cause
        }
        return false;
    }

    /** Only the part that says where it crashed. What follows are copies of the memory. */
    static String crash(String t) {
        if (t == null) return null;
        int end = t.length();
        for (String stop : new String[] {"\nmemory near", "\nmemory map", "\n--- --- ---", "\nstack:\n"}) { int i = t.indexOf(stop); if (i >= 0 && i < end) end = i; }
        return t.substring(0, Math.min(end, 30000));
    }

    static String head(File f, int max) {
        try (InputStream i = new FileInputStream(f)) { return read(i, max); } catch (IOException e) { return null; }
    }

    static String read(InputStream i, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; o.size() < max && (n = i.read(b, 0, Math.min(b.length, max - o.size()))) > 0; ) o.write(b, 0, n);
        return o.toString("UTF-8");
    }

    /** The end of a long log. */
    static String tail(InputStream in) throws IOException {
        ArrayDeque<String> d = new ArrayDeque<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; ) { d.add(l); if (d.size() > LOG_LINES) d.poll(); }
        }
        StringBuilder t = new StringBuilder();
        for (String l : d) t.append(l).append('\n');
        return t.toString();
    }

    @Override public String toString() { return clean(s.toString()); }

    /** Takes out what could point to a person: mail addresses, and names of folders the player chose. */
    static String clean(String t) {
        return t.replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "(mail)")
                .replaceAll("content://\\S+", "(chosen file)")
                .replaceAll("/(storage/emulated/\\d+|sdcard)/(?!Android/)\\S+", "(phone storage)");
    }
}

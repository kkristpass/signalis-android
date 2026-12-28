package local.signalisport.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** A graphics driver for Snapdragon phones (Turnip), as the usual zip file with meta.json. Kept in the app's private folder. Plain Java, so it can be tested on a PC. */
final class DriverFile {
    static final class Wrong extends IOException { private static final long serialVersionUID = 1; Wrong(String s) { super(s); } }
    private static final int MAX = 120 << 20, MAX_FILES = 60;

    private final File root, dir, name, trying;

    /** privateDir: Android only loads a driver from the app's private storage. */
    DriverFile(File privateDir) { root = privateDir; dir = new File(root, "driver"); name = new File(dir, "name.txt"); trying = new File(root, "driver.try"); }

    private String[] info() { String s = GameReport.head(name, 1000); return s == null ? null : s.split("\n", 2); }

    /** File name of the driver, or null when none is installed. */
    String library() { String[] i = info(); return i != null && new File(dir, i[0]).isFile() ? i[0] : null; }
    /** Name for the player. */
    String title() { String[] i = info(); return i == null ? null : i.length > 1 && !i[1].trim().isEmpty() ? i[1].trim() : i[0]; }
    /** With / at the end, as the loader wants it. */
    String folder() { return dir.getPath() + "/"; }

    /** Marks a start with this driver. The mark goes away when the game has run for a while, see GameActivity. */
    void begin() throws IOException { new FileOutputStream(trying).close(); }
    void good() { trying.delete(); }
    boolean failed() { return trying.exists(); }

    void install(InputStream in, int api) throws IOException {
        Map<String, byte[]> libs = new LinkedHashMap<>();
        String meta = null;
        long all = 0;
        try (ZipInputStream z = new ZipInputStream(in)) {
            int seen = 0;
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (++seen > MAX_FILES) throw new Wrong("too many files");
                String n = e.getName().replace('\\', '/');
                n = n.substring(n.lastIndexOf('/') + 1);
                boolean lib = n.matches("[A-Za-z0-9._+-]{1,100}\\.so"), info = n.equals("meta.json");
                if (e.isDirectory() || !lib && !info) continue;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[1 << 16];
                for (int k; (k = z.read(b)) > 0; ) { if ((all += k) > MAX) throw new Wrong("too large"); o.write(b, 0, k); }
                if (info) meta = o.toString("UTF-8"); else libs.put(n, o.toByteArray());
            }
        } catch (IllegalArgumentException e) { throw new Wrong("not a driver file"); }
        if (libs.isEmpty()) throw new Wrong("no driver in it");
        for (byte[] b : libs.values()) if (!arm64(b)) throw new Wrong("not for 64-bit phones");
        String main = value(meta, "libraryName"), title = value(meta, "name"), version = value(meta, "driverVersion"), min = value(meta, "minApi");
        if (main == null || !libs.containsKey(main)) {
            main = null;
            for (String n : libs.keySet()) if (n.startsWith("vulkan.") || n.startsWith("libvulkan")) main = main == null ? n : "";
            if (main == null && libs.size() == 1) main = libs.keySet().iterator().next();
            if (main == null || main.isEmpty()) throw new Wrong("the file does not say which driver to use");
        }
        if (min != null && min.matches("\\d{1,3}") && Integer.parseInt(min) > api) throw new Wrong("this driver needs a newer Android");
        remove(); // only now, so a wrong file leaves the old driver
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("no folder");
        for (Map.Entry<String, byte[]> e : libs.entrySet()) write(new File(dir, e.getKey()), e.getValue());
        write(name, (main + "\n" + (title == null ? main : title + (version == null || title.contains(version) ? "" : " " + version)).replaceAll("[\\r\\n]", " ")).getBytes("UTF-8"));
    }

    void remove() {
        good();
        File[] f = dir.listFiles();
        if (f != null) for (File x : f) x.delete();
        dir.delete();
    }

    private static void write(File f, byte[] b) throws IOException { try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); o.getFD().sync(); } }

    /** ELF, 64 bit, little endian, shared library, ARM64. */
    private static boolean arm64(byte[] b) { return b.length > 64 && b[0] == 0x7f && b[1] == 'E' && b[2] == 'L' && b[3] == 'F' && b[4] == 2 && b[5] == 1 && b[16] == 3 && (b[18] & 255) == 183; }

    private static String value(String json, String key) {
        if (json == null) return null;
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(?:\"([^\"\\\\]{1,120})\"|(\\d{1,9}))").matcher(json);
        return m.find() ? m.group(1) != null ? m.group(1) : m.group(2) : null;
    }
}

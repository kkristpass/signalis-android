package local.signalisport.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Save games out of and into the app, as one zip file. The PC game uses the same files, so a zipped "save" folder of Steam works too. Plain Java, so it can be tested on a PC. */
final class SaveFiles {
    static final class NotASave extends IOException { private static final long serialVersionUID = 1; NotASave() { super("no SIGNALIS saves in it"); } }

    /** The only names the game itself writes: up to five profiles, their slots, pictures, photos, progress and settings. */
    private static final Pattern NAME = Pattern.compile("(?:^|/)(0[1-5]/(?:cargo\\d{1,3}\\.(?:png|lstr|manifest)|film\\d{1,3}|lstr\\.replika|settings\\.ini)|profil)$");
    private static final int MAX_FILE = 20 << 20, MAX_ALL = 200 << 20, MAX_FILES = 1000;

    private final File save, before, fresh;

    SaveFiles(File filesDir) { save = new File(filesDir, "save"); before = new File(filesDir, "save.before-import"); fresh = new File(filesDir, "save.new"); }

    boolean any() { return games(save) > 0; }
    boolean canUndo() { return before.isDirectory(); }

    /** Number of saved games (slots with a picture). */
    static int games(File dir) {
        int n = 0;
        File[] profiles = dir.listFiles();
        if (profiles != null) for (File p : profiles) { String[] f = p.list(); if (f != null) for (String s : f) if (s.matches("cargo\\d+\\.png")) n++; }
        return n;
    }

    void export(OutputStream out) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(out)) { add(z, save, "save/"); }
    }

    private static void add(ZipOutputStream z, File dir, String path) throws IOException {
        File[] all = dir.listFiles();
        if (all == null) return;
        Arrays.sort(all);
        for (File f : all) {
            if (f.isDirectory()) { add(z, f, path + f.getName() + "/"); continue; }
            if (!NAME.matcher(path + f.getName()).find()) continue;
            ZipEntry e = new ZipEntry(path + f.getName());
            e.setTime(f.lastModified());
            z.putNextEntry(e);
            try (InputStream i = new FileInputStream(f)) { copy(i, z, MAX_FILE); }
            z.closeEntry();
        }
    }

    private static void copy(InputStream i, OutputStream o, int max) throws IOException {
        byte[] b = new byte[1 << 16];
        int all = 0;
        for (int n; (n = i.read(b)) > 0; ) { if ((all += n) > max) throw new IOException("file too large"); o.write(b, 0, n); }
    }

    /** Reads everything first, then changes the folders. The saves from before stay in save.before-import. Returns the number of saved games. */
    int read(InputStream in) throws IOException {
        Map<String, byte[]> got = new LinkedHashMap<>();
        long all = 0;
        try (ZipInputStream z = new ZipInputStream(in)) {
            int seen = 0;
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (++seen > MAX_FILES) throw new NotASave();
                Matcher m = NAME.matcher(e.getName().replace('\\', '/'));
                if (e.isDirectory() || !m.find()) continue;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                copy(z, o, MAX_FILE); // reading to the end also checks the sum of the entry
                if ((all += o.size()) > MAX_ALL) throw new IOException("file too large");
                if (got.put(m.group(1), o.toByteArray()) != null) throw new NotASave(); // two save folders in one zip
            }
        } catch (IllegalArgumentException e) { throw new NotASave(); }
        boolean game = false;
        for (String s : got.keySet()) game |= s.contains("/cargo") && s.endsWith(".png");
        if (!game) throw new NotASave();
        remove(fresh);
        for (Map.Entry<String, byte[]> e : got.entrySet()) {
            byte[] data = e.getValue();
            // sound, language and controls of this phone stay
            File mine = new File(save, e.getKey());
            if (e.getKey().endsWith("/settings.ini") && mine.isFile()) { ByteArrayOutputStream o = new ByteArrayOutputStream(); try (InputStream i = new FileInputStream(mine)) { copy(i, o, MAX_FILE); } data = o.toByteArray(); }
            File f = new File(fresh, e.getKey());
            f.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); o.getFD().sync(); }
            if (f.length() != data.length) throw new IOException("not written");
        }
        if (save.exists()) { remove(before); if (!save.renameTo(before)) throw new IOException("the old saves are in use"); }
        if (!fresh.renameTo(save)) { before.renameTo(save); throw new IOException("the saves could not be put in place"); }
        return games(save);
    }

    /** Swaps the saves with those from before the last import, so undoing twice brings the import back. */
    void undo() throws IOException {
        if (!canUndo()) throw new IOException("nothing to undo");
        remove(fresh);
        if (save.exists() && !save.renameTo(fresh)) throw new IOException("the saves are in use");
        if (!before.renameTo(save)) { fresh.renameTo(save); throw new IOException("the saves could not be put back"); }
        if (fresh.exists() && !fresh.renameTo(before)) throw new IOException("the imported saves could not be kept");
    }

    private static void remove(File f) throws IOException {
        File[] all = f.listFiles();
        if (all != null) for (File x : all) remove(x);
        if (f.exists() && !f.delete()) throw new IOException("cannot clear a folder");
    }
}

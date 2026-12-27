package local.signalisport.launcher;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Makes the game data from the player's own PC files. Plain Java (no Android classes), so it can be tested on a PC. */
final class Installer {
    /** The player's files, or parts of the app. */
    interface Files {
        FileChannel data() throws IOException;          // SIGNALIS_Data/data.unity3d
        InputStream bank(String name) throws IOException; // SIGNALIS_Data/StreamingAssets/<name>
        InputStream recipe() throws IOException;
        InputStream bankList() throws IOException;      // lines: name size sha256
    }

    static final class NoSpace extends IOException { private static final long serialVersionUID = 1; NoSpace(long mb) { super("needs " + mb + " MB"); } }
    /** Size of the converted data file, a little rounded up. */
    private static final long DATA_SIZE = 720L << 20;

    static final class Bank { String name, sha; long size; }

    /** Goes up when the way of writing the data file changes: files made before then have to be made again. */
    private static final String FORMAT = "2-";

    /** What the app is, for the names Unity expects. */
    final String pkg, buildId, recipeId;
    final int version;
    final File obbDir, filesDir;

    Installer(String pkg, int version, String buildId, String recipeId, File obbDir, File filesDir) {
        this.pkg = pkg; this.version = version; this.buildId = buildId; this.recipeId = FORMAT + recipeId; this.obbDir = obbDir; this.filesDir = filesDir;
    }

    File obb() { return new File(obbDir, "main." + version + "." + pkg + ".obb"); }
    File banks() { return new File(filesDir, "banks"); }
    private File state() { return new File(filesDir, "launcher.properties"); }

    private Properties load() {
        Properties p = new Properties();
        try (InputStream i = new FileInputStream(state())) { p.load(i); } catch (IOException e) { /* nothing installed yet */ }
        return p;
    }

    private void save(Properties p) throws IOException {
        File t = new File(state().getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { p.store(o, null); o.getFD().sync(); }
        if (!t.renameTo(state())) { state().delete(); if (!t.renameTo(state())) throw new IOException("cannot save the state"); }
    }

    /** True when the game can start. After an app update with the same recipe the data file only gets its new name and marker. */
    boolean ready(List<Bank> list) throws IOException {
        Properties p = load();
        if (!recipeId.equals(p.getProperty("recipe"))) return false;
        for (Bank b : list) if (new File(banks(), b.name).length() != b.size) return false;
        File old = new File(obbDir, p.getProperty("file", "?")), now = obb();
        long len = Long.parseLong(p.getProperty("length", "0")), total = Long.parseLong(p.getProperty("total", "0"));
        if (now.length() == total && total > 0 && buildId.equals(p.getProperty("build")) && old.equals(now)) return true;
        // an interrupted rename leaves the file under its new name already
        File have = old.length() == total ? old : now.length() == total ? now : null;
        if (have == null || total == 0) return false;
        try (RandomAccessFile f = new RandomAccessFile(have, "rw")) { ObbFile.frame(f, buildId, len, Long.parseLong(p.getProperty("crc"))); if (f.length() != total) return false; }
        if (!have.equals(now)) { now.delete(); if (!have.renameTo(now)) return false; }
        p.setProperty("build", buildId); p.setProperty("file", now.getName());
        save(p);
        return true;
    }

    static List<Bank> bankList(InputStream in) throws IOException {
        List<Bank> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (s.isEmpty()) continue;
                String[] q = s.split(" ");
                Bank b = new Bank(); b.name = q[0]; b.size = Long.parseLong(q[1]); b.sha = q[2]; l.add(b);
            }
        }
        return l;
    }

    /** Steps for the progress: 0 checking, 1 converting, 2 final check, 3 sound. */
    void install(Files src, SignalisConverter.Progress p, int cores) throws Exception {
        List<Bank> list = bankList(src.bankList());
        // from here on the old installation does not count any more
        if (state().exists() && !state().delete()) throw new IOException("cannot remove the old state");
        make(obbDir); make(banks());
        File[] all = obbDir.listFiles();
        if (all != null) for (File f : all) if (f.getName().endsWith(".obb") || f.getName().endsWith(".part")) f.delete();
        long need = DATA_SIZE;
        for (Bank b : list) need += b.size;
        for (Bank b : list) new File(banks(), b.name).delete();
        if (obbDir.getUsableSpace() < need) throw new NoSpace(need >> 20);
        File part = new File(obbDir, "data.part");
        long len, crc, total;
        boolean ok = false;
        try {
            // the small sound files are looked for first, so a wrong folder is reported before the long work
            for (Bank b : list) { InputStream i = src.bank(b.name); if (i == null) throw new SignalisConverter.WrongFile("StreamingAssets/" + b.name + " is missing"); i.close(); }
            try (FileChannel ch = src.data(); InputStream rec = src.recipe(); RandomAccessFile f = new RandomAccessFile(part, "rw")) {
                len = SignalisConverter.convert(ch, rec, f, ObbFile.DATA_AT, p, cores);
                crc = ObbFile.crc(f, len, p);
                ObbFile.frame(f, buildId, len, crc);
                total = f.length();
            }
            long sum = 0, done = 0;
            for (Bank b : list) sum += b.size;
            for (Bank b : list) done = copy(src, b, done, sum, p);
            if (!part.renameTo(obb())) throw new IOException("cannot rename the data file");
            Properties s = new Properties();
            s.setProperty("recipe", recipeId); s.setProperty("build", buildId); s.setProperty("file", obb().getName());
            s.setProperty("length", "" + len); s.setProperty("crc", "" + crc); s.setProperty("total", "" + total);
            save(s);
            ok = true;
        } finally {
            if (!ok) { part.delete(); obb().delete(); File[] f = banks().listFiles(); if (f != null) for (File x : f) x.delete(); }
        }
    }

    private long copy(Files src, Bank b, long done, long sum, SignalisConverter.Progress p) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[1 << 18];
        try (InputStream i = src.bank(b.name); FileOutputStream o = new FileOutputStream(new File(banks(), b.name))) {
            for (int n; (n = i.read(buf)) > 0; ) {
                o.write(buf, 0, n); md.update(buf, 0, n); done += n;
                if (p.cancelled()) throw new InterruptedIOException();
                p.at(3, (int) Math.min(100, done * 100 / sum));
            }
            o.getFD().sync();
        }
        StringBuilder h = new StringBuilder();
        for (byte x : md.digest()) h.append(String.format("%02x", x));
        if (!h.toString().equals(b.sha)) throw new SignalisConverter.WrongFile("StreamingAssets/" + b.name + " is not the supported version");
        return done;
    }

    private static void make(File d) throws IOException { if (!d.isDirectory() && !d.mkdirs()) throw new IOException("cannot make " + d.getName()); }
}

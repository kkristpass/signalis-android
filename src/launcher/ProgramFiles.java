package local.signalisport.launcher;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

/**
 * Puts Unity's own program files (Managed) from the app into the folder where Unity looks for them, before the game starts.
 * Unity 2020.3 does this itself at the first start, but it looks under the path of the OBB file and then cuts off the length of the app's path.
 * When the files are in the app and the two paths are not equally long it finds nothing, writes unity.ver all the same, and crashes at every start.
 * With the files and the right unity.ver in place Unity skips that step. Plain Java, so it can be tested on a PC.
 */
final class ProgramFiles {
    /** Opens a file of the app's folder assets/bin/Data. */
    interface App { InputStream open(String name) throws IOException; }

    private ProgramFiles() { }

    /** Lines of the list: path in Managed, size, sha256. Returns true when files had to be written. */
    static boolean prepare(App app, List<Installer.Bank> list, File filesDir) throws Exception {
        File dir = new File(filesDir, "il2cpp"), mark = new File(dir, "unity.ver");
        // the form Unity writes: buildDate of boot.config, 8 bytes, low byte first
        byte[] want = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(buildDate(app)).array();
        if (Arrays.equals(want, read(mark)) && complete(dir, list)) return false;
        if (mark.exists() && !mark.delete()) throw new IOException("cannot remove the old mark");
        for (Installer.Bank b : list) copy(app, b, new File(dir, b.name));
        write(mark, want); // last, so an interrupted copy is done again
        return true;
    }

    private static boolean complete(File dir, List<Installer.Bank> list) {
        for (Installer.Bank b : list) if (new File(dir, b.name).length() != b.size) return false;
        return true;
    }

    private static long buildDate(App app) throws IOException {
        try (InputStream i = app.open("boot.config")) {
            for (String l : new String(all(i), "UTF-8").split("\r?\n")) if (l.startsWith("buildDate=")) return Long.parseLong(l.substring(10).trim());
        }
        throw new IOException("no buildDate");
    }

    private static void copy(App app, Installer.Bank b, File to) throws Exception {
        byte[] d;
        try (InputStream i = app.open("Managed/" + b.name)) { d = all(i); }
        StringBuilder h = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(d)) h.append(String.format("%02x", x));
        if (d.length != b.size || !h.toString().equals(b.sha)) throw new IOException("damaged program file");
        File p = to.getParentFile();
        if (!p.isDirectory() && !p.mkdirs()) throw new IOException("cannot make the program folder");
        write(to, d);
    }

    private static void write(File f, byte[] d) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(d); o.getFD().sync(); }
    }

    private static byte[] read(File f) {
        if (f.length() != 8) return null;
        try (InputStream i = new FileInputStream(f)) { return all(i); } catch (IOException e) { return null; }
    }

    private static byte[] all(InputStream i) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[1 << 16];
        for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }
}

package local.signalisport.launcher;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;

/**
 * The outside data file that Unity mounts: a zip without compression with an empty marker file named after the app's
 * build id and data.unity3d. Same entries as in the file that Unity itself makes. The head has a fixed size and the id a
 * fixed length, so after an app update only the names have to be written again.
 */
final class ObbFile {
    static final int DATA_AT = 4096;
    private static final String DATA = "assets/bin/Data/data.unity3d";
    private static final int TIME = 0, DATE = (2020 - 1980) << 9 | 1 << 5 | 1;

    static long crc(RandomAccessFile f, long len, SignalisConverter.Progress p) throws IOException {
        CRC32 c = new CRC32();
        byte[] b = new byte[1 << 20];
        f.seek(DATA_AT);
        for (long n = 0; n < len; ) {
            int m = f.read(b, 0, (int) Math.min(b.length, len - n));
            if (m <= 0) throw new IOException("data file too short");
            c.update(b, 0, m);
            n += m;
            if (p.cancelled()) throw new java.io.InterruptedIOException();
            p.at(2, (int) (n * 100 / len));
        }
        return c.getValue();
    }

    /** Writes everything around the data, which already is in place. */
    static void frame(RandomAccessFile f, String buildId, long len, long crc) throws IOException {
        byte[] id = ("assets/" + buildId).getBytes("US-ASCII"), dn = DATA.getBytes("US-ASCII");
        if (len <= 0 || len > 0xFFFFFFFFL - 65536) throw new IOException("data length " + len);
        ByteBuffer h = ByteBuffer.allocate(DATA_AT).order(ByteOrder.LITTLE_ENDIAN);
        local(h, id, 0, 0, 0);
        int second = h.position(), pad = DATA_AT - second - 30 - dn.length;
        local(h, dn, len, crc, pad);
        f.seek(0);
        f.write(h.array());
        long dir = DATA_AT + len;
        ByteBuffer e = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        central(e, id, 0, 0, 0);
        central(e, dn, len, crc, second);
        int size = e.position();
        e.putInt(0x06054b50).putShort((short) 0).putShort((short) 0).putShort((short) 2).putShort((short) 2).putInt(size).putInt((int) dir).putShort((short) 0);
        f.seek(dir);
        f.write(e.array(), 0, e.position());
        f.setLength(dir + e.position());
        f.getFD().sync();
    }

    private static void local(ByteBuffer b, byte[] name, long len, long crc, int extra) {
        b.putInt(0x04034b50).putShort((short) 10).putShort((short) 0).putShort((short) 0).putShort((short) TIME).putShort((short) DATE)
                .putInt((int) crc).putInt((int) len).putInt((int) len).putShort((short) name.length).putShort((short) extra).put(name);
        if (extra > 0) {
            // one extra field of an unused type, only to put the data at 4096
            b.putShort((short) 0xD935).putShort((short) (extra - 4)).position(b.position() + extra - 4);
        }
    }

    private static void central(ByteBuffer b, byte[] name, long len, long crc, int at) {
        b.putInt(0x02014b50).putShort((short) 10).putShort((short) 10).putShort((short) 0).putShort((short) 0).putShort((short) TIME).putShort((short) DATE)
                .putInt((int) crc).putInt((int) len).putInt((int) len).putShort((short) name.length).putShort((short) 0).putShort((short) 0)
                .putShort((short) 0).putShort((short) 0).putInt(0).putInt(at).put(name);
    }
}

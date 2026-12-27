package local.signalisport.launcher;

import java.io.*; import java.nio.ByteBuffer; import java.nio.channels.FileChannel; import java.util.*; import java.util.concurrent.*; import java.util.zip.InflaterInputStream;
/** Follows a recipe (made by recipe.py) to turn the user's own PC data.unity3d into the Android data.unity3d. The recipe holds no game content; it fits exactly one version of the PC file. */
public final class SignalisConverter {
    public interface Progress { void at(int step, int percent); boolean cancelled(); }
    public static final class WrongFile extends IOException { private static final long serialVersionUID = 1; WrongFile(String m) { super(m); } }
    private static final int BS = 131072;
    /** Reads any part of the unpacked content of a UnityFS file. */
    static final class Source {
        final FileChannel ch; long[] at, un; int[] cl, ul, fl; long total;
        Source(FileChannel c0) throws IOException {
            ch = c0; byte[] h = raw(0, 64); if (!new String(h, 0, 7, "US-ASCII").equals("UnityFS")) throw new WrongFile("not a Unity data file");
            int q = 12; for (int z = 0; z < 2; q++) if (h[q] == 0) z++; ByteBuffer b = ByteBuffer.wrap(h); b.position(q); long size = b.getLong(); int c = b.getInt(), u = b.getInt(); q = (q + 20 + 15) / 16 * 16;
            byte[] i = new byte[u]; Lz4.decode(raw(q, c), 0, c, i, u); b = ByteBuffer.wrap(i); b.position(16); int n = b.getInt(); at = new long[n + 1]; un = new long[n + 1]; cl = new int[n]; ul = new int[n]; fl = new int[n];
            for (int k = 0; k < n; k++) { ul[k] = b.getInt(); cl[k] = b.getInt(); fl[k] = b.getShort() & 63; at[k + 1] = at[k] + cl[k]; un[k + 1] = un[k] + ul[k]; } total = un[n]; long start = size - at[n]; for (int k = 0; k <= n; k++) at[k] += start;
        }
        byte[] raw(long p, int n) throws IOException { ByteBuffer b = ByteBuffer.allocate(n); while (b.hasRemaining()) if (ch.read(b, p + b.position()) < 0) { if (p == 0) break; throw new EOFException(); } return b.array(); }
        View view() { return new View(); }
        final class View { final int[] id = {-1, -1, -1, -1}; final byte[][] buf = new byte[4][BS]; int next;
            byte[] block(int k) throws IOException { for (int i = 0; i < 4; i++) if (id[i] == k) return buf[i]; int i = next++ & 3; byte[] c = raw(at[k], cl[k]); id[i] = -1; if (fl[k] == 0) System.arraycopy(c, 0, buf[i], 0, cl[k]); else Lz4.decode(c, 0, c.length, buf[i], ul[k]); id[i] = k; return buf[i]; }
            int read(long p, byte[] d, int o, int n) throws IOException { int k = (int) (p / BS), a = (int) (p - un[k]), m = Math.min(n, ul[k] - a); System.arraycopy(block(k), a, d, o, m); return m; }
            void full(long p, byte[] d, int o, int n) throws IOException { while (n > 0) { int m = read(p, d, o, n); p += m; o += m; n -= m; } }
        }
    }
    private static final class Sink {
        final RandomAccessFile f; final ExecutorService ex; final ArrayDeque<Future<Object[]>> q = new ArrayDeque<>(); final int[][] info; int n, w; byte[] cur; int len; final int cores;
        static final ThreadLocal<int[]> HASH = new ThreadLocal<int[]>() { protected int[] initialValue() { return new int[65536]; } };
        Sink(RandomAccessFile f, ExecutorService ex, int blocks, int cores) { this.f = f; this.ex = ex; info = new int[blocks][]; this.cores = cores; }
        void add(byte[] b, int o, int l) throws Exception { while (l > 0) { if (cur == null) { cur = new byte[BS]; len = 0; } int m = Math.min(l, BS - len); System.arraycopy(b, o, cur, len, m); len += m; o += m; l -= m; if (len == BS) push(); } }
        void push() throws Exception { if (cur == null) return; final byte[] b = cur; final int l = len; cur = null; n++; q.add(ex.submit(new Callable<Object[]>() { public Object[] call() { byte[] d = new byte[Lz4.bound(l)]; int z = Lz4.encode(b, l, d, HASH.get()); return z < l ? new Object[]{d, z, l, 2} : new Object[]{b, l, l, 0}; } })); while (q.size() > 4 * cores) pop(); }
        void pop() throws Exception { Object[] r = q.remove().get(); int z = (Integer) r[1]; f.write((byte[]) r[0], 0, z); info[w++] = new int[]{(Integer) r[2], z, (Integer) r[3]}; }
        void end() throws Exception { push(); while (!q.isEmpty()) pop(); if (w != info.length) throw new IllegalStateException("blocks " + w + " " + info.length); }
    }
    private static final class In { final byte[] b; int p; In(byte[] b) { this.b = b; } long v() { long r = 0; int s = 0, x; do { x = b[p++]; r |= (long) (x & 127) << s; s += 7; } while (x < 0); return (r & 1) == 0 ? r >>> 1 : -(r >>> 1) - 1; } int i() { return (int) v(); } }
    static byte[] texture(byte[] s, int f, int w0, int h0, int mips, int faces, int size) {
        byte[] d = new byte[size]; int p = 0, o = 0; int[] px = new int[16], hf = new int[48]; Etc2 e = new Etc2(); Bc6 b6 = new Bc6(); int step = f == 10 ? 8 : 16;
        for (int fc = 0; fc < faces; fc++) for (int m = 0; m < mips; m++) { int w = Math.max(1, w0 >> m), h = Math.max(1, h0 >> m);
            for (int y = 0; y < h; y += 4) for (int x = 0; x < w; x += 4, p += step) {
                if (f == 24) { b6.block(s, p, hf); for (int i = 0; i < 16; i++) { int X = x + (i & 3), Y = y + (i >> 2); if (X >= w || Y >= h) continue; int q = o + (Y * w + X) * 8; for (int k = 0; k < 3; k++) { d[q + 2 * k] = (byte) hf[i * 3 + k]; d[q + 2 * k + 1] = (byte) (hf[i * 3 + k] >> 8); } d[q + 7] = 0x3C; } continue; }
                if (f == 10) Bc.color(s, p, px, true); else if (f == 12) { Bc.color(s, p + 8, px, false); Bc.alpha(s, p, px); } else Bc.bc7(s, p, px);
                if (f != 10) { put(d, o, e.alpha(px)); o += 8; } put(d, o, e.rgb(px)); o += 8;
            }
            if (f == 24) o += w * h * 8;
        }
        if (o != size || p != s.length) throw new IllegalStateException("texture size"); return d;
    }
    private static void put(byte[] d, int o, long v) { for (int i = 0; i < 8; i++) d[o + i] = (byte) (v >>> 56 - 8 * i); }
    private static void exact(InputStream i, byte[] b, int o, int n) throws IOException { while (n > 0) { int k = i.read(b, o, n); if (k < 0) throw new EOFException("recipe"); o += k; n -= k; } }

    /** The result is written into f from position base on (f must be empty from there); returns its length. */
    public static long convert(FileChannel pc, InputStream recipe, RandomAccessFile f, long base, Progress pr, int cores) throws Exception {
        byte[] h = new byte[53]; exact(recipe, h, 0, 53); ByteBuffer hb = ByteBuffer.wrap(h); if (hb.getInt() != 0x53474356 || hb.get() != 1) throw new IOException("bad recipe"); byte[] want = new byte[32]; hb.get(want); long srcLen = hb.getLong(); int ol = hb.getInt(); hb.getInt();
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256"); ByteBuffer big = ByteBuffer.allocate(1 << 20); long all = pc.size(), done = 0;
        for (int n; done < all && (n = pc.read(big, done)) > 0; big.clear()) { md.update(big.array(), 0, n); done += n; if (pr.cancelled()) throw new InterruptedIOException(); pr.at(0, (int) (done * 100 / all)); }
        if (!Arrays.equals(md.digest(), want)) throw new WrongFile("this is not the supported version of data.unity3d");
        InputStream body = new BufferedInputStream(new InflaterInputStream(recipe), 1 << 16); byte[] ob = new byte[ol]; exact(body, ob, 0, ol); In in = new In(ob); int nf = in.i(); ByteArrayOutputStream dir = new ByteArrayOutputStream(); DataOutputStream dd = new DataOutputStream(dir); dd.writeInt(nf); long total = 0;
        for (int i = 0; i < nf; i++) { int l = in.i(); byte[] nm = Arrays.copyOfRange(in.b, in.p, in.p + l); in.p += l; long s = in.v(); int flags = in.i(); dd.writeLong(total); dd.writeLong(s); dd.writeInt(flags); dd.write(nm); dd.write(0); total += s; }
        final int blocks = (int) ((total + BS - 1) / BS), nops = in.i(); int infoLen = 20 + 10 * blocks + dir.size(); int data = (64 + infoLen + 15) / 16 * 16;
        ExecutorService ex = Executors.newFixedThreadPool(cores);
        try { final Source src = new Source(pc);
            if (src.total != srcLen) throw new WrongFile("size"); f.seek(base + data); Sink sink = new Sink(f, ex, blocks, cores); Source.View v = src.view();
            // image work is started ahead of time on the other cores, at most 48 MB of input waiting
            In look = new In(ob); look.p = in.p; ArrayDeque<Object[]> tex = new ArrayDeque<>(); long wait = 0; int seen = 0; byte[] buf = new byte[BS]; long pos = 0; int last = -1;
            for (int op = 0; op < nops; op++) {
                while (seen < nops && wait < 48L << 20) { seen++; int k = look.i(); if (k == 1) look.v(); else if (k == 0) { look.v(); look.v(); } else if (k == 3) { look.v(); look.v(); look.v(); } else { final long a = look.v(); final int n = look.i(), fm = look.i(), w = look.i(), hh = look.i(), mi = look.i(), fa = look.i(), sz = look.i(); wait += n; tex.add(new Object[]{ex.submit(new Callable<byte[]>() { public byte[] call() throws IOException { byte[] b = new byte[n]; src.view().full(a, b, 0, n); return texture(b, fm, w, hh, mi, fa, sz); } }), n}); } }
                int k = in.i();
                if (k == 0) { long a = in.v(), n = in.v(); pos += n; while (n > 0) { int m = v.read(a, buf, 0, (int) Math.min(n, BS)); sink.add(buf, 0, m); a += m; n -= m; } }
                else if (k == 1) { int n = in.i(); pos += n; while (n > 0) { int m = Math.min(n, BS); exact(body, buf, 0, m); sink.add(buf, 0, m); n -= m; } }
                else if (k == 2) { for (int i = 0; i < 8; i++) in.v(); Object[] t = tex.remove(); @SuppressWarnings("unchecked") byte[] b = ((Future<byte[]>) t[0]).get(); wait -= (Integer) t[1]; pos += b.length; sink.add(b, 0, b.length); }
                else if (k == 3) { long a = in.v(); int n = in.i(); long d = in.v(); pos += 24L * n; byte[] r = new byte[24]; ByteBuffer rb = ByteBuffer.wrap(r).order(java.nio.ByteOrder.LITTLE_ENDIAN); for (; n > 0; n--, a += 24) { v.full(a, r, 0, 24); rb.putLong(8, rb.getLong(8) + d); sink.add(r, 0, 24); } }
                else throw new IOException("recipe op " + k);
                int pct = (int) (pos * 100 / total); if (pct != last) { last = pct; if (pr.cancelled()) throw new InterruptedIOException(); pr.at(1, pct); }
            }
            if (pos != total) throw new IllegalStateException("length"); sink.end(); long size = f.getFilePointer() - base;
            ByteBuffer i = ByteBuffer.allocate(infoLen); i.position(16); i.putInt(blocks); for (int[] x : sink.info) { i.putInt(x[0]); i.putInt(x[1]); i.putShort((short) x[2]); } i.put(dir.toByteArray());
            /* The table is not compressed (type 0 in the flags): its length must be known before the data. Unity refuses a packed size above the plain size. */ ByteBuffer hd = ByteBuffer.allocate(64); hd.put("UnityFS\0".getBytes("US-ASCII")).putInt(7).put("5.x.x\0".getBytes("US-ASCII")).put("2020.3.36f1\0".getBytes("US-ASCII")).putLong(size).putInt(infoLen).putInt(infoLen).putInt(0x240);
            int hl = (hd.position() + 15) / 16 * 16; if ((hl + infoLen + 15) / 16 * 16 > data) throw new IllegalStateException("header"); f.seek(base); f.write(hd.array(), 0, hl); f.write(i.array()); return size;
        } catch (ExecutionException e) { throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e; } finally { ex.shutdownNow(); ex.awaitTermination(30, TimeUnit.SECONDS); }
    }
}

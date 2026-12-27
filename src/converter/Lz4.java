package local.signalisport.launcher;

/** LZ4 block format: decoder and a fast encoder. */
final class Lz4 {
    static void decode(byte[] s, int p, int len, byte[] d, int out) {
        int e = p + len, o = 0;
        while (p < e) {
            int t = s[p++] & 255, n = t >> 4, b;
            if (n == 15) do { b = s[p++] & 255; n += b; } while (b == 255);
            System.arraycopy(s, p, d, o, n); p += n; o += n;
            if (p >= e) break;
            int off = (s[p] & 255) | (s[p + 1] & 255) << 8; p += 2; n = t & 15;
            if (n == 15) do { b = s[p++] & 255; n += b; } while (b == 255);
            n += 4; int f = o - off;
            if (off == 0 || f < 0) throw new IllegalStateException("bad LZ4 data");
            if (off >= n) { System.arraycopy(d, f, d, o, n); o += n; } else while (n-- > 0) d[o++] = d[f++];
        }
        if (o != out) throw new IllegalStateException("bad LZ4 length " + o + " " + out);
    }
    static int bound(int n) { return n + n / 255 + 16; }
    private static int i32(byte[] s, int p) { return (s[p] & 255) | (s[p + 1] & 255) << 8 | (s[p + 2] & 255) << 16 | s[p + 3] << 24; }
    static int encode(byte[] s, int len, byte[] d, int[] h) {
        java.util.Arrays.fill(h, -1); int p = 0, a = 0, o = 0, last = len - 12, miss = 0;
        while (p < last) {
            int v = i32(s, p), k = (v * -1640531535) >>> 16, m = h[k]; h[k] = p;
            if (m < 0 || p - m > 65535 || i32(s, m) != v) { p += 1 + (miss++ >> 6); continue; }
            miss = 0; while (p > a && m > 0 && s[p - 1] == s[m - 1]) { p--; m--; }
            int q = p + 4, r = m + 4, end = len - 5; while (q < end && s[q] == s[r]) { q++; r++; }
            o = lits(s, a, p - a, d, o, q - p - 4); d[o++] = (byte) (p - m); d[o++] = (byte) ((p - m) >> 8);
            int n = q - p - 4; if (n >= 15) { n -= 15; while (n >= 255) { d[o++] = -1; n -= 255; } d[o++] = (byte) n; }
            p = a = q;
        }
        return lits(s, a, len - a, d, o, 0);
    }
    private static int lits(byte[] s, int a, int n, byte[] d, int o, int m) {
        d[o++] = (byte) (Math.min(n, 15) << 4 | Math.min(m, 15));
        if (n >= 15) { int x = n - 15; while (x >= 255) { d[o++] = -1; x -= 255; } d[o++] = (byte) x; }
        System.arraycopy(s, a, d, o, n); return o + n;
    }
}

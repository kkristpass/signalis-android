package local.signalisport.launcher;

/** Decoders for the PC texture formats. RGBA order. BC7: only the block types that occur in the game's one BC7 image. */
final class Bc {
    static void color(byte[] s, int p, int[] px, boolean bc1) {
        int a = (s[p] & 255) | (s[p + 1] & 255) << 8, b = (s[p + 2] & 255) | (s[p + 3] & 255) << 8; int[] c = {x565(a), x565(b), 0, 0};
        if (!bc1 || a > b) { c[2] = mix(c[0], c[1], 2, 1, 3); c[3] = mix(c[0], c[1], 1, 2, 3); } else { c[2] = mix(c[0], c[1], 1, 1, 2); c[3] = 0; }
        int v = (s[p + 4] & 255) | (s[p + 5] & 255) << 8 | (s[p + 6] & 255) << 16 | s[p + 7] << 24;
        for (int i = 0; i < 16; i++) px[i] = c[v >>> 2 * i & 3];
    }
    private static int x565(int v) { int r = v >> 11, g = v >> 5 & 63, b = v & 31; return (r << 3 | r >> 2) | (g << 2 | g >> 4) << 8 | (b << 3 | b >> 2) << 16 | 255 << 24; }
    private static int mix(int a, int b, int x, int y, int n) { int r = 255 << 24; for (int k = 0; k < 24; k += 8) r |= ((a >> k & 255) * x + (b >> k & 255) * y) / n << k; return r; }
    static void alpha(byte[] s, int p, int[] px) {
        int a = s[p] & 255, b = s[p + 1] & 255; int[] t = new int[8]; t[0] = a; t[1] = b; long v = 0; for (int i = 5; i >= 0; i--) v = v << 8 | s[p + 2 + i] & 255;
        if (a > b) for (int i = 1; i < 7; i++) t[i + 1] = ((7 - i) * a + i * b) / 7; else { for (int i = 1; i < 5; i++) t[i + 1] = ((5 - i) * a + i * b) / 5; t[7] = 255; }
        for (int i = 0; i < 16; i++) px[i] = px[i] & 0xFFFFFF | t[(int) (v >> 3 * i & 7)] << 24;
    }
    private static final int[] P2 = {0xCCCC, 0x8888, 0xEEEE};
    private static final String[] P3 = {"0011001102212222", "0001001122112221", "0000200122112211", "0222002200110111", "0000000011221122", "0011001100220022", "0022002211111111", "0011001122112211", "0000000011112222", "0000111111112222", "0000111122222222", "0012001200120012", "0112011201120112", "0122012201220122", "0011011211221222", "0011200122002220"};
    private static final int[] A2 = {3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3}, A3 = {15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8}, W2 = {0, 21, 43, 64}, W3 = {0, 9, 18, 27, 37, 46, 55, 64};
    private static final class Bits { long lo, hi; int p; Bits(byte[] s, int o) { for (int i = 7; i >= 0; i--) { lo = lo << 8 | s[o + i] & 255; hi = hi << 8 | s[o + 8 + i] & 255; } }
        int get(int n) { int r = 0; for (int i = 0; i < n; i++, p++) r |= (int) ((p < 64 ? lo >>> p : hi >>> p - 64) & 1) << i; return r; } }
    static void bc7(byte[] s, int o, int[] px) {
        Bits b = new Bits(s, o); int m = 0; while (m < 8 && b.get(1) == 0) m++;
        if (m == 5) {
            int rot = b.get(2); int[][] c = new int[4][2]; for (int k = 0; k < 3; k++) for (int e = 0; e < 2; e++) { int v = b.get(7); c[k][e] = v << 1 | v >> 6; } for (int e = 0; e < 2; e++) c[3][e] = b.get(8);
            int[] ci = new int[16], ai = new int[16]; for (int i = 0; i < 16; i++) ci[i] = b.get(i == 0 ? 1 : 2); for (int i = 0; i < 16; i++) ai[i] = b.get(i == 0 ? 1 : 2);
            for (int i = 0; i < 16; i++) { int[] q = new int[4]; for (int k = 0; k < 4; k++) q[k] = lerp(c[k][0], c[k][1], W2[k < 3 ? ci[i] : ai[i]]); if (rot > 0) { int t = q[3]; q[3] = q[rot - 1]; q[rot - 1] = t; } px[i] = q[0] | q[1] << 8 | q[2] << 16 | q[3] << 24; }
        } else if (m == 0 || m == 7) {
            int ns = m == 0 ? 3 : 2, part = b.get(m == 0 ? 4 : 6), nc = m == 0 ? 3 : 4, cb = m == 0 ? 4 : 5, ib = m == 0 ? 3 : 2; if (m == 7 && part > 2) throw new IllegalStateException("BC7 shape " + part);
            int[][] c = new int[4][2 * ns]; for (int k = 0; k < nc; k++) for (int e = 0; e < 2 * ns; e++) c[k][e] = b.get(cb);
            for (int e = 0; e < 2 * ns; e++) { int q = b.get(1); for (int k = 0; k < nc; k++) { int v = c[k][e] << 1 | q, w = cb + 1; c[k][e] = v << 8 - w | v >> 2 * w - 8; } if (nc == 3) c[3][e] = 255; }
            for (int i = 0; i < 16; i++) {
                int z = m == 0 ? P3[part].charAt(i) - '0' : P2[part] >> i & 1; boolean an = i == 0 || (m == 0 ? i == A2[part] || i == A3[part] : i == 15); int w = (m == 0 ? W3 : W2)[b.get(an ? ib - 1 : ib)], v = 0;
                for (int k = 0; k < 4; k++) v |= lerp(c[k][2 * z], c[k][2 * z + 1], w) << 8 * k; px[i] = v;
            }
        } else throw new IllegalStateException("BC7 block type " + m);
    }
    private static int lerp(int a, int b, int w) { return a * (64 - w) + b * w + 32 >> 6; }
}

package local.signalisport.launcher;

/** ETC2 encoder: RGB (individual, differential and planar blocks) and EAC alpha. Pixels: RGBA ints, rows of 4. */
final class Etc2 {
    private static final int[][] T = {{2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80}, {33, 106}, {47, 183}};
    private static final int[][] A = {{-3, -6, -9, -15, 2, 5, 8, 14}, {-3, -7, -10, -13, 2, 6, 9, 12}, {-2, -5, -8, -13, 1, 4, 7, 12}, {-2, -4, -6, -13, 1, 3, 5, 12}, {-3, -6, -8, -12, 2, 5, 7, 11}, {-3, -7, -9, -11, 2, 6, 8, 10}, {-4, -7, -8, -11, 3, 6, 7, 10}, {-3, -5, -8, -11, 2, 4, 7, 10}, {-2, -6, -8, -10, 1, 5, 7, 9}, {-2, -5, -8, -10, 1, 4, 7, 9}, {-2, -4, -8, -10, 1, 3, 7, 9}, {-2, -5, -7, -10, 1, 4, 6, 9}, {-3, -4, -7, -10, 2, 3, 6, 9}, {-1, -2, -3, -10, 0, 1, 2, 9}, {-4, -6, -8, -9, 3, 5, 7, 8}, {-3, -5, -7, -9, 2, 4, 6, 8}};
    private final int[] r = new int[16], g = new int[16], b = new int[16]; private int half, table; private long bits;
    private static int c8(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
    /** best table and pixel choices for one half with base colour R,G,B; returns the squared error */
    private int fit(int[] idx, int R, int G, int B, int limit) {
        int best = limit; 
        for (int t = 0; t < 8; t++) {
            int s = T[t][0], l = T[t][1], e = 0; long q = 0;
            for (int k = 0; k < 8 && e < best; k++) {
                int i = idx[k], x = r[i], y = g[i], z = b[i], m = Integer.MAX_VALUE, w = 0;
                for (int j = 0; j < 4; j++) { int d = j == 0 ? s : j == 1 ? l : j == 2 ? -s : -l, a1 = c8(R + d) - x, a2 = c8(G + d) - y, a3 = c8(B + d) - z, f = a1 * a1 + a2 * a2 + a3 * a3; if (f < m) { m = f; w = j; } }
                e += m; int n = (i & 3) * 4 + (i >> 2); q |= (long) (w >> 1) << 16 + n | (long) (w & 1) << n;
            }
            if (e < best) { best = e; table = t; bits = q; }
        }
        return best;
    }
    private static final int[][][] H = new int[2][2][8];
    static { for (int f = 0; f < 2; f++) { int[] n = new int[2]; for (int i = 0; i < 16; i++) { int s = f == 0 ? (i & 3) >> 1 : i >> 3; H[f][s][n[s]++] = i; } } }
    long rgb(int[] px) {
        for (int i = 0; i < 16; i++) { r[i] = px[i] & 255; g[i] = px[i] >> 8 & 255; b[i] = px[i] >> 16 & 255; }
        int best = Integer.MAX_VALUE; long out = 0;
        for (int f = 0; f < 2; f++) {
            int[][] v = new int[2][3]; for (int s = 0; s < 2; s++) for (int i : H[f][s]) { v[s][0] += r[i]; v[s][1] += g[i]; v[s][2] += b[i]; }
            // 5 bit + difference
            int[][] c = new int[2][3]; boolean ok = true;
            for (int k = 0; k < 3; k++) { for (int s = 0; s < 2; s++) c[s][k] = (v[s][k] * 31 + 1020) / 2040; int d = c[1][k] - c[0][k]; if (d < -4 || d > 3) ok = false; }
            for (int mode = ok ? 0 : 1; mode < 2; mode++) {
                if (mode == 1) for (int k = 0; k < 3; k++) for (int s = 0; s < 2; s++) c[s][k] = (v[s][k] * 15 + 1020) / 2040;
                int[][] w = new int[2][3]; int e = 0; long q = 0; int[] tb = new int[2]; boolean good = true;
                for (int s = 0; s < 2; s++) {
                    // the mean, then small brightness steps around it
                    int bs = best == Integer.MAX_VALUE ? best : best - e; long qb = 0; int max = mode == 0 ? 31 : 15; boolean any = false;
                    for (int st = 0; st < 3; st++) {
                        int dl = st == 0 ? 0 : st == 1 ? 1 : -1; int[] n = new int[3]; boolean in = true;
                        for (int k = 0; k < 3; k++) { n[k] = c[s][k] + dl; if (n[k] < 0 || n[k] > max) in = false; if (mode == 0 && s == 1 && (n[k] - w[0][k] < -4 || n[k] - w[0][k] > 3)) in = false; }
                        if (!in) continue; int z = fit(H[f][s], ex(n[0], mode), ex(n[1], mode), ex(n[2], mode), bs); if (z < bs) { bs = z; qb = bits; tb[s] = table; w[s] = n; any = true; }
                    }
                    if (!any) { good = false; break; } e += bs; q |= qb;
                }
                if (!good || e >= best) continue; best = e; long h = 0;
                for (int k = 0; k < 3; k++) h = h << 8 | (mode == 0 ? w[0][k] << 3 | w[1][k] - w[0][k] & 7 : w[0][k] << 4 | w[1][k]);
                out = (h << 8 | tb[0] << 5 | tb[1] << 2 | (mode == 0 ? 2 : 0) | f) << 32 | q;
            }
        }
        if (best > 0) { long p = planar(best); if (p != 0) out = p; }
        return out;
    }
    private static int ex(int v, int mode) { return mode == 0 ? v << 3 | v >> 2 : v * 17; }
    private long planar(int best) {
        int[] O = new int[3], X = new int[3], Y = new int[3]; int e = 0;
        for (int k = 0; k < 3; k++) {
            int[] c = k == 0 ? r : k == 1 ? g : b; int s = 0, sx = 0, sy = 0; for (int i = 0; i < 16; i++) { s += c[i]; sx += c[i] * (2 * (i & 3) - 3); sy += c[i] * (2 * (i >> 2) - 3); }
            double m = s / 16.0, dx = sx / 40.0, dy = sy / 40.0, o = m - 1.5 * (dx + dy); int n = k == 1 ? 127 : 63;
            O[k] = q(o, n); X[k] = q(o + 4 * dx, n); Y[k] = q(o + 4 * dy, n); int a = x8(O[k], n), h = x8(X[k], n), v = x8(Y[k], n);
            for (int i = 0; i < 16; i++) { int z = c8((i & 3) * (h - a) + (i >> 2) * (v - a) + 4 * a + 2 >> 2) - c[i]; e += z * z; } if (e >= best) return 0;
        }
        long w = (long) O[0] << 57 | (long) (O[1] >> 6) << 56 | (long) (O[1] & 63) << 49 | (long) (O[2] >> 5) << 48 | (long) (O[2] >> 3 & 3) << 43 | (long) (O[2] & 7) << 39 | (long) (X[0] >> 1) << 34 | 1L << 33 | (long) (X[0] & 1) << 32 | (long) X[1] << 25 | (long) X[2] << 19 | (long) Y[0] << 13 | (long) Y[1] << 6 | Y[2];
        if (over(w, 56)) w |= 1L << 63; if (over(w, 48)) w |= 1L << 55;
        for (int i = 0; i < 16; i++) { long z = w | (long) (i & 7) << 45 | (long) (i >> 3) << 42; if (over(z, 40)) return z; }
        return 0;
    }
    private static boolean over(long w, int at) { int c = (int) (w >>> at + 3 & 31), d = (int) (w >>> at & 7); if (d > 3) d -= 8; return c + d < 0 || c + d > 31; }
    private static int q(double v, int n) { return Math.max(0, Math.min(n, (int) Math.round(v * n / 255))); }
    private static int x8(int v, int n) { return n == 127 ? v << 1 | v >> 6 : v << 2 | v >> 4; }
    long alpha(int[] px) {
        int lo = 255, hi = 0; int[] a = new int[16]; for (int i = 0; i < 16; i++) { a[i] = px[i] >>> 24; lo = Math.min(lo, a[i]); hi = Math.max(hi, a[i]); }
        if (lo == hi) { long w = (long) lo << 56 | 1L << 52 | 13L << 48; for (int i = 0; i < 16; i++) w |= 4L << 3 * i; return w; }
        int best = Integer.MAX_VALUE; long out = 0;
        for (int t = 0; t < 16 && best > 0; t++) {
            int[] m = A[t]; int span = m[7] - m[3], m0 = Math.max(1, Math.min(15, (hi - lo + span / 2) / span));
            for (int mu = Math.max(1, m0 - 1); mu <= Math.min(15, m0 + 1); mu++) {
                int bc = Math.round((lo + hi - (m[7] + m[3]) * mu) / 2f);
                for (int bs = Math.max(0, bc - 1); bs <= Math.min(255, bc + 1); bs++) {
                    int e = 0; long w = 0;
                    for (int x = 0; x < 4 && e < best; x++) for (int y = 0; y < 4; y++) { int v = a[y * 4 + x], z = Integer.MAX_VALUE, j = 0; for (int k = 0; k < 8; k++) { int d = c8(bs + m[k] * mu) - v; d *= d; if (d < z) { z = d; j = k; } } e += z; w = w << 3 | j; }
                    if (e < best) { best = e; out = (long) bs << 56 | (long) mu << 52 | (long) t << 48 | w; }
                }
            }
        }
        return out;
    }
}

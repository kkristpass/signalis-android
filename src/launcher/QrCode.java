package local.signalisport.launcher;

/** A QR code for a short text: byte mode, error correction L, sizes 1 to 5 (up to 106 bytes), mask 0. true = dark. */
final class QrCode {
    private static final int[] DATA = {19, 34, 55, 80, 108}, CHECK = {7, 10, 15, 20, 26};

    static boolean[][] make(String text) {
        byte[] t = SteamLink.utf(text);
        int v = 0;
        while (v < 5 && t.length + 2 > DATA[v]) v++;
        if (v == 5) throw new IllegalArgumentException("too long");
        byte[] all = java.util.Arrays.copyOf(words(t, DATA[v]), DATA[v] + CHECK[v]);
        System.arraycopy(check(all, DATA[v], CHECK[v]), 0, all, DATA[v], CHECK[v]);

        int n = 21 + 4 * v;
        boolean[][] q = new boolean[n][n], used = new boolean[n][n];
        corner(q, used, 0, 0); corner(q, used, n - 7, 0); corner(q, used, 0, n - 7);
        for (int i = 8; i < n - 8; i++) { set(q, used, i, 6, i % 2 == 0); set(q, used, 6, i, i % 2 == 0); }
        if (v > 0) for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) set(q, used, n - 7 + x, n - 7 + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
        // which correction and mask: 5 bits, 10 check bits
        int f = 1 << 3, r = f;
        for (int i = 0; i < 10; i++) r = r << 1 ^ (r >> 9) * 0x537;
        int bits = (f << 10 | r) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean b = (bits >> i & 1) != 0;
            if (i < 6) set(q, used, 8, i, b); else if (i < 8) set(q, used, 8, i + 1, b); else if (i == 8) set(q, used, 7, 8, b); else set(q, used, 14 - i, 8, b);
            if (i < 8) set(q, used, n - 1 - i, 8, b); else set(q, used, 8, n - 15 + i, b);
        }
        set(q, used, 8, n - 8, true);
        int at = 0;
        for (int right = n - 1; right > 0; right -= 2) {
            if (right == 6) right = 5;
            boolean up = (right + 1 & 2) == 0;
            for (int i = 0; i < n; i++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = up ? n - 1 - i : i;
                if (used[y][x]) continue;
                boolean b = at < all.length * 8 && (all[at >> 3] >> 7 - (at & 7) & 1) != 0;
                at++;
                q[y][x] = b ^ (x + y) % 2 == 0;
            }
        }
        return q;
    }

    private static byte[] words(byte[] t, int n) {
        byte[] w = new byte[n];
        w[0] = (byte) (4 << 4 | t.length >> 4);
        for (int i = 0; i < t.length; i++) { w[i + 1] |= (byte) ((i == 0 ? t.length : t[i - 1]) << 4 | (t[i] & 255) >> 4); }
        w[t.length + 1] = (byte) ((t.length == 0 ? 0 : t[t.length - 1]) << 4);
        for (int i = t.length + 2, k = 0; i < n; i++, k++) w[i] = (byte) (k % 2 == 0 ? 0xEC : 0x11);
        return w;
    }

    private static int times(int a, int b) { int r = 0; for (int i = 7; i >= 0; i--) r = r << 1 ^ (r >> 7) * 0x11D ^ (b >> i & 1) * a; return r; }

    /** Reed-Solomon check bytes. */
    private static byte[] check(byte[] d, int len, int n) {
        int[] g = new int[n];
        g[n - 1] = 1;
        for (int i = 0, root = 1; i < n; i++, root = times(root, 2)) for (int j = 0; j < n; j++) { g[j] = times(g[j], root); if (j + 1 < n) g[j] ^= g[j + 1]; }
        int[] r = new int[n];
        for (int i = 0; i < len; i++) {
            int f = (d[i] & 255) ^ r[0];
            System.arraycopy(r, 1, r, 0, n - 1);
            r[n - 1] = 0;
            for (int j = 0; j < n; j++) r[j] ^= times(g[j], f);
        }
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) r[i];
        return b;
    }

    private static void corner(boolean[][] q, boolean[][] used, int x0, int y0) {
        for (int y = -1; y < 8; y++) for (int x = -1; x < 8; x++) {
            if (x0 + x < 0 || y0 + y < 0 || x0 + x >= q.length || y0 + y >= q.length) continue;
            int d = Math.max(Math.abs(x - 3), Math.abs(y - 3));
            set(q, used, x0 + x, y0 + y, d != 2 && d != 4);
        }
    }

    private static void set(boolean[][] q, boolean[][] used, int x, int y, boolean b) { q[y][x] = b; used[y][x] = true; }
}

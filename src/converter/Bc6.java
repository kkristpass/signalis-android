package local.signalisport.launcher;

/** BC6H (unsigned) to RGBA half floats. Same tables as bc6h.py, which is bit-equal to Unity's result. */
final class Bc6 {
    private static final String W3 = "RW0-9,GW0-9,BW0-9,";
    private static final Object[][] DEF = {
        {0, 10, 5, 5, 5, 1, "GY4,BY4,BZ4," + W3 + "RX0-4,GZ4,GY0-3,GX0-4,BZ0,GZ0-3,BX0-4,BZ1,BY0-3,RY0-4,BZ2,RZ0-4,BZ3,D0-4"},
        {1, 7, 6, 6, 6, 1, "GY5,GZ4,GZ5,RW0-6,BZ0,BZ1,BY4,GW0-6,BY5,BZ2,GY4,BW0-6,BZ3,BZ5,BZ4,RX0-5,GY0-3,GX0-5,GZ0-3,BX0-5,BY0-3,RY0-5,RZ0-5,D0-4"},
        {2, 11, 5, 4, 4, 1, W3 + "RX0-4,RW10,GY0-3,GX0-3,GW10,BZ0,GZ0-3,BX0-3,BW10,BZ1,BY0-3,RY0-4,BZ2,RZ0-4,BZ3,D0-4"},
        {6, 11, 4, 5, 4, 1, W3 + "RX0-3,RW10,GZ4,GY0-3,GX0-4,GW10,GZ0-3,BX0-3,BW10,BZ1,BY0-3,RY0-3,BZ0,BZ2,RZ0-3,GY4,BZ3,D0-4"},
        {10, 11, 4, 4, 5, 1, W3 + "RX0-3,RW10,BY4,GY0-3,GX0-3,GW10,BZ0,GZ0-3,BX0-4,BW10,BY0-3,RY0-3,BZ1,BZ2,RZ0-3,BZ4,BZ3,D0-4"},
        {14, 9, 5, 5, 5, 1, "RW0-8,BY4,GW0-8,GY4,BW0-8,BZ4,RX0-4,GZ4,GY0-3,GX0-4,BZ0,GZ0-3,BX0-4,BZ1,BY0-3,RY0-4,BZ2,RZ0-4,BZ3,D0-4"},
        {18, 8, 6, 5, 5, 1, "RW0-7,GZ4,BY4,GW0-7,BZ2,GY4,BW0-7,BZ3,BZ4,RX0-5,GY0-3,GX0-4,BZ0,GZ0-3,BX0-4,BZ1,BY0-3,RY0-5,RZ0-5,D0-4"},
        {22, 8, 5, 6, 5, 1, "RW0-7,BZ0,BY4,GW0-7,GY5,GY4,BW0-7,GZ5,BZ4,RX0-4,GZ4,GY0-3,GX0-5,GZ0-3,BX0-4,BZ1,BY0-3,RY0-4,BZ2,RZ0-4,BZ3,D0-4"},
        {26, 8, 5, 5, 6, 1, "RW0-7,BZ1,BY4,GW0-7,BY5,GY4,BW0-7,BZ5,BZ4,RX0-4,GZ4,GY0-3,GX0-4,BZ0,GZ0-3,BX0-5,BY0-3,RY0-4,BZ2,RZ0-4,BZ3,D0-4"},
        {30, 6, 6, 6, 6, 0, "RW0-5,GZ4,BZ0,BZ1,BY4,GW0-5,GY5,BY5,BZ2,GY4,BW0-5,GZ5,BZ3,BZ5,BZ4,RX0-5,GY0-3,GX0-5,GZ0-3,BX0-5,BY0-3,RY0-5,RZ0-5,D0-4"},
        {3, 10, 10, 10, 10, 0, W3 + "RX0-9,GX0-9,BX0-9"}, {7, 11, 9, 9, 9, 1, W3 + "RX0-8,RW10,GX0-8,GW10,BX0-8,BW10"}, {11, 12, 8, 8, 8, 1, W3 + "RX0-7,RW11,RW10,GX0-7,GW11,GW10,BX0-7,BW11,BW10"}, {15, 16, 4, 4, 4, 1, W3 + "RX0-3,RW15-10,GX0-3,GW15-10,BX0-3,BW15-10"}};
    private static final int[][] HEAD = new int[32][], ORDER = new int[32][];
    static {
        for (Object[] d : DEF) {
            int m = (Integer) d[0]; HEAD[m] = new int[]{(Integer) d[1], (Integer) d[2], (Integer) d[3], (Integer) d[4], (Integer) d[5]}; int[] o = new int[90]; int n = 0;
            for (String t : ((String) d[6]).split(",")) { boolean s = t.charAt(0) == 'D'; int slot = s ? 12 : "WXYZ".indexOf(t.charAt(1)) * 3 + "RGB".indexOf(t.charAt(0)); String[] q = t.substring(s ? 1 : 2).split("-"); int a = Integer.parseInt(q[0]), b = q.length > 1 ? Integer.parseInt(q[1]) : a; for (int i = a; ; i += a <= b ? 1 : -1) { o[n++] = slot << 8 | i; if (i == b) break; } }
            ORDER[m] = java.util.Arrays.copyOf(o, n);
        }
    }
    private static final int[] P = {0xCCCC, 0x8888, 0xEEEE, 0xECC8, 0xC880, 0xFEEC, 0xFEC8, 0xEC80, 0xC800, 0xFFEC, 0xFE80, 0xE800, 0xFFE8, 0xFF00, 0xFFF0, 0xF000, 0xF710, 0x008E, 0x7100, 0x08CE, 0x008C, 0x7310, 0x3100, 0x8CCE, 0x088C, 0x3110, 0x6666, 0x366C, 0x17E8, 0x0FF0, 0x718E, 0x399C};
    private static final int[] AN = {15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2}, W8 = {0, 9, 18, 27, 37, 46, 55, 64}, W16 = {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64};
    private long lo, hi; private int p;
    private int get(int n) { int r = 0; for (int i = 0; i < n; i++, p++) r |= (int) ((p < 64 ? lo >>> p : hi >>> p - 64) & 1) << i; return r; }
    /** 16 pixels, 3 half floats each */
    void block(byte[] s, int o, int[] out) {
        lo = hi = 0; for (int i = 7; i >= 0; i--) { lo = lo << 8 | s[o + i] & 255; hi = hi << 8 | s[o + 8 + i] & 255; } p = 0;
        int m = get(2); if (m > 1) m |= get(3) << 2; int[] h = HEAD[m]; if (h == null) { java.util.Arrays.fill(out, 0); return; }
        int[] v = new int[13]; for (int q : ORDER[m]) v[q >> 8] |= get(1) << (q & 255);
        boolean two = ORDER[m][ORDER[m].length - 1] >> 8 == 12; int wb = h[0], mask = (1 << wb) - 1, n = two ? 4 : 2;
        if (h[4] == 1) for (int z = 1; z < n; z++) for (int k = 0; k < 3; k++) { int d = h[1 + k], x = v[z * 3 + k]; if ((x >> d - 1 & 1) != 0) x -= 1 << d; v[z * 3 + k] = x + v[k] & mask; }
        for (int i = 0; i < n * 3; i++) { int x = v[i]; v[i] = wb >= 15 || x == 0 ? x : x == mask ? 0xFFFF : (x << 16) + 0x8000 >>> wb; }
        int ib = two ? 3 : 4;
        for (int i = 0; i < 16; i++) { int w = get(i == 0 || two && i == AN[v[12]] ? ib - 1 : ib), z = two ? (P[v[12]] >> i & 1) * 6 : 0; w = (two ? W8 : W16)[w]; for (int k = 0; k < 3; k++) out[i * 3 + k] = (v[z + k] * (64 - w) + v[z + 3 + k] * w + 32 >> 6) * 31 >> 6; }
    }
}

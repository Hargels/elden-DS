package dev.nxnative.android;

/** BC7 blocks to pixels (the format's public specification), and the console's block-linear order to rows of blocks */
final class ThorBc7 {
    private ThorBc7() {}

    // mode: subsets, partition bits, rotation bits, index selection bits, colour bits, alpha bits, endpoint p-bits, shared p-bits, index bits, second index bits
    private static final int[][] M = {{3, 4, 0, 0, 4, 0, 1, 0, 3, 0}, {2, 6, 0, 0, 6, 0, 0, 1, 3, 0}, {3, 6, 0, 0, 5, 0, 0, 0, 2, 0}, {2, 6, 0, 0, 7, 0, 1, 0, 2, 0},
            {1, 0, 2, 1, 5, 6, 0, 0, 2, 3}, {1, 0, 2, 0, 7, 8, 0, 0, 2, 2}, {1, 0, 0, 0, 7, 7, 1, 0, 4, 0}, {2, 6, 0, 0, 5, 5, 1, 0, 2, 0}};
    private static final int[][] W = {null, null, {0, 21, 43, 64}, {0, 9, 18, 27, 37, 46, 55, 64}, {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64}};
    private static final int[] P2 = {0xCCCC, 0x8888, 0xEEEE, 0xECC8, 0xC880, 0xFEEC, 0xFEC8, 0xEC80, 0xC800, 0xFFEC, 0xFE80, 0xE800, 0xFFE8, 0xFF00, 0xFFF0, 0xF000,
            0xF710, 0x008E, 0x7100, 0x08CE, 0x008C, 0x7310, 0x3100, 0x8CCE, 0x088C, 0x3110, 0x6666, 0x366C, 0x17E8, 0x0FF0, 0x718E, 0x399C,
            0xAAAA, 0xF0F0, 0x5A5A, 0x33CC, 0x3C3C, 0x55AA, 0x9696, 0xA55A, 0x73CE, 0x13C8, 0x324C, 0x3BDC, 0x6996, 0xC33C, 0x9966, 0x0660,
            0x0272, 0x04E4, 0x4E40, 0x2720, 0xC936, 0x936C, 0x39C6, 0x639C, 0x9336, 0x9CC6, 0x817E, 0xE718, 0xCCF0, 0x0FCC, 0x7744, 0xEE22};
    private static final String[] P3 = {"0011001102212222", "0001001122112221", "0000200122112211", "0222002200110111", "0000000011221122", "0011001100220022", "0022002211111111", "0011001122112211",
            "0000000011112222", "0000111111112222", "0000111122222222", "0012001200120012", "0112011201120112", "0122012201220122", "0011011211221222", "0011200122002220",
            "0001001101121122", "0111001120012200", "0000112211221122", "0022002200221111", "0111011102220222", "0001000122212221", "0000001101220122", "0000110022102210",
            "0122012200110000", "0012001211222222", "0110122112210110", "0000011012211221", "0022110211020022", "0110011020022222", "0011012201220011", "0000200022112221",
            "0000000211221222", "0222002200120011", "0011001200220222", "0120012001200120", "0000111122220000", "0120120120120120", "0120201212010120", "0011220011220011",
            "0011112222000011", "0101010122222222", "0000000021212121", "0022112200221122", "0022001100220011", "0220122102201221", "0101222222220101", "0000212121212121",
            "0101010101012222", "0222011102220111", "0002111200021112", "0000211221122112", "0222011101110222", "0002111211120002", "0110011001102222", "0000000021122112",
            "0110011022222222", "0022001100110022", "0022112211220022", "0000000000002112", "0002000100020001", "0222122202221222", "0101222222222222", "0111201122012220"};
    private static final int[] A2 = {15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
            15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6, 6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15};
    private static final int[] A3A = {3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3, 3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
            8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15, 3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3};
    private static final int[] A3B = {15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8, 15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
            15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8, 15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8};

    /** Reads bits of one block, lowest first */
    private static final class Bits {
        long lo, hi; int at;
        int get(int n) {
            if (n == 0) return 0;
            long v = at >= 64 ? hi >>> at - 64 : at == 0 ? lo : lo >>> at | hi << 64 - at;
            at += n;
            return (int) (v & (1L << n) - 1);
        }
    }

    private static long i64(byte[] b, int o) { long v = 0; for (int i = 7; i >= 0; i--) v = v << 8 | b[o + i] & 255; return v; }

    /** One block at o into 16 ARGB pixels at out[to], a row every pitch. False for a block of no mode */
    static boolean block(byte[] b, int o, int[] out, int to, int pitch) {
        Bits r = new Bits(); r.lo = i64(b, o); r.hi = i64(b, o + 8);
        int mode = 0;
        while (mode < 8 && r.get(1) == 0) mode++;
        if (mode == 8) { for (int i = 0; i < 16; i++) out[to + (i >> 2) * pitch + (i & 3)] = 0; return false; }
        int[] m = M[mode];
        int sets = m[0], part = r.get(m[1]), rot = r.get(m[2]), sel = r.get(m[3]), n = 2 * sets;
        int[][] e = new int[n][4];
        for (int k = 0; k < 3; k++) for (int i = 0; i < n; i++) e[i][k] = r.get(m[4]);
        if (m[5] > 0) for (int i = 0; i < n; i++) e[i][3] = r.get(m[5]);
        int cb = m[4], ab = m[5];
        if (m[6] + m[7] > 0) {
            for (int i = 0; i < n; i++) {
                int p = m[6] > 0 || (i & 1) == 0 ? r.get(1) : e[i - 1][0] & 1;
                for (int k = 0; k < (ab > 0 ? 4 : 3); k++) e[i][k] = e[i][k] << 1 | p;
            }
            cb++; if (ab > 0) ab++;
        }
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) { int v = e[i][k] << 8 - cb; e[i][k] = v | v >> cb; }
            if (ab > 0) { int v = e[i][3] << 8 - ab; e[i][3] = v | v >> ab; } else e[i][3] = 255;
        }
        int[] set = new int[16];
        for (int i = 0; i < 16; i++) set[i] = sets == 1 ? 0 : sets == 2 ? P2[part] >> i & 1 : P3[part].charAt(i) - '0';
        int a1 = sets == 2 ? A2[part] : sets == 3 ? A3A[part] : -1, a2 = sets == 3 ? A3B[part] : -1;
        int[] c = new int[16], a = new int[16];
        for (int i = 0; i < 16; i++) c[i] = r.get(m[8] - (i == 0 || i == a1 || i == a2 ? 1 : 0));
        if (m[9] > 0) for (int i = 0; i < 16; i++) a[i] = r.get(m[9] - (i == 0 ? 1 : 0));
        int[] wc = W[m[8]], wa = m[9] > 0 ? W[m[9]] : wc;
        for (int i = 0; i < 16; i++) {
            int[] p = e[2 * set[i]], q = e[2 * set[i] + 1];
            int x = wc[c[i]], y = m[9] > 0 ? wa[a[i]] : x;
            if (sel == 1) { int t = x; x = y; y = t; }
            int R = p[0] * (64 - x) + q[0] * x + 32 >> 6, G = p[1] * (64 - x) + q[1] * x + 32 >> 6, B = p[2] * (64 - x) + q[2] * x + 32 >> 6, A = p[3] * (64 - y) + q[3] * y + 32 >> 6;
            if (rot == 1) { int t = A; A = R; R = t; } else if (rot == 2) { int t = A; A = G; G = t; } else if (rot == 3) { int t = A; A = B; B = t; }
            out[to + (i >> 2) * pitch + (i & 3)] = A << 24 | R << 16 | G << 8 | B;
        }
        return true;
    }

    /** Where block (bx, by) of a picture side blocks wide starts. order: 0 rows, else 1 + the block height's power of two, plus 16 for the Switch 2's order inside a GOB */
    static int at(int bx, int by, int side, int order) {
        if (order == 0) return (by * side + bx) * 16;
        int th = (order & 15) - 1, x = bx * 16, gobs = Math.max(1, side * 16 / 64), high = 8 << th;
        int in = (order & 16) != 0 ? x % 64 / 32 * 256 + by % 8 / 4 * 128 + x % 32 / 16 * 64 + by % 4 / 2 * 32 + by % 2 * 16 : x % 64 / 32 * 256 + by % 8 / 2 * 64 + x % 32 / 16 * 32 + by % 2 * 16;
        return by / high * gobs * (512 << th) + x / 64 * (512 << th) + by % high / 8 * 512 + in;
    }

    /** A picture of size x size pixels from data[off..]; null when a block lies outside */
    static int[] picture(byte[] data, int off, int size, int order) {
        int side = size / 4;
        int[] out = new int[size * size];
        for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
            int o = off + at(x, y, side, order);
            if (o + 16 > data.length) return null;
            block(data, o, out, y * 4 * size + x * 4, size);
        }
        return out;
    }

    /** How badly neighbouring blocks fit together: the lowest is the right order */
    static long seams(int[] p, int size) {
        long n = 0;
        for (int y = 0; y < size; y++) for (int x = 4; x < size; x += 4) { n += diff(p[y * size + x], p[y * size + x - 1]); n += diff(p[x * size + y], p[(x - 1) * size + y]); }
        return n;
    }
    private static int diff(int a, int b) { return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)); }
}

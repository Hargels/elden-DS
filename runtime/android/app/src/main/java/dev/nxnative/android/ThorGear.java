package dev.nxnative.android;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * What the player has in hand: weapons, spells, quick items, and which of them is chosen. Choosing another spell or item writes that one number, the same one the game changes when
 * the arrows are pressed (as PC mods do); nothing else in the game is ever written, and only after the structures round it were recognized again. The layout is the PC game's as the
 * eldenring crate documents it (MIT or Apache-2.0), held against the quick items, which are already found here, and used only when all fits. One thread per object.
 */
final class ThorGear {
    static final int SPELL = 0, LEFT = 1, RIGHT = 2, ITEM = 3, UNARMED = 110000;
    static final class Now {
        final int[] spells = new int[14], items = new int[10], weapons = new int[6];   // weapons: left and right by turns
        final int[] at = {-1, -1, -1, -1};   // which is chosen of each box; -1 not known
        int[] of(int box) { return box == SPELL ? spells : box == ITEM ? items : new int[] {weapons[box - 1], weapons[box + 1], weapons[box + 3]}; }
        /** What the box shows; 0 nothing */
        int id(int box) { int[] v = of(box); return at[box] >= 0 && at[box] < v.length ? v[at[box]] : 0; }
        @Override public boolean equals(Object o) { return o instanceof Now && java.util.Arrays.equals(spells, ((Now) o).spells) && java.util.Arrays.equals(items, ((Now) o).items) && java.util.Arrays.equals(weapons, ((Now) o).weapons) && java.util.Arrays.equals(at, ((Now) o).at); }
        @Override public int hashCode() { return java.util.Arrays.hashCode(at); }
        /** The places in a box that hold something, the chosen one always among them */
        int[] full(int box) {
            int[] v = of(box); int n = 0, k = 0;
            for (int i = 0; i < v.length; i++) if (holds(box, v[i]) || i == at[box]) n++;
            int[] o = new int[n]; for (int i = 0; i < v.length; i++) if (holds(box, v[i]) || i == at[box]) o[k++] = i;
            return o;
        }
        static boolean holds(int box, int id) { return id > 0 && !((box == LEFT || box == RIGHT) && id == UNARMED); }
    }

    private static final long GAME = 0x4617DE8L;
    private static final int FROM = 0x280, LEN = 0x800;   // of the player's data
    private final String path; private RandomAccessFile mem; long base;
    private int quick = -1, magic = -1, hands = -1;   // in the player's data: the quick items' handles, the pointer to the spells, the way the weapons are held
    String problem = "";

    ThorGear(String path) { this.path = path; }

    private byte[] read(long at, int n) throws IOException { if (mem == null) mem = new RandomAccessFile(path, "r"); byte[] b = new byte[n]; mem.seek(at); mem.readFully(b); return b; }
    private static int i32(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
    private static long i64(byte[] b, int o) { return (i32(b, o) & 0xFFFFFFFFL | (long) i32(b, o + 4) << 32) & 0x00FFFFFFFFFFFFFFL; }
    private long pointer(long a) throws IOException { long p = i64(read(a, 8), 0); if (p < 0x10000 || p >= 1L << 48 || (p & 7) != 0) throw new IOException("no object"); return p; }

    /** Ten {handle, place}: each handle names the item the list of quick items has there; the chosen one follows after the pouch, a rune and two pointers */
    private static int items(byte[] b, int o, int[] slots) {
        if (o < 0 || o + 0x9C > b.length) return -1;
        int n = 0, odd = 0;
        for (int i = 0; i < 16; i++) { int h = i32(b, o + 8 * i); if (slots[i] != 0) { if (h >>> 28 != 0xB || (h & 0x0FFFFFFF) != slots[i]) return -1; n++; } else if (h >>> 28 == 0xB) return -1; else if (h != 0 && h != -1) odd++; }
        int at = i32(b, o + 0x98);
        return n > (odd == 0 ? 0 : 1) && at >= -1 && at < 10 ? n : -1;
    }
    private static boolean spell(int v) { return v == -1 || v == 0 || v >= 1000 && v < 100000000; }
    /** The spells' object points back at the equipment it belongs to, which lies in the player's data */
    private static boolean spells(byte[] m, long g) {
        long back = i64(m, 8); if (back < g || back > g + 0x600) return false;
        for (int i = 0; i < 14; i++) if (!spell(i32(m, 0x10 + 8 * i))) return false;
        int at = i32(m, 0x80); return at >= -1 && at < 14;
    }
    private static boolean weapon(int v) { return v == 0 || v == -1 || v >= 100000 && v < 90000000 && v % 100 <= 25; }
    /**
     * How the hands hold, which weapon each has, four for arrows; then 22 handles and the 22 numbers of what is worn: the weapons the list has too. Without a list, weapons and
     * armour that look like some
     */
    private static boolean hands(byte[] b, int o, int[] w) {
        if (o < 0 || o + 0x74 + 88 > b.length) return false;
        if (i32(b, o) < 0 || i32(b, o) > 3) return false;
        for (int i = 1; i <= 6; i++) { int v = i32(b, o + 4 * i); if (v < 0 || v > 2) return false; }
        int real = 0;
        for (int i = 0; i < 6; i++) { int v = i32(b, o + 0x74 + 4 * i); if (w != null ? v != w[i] : !weapon(v)) return false; if (v >= 100000) real++; }
        if (w != null) return true;
        for (int i = 12; i < 16; i++) { int v = i32(b, o + 0x74 + 4 * i); if (v != 0 && v != -1 && (v < 10000 || v > 90000000)) return false; if (v >= 10000) real++; }
        return real >= 6;
    }

    /** slots: the ten quick items and six in the pouch as ThorData reads them, list: where, in the player's data. Null while nothing fits */
    Now now(int[] slots, int list) {
        if (base == 0 || slots == null || list < 0x58) return null;
        try {
            long g = pointer(pointer(base + GAME) + 8);
            Now n = new Now(); StringBuilder no = new StringBuilder();
            byte[] w = read(g + list - 0x58, 24); int[] raw = new int[6]; int real = 0;
            for (int i = 0; i < 6; i++) { raw[i] = i32(w, 4 * i); if (raw[i] >= 100000) real++; if (!weapon(raw[i])) real = -10; }
            if (real <= 0) raw = null;   // not the weapons: they are looked for by their shape alone
            System.arraycopy(slots, 0, n.items, 0, 10);
            byte[] b = read(g + FROM, LEN);
            if (items(b, quick - FROM, slots) < 0) quick = seek(b, slots, null, list - 0x110);
            if (quick >= 0) n.at[ITEM] = i32(b, quick - FROM + 0x98); else no.append(" items");
            if (!hands(b, hands - FROM, raw)) hands = seek(b, null, raw, list - 0x32C);
            if (hands < 0 && raw != null) hands = seek(b, null, null, list - 0x32C);
            if (hands >= 0) { n.at[LEFT] = i32(b, hands - FROM + 4); n.at[RIGHT] = i32(b, hands - FROM + 8); for (int i = 0; i < 6; i++) n.weapons[i] = Math.max(0, i32(b, hands - FROM + 0x74 + 4 * i)); }
            else { no.append(raw == null ? " weapons" : " hands"); if (raw != null) for (int i = 0; i < 6; i++) n.weapons[i] = Math.max(0, raw[i]); }
            byte[] m = magic(b, g, list - 0x120);
            if (m != null) { for (int i = 0; i < 14; i++) n.spells[i] = Math.max(0, i32(m, 0x10 + 8 * i)); n.at[SPELL] = i32(m, 0x80); } else no.append(" spells");
            problem = no.toString();
            return n;
        } catch (IOException | RuntimeException e) { problem = " " + e; return null; }
    }
    /** For a next version, when something was not found: the words round it. Numbers of the game's own, nothing of the player's name or save */
    String report(int[] slots, int list) {
        StringBuilder s = new StringBuilder(where() + "\nlist +" + Integer.toHexString(list) + "  slots " + java.util.Arrays.toString(slots) + "\n");
        try {
            long g = pointer(pointer(base + GAME) + 8); byte[] b = read(g + FROM, LEN);
            for (int o = 0; o < LEN; o += 32) { s.append(String.format(Locale.ROOT, "+%03x", o + FROM)); for (int k = 0; k < 32; k += 4) s.append(String.format(Locale.ROOT, " %08x", i32(b, o + k))); s.append('\n'); }
            for (int o = 0; o + 8 <= LEN; o += 8) {
                long p = i64(b, o); if (p < 0x10000 || p >= 1L << 48 || (p & 7) != 0) continue;
                try { byte[] m = read(p, 0x90); long back = i64(m, 8); if (back < g - 0x1000 || back > g + 0x1000) continue; s.append(String.format(Locale.ROOT, "object of +%03x, back to player %+d\n", o + FROM, back - g)); for (int k = 0; k < 0x90; k += 4) s.append(String.format(Locale.ROOT, " %08x", i32(m, k))); s.append('\n'); } catch (IOException e) { /* no object */ }
            }
        } catch (IOException | RuntimeException e) { s.append(e); }
        return s.toString();
    }
    private static int seek(byte[] b, int[] slots, int[] w, int likely) {
        for (int k = -1; k * 4 < LEN; k++) { int o = k < 0 ? likely - FROM : k * 4; if (slots != null ? items(b, o, slots) > 0 : hands(b, o, w)) return o + FROM; }
        return -1;
    }
    private byte[] magic(byte[] b, long g, int likely) {
        if (magic >= 0) { byte[] m = magicAt(b, g, magic); if (m != null) return m; }
        magic = -1;
        for (int k = -1; k * 8 + 8 <= LEN; k++) { int o = k < 0 ? likely : k * 8 + FROM; byte[] m = magicAt(b, g, o); if (m != null) { magic = o; return m; } }
        return null;
    }
    private byte[] magicAt(byte[] b, long g, int o) {
        if (o < FROM || o + 8 > FROM + LEN) return null;
        long p = i64(b, o - FROM); if (p < 0x10000 || p >= 1L << 48 || (p & 7) != 0) return null;
        try { byte[] m = read(p, 0x88); return spells(m, g) ? m : null; } catch (IOException e) { return null; }
    }

    /** Makes another spell or quick item the chosen one. False, and nothing written, unless everything is where it should be and the place holds something */
    boolean choose(int box, int place, int[] slots, int list) {
        if (box != SPELL && box != ITEM) return false;
        Now n = now(slots, list);
        if (n == null || n.at[box] < -1 || place < 0 || place >= n.of(box).length || !Now.holds(box, n.of(box)[place])) return false;
        try {
            long g = pointer(pointer(base + GAME) + 8);
            if (box == ITEM ? quick < 0 : magic < 0) return false;
            long at = box == ITEM ? g + quick + 0x98 : pointer(g + magic) + 0x80;
            if (i32(read(at, 4), 0) != n.at[box]) return false;   // changed meanwhile
            write(at, place);
            return i32(read(at, 4), 0) == place;
        } catch (IOException | RuntimeException e) { problem = " " + e; return false; }
    }
    static native int poke(long at, int value);
    private void write(long at, int value) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(path, "rw")) { f.seek(at); f.write(new byte[] {(byte) value, (byte) (value >> 8), (byte) (value >> 16), (byte) (value >> 24)}); }
        catch (IOException e) {   // where the system keeps that file for reading only: the call made for it
            try { int k = poke(at, value); if (k != 4) throw new IOException(e.getMessage() + "; poke " + k); } catch (UnsatisfiedLinkError x) { throw e; }
        }
    }
    void close() { if (mem != null) try { mem.close(); } catch (IOException e) { /* gone anyway */ } mem = null; }
    String where() { return String.format(Locale.ROOT, "items +%#x, spells +%#x, hands +%#x%s", quick, magic, hands, problem.isEmpty() ? "" : "; not found:" + problem); }
}

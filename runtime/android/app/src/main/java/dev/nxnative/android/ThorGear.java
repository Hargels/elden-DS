package dev.nxnative.android;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * What the player has in hand: weapons, spells, quick items, and which of them is chosen. Choosing another spell or item writes that one number, the same one the game changes when
 * the arrows are pressed (as PC mods do); nothing else in the game is ever written, and only after the structures round it were recognized again. The layout is the PC game's as the
 * eldenring crate documents it (MIT or Apache-2.0), held against the quick items, which are already found here, and used only when all fits. One thread per object.
 */
class ThorGear {
    static final int SPELL = 0, LEFT = 1, RIGHT = 2, ITEM = 3, UNARMED = 110000;
    static final class Now {
        final int[] spells = new int[14], items = new int[10], weapons = new int[6];   // weapons: left and right by turns
        final int[] at = {-1, -1, -1, -1};   // which is chosen of each box; -1 not known
        boolean sure;   // of the item
        boolean noHorse, noSpirits, noGrace;   // what the game would refuse here
        /** Whether the game would refuse this item now */
        boolean refused(int id) { return noHorse && (id == 130 || id == 181) || noSpirits && spirits(id) || noGrace && id == 115; }
        int[] of(int box) { return box == SPELL ? spells : box == ITEM ? items : new int[] {weapons[box - 1], weapons[box + 1], weapons[box + 3]}; }
        /** What the box shows; 0 nothing */
        int id(int box) { int[] v = of(box); return at[box] >= 0 && at[box] < v.length ? v[at[box]] : 0; }
        @Override public boolean equals(Object o) { return o instanceof Now && java.util.Arrays.equals(spells, ((Now) o).spells) && java.util.Arrays.equals(items, ((Now) o).items) && java.util.Arrays.equals(weapons, ((Now) o).weapons) && java.util.Arrays.equals(at, ((Now) o).at) && sure == ((Now) o).sure && noHorse == ((Now) o).noHorse && noSpirits == ((Now) o).noSpirits && noGrace == ((Now) o).noGrace; }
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
    private int magic = -1, hands = -1;   // in the player's data: the pointer to the spells, the way the weapons are held
    /** Where the chosen quick item's place is: in the player's data, or in an object it points to from pick; learned: known only from how it changed */
    volatile int pick = -1, spot = -1, plus; volatile boolean learned;   // plus: what its first place is called there, 0 as a rule
    String problem = "";

    ThorGear(String path) { this.path = path; }

    private byte[] read(long at, int n) throws IOException { if (mem == null) mem = new RandomAccessFile(path, "r"); byte[] b = new byte[n]; mem.seek(at); mem.readFully(b); return b; }
    private static int i32(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
    private static long i64(byte[] b, int o) { return (i32(b, o) & 0xFFFFFFFFL | (long) i32(b, o + 4) << 32) & 0x00FFFFFFFFFFFFFFL; }
    private long pointer(long a) throws IOException { long p = i64(read(a, 8), 0); if (p < 0x10000 || p >= 1L << 48 || (p & 7) != 0) throw new IOException("no object"); return p; }

    /** The same item, or the same flask full and empty or of another upgrade */
    static boolean same(int a, int b) { return a == b || flask(a) > 0 && flask(a) == flask(b); }
    private static int flask(int v) { return v >= 1000 && v <= 1025 ? 1 : v >= 1050 && v <= 1075 ? 2 : v == 250 || v == 251 ? 3 : 0; }
    /** Ten {handle, place}, then the pouch, a rune and two pointers: each handle names the item the list of quick items has there. The chosen one's place follows; -2 when it is not that */
    private static int items(byte[] b, int o, int[] slots) {
        if (o < 0 || o + 0x9C > b.length) return -2;
        int n = 0, off = 0;
        for (int i = 0; i < 10; i++) if (slots[i] != 0) { int h = i32(b, o + 8 * i); if (h >>> 28 == 0 || !same(h & 0x0FFFFFFF, slots[i])) off++; else n++; }
        if (off > 0 && (n < 2 || off > n)) return -2;   // some kinds of items may have handles of another kind
        int at = i32(b, o + 0x98);
        return n > 0 && at >= -1 && at < 10 && (at < 0 || slots[at] != 0) ? at : -2;
    }
    private long where(long g) throws IOException { return pick < 0 ? g + spot : pointer(g + pick) + spot; }
    /** The place of the chosen quick item, -2 when not known */
    private int chosen(byte[] b, long g, int[] slots, int list) throws IOException {
        if (learned) { int o = list - 0x110 - FROM, v = items(b, o, slots); if (v > -2) { pick = -1; plus = 0; spot = o + FROM + 0x98; learned = false; return v; } }   // where it belongs: better than what was learned
        try { return placed(b, g, slots, list); } catch (IOException e) { if (spot < 0) throw e; spot = -1; learned = false; return placed(b, g, slots, list); }   // what it lay in is gone
    }
    private int placed(byte[] b, long g, int[] slots, int list) throws IOException {
        if (spot >= 0) {
            int v = i32(read(where(g), 4), 0) - plus;
            if (v >= -1 && v < 10 && (v < 0 || slots[v] != 0)) {
                if (learned) return v;
                int o = spot - 0x98; byte[] m = pick < 0 ? b : read(pointer(g + pick), 0x180);
                if (items(m, pick < 0 ? o - FROM : o, slots) == v) return v;
            } else if (learned) return -2;   // between two items for a moment
            if (!learned) spot = -1;
        }
        for (int k = -1; k * 4 < LEN; k++) { int o = k < 0 ? list - 0x110 - FROM : k * 4, v = items(b, o, slots); if (v > -2) { pick = -1; plus = 0; spot = o + FROM + 0x98; return v; } }
        for (int p = 0; p + 8 <= LEN; p += 8) {
            long at = i64(b, p); if (at < 0x10000 || at >= 1L << 48 || (at & 7) != 0) continue;
            byte[] m; try { m = read(at, 0x180); } catch (IOException e) { continue; }
            for (int o = 0; o + 0x9C <= m.length; o += 4) { int v = items(m, o, slots); if (v > -2) { pick = p + FROM; plus = 0; spot = o + 0x98; return v; } }
        }
        return -2;
    }

    // ---- by trying: "next item" is pressed a few times, and the one number that went through the filled places in their order, and stood still between the presses, is the choice ----

    private static final int WIDE = 0x1400, NEAR = 0x200;
    private int[] from; private long[] object; private int[][] shots; private boolean[] out; private int taken; String[] seen;
    /** Before the first press that counts */
    boolean begin(int[] slots) {
        from = null; taken = 0; seen = null; int n = 0; for (int i = 0; i < 10; i++) if (slots[i] != 0) n++;
        if (n < 2) return false;   // one alone never moves
        try {
            long g = pointer(pointer(base + GAME) + 8); byte[] b = read(g, WIDE); java.util.ArrayList<Integer> p = new java.util.ArrayList<>(); p.add(-1);
            for (int o = 0; o + 8 <= WIDE && p.size() < 240; o += 8) { long at = i64(b, o); if (at >= 0x10000 && at < 1L << 48 && (at & 7) == 0) p.add(o); }
            from = new int[p.size()]; object = new long[from.length]; for (int k = 0; k < from.length; k++) { from[k] = p.get(k); if (k > 0) object[k] = i64(b, from[k]); }
            shots = new int[6][]; out = new boolean[WIDE / 4 + from.length * NEAR / 4]; shots[taken++] = shot();
            return true;
        } catch (IOException | RuntimeException e) { problem = " " + e; from = null; return false; }
    }
    private int[] shot() throws IOException {
        long g = pointer(pointer(base + GAME) + 8); byte[] b = read(g, WIDE); int[] v = new int[out.length];
        for (int k = 0, w = 0; k < from.length; k++) {
            byte[] m = b; int len = WIDE;
            if (k > 0) { len = NEAR; if (i64(b, from[k]) != object[k]) m = null; else try { m = read(object[k], NEAR); } catch (IOException e) { m = null; } }
            for (int o = 0; o < len; o += 4, w++) if (m == null) out[w] = true; else v[w] = i32(m, o);
        }
        return v;
    }
    /** After a press, or (pressed false) a while later without one: what moved then is out */
    boolean look(boolean pressed) {
        if (from == null) return false;
        try {
            int[] v = shot();
            if (pressed) { if (taken < shots.length) shots[taken++] = v; } else { int[] w = shots[taken - 1]; for (int i = 0; i < v.length; i++) if (v[i] != w[i]) out[i] = true; }
            return true;
        } catch (IOException | RuntimeException e) { problem = " " + e; from = null; return false; }
    }
    /** What is left after the presses. Several may be copies of the choice; the one nearest the player's data is used */
    boolean end(int[] slots) {
        if (from == null || taken < 5) { from = null; return false; }
        int n = 0; int[] full = new int[10]; for (int i = 0; i < 10; i++) if (slots[i] != 0) full[n++] = i;
        int src = -1, off = -1, add = 0; java.util.ArrayList<String> odd = new java.util.ArrayList<>();
        for (int k = 0, w = 0; k < from.length; k++) for (int o = 0; o < (k == 0 ? WIDE : NEAR); o += 4, w++) {
            if (out[w] || shots[0][w] == shots[1][w] && shots[1][w] == shots[2][w]) continue;
            int hit = -1, base0 = 0;
            for (int s = 0; s < n && hit < 0; s++) {
                int a = shots[0][w] - full[s]; if (a < 0 || a > 100) continue;   // what the first place would be called
                boolean ok = true; for (int t = 1; t < taken && ok; t++) ok = shots[t][w] - a == full[(s + t) % n];
                if (ok) { hit = s; base0 = a; }
            }
            if (hit >= 0 && (off < 0 || base0 == 0 && add != 0)) { src = from[k]; off = o; add = base0; }   // the first; one counted from 0 before one that is not
            int moved = 0; for (int t = 1; t < taken; t++) if (shots[t][w] != shots[t - 1][w]) moved++;
            if (moved >= taken - 2 && odd.size() < 9) { StringBuilder q = new StringBuilder((from[k] < 0 ? "" : Integer.toHexString(from[k]) + ">") + Integer.toHexString(o)); for (int t = 0; t < taken; t++) q.append(' ').append(Integer.toHexString(shots[t][w])); odd.add(q.toString()); }
        }
        from = null; shots = null; out = null;
        if (off < 0) { odd.add(0, "moved with the presses: " + odd.size()); seen = odd.toArray(new String[0]); return false; }
        pick = src; spot = off; plus = add; learned = true; return true;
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
            int c = chosen(b, g, slots, list); boolean any = false; for (int i = 0; i < 10; i++) any |= slots[i] != 0;
            if (c > -2) n.at[ITEM] = c; else if (any) no.append(" items");
            n.sure = c > -2;
            if (!hands(b, hands - FROM, raw)) hands = seek(b, raw, list - 0x32C);
            if (hands < 0 && raw != null) hands = seek(b, null, list - 0x32C);
            if (hands >= 0) { n.at[LEFT] = i32(b, hands - FROM + 4); n.at[RIGHT] = i32(b, hands - FROM + 8); for (int i = 0; i < 6; i++) n.weapons[i] = Math.max(0, i32(b, hands - FROM + 0x74 + 4 * i)); }
            else { no.append(raw == null ? " weapons" : " hands"); if (raw != null) for (int i = 0; i < 6; i++) n.weapons[i] = Math.max(0, raw[i]); }
            byte[] m = magic(b, g, list - 0x120);
            if (m != null) { for (int i = 0; i < 14; i++) n.spells[i] = Math.max(0, i32(m, 0x10 + 8 * i)); n.at[SPELL] = i32(m, 0x80); } else no.append(" spells");
            problem = no.toString();
            try { limits(n); } catch (IOException | RuntimeException e) { effects = -1; }   // nothing is grey then
            return n;
        } catch (IOException | RuntimeException e) { problem = " " + e; return null; }
    }
    /** A few words of it for the settings page, to be photographed when something is not found */
    String[] brief(int[] slots, int list) {
        String[] o = new String[7]; java.util.Arrays.fill(o, "");
        try {
            StringBuilder s = new StringBuilder("list " + Integer.toHexString(list) + ":"); for (int i = 0; i < 16; i++) s.append(' ').append(slots[i]); o[0] = s.toString();
            long g = pointer(pointer(base + GAME) + 8); byte[] b = read(g + list - 0x128, 0xC0);
            for (int l = 0; l < 6; l++) { s = new StringBuilder(Integer.toHexString(list - 0x128 + l * 32)); for (int k = 0; k < 32; k += 4) s.append(' ').append(Integer.toHexString(i32(b, l * 32 + k))); o[l + 1] = s.toString(); }
        } catch (IOException | RuntimeException e) { o[1] = "" + e; }
        return o;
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
    // ---- what cannot be used here: read from the player and the world, by the game's own marks ----

    static boolean spirits(int id) { return id >= 200000 && id < 264000 || id >= 2200000 && id < 2300000; }
    private static final long WORLD = 0x4623660L; private static final int PLAYER = 0x1EB90;
    private int effects = -1, next = 0x30, buddies = -1;
    /** The effects on the player, in a list that names its owner; one of them (190) stops the whistle, one (4280) the memory of grace. And whether a summoning place is near */
    private void limits(Now n) throws IOException {
        long world = pointer(base + WORLD), me = pointer(world + PLAYER);
        if (effects < 0) {
            byte[] b = read(me + 0x100, 0x200);
            for (int k = -1; k * 8 + 8 <= b.length && effects < 0; k++) { int o = k < 0 ? 0x78 : k * 8; long s = i64(b, o); if (!object(s)) continue; for (int nx : new int[] {0x30, 0x28, 0x38, 0x20, 0x40, 0x48}) { next = nx; java.util.HashSet<Integer> l = list(s, me); if (l != null && l.size() > 1) { effects = o + 0x100; break; } } }
        }
        if (effects >= 0) {
            java.util.HashSet<Integer> on = list(pointer(me + effects), me);
            if (on == null) effects = -1; else { n.noHorse = on.contains(190); n.noGrace = on.contains(4280); }
        }
        if (buddies >= 0 || (looks++ & 15) == 0) try { ashes(n, world); } catch (IOException | RuntimeException e) { buddies = -1; spirits = "spirits: " + e; }
    }
    private void ashes(Now n, long world) throws IOException {
        {
            byte[] m = buddies < 0 ? null : manager(pointer(world + buddies), world);
            if (m == null) {
                buddies = -1; int from = PLAYER - 0x800; byte[] b = read(world + from, 0x1000);
                for (int k = -1; k * 8 + 8 <= b.length && m == null; k++) { int o = k < 0 ? PLAYER + 0x30 - from : k * 8; m = manager(i64(b, o), world); if (m != null) buddies = from + o; }
                if (m == null) { StringBuilder s = new StringBuilder("spirits not found"); for (int o = PLAYER + 8 - from; o < PLAYER + 0x70 - from; o += 8) { long p = i64(b, o); if (!object(p) || p > world && p < world + 0x20000) continue; try { byte[] q = read(p, 0x60); s.append("\n").append(Integer.toHexString(from + o)).append(':'); for (int i = 0; i < 0x60; i += 4) s.append(' ').append(Integer.toHexString(i32(q, i))); } catch (IOException e) { /* the next */ } } spirits = s.toString(); }
            }
            if (m != null) {
                int stone = i32(m, own + 8); boolean out = m[marks] == 1;
                n.noSpirits = stone == 0 || stone == -1 || out;   // at no summoning place, or some are out already
                spirits = "spirits " + Integer.toHexString(buddies) + " " + Integer.toHexString(own) + " " + Integer.toHexString(marks) + ": place " + stone + " " + i32(m, own + 12) + ", marks " + m[marks] + m[marks + 1] + m[marks + 2] + m[marks + 3] + m[marks + 4];
            }
        }
    }
    private int own, marks; String spirits = "";   // in the manager: the pointer to the spirits' own place in the world, the five marks; and all of it in words
    private int looks;
    private static boolean object(long p) { return p >= 0x10000 && p < 1L << 48 && (p & 7) == 0; }
    private java.util.HashSet<Integer> list(long s, long me) {
        if (!object(s)) return null;
        try {
            byte[] h = read(s, 0x18); if (i64(h, 0x10) != me) return null;
            java.util.HashSet<Integer> on = new java.util.HashSet<>(); long e = i64(h, 8), was = 0; int left = 200;
            if (e == 0) return on;
            for (; e != 0 && left-- > 0; ) {
                if (!object(e)) return null;
                byte[] b = read(e, 0x60); int id = i32(b, 8); long row = i64(b, 0); if (id < 0 || id > 200000000 || row < 0x10000 || row >= 1L << 48) return null;
                if (was != 0 && i64(b, next + 8) != was) return null;   // each names the one before
                on.add(id); if (kind(id, row) == 433) on.add(190); was = e; e = i64(b, next);
            }
            return on;
        } catch (IOException e) { return null; }
    }
    private final java.util.HashMap<Integer, Integer> kinds = new java.util.HashMap<>();
    /** What an effect does, by its row in the game's tables: 433 stops the whistle, whatever its number */
    private int kind(int id, long row) { Integer k = kinds.get(id); if (k == null) { try { byte[] b = read(row + 0x156, 2); k = b[0] & 255 | (b[1] & 255) << 8; } catch (IOException e) { k = 0; } if (kinds.size() > 500) kinds.clear(); kinds.put(id, k); } return k; }
    /** Its maps may be of another size here than on the PC: what lies between them is tried with each, and has to fit in full */
    private byte[] manager(long p, long world) {
        if (!object(p) || p > world && p < world + 0x20000) return null;
        try {
            byte[] m = read(p, 0x180);
            for (int c = 0x18; c <= 0x60; c += 8) {
                long set = i64(m, c); if (set <= world || set >= world + PLAYER || m[c - 8] != 0 && m[c - 8] != 1) continue;
                for (int e = 0x10; e <= 0x40; e += 8) {
                    int at = (c + 0x58 + e + 15 & ~15) + 0x14, ids = at + 0x14 + e; boolean fit = ids + 16 <= m.length && at + 5 <= m.length;
                    for (int i = 0; i < 5 && fit; i++) fit = m[at + i] == 0 || m[at + i] == 1;
                    if (!fit) continue;
                    int asked = i32(m, ids), active = i32(m, ids + 4);
                    if ((asked == -1 || asked == 0 || spirits(asked)) && (active == -1 || active == 0 || spirits(active)) && object(i64(m, ids + 8))) { own = c; marks = at; return m; }
                }
            }
            return null;
        } catch (IOException e) { return null; }
    }
    String limitsState() { return (effects >= 0 ? "Torrent" : "") + (effects >= 0 && buddies >= 0 ? " and " : "") + (buddies >= 0 ? "spirits" : ""); }

    private static int seek(byte[] b, int[] w, int likely) {
        for (int k = -1; k * 4 < LEN; k++) { int o = k < 0 ? likely - FROM : k * 4; if (hands(b, o, w)) return o + FROM; }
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
            if (box == ITEM ? !n.sure : magic < 0) return false;
            long at = box == ITEM ? where(g) : pointer(g + magic) + 0x80;
            int add = box == ITEM ? plus : 0; if (i32(read(at, 4), 0) - add != n.at[box]) return false;   // changed meanwhile
            write(at, place + add);
            return i32(read(at, 4), 0) == place + add;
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
    String where() { return String.format(Locale.ROOT, "items %s+%#x%s, spells +%#x, hands +%#x%s", pick < 0 ? "" : String.format(Locale.ROOT, "+%#x>", pick), spot, learned ? " learned" : "", magic, hands, problem.isEmpty() ? "" : "; not found:" + problem); }
}

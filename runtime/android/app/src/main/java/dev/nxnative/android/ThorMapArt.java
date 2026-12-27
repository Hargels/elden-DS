package dev.nxnative.android;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.zip.Inflater;

/**
 * The game's own map, read from the user's copy of the game while it runs: the 256-pixel tiles of menu/71_maptile, for the second screen. Nothing is stored or copied out.
 * The tiles' names, levels and spans, and how a place lies on them, are as EROverlay and Eldenmuni (both MIT) describe the PC game's. One thread uses it.
 */
final class ThorMapArt {
    static final int WORLD = 0, UNDER = 1, SHADOW = 2;
    static final int MAP = 10496;
    /** The two levels used: tiles a side, and metres a tile */
    static final int[] SIDE = {41, 9}, SPAN = {256, 1288};
    private static final int[] LEVEL = {0, 2};

    static native boolean kraken(byte[] src, int off, int len, byte[] dst);

    /** Bytes by position: the file inside the game package */
    interface Data { void read(long at, byte[] b, int n) throws IOException; }

    static final class Tile { int mask, size; long at; }
    private final HashMap<Integer, List<Tile>> tiles = new HashMap<>();
    private Data data;
    private final ThorData.Log log;
    private int order = -1;
    String problem = "";

    ThorMapArt(ThorData.Log log) { this.log = log; }

    static int key(int layer, int level, int x, int y) { return layer << 20 | level << 16 | x << 8 | y; }
    boolean ready() { return data != null && order >= 0; }
    int count() { return tiles.size(); }

    // ---- finding the files ----

    private static final class Found { Nup.Node head, body; }

    void open(File game) {
        try {
            String s = game.getPath(); int cut = s.indexOf(".nup:"); if (cut > 0) game = new File(s.substring(0, cut + 4));
            Nup n = Nup.open(game);
            List<Nup.Pkg> all = new ArrayList<>();
            for (Nup.Pkg p : n.of(Nup.UPDATE)) { int i = 0; while (i < all.size() && all.get(i).version > p.version) i++; all.add(i, p); }
            if (n.base() != null) all.add(n.base());
            Found f = new Found();
            StringBuilder seen = new StringBuilder();
            for (Nup.Pkg p : all) {
                Nup.Node romfs = n.lookup(p, "romfs");
                if (romfs == null) continue;
                for (Nup.Node a : n.children(romfs)) if (a.dir && a.name.equalsIgnoreCase("menu")) find(n, a, "menu/", f, seen, 0);
                if (f.head != null && f.body != null) break;
            }
            if (f.head == null || f.body == null) { log.line("map art: tile files not found; menu holds:" + seen); problem = "The map files were not found in your game copy"; return; }
            log.line("map art: " + f.head.name + " (" + f.head.size + "), " + f.body.name + " (" + f.body.size + ", codec " + f.body.codec + ")");
            if (f.body.codec != 0) { problem = "The map files are packed in a way this version cannot read"; return; }
            final Nup.Source src = Nup.source(game);
            final long at = f.body.extentOffset, size = f.body.size;
            index(dcx(n.read(f.head, -1)), new Data() {
                @Override public void read(long o, byte[] b, int len) throws IOException { if (o < 0 || o + len > size) throw new IOException("outside the tile file"); src.read(at + o, b, 0, len); }
            });
        } catch (IOException | RuntimeException | LinkageError e) { log.line("map art: " + e); problem = "The map could not be read from your game copy"; data = null; }
    }
    private void find(Nup n, Nup.Node dir, String path, Found f, StringBuilder seen, int depth) throws IOException {
        for (Nup.Node c : n.children(dir)) {
            if (seen.length() < 6000) seen.append(' ').append(path).append(c.name).append(c.dir ? "/" : ":" + c.size);
            if (c.dir) { if (depth < 2) find(n, c, path + c.name + "/", f, seen, depth + 1); continue; }
            String s = c.name.toLowerCase(Locale.ROOT);
            if (!s.contains("71_maptile")) continue;
            if (s.contains("tpfbhd") && (f.head == null || c.size > f.head.size)) f.head = c;
            if (s.contains("tpfbdt") && (f.body == null || c.size > f.body.size)) f.body = c;
        }
    }

    // ---- the archive's index ----

    private static int i32(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
    private static int big(byte[] b, int o) { return Integer.reverseBytes(i32(b, o)); }
    private static long i64(byte[] b, int o) { return i32(b, o) & 0xFFFFFFFFL | (long) i32(b, o + 4) << 32; }

    static byte[] dcx(byte[] b) throws IOException {
        if (b.length < 0x4C || b[0] != 'D' || b[1] != 'C' || b[2] != 'X' || b[3] != 0) return b;
        int full = big(b, 0x1C), len = big(b, 0x20);
        String how = new String(b, 0x28, 4, "US-ASCII");
        if (full < 0 || full > 64 << 20 || len < 0 || len > b.length - 0x4C) throw new IOException("a DCX of odd sizes");
        byte[] out = new byte[full];
        if (how.equals("KRAK")) { if (!kraken(b, 0x4C, len, out)) throw new IOException("Kraken data did not unpack"); return out; }
        if (how.equals("ZSTD")) return Zstd.decode(b, 0x4C, len, full);
        if (how.equals("DFLT")) {
            Inflater z = new Inflater();
            try { z.setInput(b, 0x4C, len); int n = 0, k; while (n < full && (k = z.inflate(out, n, full - n)) > 0) n += k; if (n != full) throw new IOException("a short DCX"); return out; }
            catch (java.util.zip.DataFormatException e) { throw new IOException(e); } finally { z.end(); }
        }
        throw new IOException("a DCX of kind " + how);
    }

    /** BHF4: names and where each file lies in the data beside it */
    void index(byte[] h, Data d) throws IOException {
        if (h.length < 0x40 || h[1] != 'H' && h[1] != 'N' || h[3] != '4') throw new IOException("the tile index is " + hex(h, 0, Math.min(32, h.length)));
        int n = i32(h, 0x0C), step = (int) i64(h, 0x20), fmt = h[0x31] & 255;
        boolean wide = h[0x30] != 0;
        if (h[0x0A] != 0) fmt = Integer.reverse(fmt) >>> 24;
        int used = 0;
        for (int i = 0; i < n; i++) {
            int p = 0x40 + i * step + 8;
            Tile t = new Tile();
            t.size = (int) i64(h, p); p += 8;
            if ((fmt & 0x20) != 0) p += 8;
            if ((fmt & 0x10) != 0) { t.at = i64(h, p); p += 8; } else { t.at = i32(h, p) & 0xFFFFFFFFL; p += 4; }
            if ((fmt & 2) != 0) p += 4;
            int o = i32(h, p), e = o;
            StringBuilder s = new StringBuilder();
            while (e < h.length && (h[e] != 0 || wide && h[e + 1] != 0)) { s.append((char) (h[e] & 255)); e += wide ? 2 : 1; }
            if (add(s.toString(), t)) used++;
        }
        log.line("map art: " + used + " of " + n + " files are tiles, " + tiles.size() + " places");
        if (tiles.isEmpty()) { problem = "The map tiles have names this version does not know"; return; }
        settle(d);
    }

    /** ...MENU_MapTile_M00_L0_12_30_0000ffff.tpf.dcx: the map, the level, the column, the row from the bottom, and the map fragments it shows */
    private boolean add(String name, Tile t) {
        int at = name.toLowerCase(Locale.ROOT).lastIndexOf("maptile_m");
        if (at < 0 || t.size <= 0 || t.size > 8 << 20) return false;
        String[] p = name.substring(at + 8).split("[_.]");
        try {
            int layer = p[0].equalsIgnoreCase("M00") ? WORLD : p[0].equalsIgnoreCase("M01") ? UNDER : p[0].equalsIgnoreCase("M10") ? SHADOW : -1, l = Integer.parseInt(p[1].substring(1)), level = l == 0 ? 0 : l == LEVEL[1] ? 1 : -1;
            if (layer < 0 || level < 0) return false;
            int x = Integer.parseInt(p[2]), y = Integer.parseInt(p[3]);
            if (x < 0 || y < 0 || x >= SIDE[level] || y >= SIDE[level]) return false;
            t.mask = (int) Long.parseLong(p[4], 16);
            int k = key(layer, level, x, y);
            List<Tile> v = tiles.get(k);
            if (v == null) tiles.put(k, v = new ArrayList<>());
            v.add(t);
            return true;
        } catch (RuntimeException e) { return false; }
    }

    /** The tile with every fragment, or with none (the bare paper) */
    Tile pick(int key, boolean all) {
        List<Tile> v = tiles.get(key);
        if (v == null) return null;
        Tile best = null;
        for (Tile t : v) if (best == null || (all ? Integer.bitCount(t.mask) > Integer.bitCount(best.mask) : Integer.bitCount(t.mask) < Integer.bitCount(best.mask))) best = t;
        return best;
    }

    // ---- a tile's pixels ----

    private static String hex(byte[] b, int o, int n) { StringBuilder s = new StringBuilder(); for (int i = o; i < o + n && i < b.length; i++) s.append(String.format(Locale.ROOT, "%02x", b[i] & 255)); return s.toString(); }

    private byte[] raw(Data d, Tile t) throws IOException {
        byte[] b = new byte[t.size];
        d.read(t.at, b, t.size);
        b = dcx(b);
        if (b.length < 0x20 || b[0] != 'T' || b[1] != 'P' || b[2] != 'F') throw new IOException("not a TPF: " + hex(b, 0, 32));
        return b;
    }
    /** Where the pixels start, their size a side, and 1 when they are in rows (a DDS) */
    private static int[] where(byte[] b) throws IOException {
        int o = i32(b, 0x10), n = i32(b, 0x14), rows = 0;
        if (o < 0x20 || n <= 0 || o > b.length - n) throw new IOException("a TPF of another layout: " + hex(b, 0, 96));
        if (n > 148 && b[o] == 'D' && b[o + 1] == 'D' && b[o + 2] == 'S') { int head = b[o + 84] == 'D' && b[o + 85] == 'X' ? 148 : 128; o += head; n -= head; rows = 1; }
        int side = 16; while (side * 2 * (side * 2) <= n && side < 1024) side *= 2;
        return new int[] {o, side, rows};
    }

    /** Which order the blocks are kept in: tried on tiles with much on them, the smoothest wins */
    private void settle(Data d) throws IOException {
        int[] orders = {0, 1, 2, 3, 4, 5, 6, 17, 18, 19, 20, 21, 22};
        long[] sum = new long[orders.length];
        int done = 0, blocks = 0, good = 0;
        String head = null;
        for (int y = 24; y >= 14 && done < 6; y -= 2) for (int x = 12; x < 28 && done < 6; x += 5) {
            Tile t = pick(key(WORLD, 0, x, y), true);
            if (t == null) continue;
            byte[] b = raw(d, t); int[] w = where(b);
            if (head == null) { head = hex(b, 0, 64); log.line("map art: a tile unpacks to " + b.length + " bytes, picture " + w[1] + " at " + w[0] + (w[2] == 1 ? " (DDS)" : "") + ": " + head + " | " + hex(b, w[0], 32)); }
            if (w[2] == 1) { order = 0; done = 1; break; }
            for (int i = w[0]; i + 16 <= w[0] + w[1] * w[1]; i += 16) { blocks++; if (b[i] != 0) good++; }
            for (int i = 0; i < orders.length; i++) { int[] p = ThorBc7.picture(b, w[0], w[1], orders[i]); sum[i] += p == null ? 1L << 40 : ThorBc7.seams(p, w[1]); }
            done++;
        }
        if (done == 0) throw new IOException("no tile where the world is");
        if (order < 0) {
            int best = 0, next = -1;
            for (int i = 1; i < orders.length; i++) if (sum[i] < sum[best]) best = i;
            for (int i = 0; i < orders.length; i++) if (i != best && sum[i] != sum[best] && (next < 0 || sum[i] < sum[next])) next = i;
            StringBuilder s = new StringBuilder(); for (int i = 0; i < orders.length; i++) s.append(' ').append(orders[i]).append('=').append(sum[i]);
            log.line("map art: block order " + orders[best] + ", modes " + good + "/" + blocks + ", seams" + s);
            if (good < blocks * 0.98 || next >= 0 && sum[best] > sum[next] * 0.9) { problem = "The map tiles are in a picture format this version does not know"; return; }
            order = orders[best];
        }
        data = d;
    }

    /** A tile's pixels (its size a side = the square root of their number), or null */
    int[] pixels(Tile t) {
        try { byte[] b = raw(data, t); int[] w = where(b); return ThorBc7.picture(b, w[0], w[1], order); }
        catch (IOException | RuntimeException e) { log.line("map art: a tile: " + e); return null; }
    }
}

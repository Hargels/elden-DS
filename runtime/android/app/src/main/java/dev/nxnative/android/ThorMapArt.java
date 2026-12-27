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

    static final class Tile { int mask, size; long at; private Data from; private Hit hit; }
    private final HashMap<Integer, List<Tile>> tiles = new HashMap<>();
    private boolean data;
    private final ThorData.Log log;
    private int order = -1;
    String problem = "";

    ThorMapArt(ThorData.Log log) { this.log = log; }

    static int key(int layer, int level, int x, int y) { return layer << 20 | level << 16 | x << 8 | y; }
    boolean ready() { return data && order >= 0; }
    int count() { return tiles.size(); }

    // ---- finding the files: anything of the map's tiles anywhere in the game, its updates and add-ons, by name ----

    private static final class Hit { Nup nup; File file; Nup.Node node; String path; }
    private final List<Hit> hits = new ArrayList<>();
    private final StringBuilder report = new StringBuilder();
    private int listed;

    /** report: where to write what the game holds when its map is not found (names and sizes only) */
    void open(File game, File out) {
        try { search(game); } catch (IOException | RuntimeException | LinkageError e) { say("map art: " + e); if (problem.isEmpty()) problem = "The map could not be read from your game copy"; data = false; }
        if (ready()) return;
        if (problem.isEmpty()) problem = "The map could not be read from your game copy";
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(out)) { o.write(report.toString().getBytes("UTF-8")); log.line("map art: report in " + out); }
        catch (IOException e) { log.line("map art: no report: " + e); }
    }
    private void say(String s) { log.line(s); report.append(s).append('\n'); }

    private void search(File game) throws IOException {
        String s = game.getPath(); int cut = s.indexOf(".nup:"); if (cut > 0) game = new File(s.substring(0, cut + 4));
        List<File> files = new ArrayList<>(); files.add(game);
        for (Nup n : Nup.companions(game)) files.add(n.file);
        for (File f : files) {
            Nup n = Nup.open(f);
            for (Nup.Pkg p : n.packages) {
                Nup.Node romfs = n.lookup(p, "romfs");
                say("map art: package " + p.selector() + (romfs == null ? ", no files" : ""));
                if (romfs != null) walk(n, f, romfs, "", 0);
            }
        }
        say("map art: " + hits.size() + " files named for map tiles");
        for (int i = 0; i < hits.size() && i < 80; i++) { Hit h = hits.get(i); report.append(h.path).append(' ').append(h.node.size).append(" codec ").append(h.node.codec).append(i < 12 ? " " + start(h) : "").append('\n'); }
        if (hits.isEmpty()) { problem = "The map files were not found in your game copy"; return; }
        boolean packed = false;
        for (Hit h : hits) {
            String l = h.node.name.toLowerCase(Locale.ROOT);
            if (l.contains("msk")) continue;
            Tile t = new Tile();
            if (l.contains("bhd")) {
                String stem = h.path.toLowerCase(Locale.ROOT).replace("bhd", "bdt");
                Hit body = null;
                for (Hit o : hits) if (o.nup == h.nup && o.path.toLowerCase(Locale.ROOT).equals(stem)) body = o;
                if (body == null) { say("map art: " + h.path + " has no data beside it"); continue; }
                if (body.node.codec != 0) { packed = true; say("map art: " + body.path + " is compressed as a whole"); continue; }
                index(dcx(h.nup.read(h.node, -1)), part(body));
            } else if (l.contains("bnd")) {
                if (h.node.codec != 0) { packed = true; say("map art: " + h.path + " is compressed as a whole"); continue; }
                byte[] b = h.nup.read(h.node, 8 << 20);
                if (b.length > 3 && b[0] == 'D') { packed = true; say("map art: " + h.path + " is one DCX"); continue; }
                index(b, part(h));
            } else if (!l.contains("bdt") && h.node.size < 8 << 20) { t.size = (int) h.node.size; t.hit = h; add(h.node.name, t); }
        }
        say("map art: " + tiles.size() + " places on the map");
        if (tiles.isEmpty()) { problem = packed ? "The map files are packed in a way this version cannot read" : "The map tiles have names this version does not know"; return; }
        settle();
    }
    private void walk(Nup n, File f, Nup.Node dir, String path, int depth) throws IOException {
        List<Nup.Node> all = n.children(dir);
        StringBuilder names = new StringBuilder(); int files = 0;
        for (Nup.Node c : all) {
            String at = path + c.name;
            if (c.dir) { if (depth < 7) walk(n, f, c, at + "/", depth + 1); continue; }
            files++;
            boolean menu = path.toLowerCase(Locale.ROOT).startsWith("menu");
            if (files <= (menu ? 400 : depth == 0 ? 60 : 6)) names.append("  ").append(c.name).append(' ').append(c.size);
            if (c.name.toLowerCase(Locale.ROOT).contains("maptile")) { Hit h = new Hit(); h.nup = n; h.file = f; h.node = c; h.path = at; hits.add(h); }
        }
        if (files > 0 && listed++ < 1500) report.append('/').append(path).append(" (").append(files).append(" files)").append(names).append('\n');
    }
    private static String start(Hit h) { try { return hex(h.nup.read(h.node, 64), 0, 64); } catch (IOException | RuntimeException e) { return e.toString(); } }
    private static Data part(Hit h) throws IOException {
        final Nup.Source src = Nup.source(h.file);
        final long at = h.node.extentOffset, size = h.node.size;
        return new Data() { @Override public void read(long o, byte[] b, int len) throws IOException { if (o < 0 || o + len > size) throw new IOException("outside the tile file"); src.read(at + o, b, 0, len); } };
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
            Tile t = new Tile(); t.from = d;
            t.size = (int) i64(h, p); p += 8;
            if ((fmt & 0x20) != 0) p += 8;
            if ((fmt & 0x10) != 0) { t.at = i64(h, p); p += 8; } else { t.at = i32(h, p) & 0xFFFFFFFFL; p += 4; }
            if ((fmt & 2) != 0) p += 4;
            int o = i32(h, p), e = o;
            StringBuilder s = new StringBuilder();
            while (e < h.length && (h[e] != 0 || wide && h[e + 1] != 0)) { s.append((char) (h[e] & 255)); e += wide ? 2 : 1; }
            if (add(s.toString(), t)) used++; else if (i < 20) report.append("  not a tile: ").append(s).append('\n');
        }
        say("map art: " + used + " of " + n + " files are tiles");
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

    private byte[] raw(Tile t) throws IOException {
        byte[] b;
        if (t.hit != null) b = t.hit.nup.read(t.hit.node, -1); else { b = new byte[t.size]; t.from.read(t.at, b, t.size); }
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
    void settle() throws IOException {
        int[] orders = {0, 1, 2, 3, 4, 5, 6, 17, 18, 19, 20, 21, 22};
        long[] sum = new long[orders.length];
        int done = 0, blocks = 0, good = 0;
        String head = null;
        for (int y = 24; y >= 14 && done < 6; y -= 2) for (int x = 12; x < 28 && done < 6; x += 5) {
            Tile t = pick(key(WORLD, 0, x, y), true);
            if (t == null) continue;
            byte[] b = raw(t); int[] w = where(b);
            if (head == null) { head = hex(b, 0, 64); say("map art: a tile unpacks to " + b.length + " bytes, picture " + w[1] + " at " + w[0] + (w[2] == 1 ? " (DDS)" : "") + ": " + head + " | " + hex(b, w[0], 32)); }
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
            say("map art: block order " + orders[best] + ", modes " + good + "/" + blocks + ", seams" + s);
            if (good < blocks * 0.98 || next >= 0 && sum[best] > sum[next] * 0.9) { problem = "The map tiles are in a picture format this version does not know"; return; }
            order = orders[best];
        }
        data = true;
    }

    /** A tile's pixels (its size a side = the square root of their number), or null */
    int[] pixels(Tile t) {
        try { byte[] b = raw(t); int[] w = where(b); return ThorBc7.picture(b, w[0], w[1], order); }
        catch (IOException | RuntimeException e) { log.line("map art: a tile: " + e); return null; }
    }
}

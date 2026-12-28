package dev.nxnative.android;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * The game's own bars and rune pictures, read from the user's copy of the game for the second screen. They lie in menu/hi/01_common: one large file of picture sheets and a
 * small one that names what is where on them. The large one is unpacked once, a piece at a time or outside the Java heap; the few pieces used are then kept in the app's own
 * folder on this device, so later starts only read those. Names as modders of the PC game document them; what is not there leaves the plain bars. One thread uses it.
 */
final class ThorHudArt {
    static final int BASE = 0, RED = 1, BLUE = 2, GREEN = 3, RUNES = 4, DROPPED = 5, GRACE = 6, COUNT = 7;
    static final class Pic {
        final int w, h; final int[] p; String name = "";
        Pic(int w, int h, int[] p) { this.w = w; this.h = h; this.p = p; }
    }
    final Pic[] pics = new Pic[COUNT];
    /** In the empty bar: the end piece's width, and the room its fill takes */
    int cap, left, right, top, bottom; boolean grey;
    volatile boolean ready;
    /** For the settings page */
    volatile String state = "Reading the game's art\u2026 (once, a minute or so)";
    /** The numbers of the item pictures wanted; their pictures at most this large */
    int[] want = {}; private static final int ITEM = 112;
    private final ThorData.Log log; private final StringBuilder report = new StringBuilder();

    ThorHudArt(ThorData.Log log) { this.log = log; }
    private void say(String s) { log.line("bars: " + s); report.append(s).append('\n'); }

    static native long unpack(byte[] src, int off, int len, long full);
    static native void copy(long at, byte[] to);
    static native void drop(long at, long size);

    // ---- a large file, read in pieces ----

    abstract static class Bulk { long size; abstract void read(long at, byte[] to) throws IOException; void close() {} }
    private static final class Enough extends IOException { }
    /** The part [at, at + to.length) of what flows past */
    private static final class Part implements Zstd.Sink {
        final long at; final byte[] to; long seen; int got;
        Part(long at, byte[] to) { this.at = at; this.to = to; }
        @Override public void accept(byte[] b, int off, int n) throws IOException {
            long from = Math.max(at, seen), end = Math.min(at + to.length, seen + n);
            if (end > from) { System.arraycopy(b, off + (int) (from - seen), to, (int) (from - at), (int) (end - from)); got += (int) (end - from); }
            seen += n;
            if (got == to.length) throw new Enough();
        }
    }
    private static int i32(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }
    private static int u16(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8; }
    private static long i64(byte[] b, int o) { return i32(b, o) & 0xFFFFFFFFL | (long) i32(b, o + 4) << 32; }

    static Bulk bulk(final byte[] b) throws IOException {
        if (b.length < 0x4C || b[0] != 'D' || b[1] != 'C' || b[2] != 'X') return new Bulk() {
            { size = b.length; }
            @Override void read(long at, byte[] to) throws IOException { if (at < 0 || at + to.length > b.length) throw new IOException("outside the file"); System.arraycopy(b, (int) at, to, 0, to.length); }
        };
        final long full = Integer.reverseBytes(i32(b, 0x1C)) & 0xFFFFFFFFL; final int len = Integer.reverseBytes(i32(b, 0x20));
        final String how = new String(b, 0x28, 4, "US-ASCII");
        if (len < 0 || len > b.length - 0x4C || full > 1L << 30) throw new IOException("a DCX of odd sizes");
        if (how.equals("KRAK")) {
            final long at0 = unpack(b, 0x4C, len, full);
            if (at0 == 0) throw new IOException("Kraken data did not unpack");
            return new Bulk() {
                private long base = at0; { size = full; }
                @Override void read(long at, byte[] to) throws IOException { if (base == 0 || at < 0 || at + to.length > size) throw new IOException("outside the file"); copy(base + at, to); }
                @Override void close() { if (base != 0) drop(base, size); base = 0; }
            };
        }
        if (!how.equals("ZSTD") && !how.equals("DFLT")) throw new IOException("a DCX of kind " + how);
        return new Bulk() {
            { size = full; }
            @Override void read(long at, byte[] to) throws IOException {
                if (at < 0 || at + to.length > size) throw new IOException("outside the file");
                Part p = new Part(at, to);
                try { if (how.equals("ZSTD")) Zstd.decodeTo(b, 0x4C, len, 64L << 20, p); else inflate(b, 0x4C, len, p); } catch (Enough e) { return; }
                if (p.got != to.length) throw new IOException("the file ends early");
            }
        };
    }
    private static void inflate(byte[] b, int off, int len, Zstd.Sink to) throws IOException {
        Inflater z = new Inflater(); byte[] o = new byte[1 << 18];
        try { z.setInput(b, off, len); int k; while ((k = z.inflate(o)) > 0) to.accept(o, 0, k); }
        catch (java.util.zip.DataFormatException e) { throw new IOException(e); } finally { z.end(); }
    }

    // ---- what is where ----

    static final class Spot { String sheet, name; int x, y, w, h; }
    private static final Pattern SPOT = Pattern.compile("<SubTexture\\b[^>]*>"), FIELD = Pattern.compile("(name|x|y|width|height)\\s*=\\s*\"([^\"]*)\"");

    /** The named places on every sheet: BND4 with one XML a sheet */
    static List<Spot> spots(byte[] h) throws IOException {
        if (h.length < 0x40 || h[0] != 'B' || h[1] != 'N' || h[3] != '4') throw new IOException("the list of pictures is of another kind");
        int n = i32(h, 0x0C), step = (int) i64(h, 0x20), fmt = h[0x31] & 255; boolean wide = h[0x30] != 0;
        if (h[0x0A] != 0) fmt = Integer.reverse(fmt) >>> 24;
        List<Spot> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int p = 0x40 + i * step + 8, size = (int) i64(h, p); p += 8;
            if ((fmt & 0x20) != 0) p += 8;
            long at; if ((fmt & 0x10) != 0) { at = i64(h, p); p += 8; } else { at = i32(h, p) & 0xFFFFFFFFL; p += 4; }
            if ((fmt & 2) != 0) p += 4;
            String name = text(h, i32(h, p), wide); name = name.substring(Math.max(name.lastIndexOf('\\'), name.lastIndexOf('/')) + 1);
            int dot = name.indexOf('.'); if (dot > 0) name = name.substring(0, dot);
            if (at < 0 || size < 0 || at + size > h.length) continue;
            Matcher m = SPOT.matcher(new String(h, (int) at, size, "UTF-8"));
            while (m.find()) {
                Spot s = new Spot(); s.sheet = name;
                Matcher f = FIELD.matcher(m.group());
                try {
                    while (f.find()) { String k = f.group(1), v = f.group(2); if (k.equals("name")) s.name = v.endsWith(".png") || v.endsWith(".tga") || v.endsWith(".tif") ? v.substring(0, v.length() - 4) : v; else { int q = Integer.parseInt(v); if (k.equals("x")) s.x = q; else if (k.equals("y")) s.y = q; else if (k.equals("width")) s.w = q; else s.h = q; } }
                } catch (NumberFormatException e) { continue; }
                if (s.name != null && s.w > 0 && s.h > 0 && s.x >= 0 && s.y >= 0) all.add(s);
            }
        }
        return all;
    }
    private static String text(byte[] b, int o, boolean wide) {
        StringBuilder s = new StringBuilder();
        for (; o >= 0 && o + 1 < b.length && s.length() < 300; o += wide ? 2 : 1) { int c = wide ? u16(b, o) : b[o] & 255; if (c == 0) break; s.append((char) c); }
        return s.toString();
    }

    private static Spot named(List<Spot> all, String sheet, String... names) {
        for (String n : names) for (Spot s : all) if (s.name.equalsIgnoreCase(n) && (sheet == null || s.sheet.toLowerCase(Locale.ROOT).startsWith(sheet))) return s;
        return null;
    }
    /** What to use for each piece; null: not there */
    static Spot[] choose(List<Spot> all) {
        Spot[] s = new Spot[COUNT];
        s[BASE] = named(all, null, "MENU_FL_HP_Base", "MENU_FL_Base");
        s[RED] = named(all, null, "MENU_FL_Red", "MENU_FL_HP"); s[BLUE] = named(all, null, "MENU_FL_Blue", "MENU_FL_FP", "MENU_FL_MP"); s[GREEN] = named(all, null, "MENU_FL_Green", "MENU_FL_ST", "MENU_FL_SP");
        s[GRACE] = named(all, null, "MENU_MAP_01_Bonfire", "MENU_MAP_Bonfire", "MENU_MAP_00_Bonfire");
        s[DROPPED] = named(all, null, "MENU_MAP_DropSoul");
        s[RUNES] = named(all, null, "MENU_FL_Soul", "MENU_FL_Souls", "MENU_FL_Rune", "MENU_FL_Runes", "MENU_FL_Icon_Soul");
        for (Spot q : all) {   // else the squarest on the HUD's own sheets that is called after them
            if (s[RUNES] != null && s[RUNES].name.matches("(?i)MENU_FL_(Icon_)?(Soul|Rune)s?")) break;
            String n = q.name.toLowerCase(Locale.ROOT);
            if (!q.sheet.toLowerCase(Locale.ROOT).startsWith("sb_fe") || !n.contains("soul") && !n.contains("rune") || n.contains("base") || n.contains("bg") || q.w < 20 || q.h < 20 || q.w > 2 * q.h || q.h > 2 * q.w) continue;
            if (s[RUNES] == null || skew(q) < skew(s[RUNES])) s[RUNES] = q;
        }
        if (s[RUNES] == null) s[RUNES] = s[DROPPED];
        return s;
    }
    private static float skew(Spot s) { return Math.abs(1 - s.w / (float) s.h); }

    // ---- a sheet's pixels ----

    private static final class Sheet { String name; long at; int size, w, h, kind, rows; }
    /** The sheets in a TPF, for the PC's header and the consoles': the distance between entries, the name's place and the picture's size are found, not assumed */
    static Object[] sheet(Bulk f, String want, int needW, int needH) throws IOException {
        byte[] h = new byte[(int) Math.min(f.size, 1 << 17)]; f.read(0, h);
        if (h[0] != 'T' || h[1] != 'P' || h[2] != 'F') throw new IOException("the sheets are not a TPF");
        int n = i32(h, 8), step = 0;
        for (int t = 16; t <= 64 && step == 0; t += 4) {
            boolean ok = n > 0 && n < 2000; long end = 0;
            for (int i = 0; i < n && ok; i++) { int e = 16 + i * t; if (e + t > h.length) { ok = false; break; } long at = i32(h, e) & 0xFFFFFFFFL, z = i32(h, e + 4) & 0xFFFFFFFFL; ok = at >= 16 + (long) n * t && z > 0 && at + z <= f.size && at >= end; end = at + z; }
            if (ok) step = t;
        }
        if (step == 0) throw new IOException("the sheets' header is of another layout: " + hex(h, 96));
        boolean wide = false; int field = 0;
        for (int k = 8; k + 4 <= step && field == 0; k += 4) for (int w = 0; w < 2 && field == 0; w++) {
            boolean ok = true;
            for (int i = 0; i < n && ok; i++) { int o = i32(h, 16 + i * step + k); String s = o >= 16 + n * step && o < h.length ? text(h, o, w == 1) : ""; ok = s.matches("[\\w \\-.()]{3,}"); }
            if (ok) { field = k; wide = w == 1; }
        }
        if (field == 0) throw new IOException("the sheets have no names: " + hex(h, 96));
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int e = 16 + i * step; String s = text(h, i32(h, e + field), wide);
            names.append(' ').append(s);
            if (!s.equalsIgnoreCase(want)) continue;
            Sheet q = new Sheet(); q.name = s; q.at = i32(h, e) & 0xFFFFFFFFL; q.size = i32(h, e + 4); q.kind = h[e + 8] & 255;
            Runtime rt = Runtime.getRuntime(); long room = rt.maxMemory() - rt.totalMemory() + rt.freeMemory();
            if (q.size < 0 || q.size > room / 2) throw new IOException(s + ": too little memory for " + q.size);
            byte[] b = new byte[q.size]; f.read(q.at, b);
            int off = 0;
            if (b[0] == 'D' && b[1] == 'D' && b[2] == 'S') {
                q.h = i32(b, 12); q.w = i32(b, 16); String four = new String(b, 84, 4, "US-ASCII"); q.rows = 1; off = four.equals("DX10") ? 148 : 128;
                int d = four.equals("DX10") ? i32(b, 128) : 0; q.kind = d == 98 || d == 99 ? 7 : d == 77 || d == 78 || four.equals("DXT5") ? 3 : -1;
                if (q.kind < 0) throw new IOException(s + " is a picture of kind " + four + " " + d);
            } else {
                q.kind = q.kind == 5 || q.kind == 33 ? 3 : 7;
                for (int k = 8; k + 4 <= step; k += 2) { int w = u16(h, e + k), t = u16(h, e + k + 2); if (w >= needW && t >= needH && w <= 16384 && t <= 16384 && w % 4 == 0 && t % 4 == 0 && (long) w * t <= q.size && (long) w * t * 2 > q.size) { q.w = w; q.h = t; break; } }
                for (int w = 16384; w >= 64 && q.w == 0; w /= 2) for (int t = 16384; t >= 64; t /= 2) if (w >= needW && t >= needH && (long) w * t <= q.size && (long) w * t * 2 > q.size) { q.w = w; q.h = t; }
                if (q.w == 0) throw new IOException(s + ": size not known, " + q.size + " bytes: " + hex(java.util.Arrays.copyOfRange(h, e, e + step), step));
            }
            return new Object[] {b, off, q.w, q.h, q.kind, q.rows, s + " " + q.w + "x" + q.h + " kind " + q.kind + (q.rows == 1 ? " in rows" : "")};
        }
        throw new IOException("no sheet " + want + " among" + names);
    }
    private static String hex(byte[] b, int n) { StringBuilder s = new StringBuilder(); for (int i = 0; i < n && i < b.length; i++) s.append(String.format(Locale.ROOT, "%02x", b[i] & 255)); return s.toString(); }

    /** The piece's pixels with the blocks in this order; null when it lies outside */
    static Pic cut(Object[] sheet, Spot s, int order) {
        byte[] b = (byte[]) sheet[0]; int off = (Integer) sheet[1], w = (Integer) sheet[2], h = (Integer) sheet[3], kind = (Integer) sheet[4];
        if (s.x + s.w > w || s.y + s.h > h) return null;
        int[] out = new int[s.w * s.h], q = new int[16];
        for (int by = s.y / 4; by <= (s.y + s.h - 1) / 4; by++) for (int bx = s.x / 4; bx <= (s.x + s.w - 1) / 4; bx++) {
            int o = off + ThorBc7.at(bx, by, w / 4, order);
            if (o + 16 > b.length) return null;
            if (kind == 7) ThorBc7.block(b, o, q, 0, 4); else bc3(b, o, q);
            for (int i = 0; i < 16; i++) { int x = bx * 4 + (i & 3) - s.x, y = by * 4 + (i >> 2) - s.y; if (x >= 0 && y >= 0 && x < s.w && y < s.h) out[y * s.w + x] = q[i]; }
        }
        return new Pic(s.w, s.h, out);
    }
    static void bc3(byte[] b, int o, int[] out) {
        int a0 = b[o] & 255, a1 = b[o + 1] & 255; long bits = 0; for (int i = 5; i >= 0; i--) bits = bits << 8 | b[o + 2 + i] & 255;
        int c0 = u16(b, o + 8), c1 = u16(b, o + 10), ix = i32(b, o + 12); int[] c = {rgb(c0), rgb(c1), 0, 0};
        for (int s = 0; s <= 16; s += 8) { int p = c[0] >> s & 255, q = c[1] >> s & 255; c[2] |= (2 * p + q) / 3 << s; c[3] |= (p + 2 * q) / 3 << s; }
        for (int i = 0; i < 16; i++) {
            int k = (int) (bits >> 3 * i & 7), a = k == 0 ? a0 : k == 1 ? a1 : a0 > a1 ? ((8 - k) * a0 + (k - 1) * a1) / 7 : k == 6 ? 0 : k == 7 ? 255 : ((6 - k) * a0 + (k - 1) * a1) / 5;
            out[i] = a << 24 | c[ix >>> 2 * i & 3];
        }
    }
    private static int rgb(int c) { int r = c >> 11 & 31, g = c >> 5 & 63, b = c & 31; return (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | b << 3 | b >> 2; }

    /** The order of the blocks: of those that fill the pieces (a wrong one also finds the sheet's empty parts), the one whose blocks join as smoothly as their insides run */
    static int order(Object[] sheet, List<Spot> on) {
        if ((Integer) sheet[5] == 1) return 0;
        int[] all = {0, 1, 2, 3, 4, 5, 6, 17, 18, 19, 20, 21, 22}; long[] full = new long[all.length]; double[] rough = new double[all.length]; long most = 0;
        for (int i = 0; i < all.length; i++) {
            double edge = 0, in = 0; long n = 0, m = 0;
            for (Spot s : on) {
                Pic p = cut(sheet, s, all[i]);
                if (p == null) { full[i] = -1; break; }
                for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) {
                    int q = p.p[y * p.w + x]; if (q >>> 24 > 12) full[i]++;
                    if (x > 0) { int d = differ(q, p.p[y * p.w + x - 1]); if ((x + s.x) % 4 == 0) { edge += d; n++; } else { in += d; m++; } }
                    if (y > 0) { int d = differ(q, p.p[(y - 1) * p.w + x]); if ((y + s.y) % 4 == 0) { edge += d; n++; } else { in += d; m++; } }
                }
            }
            rough[i] = edge / Math.max(1, n) - in / Math.max(1, m); most = Math.max(most, full[i]);
        }
        int best = 0; double low = Double.MAX_VALUE;
        for (int i = 0; i < all.length; i++) if (full[i] > most * 0.85 && rough[i] < low) { low = rough[i]; best = all[i]; }
        // the console sets the order by a picture's height; a wrong one may draw flat parts, which look smooth. So the usual one, unless it is plainly broken up and another is not
        int rows = (Integer) sheet[3] / 4, t = rows >= 128 ? 5 : rows >= 64 ? 4 : rows >= 32 ? 3 : rows >= 16 ? 2 : 1, usual = -1; double mine = Double.MAX_VALUE;
        for (int i = 0; i < all.length; i++) if ((all[i] == t || all[i] == (t | 16)) && full[i] > most * 0.4 && rough[i] < mine) { mine = rough[i]; usual = all[i]; }
        if (usual >= 0 && (mine < 12 || low > mine * 0.4)) best = usual;
        return best;
    }
    private static int differ(int p, int q) { int a = p >>> 24, b = q >>> 24, d = Math.abs(a - b); for (int s = 0; s <= 16; s += 8) d += Math.abs((p >> s & 255) * a - (q >> s & 255) * b) / 255; return d; }

    // ---- how a bar is put together ----

    private static int shade(int p) { return ((p >> 16 & 255) * 3 + (p >> 8 & 255) * 6 + (p & 255)) / 10 * (p >>> 24) / 255; }
    /** Which part of the empty bar is the end, and where its inside lies: from its own middle outwards, as long as nothing changes much */
    void measure() {
        Pic b = pics[BASE]; int mx = b.w / 2, my = b.h / 2;
        int most = 0; for (int y = 0; y < b.h; y++) most = Math.max(most, shade(b.p[y * b.w + mx]));
        int at = shade(b.p[my * b.w + mx]), slack = Math.max(12, (most - at) / 3);
        top = my; while (top > 0 && Math.abs(shade(b.p[(top - 1) * b.w + mx]) - at) <= slack && (b.p[(top - 1) * b.w + mx] >>> 24) * 2 > (b.p[my * b.w + mx] >>> 24)) top--;
        bottom = my + 1; while (bottom < b.h && Math.abs(shade(b.p[bottom * b.w + mx]) - at) <= slack && (b.p[bottom * b.w + mx] >>> 24) * 2 > (b.p[my * b.w + mx] >>> 24)) bottom++;
        if (bottom - top < 3 || bottom - top > b.h * 0.94f && most - at > 24) { top = b.h * 3 / 10; bottom = b.h * 7 / 10; }
        cap = 0;
        for (int side = 0; side < 2; side++) {   // the outermost column unlike the middle one, from either end
            int k = 0;
            for (int x = 0; x < b.w / 3; x++) { int sum = 0; for (int y = 0; y < b.h; y++) sum += Math.abs(shade(b.p[y * b.w + (side == 0 ? x : b.w - 1 - x)]) - shade(b.p[y * b.w + mx])); if (sum > b.h * 10) k = x + 1; }
            cap = Math.max(cap, k);
        }
        cap = Math.min(b.w / 3, cap + 2);
        left = mx; while (left > 0 && Math.abs(shade(b.p[my * b.w + left - 1]) - at) <= slack && (b.p[my * b.w + left - 1] >>> 24) > 40) left--;
        right = mx + 1; while (right < b.w && Math.abs(shade(b.p[my * b.w + right]) - at) <= slack && (b.p[my * b.w + right] >>> 24) > 40) right++;
        long colour = 0, n = 1; for (int p : pics[RED].p) if (p >>> 24 > 60) { int r = p >> 16 & 255, g = p >> 8 & 255, q = p & 255; colour += Math.max(r, Math.max(g, q)) - Math.min(r, Math.min(g, q)); n++; }
        grey = colour / n < 24;
    }
    /** A fill in a colour: its light and dark kept */
    static int[] tint(int[] p, int colour) {
        int most = 1; for (int q : p) if (q >>> 24 > 60) most = Math.max(most, Math.max(q >> 16 & 255, Math.max(q >> 8 & 255, q & 255)));
        int[] o = new int[p.length];
        for (int i = 0; i < p.length; i++) { int q = p[i], v = Math.max(q >> 16 & 255, Math.max(q >> 8 & 255, q & 255)); o[i] = q & 0xFF000000 | (colour >> 16 & 255) * v / most << 16 | (colour >> 8 & 255) * v / most << 8 | (colour & 255) * v / most; }
        return o;
    }
    static Pic trim(Pic p) {
        int l = p.w, r = 0, t = p.h, b = 0;
        for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) if (p.p[y * p.w + x] >>> 24 > 12) { l = Math.min(l, x); r = Math.max(r, x + 1); t = Math.min(t, y); b = Math.max(b, y + 1); }
        if (r <= l) return null;
        int[] o = new int[(r - l) * (b - t)]; for (int y = t; y < b; y++) System.arraycopy(p.p, y * p.w + l, o, (y - t) * (r - l), r - l);
        Pic q = new Pic(r - l, b - t, o); q.name = p.name; return q;
    }

    // ---- finding and keeping ----

    private static final int KIND = 0x54484233;
    /** kept: the pieces from an earlier start; out: what was found, names and sizes only */
    void open(File game, File kept, File out) {
        String id = game.getPath(); int cutAt = id.indexOf(".nup:"); if (cutAt > 0) game = new File(id.substring(0, cutAt + 4));
        long stamp = game.length() * 31 + game.lastModified();
        try { if (load(kept, stamp) && index(beside(kept), stamp)) { if (bars()) measure(); ready = true; told(); log.line("bars: the game's own, kept from before"); return; } } catch (IOException | RuntimeException e) { log.line("bars: kept pieces: " + e); }
        this.out = out.getParentFile(); if (this.out != null) this.out.mkdirs();
        try { File part = new File(beside(kept).getPath() + ".new"); part.delete(); where.clear(); fresh = new java.io.RandomAccessFile(part, "rw"); fresh.write(new byte[24]); find(game); saveItems(part, beside(kept), stamp); save(kept, stamp); index(beside(kept), stamp); ready = true; told(); }
        catch (IOException | RuntimeException | LinkageError e) { say("not used: " + e); java.util.Arrays.fill(pics, null); state = "Game art not found: " + e.getMessage(); }
        catch (OutOfMemoryError e) { say("not used: too little memory"); java.util.Arrays.fill(pics, null); state = "Game art: too little memory this time"; }
        finally { if (fresh != null) try { fresh.close(); } catch (IOException e) { /* nothing more to do */ } fresh = null; page = null; if (!ready) where.clear(); }
        try (FileOutputStream o = new FileOutputStream(out)) { o.write(report.toString().getBytes("UTF-8")); } catch (IOException e) { log.line("bars: no report: " + e); }
    }
    private File out;
    private static File beside(File kept) { return new File(kept.getPath() + ".items"); }
    boolean bars() { return pics[BASE] != null && pics[RED] != null; }
    private void told() { state = "Game art: " + (bars() ? "bars" : "no bars") + (pics[RUNES] != null ? ", runes" : "") + (pics[GRACE] != null ? ", graces" : "") + ", " + where.size() + " item pictures"; }
    private static final class Found { Nup nup; Nup.Node node; String path; }
    private void find(File game) throws IOException {
        List<File> files = new ArrayList<>(); for (Nup n : Nup.companions(game)) files.add(n.file); files.add(game);   // an update's first
        List<Found> lists = new ArrayList<>(), sheets = new ArrayList<>();
        for (File f : files) { Nup n = Nup.open(f); for (Nup.Pkg p : n.packages) { Nup.Node r = n.lookup(p, "romfs"); if (r != null) walk(n, r, "", 0, lists, sheets); } }
        for (Found f : lists) say("list " + f.path + " " + f.node.size); for (Found f : sheets) say("sheets " + f.path + " " + f.node.size);
        if (lists.isEmpty() || sheets.isEmpty()) throw new IOException("no menu pictures by the names known");
        IOException last = null;
        for (int hi = 1; hi >= 0; hi--) for (Found l : lists) for (Found s : sheets) {
            if (l.path.toLowerCase(Locale.ROOT).contains("/hi/") != (hi == 1) || !dir(l.path).equalsIgnoreCase(dir(s.path))) continue;
            try { take(l, s); return; } catch (IOException e) { last = e; say(l.path + ": " + e.getMessage()); }
        }
        throw last != null ? last : new IOException("the list and the sheets lie apart");
    }
    private static String dir(String p) { return p.substring(0, p.lastIndexOf('/') + 1); }
    private void walk(Nup n, Nup.Node dir, String path, int depth, List<Found> lists, List<Found> sheets) throws IOException {
        for (Nup.Node c : n.children(dir)) {
            String l = c.name.toLowerCase(Locale.ROOT);
            if (c.dir) { if (depth < 5 && (depth > 0 || !l.equals("movie") && !l.equals("sd") && !l.equals("sound"))) walk(n, c, path + c.name + "/", depth + 1, lists, sheets); continue; }
            if (path.toLowerCase(Locale.ROOT).startsWith("menu/")) report.append("file ").append(path).append(c.name).append(' ').append(c.size).append('\n');
            if (!l.startsWith("01_common.")) continue;
            Found f = new Found(); f.nup = n; f.node = c; f.path = path + c.name;
            if (l.contains("sblyt")) lists.add(f); else if (l.contains("tpf") && !l.contains("bhd") && !l.contains("bdt")) sheets.add(f);
        }
    }
    private void take(Found l, Found s) throws IOException {
        Bulk small = bulk(l.nup.read(l.node, -1)); byte[] b = new byte[(int) small.size];
        try { small.read(0, b); } finally { small.close(); }
        List<Spot> all = spots(b); Spot[] use = choose(all);
        StringBuilder names = new StringBuilder("on the HUD's sheets:");
        for (Spot q : all) if (q.sheet.toLowerCase(Locale.ROOT).startsWith("sb_fe") || q.name.startsWith("MENU_FL")) names.append(' ').append(q.sheet).append('/').append(q.name).append(' ').append(q.w).append('x').append(q.h).append(';');
        report.append(names).append('\n');
        for (int i = 0; i < COUNT; i++) say("piece " + i + ": " + (use[i] == null ? "none" : use[i].sheet + "/" + use[i].name + " " + use[i].w + "x" + use[i].h));
        Runtime rt = Runtime.getRuntime(); long room = rt.maxMemory() - rt.totalMemory() + rt.freeMemory();
        if (s.node.size > room / 2) throw new IOException("too little memory to read " + s.node.size);   // the game shares this heap: never near its end
        Bulk big = bulk(s.nup.read(s.node, -1));
        try {
            say("sheets unpack to " + big.size);
            HashMap<String, List<Spot>> by = new HashMap<>(); HashSet<Integer> wanted = new HashSet<>(); for (int i : want) wanted.add(i);
            for (Spot q : all) { List<Spot> v = by.get(q.sheet); if (v == null) by.put(q.sheet, v = new ArrayList<>()); v.add(q); }
            for (String name : new java.util.TreeSet<>(by.keySet())) {
                List<Spot> on = by.get(name), mine = new ArrayList<>(); int w = 0, h = 0;
                for (Spot q : on) { w = Math.max(w, q.x + q.w); h = Math.max(h, q.y + q.h); }
                for (Spot q : use) if (q != null && q.sheet.equals(name)) mine.add(q);
                try {
                    Object[] sheet = sheet(big, name, w, h); int k = order(sheet, mine.isEmpty() ? some(on) : mine);
                    say((String) sheet[6] + ", order " + k + ", " + on.size() + " pictures");
                    for (int i = 0; i < COUNT; i++) if (use[i] != null && use[i].sheet.equals(name)) { Pic p = cut(sheet, use[i], k); if (p == null) continue; p.name = use[i].name; pics[i] = i >= RUNES ? trim(p) : p; }
                    for (Spot q : on) {
                        Matcher m = ICON.matcher(q.name);
                        if (m.matches()) {
                            int n = Integer.parseInt(m.group(1));
                            if (wanted.contains(n) && !where.containsKey(n) && (long) q.w * q.h < 1 << 20) { Pic p = cut(sheet, q, k); if (p != null) keep(n, pack(fit(p, ITEM, ITEM))); }
                        } else if (q.w >= 20 && q.h >= 12 && (long) q.w * q.h < 3 << 20) show(sheet, q, k);
                    }
                } catch (IOException e) { say(name + ": " + e.getMessage()); }
                try { Thread.sleep(30); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }   // the game needs the cores more
            }
            for (int i = 0; i < 2; i++) turn(i);
        } finally { big.close(); }
        if (pics[RUNES] == null) pics[RUNES] = pics[DROPPED];
        if (bars()) { measure(); say("bar " + pics[BASE].w + "x" + pics[BASE].h + ": end " + cap + ", inside " + left + "-" + right + " by " + top + "-" + bottom + (grey ? ", grey fill" : ", coloured fill")); }
        else { say("the bars are not there by the names known"); if (pics[RUNES] == null && pics[GRACE] == null && where.isEmpty()) throw new IOException("none of the pictures could be read"); }
        say(where.size() + " of " + want.length + " item pictures");
    }
    private static final Pattern ICON = Pattern.compile("(?i)MENU_ItemIcon_0*(\\d{1,8})");
    /** A few places across a sheet, not too large, to tell its order by */
    private static List<Spot> some(List<Spot> on) {
        List<Spot> l = new ArrayList<>();
        for (int i = 0; i < 12 && i < on.size(); i++) {
            Spot q = on.get((int) ((long) i * on.size() / Math.min(12, on.size()))), s = new Spot(); s.name = q.name; s.sheet = q.sheet;
            s.w = Math.min(q.w, 192); s.h = Math.min(q.h, 192); s.x = q.x + (q.w - s.w) / 2; s.y = q.y + (q.h - s.h) / 2; l.add(s);
        }
        return l;
    }
    /** Smaller by averaging, never larger */
    static Pic fit(Pic p, int mw, int mh) {
        float k = Math.max(1, Math.max(p.w / (float) mw, p.h / (float) mh)); int w = Math.max(1, Math.round(p.w / k)), h = Math.max(1, Math.round(p.h / k));
        if (w == p.w && h == p.h) return p;
        int[] o = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int x0 = x * p.w / w, x1 = Math.max(x0 + 1, (x + 1) * p.w / w), y0 = y * p.h / h, y1 = Math.max(y0 + 1, (y + 1) * p.h / h); long a = 0, r = 0, g = 0, b = 0;
            for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) { int q = p.p[j * p.w + i], z = q >>> 24; a += z; r += (q >> 16 & 255) * z; g += (q >> 8 & 255) * z; b += (q & 255) * z; }
            if (a > 0) o[y * w + x] = (int) (a / ((x1 - x0) * (y1 - y0))) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        }
        return new Pic(w, h, o);
    }

    // ---- everything else at a glance, for choosing what the second screen could use: pages of pictures and a list of what is where on them ----

    private static final int PW = 1520, PH = 1200; private int[][] page; private final int[] cell = new int[2], pages = new int[2];
    private void show(Object[] sheet, Spot q, int order) {
        if (out == null) return;
        int big = q.w >= 320 || q.h >= 200 ? 1 : 0, cw = big == 1 ? 380 : 152, ch = big == 1 ? 240 : 120, across = PW / cw, all = across * (PH / ch);
        if (pages[big] >= 12) return;
        Pic p = cut(sheet, q, order); if (p == null) return;
        if (page == null) page = new int[2][];
        if (page[big] == null) { page[big] = new int[PW * PH]; java.util.Arrays.fill(page[big], 0xFF4A4A50); }
        p = fit(p, cw - 8, ch - 8);
        int n = cell[big], x0 = n % across * cw + (cw - p.w) / 2, y0 = n / across * ch + (ch - p.h) / 2;
        for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) {
            int c = p.p[y * p.w + x], a = c >>> 24, at = (y0 + y) * PW + x0 + x, u = page[big][at], v = 0xFF; for (int s = 16; s >= 0; s -= 8) v = v << 8 | ((c >> s & 255) * a + (u >> s & 255) * (255 - a)) / 255; page[big][at] = v;
        }
        report.append(big == 1 ? "large-" : "small-").append(pages[big] + 1).append(" row ").append(n / across + 1).append(" place ").append(n % across + 1).append(": ").append(q.sheet).append('/').append(q.name).append(' ').append(q.w).append('x').append(q.h).append('\n');
        if (++cell[big] == all) turn(big);
    }
    private void turn(int big) {
        if (cell[big] == 0) return;
        File f = new File(out, (big == 1 ? "large-" : "small-") + ++pages[big] + ".png");
        try (FileOutputStream o = new FileOutputStream(f)) { png(o, page[big], PW, PH); } catch (IOException e) { say(f.getName() + ": " + e.getMessage()); }
        cell[big] = 0; java.util.Arrays.fill(page[big], 0xFF4A4A50);
    }
    static void png(java.io.OutputStream o, int[] p, int w, int h) throws IOException {
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (java.util.zip.DeflaterOutputStream d = new java.util.zip.DeflaterOutputStream(z)) {
            byte[] row = new byte[1 + w * 3];
            for (int y = 0; y < h; y++) { for (int x = 0; x < w; x++) { int q = p[y * w + x]; row[1 + 3 * x] = (byte) (q >> 16); row[2 + 3 * x] = (byte) (q >> 8); row[3 + 3 * x] = (byte) q; } d.write(row); }
        }
        o.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        ByteArrayOutputStream a = new ByteArrayOutputStream(); DataOutputStream head = new DataOutputStream(a); head.writeInt(w); head.writeInt(h); head.write(new byte[] {8, 2, 0, 0, 0});
        chunk(o, "IHDR", a.toByteArray()); chunk(o, "IDAT", z.toByteArray()); chunk(o, "IEND", new byte[0]);
    }
    private static void chunk(java.io.OutputStream o, String kind, byte[] b) throws IOException {
        java.util.zip.CRC32 c = new java.util.zip.CRC32(); byte[] k = kind.getBytes("US-ASCII"); c.update(k); c.update(b);
        DataOutputStream d = new DataOutputStream(o); d.writeInt(b.length); d.write(k); d.write(b); d.writeInt((int) c.getValue()); d.flush();
    }

    // ---- the items' pictures: a file of their own, each read when it is first drawn ----

    private java.io.RandomAccessFile fresh; private final HashMap<Integer, long[]> where = new HashMap<>(); private File items;
    private static byte[] pack(Pic p) throws IOException {
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(new java.util.zip.DeflaterOutputStream(a))) { o.writeInt(p.w); o.writeInt(p.h); for (int q : p.p) o.writeInt(q); }
        return a.toByteArray();
    }
    private void keep(int n, byte[] b) throws IOException { long at = fresh.length(); fresh.seek(at); fresh.write(b); where.put(n, new long[] {at, b.length}); }
    /** The pictures are in the file already: the list of them follows, and the first words say where it is */
    private void saveItems(File part, File f, long stamp) throws IOException {
        ByteArrayOutputStream a = new ByteArrayOutputStream(); DataOutputStream o = new DataOutputStream(a); o.writeInt(where.size());
        for (java.util.Map.Entry<Integer, long[]> e : where.entrySet()) { o.writeInt(e.getKey()); o.writeLong(e.getValue()[0]); o.writeInt((int) e.getValue()[1]); }
        long at = fresh.length(); fresh.seek(at); fresh.write(a.toByteArray()); fresh.seek(0); fresh.writeInt(KIND); fresh.writeLong(stamp); fresh.writeLong(at); fresh.close();
        if (!part.renameTo(f)) throw new IOException("the item pictures could not be kept");
    }
    private boolean index(File f, long stamp) throws IOException {
        if (!f.isFile()) return false;
        try (java.io.RandomAccessFile i = new java.io.RandomAccessFile(f, "r")) {
            if (i.readInt() != KIND || i.readLong() != stamp) return false;
            long from = i.readLong(); if (from < 24 || from + 4 > f.length() || f.length() - from > 1 << 20) return false;
            byte[] b = new byte[(int) (f.length() - from)]; i.seek(from); i.readFully(b); DataInputStream d = new DataInputStream(new ByteArrayInputStream(b));
            int n = d.readInt(); where.clear();
            for (int k = 0; k < n; k++) { int id = d.readInt(); long at = d.readLong(); int z = d.readInt(); if (at < 0 || z <= 0 || at + z > from) return false; where.put(id, new long[] {at, z}); }
        }
        items = f; return true;
    }
    /** An item's picture by its number, or null */
    Pic item(int n) {
        long[] w = ready ? where.get(n) : null; if (w == null) return null;
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(items, "r")) {
            byte[] b = new byte[(int) w[1]]; f.seek(w[0]); f.readFully(b);
            DataInputStream i = new DataInputStream(new java.io.BufferedInputStream(new java.util.zip.InflaterInputStream(new ByteArrayInputStream(b)), 1 << 14));
            int pw = i.readInt(), ph = i.readInt(); if (pw <= 0 || ph <= 0 || pw > ITEM || ph > ITEM) return null;
            int[] p = new int[pw * ph]; for (int k = 0; k < p.length; k++) p[k] = i.readInt();
            return new Pic(pw, ph, p);
        } catch (IOException | RuntimeException e) { return null; }
    }

    private void save(File f, long stamp) throws IOException {
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(new java.util.zip.DeflaterOutputStream(a))) {
            o.writeInt(KIND); o.writeLong(stamp);
            for (Pic p : pics) { o.writeInt(p == null ? 0 : p.w); if (p == null) continue; o.writeInt(p.h); o.writeUTF(p.name); for (int q : p.p) o.writeInt(q); }
        }
        File t = new File(f.getPath() + ".new");
        try (FileOutputStream o = new FileOutputStream(t)) { a.writeTo(o); }
        if (!t.renameTo(f)) throw new IOException("the pieces could not be kept");
    }
    private boolean load(File f, long stamp) throws IOException {
        if (!f.isFile() || f.length() > 16 << 20) return false;
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream i = new FileInputStream(f)) { int n = 0, k; while (n < b.length && (k = i.read(b, n, b.length - n)) > 0) n += k; }
        try (DataInputStream i = new DataInputStream(new java.io.BufferedInputStream(new java.util.zip.InflaterInputStream(new ByteArrayInputStream(b)), 1 << 16))) {
            if (i.readInt() != KIND || i.readLong() != stamp) return false;
            for (int k = 0; k < COUNT; k++) { int w = i.readInt(); if (w == 0) continue; int h = i.readInt(); if (w < 0 || h <= 0 || (long) w * h > 8 << 20) return false; Pic p = new Pic(w, h, new int[w * h]); p.name = i.readUTF(); for (int q = 0; q < p.p.length; q++) p.p[q] = i.readInt(); pics[k] = p; }
        }
        return true;
    }
}

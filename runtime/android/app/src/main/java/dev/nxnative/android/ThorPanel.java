package dev.nxnative.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * The second screen's pages, drawn and touched without Android views: ThorScreen owns the window and does what a button asks (Host). Laid out in units of a 1080th of
 * the display's shorter side, so any second display works. Each draw rebuilds the list of what can be touched. Text is typed on a keyboard of its own: the window never
 * takes the key focus, so the gamepad stays with the game.
 */
final class ThorPanel {
    /** The game's own map (ThorScreen reads its tiles in the background) */
    interface Art { boolean ready(); Bitmap tile(int key, boolean all); String state(); }
    Art art;
    interface Host { void act(int action); void graphics(int preset); void fps(int cap); void frameGen(boolean on); void redraw(); void pickImage();
        void test(boolean costs); void option(int i); void driver(boolean asterwake); void threads(boolean on); void lighter(); void cool(int i); void coolTest(); }
    ThorSpeed speed; ThorCool cool; String heat = ""; boolean driverOn, driverNow, threadsOn; String driverInfo = "";

    static final String[] ACTS = {"Map", "Menu", "First item", "First spell", "Pouch up", "Pouch right", "Pouch down", "Pouch left", "First item + use", "Use item",
            "Next item", "Next spell", "Right weapon", "Left weapon", "Two-hand right", "Two-hand left", "Crouch", "Lock on", "Skill", "Jump"};
    static final int[] FIRST = {0, 1, 2, 4, 5, 3, 7, 6, 16};
    static final int POUCH = 4;
    private static final int[][] ORDERS = {{0, 1, 2, 3}, {0, 1, 3, 2}, {0, 2, 1, 3}, {0, 2, 3, 1}, {0, 3, 1, 2}, {0, 3, 2, 1}};   // the pouch slot of up, right, down, left
    static final String[] THEMES = {"Gold", "Moon", "Scarlet", "Forest", "Ash", "High contrast"};
    // background, card, pressed card, line, accent, text, soft text
    private static final int[][] COLORS = {
        {0xFF0C0B09, 0xFF191713, 0xFF4A3D1F, 0xFF3A342A, 0xFFD9B667, 0xFFF1EADB, 0xFFA79D8A},
        {0xFF080B12, 0xFF121826, 0xFF22365C, 0xFF28344C, 0xFF8FB8F2, 0xFFE8EEFA, 0xFF93A0B8},
        {0xFF110808, 0xFF1F1111, 0xFF5A2420, 0xFF43282A, 0xFFE8806C, 0xFFF7E8E4, 0xFFB89A95},
        {0xFF080D09, 0xFF121B14, 0xFF27482D, 0xFF2A3A2D, 0xFF93CC8B, 0xFFE9F3E7, 0xFF98AA97},
        {0xFF0D0D0D, 0xFF1A1A1A, 0xFF444444, 0xFF363636, 0xFFDADADA, 0xFFF2F2F2, 0xFFA2A2A2},
        {0xFF000000, 0xFF000000, 0xFF665500, 0xFFFFFFFF, 0xFFFFE14D, 0xFFFFFFFF, 0xFFE0E0E0}};
    private static final int HP = 0xFFB23A32, FP = 0xFF3F72B8, ST = 0xFF4E9350, DEATH = 0xFFE7E7E7, GRACE = 0xFFE6C35C, MINE = 0xFF5FB3E8;
    static final int HOME = 0, MAP = 1, QUESTS = 2, SETTINGS = 3, NOTES = 4;
    private static final String[] TABS = {"Home", "Map", "Quests", "Settings", "Notes"};

    final ThorStore store; final Host host;
    // what the data thread last read (set on the UI thread)
    ThorData.Status status; ThorData.Place place; HashSet<Integer> flags; int[] slots; HashMap<Integer, Integer> counts;
    float heading; boolean moved;
    String message = "", perf = "", session = "", notice = "", graphicsInfo = "", check = "";
    long noticeUntil;
    int graphics = -1, cap; boolean frameGen, frameGenThere, dim;
    Bitmap picture;

    int tab;
    private boolean bosses, editing, speedPage;
    private int edited = -1, openQuest = -1, openRegion = -1;
    private final float[] scroll = new float[5]; private float bottom, reach;
    private float typed0; private String typed; private int typing;   // 1 a button's name, 2 a note; the target in noteAt / edited
    private int noteAt; private boolean caps = true;
    private float mapX, mapZ, zoom = 0.5f; private boolean follow = true; private int mapArea; private ThorStore.Pin chosen;
    private int fitStep; private float[] fitA; private float fitScale, fitX, fitY;   // placing the user's picture: 0 off, 1 the first place, 2 the second

    private static final class Zone { float l, t, r, b; int id, arg; }
    private final List<Zone> zones = new ArrayList<>();
    private Zone down; private float downX, downY, lastX, lastY, pinch; private boolean dragged;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), image = new Paint(2);
    private final RectF box = new RectF();
    private float u = 1, w, h, big = 1; private int[] c = COLORS[0];
    private Canvas g;

    ThorPanel(ThorStore store, Host host) { this.store = store; this.host = host; tab = 0; }

    void size(int width, int height) { u = Math.max(0.1f, Math.min(width, height) / 1080f); w = width / u; h = height / u; }

    void say(String s, long now) { notice = s; noticeUntil = now + 6000; }

    // ---- drawing helpers ----

    private void rect(float l, float t, float r, float b, float round, int color) { fill.setColor(color); box.set(l, t, r, b); g.drawRoundRect(box, round, round, fill); }
    private float write(String s, float x, float y, float size, int color, int align, boolean bold, float max) {
        size *= big;
        text.setTextSize(size); text.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT); text.setColor(color);
        text.setTextAlign(align == 0 ? Paint.Align.LEFT : align == 1 ? Paint.Align.CENTER : Paint.Align.RIGHT);
        float wide = text.measureText(s);
        if (max > 0 && wide > max) {
            float fit = Math.max(0.78f, max / wide);
            text.setTextSize(size * fit); wide = text.measureText(s);
            while (wide > max && s.length() > 2) { s = s.substring(0, s.length() - 2).trim() + "\u2026"; wide = text.measureText(s); }
        }
        g.drawText(s, x, y, text);
        return wide;
    }
    /** Text over several lines; returns the y below it */
    private float wrap(String s, float x, float y, float size, int color, float max, boolean show) {
        text.setTextSize(size * big); text.setTypeface(Typeface.DEFAULT);
        String line = "";
        for (String word : s.split(" ")) {
            String t = line.isEmpty() ? word : line + " " + word;
            text.setTextSize(size * big); text.setTypeface(Typeface.DEFAULT);
            if (!line.isEmpty() && text.measureText(t) > max) { if (show) write(line, x, y, size, color, 0, false, 0); y += size * big * 1.32f; line = word; } else line = t;
        }
        if (show) write(line, x, y, size, color, 0, false, 0);
        return y + size * big * 1.32f;
    }
    private Zone zone(float l, float t, float r, float b, int id, int arg) { Zone z = new Zone(); z.l = l; z.t = t; z.r = r; z.b = b; z.id = id; z.arg = arg; zones.add(z); return z; }
    private boolean held(int id, int arg) { return down != null && !dragged && down.id == id && down.arg == arg; }
    private void button(float l, float t, float r, float b, String s, String sub, int id, int arg, boolean on) {
        boolean p = held(id, arg);
        rect(l, t, r, b, 20, p || on ? c[4] : c[3]);
        rect(l + 3, t + 3, r - 3, b - 3, 17, p ? c[2] : c[1]);
        float mid = (t + b) / 2, size = Math.min(40, (b - t) * 0.42f);
        boolean two = sub != null && !sub.isEmpty();
        write(s, (l + r) / 2, mid + size * 0.35f * big - (two ? size * 0.52f : 0), size, on ? c[4] : c[5], 1, true, r - l - 24);
        if (two) write(sub, (l + r) / 2, mid + size * 0.35f * big + size * 0.62f, size * 0.72f, c[6], 1, false, r - l - 24);
        zone(l, t, r, b, id, arg);
    }

    private static final int TAB = 1, OFF = 2, ACT = 3, EDIT = 4, SLOT = 5, ADD = 6, PICK = 7, RENAME = 8, LEFT = 9, RIGHT = 10, DELETE = 11, DONE = 12, ZOOM = 13, FOLLOW = 14, PIN = 15,
            PICTURE = 16, UNPIN = 17, SIDE = 18, QUEST = 19, STEP = 20, REGION = 21, BOSS = 22, GFX = 23, FPS = 24, GEN = 25, THEME = 26, TOGGLE = 27, NOTE = 28, NOTENEW = 29, NOTEDEL = 30,
            KEY = 31, MAPAREA = 32, ORDER = 33, FITOFF = 34, REFIT = 35, CLEAR = 36, PAGE = 37, TEST = 38, OPTION = 39, DRIVER = 40, THREADS = 41, LIGHTER = 42, COOL = 43, COOLTEST = 44;
    private static final String[] TOGGLES = {"notes", "large", "hidebosses", "slim", "hidemap"};

    void draw(Canvas canvas, long now) {
        synchronized (store) {
            g = canvas; zones.clear();
            c = COLORS[Math.max(0, Math.min(COLORS.length - 1, store.num("theme", 0)))];
            big = store.on("large", false) ? 1.16f : 1;
            if (dim) { g.drawColor(0xFF000000); return; }
            if (noticeUntil > now + 60000) noticeUntil = now + 6000;   // set by a touch, which has no clock
            g.drawColor(c[0]);
            g.save(); g.scale(u, u);
            if (tab == NOTES && !store.on("notes", true)) tab = HOME;
            float end = h - 104;
            reach = 0;
            if (typed != null) keyboard();
            else {
                if (tab == HOME) home(end); else if (tab == MAP) map(end); else if (tab == QUESTS) quests(end); else if (tab == SETTINGS) settings(end); else notes(end);
                tabs(end);
            }
            if (now < noticeUntil && !notice.isEmpty()) {
                rect(40, 14, w - 40, 96, 20, c[4]); rect(43, 17, w - 43, 93, 17, c[2]);
                write(notice, w / 2, 67, 34, c[5], 1, true, w - 140);
            }
            g.restore(); g = null;
        }
    }

    private void tabs(float y) {
        int n = store.on("notes", true) ? 5 : 4;
        rect(0, y, w, h, 0, c[1]); rect(0, y, w, y + 3, 0, c[3]);
        float off = 120, one = (w - off) / n;
        for (int i = 0; i < n; i++) {
            if (tab == i) rect(i * one + 24, y, (i + 1) * one - 24, y + 7, 3, c[4]);
            write(TABS[i], i * one + one / 2, y + 66, 34, tab == i ? c[4] : c[6], 1, tab == i, one - 16);
            zone(i * one, y, (i + 1) * one, h, TAB, i);
        }
        write("Off", w - off / 2, y + 66, 32, held(OFF, 0) ? c[4] : c[6], 1, false, off - 10);
        zone(w - off, y, w, h, OFF, 0);
    }

    // ---- home ----

    private void bar(String name, int now, int max, int color, float y, float tall) {
        float x = 118, end = w - 240;
        write(name, 40, y + tall * 0.8f, 32, c[6], 0, true, 0);
        rect(x, y, end, y + tall, 8, c[3]);
        float at = max > 0 ? Math.min(1f, now / (float) max) : 0;
        if (at > 0) rect(x, y, x + Math.max(16, (end - x) * at), y + tall, 8, color);
        write(now + " / " + max, w - 40, y + tall * 0.8f, 32, c[5], 2, false, 190);
    }
    private void number(String label, String value, float x, float y, int color, int align, float max) {
        write(label, x, y, 28, c[6], align, false, max); write(value, x, y + 58, 54, color, align, true, max);
    }
    static String commas(int n) { return String.format(Locale.US, "%,d", n); }

    private String slotName(int act) {
        if (act < POUCH || act > POUCH + 3 || slots == null) return "";
        int[] order = ORDERS[Math.abs(store.num("pouch", 0)) % ORDERS.length];
        return item(slots[10 + order[act - POUCH]]);
    }
    private String item(int id) {
        if (id == 0) return "Empty";
        String n = store.items.get(id);
        if (n == null) n = "Item " + id;
        Integer k = counts == null ? null : counts.get(id);
        boolean many = k != null && (k > 1 || n.startsWith("Flask"));
        return many ? n + "  x" + k : n;
    }

    private void home(float end) {
        write(perf, 40, 54, 30, c[6], 0, false, w - 420);
        write(session, w - 190, 54, 30, c[6], 2, false, 0);
        button(w - 165, 12, w - 24, 76, editing ? "Done" : "Edit", null, EDIT, 0, editing);
        float y = 96;
        if (!editing) {
            boolean slim = store.on("slim", false);
            if (status != null) {
                float tall = slim ? 30 : 38, step = tall + 14;
                bar("HP", status.hp, status.maxHp, HP, y, tall); bar("FP", status.fp, status.maxFp, FP, y + step, tall); bar("ST", status.stamina, status.maxStamina, ST, y + 2 * step, tall);
                y += 3 * step + 26;
                int lost = store.num("dropped", 0);
                float third = (w - 80) / 3;
                number("Runes", status.runes < 0 ? "--" : commas(status.runes), 40, y, c[4], 0, third - 10);
                number("Dropped", lost > 0 ? commas(lost) : "None", w / 2, y, lost > 0 ? 0xFFF08A7C : c[6], 1, third - 10);
                number("Deaths", String.valueOf(store.deaths), w - 40, y, c[5], 2, third - 10);
                y += 84;
            } else { write(message, w / 2, y + 110, 36, c[6], 1, false, w - 80); y += 210; }
            if (slots != null && !slim) {
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < 10; i++) if (slots[i] != 0) s.append(s.length() == 0 ? "" : "   \u00B7   ").append(item(slots[i]));
                if (s.length() > 0) { write(s.toString(), 40, y + 30, 28, c[6], 0, false, w - 80); y += 50; }
            }
        } else if (edited >= 0) { edit(end); return; }
        else { write("Tap a button to change it", 40, y + 34, 32, c[6], 0, false, 0); y += 62; }
        int n = store.buttons.size() + (editing && store.buttons.size() < 15 ? 1 : 0), cols = 3, rows = Math.max(1, (n + cols - 1) / cols);
        float gap = 14, wide = (w - 80 - gap * (cols - 1)) / cols, tall = Math.min(170, (end - y - 16 - gap * (rows - 1)) / rows);
        for (int i = 0; i < n; i++) {
            float l = 40 + i % cols * (wide + gap), t = y + i / cols * (tall + gap);
            if (i == store.buttons.size()) { button(l, t, l + wide, t + tall, "+ Add", null, ADD, 0, false); continue; }
            ThorStore.Button b = store.buttons.get(i);
            String in = slotName(b.act);
            boolean own = !b.name.isEmpty();
            button(l, t, l + wide, t + tall, own ? b.name : ACTS[b.act], editing && own ? ACTS[b.act] : in, editing ? SLOT : ACT, editing ? i : i << 8 | b.act, false);
        }
    }

    private void edit(float end) {
        ThorStore.Button b = store.buttons.get(edited);
        write("Button " + (edited + 1), 40, 128, 34, c[6], 0, true, 0);
        float q = (w - 80 - 3 * 14) / 4;
        String[] s = {"Rename", "Move back", "Move on", "Delete"}; int[] id = {RENAME, LEFT, RIGHT, DELETE};
        for (int i = 0; i < 4; i++) button(40 + i * (q + 14), 150, 40 + i * (q + 14) + q, 236, s[i], null, id[i], 0, false);
        write("Name: " + (b.name.isEmpty() ? "(what it does)" : b.name), 40, 290, 32, c[5], 0, false, w - 80);
        int cols = 4, rows = (ACTS.length + cols - 1) / cols;
        float y = 320, tall = Math.min(120, (end - y - 16 - 12 * (rows - 1)) / rows);
        for (int i = 0; i < ACTS.length; i++) {
            float l = 40 + i % cols * (q + 14), t = y + i / cols * (tall + 12);
            button(l, t, l + q, t + tall, ACTS[i], null, PICK, i, b.act == i);
        }
    }

    // ---- map: north up; x grows to the east and z to the north ----

    private float sx(float x) { return w / 2 + (x - mapX) * zoom; }
    private float sy(float z, float end) { return end / 2 - (z - mapZ) * zoom; }

    static String areaName(int a) {
        if (a == 60) return "The Lands Between";
        if (a == 61) return "Realm of Shadow";
        if (a == 62) return "Underground";
        switch (a / 10000) {
            case 10: return "Stormveil Castle"; case 11: return a / 100 % 100 == 10 ? "Roundtable Hold" : "Leyndell"; case 12: return "Underground"; case 13: return "Crumbling Farum Azula"; case 14: return "Raya Lucaria";
            case 15: return "Haligtree"; case 16: return "Volcano Manor"; case 18: return "Stranded Graveyard"; case 19: return "Fractured Marika"; case 30: return "Catacombs"; case 31: return "Cave";
            case 32: return "Tunnel"; case 34: return "Divine Tower"; case 35: return "Subterranean Shunning-Grounds"; case 39: return "Ruin-Strewn Precipice"; default: return "Indoors";
        }
    }

    private void map(float end) {
        if (place != null && follow && fitStep == 0) { mapArea = place.area; mapX = place.x; mapZ = place.z; }
        if (mapArea == 0) {
            write(place == null ? "The map starts once your position is found" : "", w / 2, end / 2 - 10, 36, c[6], 1, false, w - 80);
            write("Load your character and walk around for a moment", w / 2, end / 2 + 44, 30, c[6], 1, false, w - 80);
            return;
        }
        ThorStore.Area a = store.area(mapArea);
        g.save(); g.clipRect(0, 0, w, end);
        if (fitStep > 0) { fitting(end); g.restore(); return; }
        boolean real = art != null && art.ready() && mapArea <= 62, pic = !real && picture != null && a.scale != 0;
        if (real) tiles(a, end);
        else if (pic) {
            float l = sx(-a.dx / a.scale), t = sy(a.dz / a.scale, end), k = zoom / a.scale;
            box.set(l, t, l + picture.getWidth() * k, t + picture.getHeight() * k); g.drawBitmap(picture, null, box, image);
        } else {
            float half = w / 2 / zoom, tall = end / 2 / zoom, s = 32 * zoom;
            int x0 = (int) Math.floor((mapX - half) / 32) , x1 = (int) Math.floor((mapX + half) / 32), z0 = (int) Math.floor((mapZ - tall) / 32), z1 = (int) Math.floor((mapZ + tall) / 32);
            fill.setColor(c[2]);
            for (int z = z0; z <= z1; z++) {   // each row's neighbouring cells as one rectangle
                int from = Integer.MIN_VALUE;
                for (int x = x0; x <= x1 + 1; x++) {
                    boolean on = x <= x1 && a.cells.contains(ThorStore.cell(x, z));
                    if (on && from == Integer.MIN_VALUE) from = x;
                    if (!on && from != Integer.MIN_VALUE) { box.set(sx(from * 32), sy(z * 32, end) - s, sx(x * 32), sy(z * 32, end) + 0.5f); g.drawRect(box, fill); from = Integer.MIN_VALUE; }
                }
            }
            fill.setColor(c[3]);
            for (int x = (int) Math.ceil((mapX - half) / 256); x * 256 <= mapX + half; x++) { box.set(sx(x * 256), 0, sx(x * 256) + 2, end); g.drawRect(box, fill); }
            for (int z = (int) Math.ceil((mapZ - tall) / 256); z * 256 <= mapZ + tall; z++) { box.set(0, sy(z * 256, end), w, sy(z * 256, end) + 2); g.drawRect(box, fill); }
        }
        for (ThorStore.Pin p : a.pins) {
            float x = sx(p.x), y = sy(p.z, end);
            if (x < -40 || x > w + 40 || y < -40 || y > end + 40) continue;
            int k = p.kind == ThorStore.PIN_GRACE ? GRACE : p.kind == ThorStore.PIN_BOSS ? HP : p.kind == ThorStore.PIN_DEATH ? DEATH : MINE;
            float r = p == chosen ? 21 : 15;
            fill.setColor(0xFF000000); g.drawCircle(x, y, r + 4, fill); fill.setColor(k); g.drawCircle(x, y, r, fill);
            if (p.kind == ThorStore.PIN_DEATH) { fill.setColor(0xFF000000); g.drawCircle(x, y, r * 0.45f, fill); }
        }
        if (place != null && place.area == mapArea) arrow(sx(place.x), sy(place.z, end));
        g.restore();
        zone(0, 0, w, end, 0, 0);
        rect(24, 20, 44 + 560, 92, 18, c[1]);
        write(areaName(place != null && place.area == mapArea ? place.block : mapArea), 48, 69, 34, c[5], 0, true, 530);
        String state = art == null || real ? "" : art.state();
        if (!state.isEmpty()) { rect(24, 100, 604, 152, 14, c[1]); write(state, 44, 136, 26, c[6], 0, false, 540); }
        float r = w - 24, l = r - 178, t = 20;
        button(l, t, r, t + 92, "+", null, ZOOM, 1, false); button(l, t + 104, r, t + 196, "\u2212", null, ZOOM, 0, false);
        button(l, t + 208, r, t + 300, "Follow", null, FOLLOW, 0, follow); button(l, t + 312, r, t + 404, "Pin", null, PIN, 0, false);
        button(l, t + 416, r, t + 508, "Layer", null, MAPAREA, mapArea == 60 ? 62 : mapArea == 62 ? 61 : 60, false);
        if (!real) button(l, t + 520, r, t + 612, "Image", null, PICTURE, 0, pic);
        if (chosen != null) {
            rect(24, end - 118, w - 200, end - 20, 20, c[3]); rect(27, end - 115, w - 203, end - 23, 17, c[1]);
            write(chosen.name, 54, end - 56, 34, c[5], 0, false, w - 480);
            button(w - 390, end - 106, w - 215, end - 32, "Remove", null, UNPIN, 0, false);
        }
    }

    /** The game's map: its coarse level under the fine one. With "hide" on, bare paper where the player has not walked since the second screen came */
    private void tiles(ThorStore.Area a, float end) {
        g.drawColor(0xFF17140F);
        boolean hide = store.on("hidemap", false);
        int layer = mapArea == 61 ? ThorMapArt.SHADOW : mapArea == 62 ? ThorMapArt.UNDER : ThorMapArt.WORLD;
        level(a, layer, 1, end, hide, false);
        if (hide || zoom * u > 0.3f) level(a, layer, 0, end, hide, true);
    }
    private void level(ThorStore.Area a, int layer, int level, float end, boolean hide, boolean walked) {
        int span = ThorMapArt.SPAN[level], n = ThorMapArt.SIDE[level];
        double left = mapX - w / 2 / zoom - ORIGIN_X, right = mapX + w / 2 / zoom - ORIGIN_X, top = ORIGIN_Z - (mapZ + end / 2 / zoom), low = ORIGIN_Z - (mapZ - end / 2 / zoom);
        for (int row = Math.max(0, (int) Math.floor(top / span)); row < n && row * span < low; row++) for (int x = Math.max(0, (int) Math.floor(left / span)); x < n && x * span < right; x++) {
            if (hide && walked && !been(a, x * span + ORIGIN_X, ORIGIN_Z - (row + 1) * span, span)) continue;
            Bitmap b = art.tile(ThorMapArt.key(layer, level, x, n - 1 - row), !hide || walked);
            if (b == null) continue;
            float l = sx(x * span + ORIGIN_X), t = sy(ORIGIN_Z - row * span, end), k = span * zoom;
            box.set(l, t, l + k + 0.6f, t + k + 0.6f); g.drawBitmap(b, null, box, image);
        }
    }
    /** The map's corner in metres: its pixel is a metre, its middle tile's origin the world's (28, 64), half a tile in */
    static final int ORIGIN_X = 28 * 256 - 128, ORIGIN_Z = 64 * 256 + 128;
    private static boolean been(ThorStore.Area a, int x, int z, int span) {
        for (int i = x / 32; i < (x + span) / 32; i++) for (int k = z / 32; k < (z + span) / 32; k++) if (a.cells.contains(ThorStore.cell(i, k))) return true;
        return false;
    }

    private void arrow(float x, float y) {
        fill.setColor(0xFF000000); g.drawCircle(x, y, 23, fill); fill.setColor(c[4]); g.drawCircle(x, y, 18, fill);
        if (!moved) return;
        for (int i = 1; i <= 3; i++) { float d = 18 + i * 8; g.drawCircle(x + (float) Math.sin(heading) * d, y - (float) Math.cos(heading) * d, 11 - i * 2.6f, fill); }
    }

    /** Placing the user's picture: they drag it until the mark is on where they stand, twice, a good walk apart */
    private void fitting(float end) {
        float pw = picture.getWidth() * fitScale, ph = picture.getHeight() * fitScale;
        box.set(w / 2 - fitX * fitScale, end / 2 - fitY * fitScale, w / 2 - fitX * fitScale + pw, end / 2 - fitY * fitScale + ph);
        g.drawBitmap(picture, null, box, image);
        fill.setColor(0xFF000000); box.set(w / 2 - 60, end / 2 - 4, w / 2 + 60, end / 2 + 4); g.drawRect(box, fill); box.set(w / 2 - 4, end / 2 - 60, w / 2 + 4, end / 2 + 60); g.drawRect(box, fill);
        fill.setColor(c[4]); box.set(w / 2 - 58, end / 2 - 2, w / 2 + 58, end / 2 + 2); g.drawRect(box, fill); box.set(w / 2 - 2, end / 2 - 58, w / 2 + 2, end / 2 + 58); g.drawRect(box, fill);
        zone(0, 0, w, end, 0, 0);
        rect(24, 20, w - 200, 150, 18, c[1]);
        wrap(fitStep == 1 ? "Drag the picture until the cross is exactly where you are standing, then tap Here." : "Now travel at least 500 m away, line it up again and tap Here.", 48, 68, 32, c[5], w - 270, true);
        button(w - 174, 20, w - 24, 112, "+", null, ZOOM, 1, false); button(w - 174, 124, w - 24, 216, "\u2212", null, ZOOM, 0, false);
        button(w / 2 - 330, end - 120, w / 2 - 10, end - 24, "Cancel", null, FITOFF, 0, false); button(w / 2 + 10, end - 120, w / 2 + 330, end - 24, "Here", null, FITOFF, 1, true);
    }

    void startFit() {
        if (picture == null) return;
        fitStep = 1; fitA = null; fitScale = Math.max(0.05f, Math.min(4, 1600f / Math.max(picture.getWidth(), picture.getHeight()))); fitX = picture.getWidth() / 2f; fitY = picture.getHeight() / 2f; tab = MAP;
    }

    /** The scale and offsets from two places: picture = metres * scale + offset, z upwards. False when they are too close or do not agree */
    static boolean fit(float[] a, float[] b, ThorStore.Area to) {
        double wx = b[0] - a[0], wz = b[1] - a[1], ix = b[2] - a[2], iy = -(b[3] - a[3]), d = wx * wx + wz * wz, i = ix * ix + iy * iy;
        if (d < 300 * 300 || i < 9) return false;
        double cos = (wx * ix + wz * iy) / Math.sqrt(d * i);
        if (cos < 0.94) return false;   // north is not up on it, or one mark was off by a lot
        double s = Math.sqrt(i / d);
        to.scale = (float) s;
        to.dx = (float) ((a[2] + b[2]) / 2 - (a[0] + b[0]) / 2.0 * s); to.dz = (float) ((a[3] + b[3]) / 2 + (a[1] + b[1]) / 2.0 * s);
        to.dirty = true;
        return true;
    }

    // ---- lists ----

    private boolean seen(float t, float b, float top, float end) { return b > top && t < end; }
    private void row(float t, float tall, String s, String right, int id, int arg, boolean open, boolean done, float top, float end) {
        if (!seen(t, t + tall, top, end)) return;
        rect(40, t, w - 40, t + tall - 10, 16, held(id, arg) ? c[2] : c[1]);
        write(s, 66, t + tall / 2 + 8, 36, done ? c[6] : open ? c[4] : c[5], 0, true, w - 330);
        write(right, w - 66, t + tall / 2 + 8, 30, done ? c[4] : c[6], 2, false, 220);
        zone(40, Math.max(top, t), w - 40, Math.min(end, t + tall - 10), id, arg);
    }
    private float tick(float y, String s, String sub, boolean on, int id, int arg, float top, float end) {
        float t = y, below = wrap(s, 130, y + 38, 31, c[5], w - 220, false);
        if (sub != null && !sub.isEmpty()) below += 34 * big;
        float tall = Math.max(68, below - t + 2);
        if (seen(t, t + tall, top, end)) {
            rect(70, t + 10, 110, t + 50, 9, on ? c[4] : c[3]); if (!on) rect(74, t + 14, 106, t + 46, 7, held(id, arg) ? c[2] : c[0]);
            float q = wrap(s, 130, y + 38, 31, on ? c[6] : c[5], w - 220, true);
            if (sub != null && !sub.isEmpty()) write(sub, 130, q, 27, c[6], 0, false, w - 220);
            zone(40, Math.max(top, t), w - 40, Math.min(end, t + tall), id, arg);
        }
        return t + tall;
    }

    boolean done(ThorStore.Quest q, int i) { int f = q.flags.get(i); return store.ticks.contains(ThorStore.key(q, i)) || f != 0 && flags != null && flags.contains(f); }
    boolean beaten(int flag) { return flags != null && flags.contains(flag) || store.ticks.contains("boss\t" + flag); }

    private void quests(float end) {
        float top = 200, y = top - scroll[QUESTS];
        g.save(); g.clipRect(0, top, w, end);
        if (!bosses) {
            for (int i = 0; i < store.quests.size(); i++) {
                ThorStore.Quest q = store.quests.get(i);
                int n = 0; for (int k = 0; k < q.steps.size(); k++) if (done(q, k)) n++;
                row(y, 92, q.name, n + " / " + q.steps.size(), QUEST, i, openQuest == i, n == q.steps.size(), top, end); y += 92;
                if (openQuest != i) continue;
                y = wrap("Starts: " + q.start, 66, y + 34, 30, c[6], w - 132, true);
                if (!q.warning.isEmpty()) y = wrap("Careful: " + q.warning, 66, y + 2, 30, 0xFFF08A7C, w - 132, true);
                y -= 18;
                for (int k = 0; k < q.steps.size(); k++) y = tick(y, q.steps.get(k), null, done(q, k), STEP, i << 8 | k, top, end);
                y += 20;
            }
        } else {
            boolean hide = store.on("hidebosses", false);
            for (int i = 0; i < store.regions.size(); i++) {
                ThorStore.Region r = store.regions.get(i);
                int n = 0; for (ThorStore.Boss b : r.bosses) if (beaten(b.flag)) n++;
                row(y, 92, r.name, n + " / " + r.bosses.size(), REGION, i, openRegion == i, n == r.bosses.size(), top, end); y += 92;
                if (openRegion != i) continue;
                for (int k = 0; k < r.bosses.size(); k++) {
                    ThorStore.Boss b = r.bosses.get(k); boolean on = beaten(b.flag);
                    y = tick(y, !on && hide ? "Not beaten yet" : b.name, !on && hide ? "" : b.place, on, BOSS, i << 8 | k, top, end);
                }
                y += 20;
            }
        }
        g.restore();
        reach = Math.max(0, y + scroll[QUESTS] - end + 20);
        int n = 0, all = 0, gr = 0;
        for (ThorStore.Region r : store.regions) for (ThorStore.Boss b : r.bosses) { all++; if (beaten(b.flag)) n++; }
        if (flags != null) for (int f : store.graces) if (flags.contains(f)) gr++;
        float half = (w - 94) / 2;
        button(40, 20, 40 + half, 104, "Quests", null, SIDE, 0, !bosses); button(54 + half, 20, w - 40, 104, "Bosses", null, SIDE, 1, bosses);
        write("Bosses " + n + " / " + all, 40, 164, 32, c[5], 0, false, 0);
        write(flags != null ? "Graces " + gr + " / " + store.graces.length : "Automatic tracking is not on yet", w - 40, 164, 32, flags != null ? c[5] : c[6], 2, false, 0);
    }

    private float head(String s, float y) { write(s, 40, y + 38, 32, c[4], 0, true, 0); return y + 56; }
    private float choices(String[] s, int id, int on, float y, int cols) {
        float gap = 12, wide = (w - 80 - gap * (cols - 1)) / cols;
        for (int i = 0; i < s.length; i++) { float l = 40 + i % cols * (wide + gap), t = y + i / cols * 98; button(l, t, l + wide, t + 86, s[i], null, id, i, on == i); }
        return y + (s.length + cols - 1) / cols * 98;
    }
    static final int[] CAPS = {0, 45, 40, 30, 20};

    private void settings(float end) {
        float y = 116 - scroll[SETTINGS];
        g.save(); g.clipRect(0, 116, w, end);
        if (speedPage) { speed(y, end); return; }
        y = head("Graphics", y);
        y = choices(new String[] {"Performance", "Balanced", "Original", "Max"}, GFX, graphics == 3 ? 0 : graphics == 2 ? 1 : graphics == 1 ? 2 : graphics == 0 ? 3 : -1, y, 4);
        if (!graphicsInfo.isEmpty()) { write(graphicsInfo, 40, y + 26, 28, c[6], 0, false, w - 80); y += 40; }
        y = head("Frame rate cap", y);
        int at = -1; for (int i = 0; i < CAPS.length; i++) if (CAPS[i] == cap) at = i;
        y = choices(new String[] {"60", "45", "40", "30", "20"}, FPS, at, y, 5);
        if (frameGenThere) { y = head("Frame generation", y); y = choices(new String[] {"Off", "On"}, GEN, frameGen ? 1 : 0, y, 2); }
        y = head("Theme", y);
        y = choices(THEMES, THEME, store.num("theme", 0), y, 3);
        y = head("Second screen", y);
        String[] s = {"Notes page", "Larger text", "Hide names of bosses you have not beaten", "Smaller status, bigger buttons", "Hide map areas I have not walked through"}; boolean[] or = {true, false, false, false, false};
        for (int i = 0; i < s.length; i++) y = tick(y, s[i], null, store.on(TOGGLES[i], or[i]), TOGGLE, i, 0, end);
        y += 10;
        button(40, y, w - 40, y + 86, "Pouch names on the wrong buttons? Tap to shuffle", null, ORDER, 0, false); y += 98;
        button(40, y, w - 40, y + 86, "Clear dropped runes", null, CLEAR, 0, false); y += 98;
        if (picture != null) { button(40, y, w - 40, y + 86, "Line up the map picture again", null, REFIT, 0, false); y += 98; }
        y = head("Game data", y);
        y = wrap(check, 40, y + 30, 30, c[6], w - 80, true);
        y = wrap("Your notes, pins and buttons are in " + store.dir, 40, y + 4, 27, c[6], w - 80, true);
        g.restore();
        reach = Math.max(0, y + scroll[SETTINGS] - end + 10);
        pages();   // last: what scrolled under it, or under the tabs, cannot be touched there
    }
    private void pages() {
        rect(0, 0, w, 114, 0, c[0]); zone(0, 0, w, 114, 0, 0);
        float half = (w - 94) / 2;
        button(40, 20, 40 + half, 104, "Settings", null, PAGE, 0, !speedPage); button(54 + half, 20, w - 40, 104, "Speed", null, PAGE, 1, speedPage);
    }

    private boolean testing() { return speed.running() || cool.running(); }

    /** What makes the game faster: the GPU driver, engine switches measured on this device, and what each graphics setting costs here */
    private void speed(float y, float end) {
        boolean busy = testing();
        y = head("Now: " + perf, y);
        y = wrap(cool.running() ? cool.status : busy || !speed.status.isEmpty() ? speed.status : "Stand still somewhere busy, like Limgrave outdoors, then start a test. Nothing is kept unless it helps.", 40, y + 30, 30, busy ? c[5] : c[6], w - 80, true) + 4;
        if (busy) { button(40, y, w - 40, y + 86, "Stop", null, TEST, 2, true); y += 104; }
        else {
            float half = (w - 94) / 2;
            button(40, y, 40 + half, y + 100, "Test speed options", "about 3 minutes", TEST, 0, false); button(54 + half, y, w - 40, y + 100, "Test graphics costs", "about 4 minutes", TEST, 1, false); y += 118;
        }
        y = head("Run cooler", y);
        y = wrap(heat, 40, y + 30, 30, c[5], w - 80, true) + 4;
        for (int i = 0; i < cool.options.length; i++) {
            ThorCool.Option o = cool.options[i];
            if (o.there()) y = tick(y, o.name, o.result.isEmpty() ? o.note : o.result, store.on("cool-" + o.key, false), COOL, i, 0, end);
        }
        if (!busy) {
            if (!cool.status.isEmpty()) y = wrap(cool.status, 40, y + 30, 28, c[6], w - 80, true) + 4;
            button(40, y, w - 40, y + 100, "Measure and keep what saves power", "about 5 minutes, unplugged", COOLTEST, 0, false); y += 118;
        }
        y = head("Speed options", y);
        for (int i = 0; i < speed.options.length; i++) {
            ThorSpeed.Option o = speed.options[i];
            y = tick(y, o.name, o.result.isEmpty() ? o.note.isEmpty() ? "Not tested yet" : o.note : o.result, store.on("speed-" + o.key, false), OPTION, i, 0, end);
        }
        if (speed.costed) {
            y = head("What each graphics setting costs here", y + 8);
            Integer[] order = new Integer[ThorSpeed.FIELDS];
            for (int i = 0; i < order.length; i++) { int k = i; while (k > 0 && speed.saved[order[k - 1]] < speed.saved[i]) { order[k] = order[k - 1]; k--; } order[k] = i; }
            for (Integer f : order) {
                write(EldenGraphics.FIELDS[f], 40, y + 34, 31, c[5], 0, false, w - 320);
                write(speed.saved[f] < 0.3 ? "about nothing" : String.format(Locale.US, "%.1f ms a frame", speed.saved[f]), w - 40, y + 34, 31, speed.saved[f] >= 0.5 ? c[4] : c[6], 2, false, 0); y += 50;
            }
            if (!busy) { y += 8; button(40, y, w - 40, y + 86, "Lower the costliest ones", null, LIGHTER, 0, false); y += 98; }
        }
        y = head("From the next start of the game", y + 8);
        y = tick(y, "Asterwake's GPU driver", driverInfo, driverOn, DRIVER, 0, 0, end);
        y = tick(y, "Put the game's main threads first", "Fewer long stutters in Asterwake's Thor tests", threadsOn, THREADS, 0, 0, end);
        g.restore();
        reach = Math.max(0, y + scroll[SETTINGS] - end + 20);
        pages();
    }

    private void notes(float end) {
        float y = 110 - scroll[NOTES];
        g.save(); g.clipRect(0, 100, w, end);
        if (store.notes.isEmpty()) write("Locked doors, NPCs, places to come back to", w / 2, end / 2, 34, c[6], 1, false, w - 80);
        for (int i = 0; i < store.notes.size(); i++) {
            float below = wrap(store.notes.get(i), 66, y + 50, 33, c[5], w - 290, false), tall = Math.max(92, below - y);
            if (seen(y, y + tall, 100, end)) {
                rect(40, y, w - 40, y + tall - 10, 16, held(NOTE, i) ? c[2] : c[1]);
                wrap(store.notes.get(i), 66, y + 50, 33, c[5], w - 290, true);
                write("Delete", w - 66, y + 50, 29, held(NOTEDEL, i) ? c[4] : c[6], 2, false, 0);
                zone(40, Math.max(100, y), w - 190, Math.min(end, y + tall - 10), NOTE, i); zone(w - 190, Math.max(100, y), w - 40, Math.min(end, y + tall - 10), NOTEDEL, i);
            }
            y += tall;
        }
        g.restore();
        reach = Math.max(0, y + scroll[NOTES] - end + 20);
        write("Notes", 40, 68, 40, c[5], 0, true, 0);
        button(w - 260, 14, w - 40, 92, "+ New", null, NOTENEW, 0, false);
    }

    // ---- keyboard ----

    private static final String[] KEYS = {"1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,.?"};
    private void keyboard() {
        write(typing == 1 ? "Button name" : "Note", 40, 60, 34, c[6], 0, true, 0);
        rect(40, 84, w - 40, h - 640, 18, c[3]); rect(43, 87, w - 43, h - 643, 15, c[1]);
        String s = typed + "|";
        g.save(); g.clipRect(43, 87, w - 43, h - 643);
        float need = wrap(s, 66, 140, 38, c[5], w - 140, false), over = Math.max(0, need - (h - 660));
        wrap(s, 66, 140 - over, 38, c[5], w - 140, true);
        g.restore();
        float gap = 8, one = (w - 40 - 9 * gap) / 10, y = h - 620, tall = 108;
        for (String k : KEYS) {
            for (int i = 0; i < k.length(); i++) { char ch = k.charAt(i); if (caps) ch = Character.toUpperCase(ch); float l = 20 + i * (one + gap); button(l, y, l + one, y + tall, String.valueOf(ch), null, KEY, ch, false); }
            y += tall + gap;
        }
        float q = (w - 40 - 4 * gap) / 10;
        button(20, y, 20 + 1.6f * q, y + tall, caps ? "abc" : "ABC", null, KEY, 1, false);
        button(20 + 1.6f * q + gap, y, 20 + 5 * q + gap, y + tall, "Space", null, KEY, ' ', false);
        button(20 + 5 * q + 2 * gap, y, 20 + 6.6f * q + 2 * gap, y + tall, "Back", null, KEY, 8, false);
        button(20 + 6.6f * q + 3 * gap, y, 20 + 8.2f * q + 3 * gap, y + tall, "Cancel", null, KEY, 27, false);
        button(20 + 8.2f * q + 4 * gap, y, w - 20, y + tall, "Done", null, KEY, 10, true);
    }
    private void key(int k) {
        if (k == 1) caps = !caps;
        else if (k == 8) { if (!typed.isEmpty()) typed = typed.substring(0, typed.length() - 1); }
        else if (k == 27) typed = null;
        else if (k == 10) {
            String s = typed.trim(); typed = null;
            if (typing == 1) { if (edited >= 0 && edited < store.buttons.size()) store.buttons.get(edited).name = s; }
            else if (noteAt < 0) { if (!s.isEmpty()) store.notes.add(0, s.startsWith("#") ? " " + s : s); }
            else if (noteAt < store.notes.size()) { if (s.isEmpty()) store.notes.remove(noteAt); else store.notes.set(noteAt, s.startsWith("#") ? " " + s : s); }
            store.touch();
        } else if (typed.length() < (typing == 1 ? 24 : 400)) { typed += (char) k; caps = k == '.' || k == '?' || caps && k == ' '; }
        if (typed != null && typed.isEmpty()) caps = true;
    }
    private void type(int what, int at, String was) { typing = what; noteAt = at; typed = was; caps = was.isEmpty(); }

    // ---- touch ----

    private Zone hit(float x, float y) { for (int i = zones.size() - 1; i >= 0; i--) { Zone z = zones.get(i); if (x >= z.l && x < z.r && y >= z.t && y < z.b) return z; } return null; }
    private boolean mapped() { return tab == MAP && typed == null; }

    /** action 0 down, 1 up, 2 move, 3 cancel; a second finger's distance in pixels, 0 without one */
    void touch(int action, float px, float py, float spread) {
        synchronized (store) {
            float x = px / u, y = py / u;
            if (action == 0) {
                if (dim) { dim = false; down = null; host.redraw(); return; }   // the first touch only wakes it
                down = hit(x, y); downX = lastX = x; downY = lastY = y; dragged = false; pinch = 0;
                if (down != null && (down.id == ACT || down.id == KEY)) { int id = down.id, arg = down.arg; if (id == ACT) host.act(arg & 255); else { key(arg); if (typed == null) { zones.clear(); down = null; } } }   // at once: the finger's lift would add delay
            } else if (action == 2) {
                if (spread > 0) {
                    if (pinch > 0 && mapped()) zoomBy(spread / pinch);
                    pinch = spread; dragged = true; lastX = x; lastY = y; host.redraw(); return;
                }
                if (pinch > 0) { pinch = 0; lastX = x; lastY = y; }
                boolean move = typed == null && (down == null || down.id != ACT);
                if (!dragged && move && Math.hypot(x - downX, y - downY) > 22) dragged = true;
                if (dragged) {
                    if (mapped()) {
                        if (fitStep > 0) { fitX -= (x - lastX) / fitScale; fitY -= (y - lastY) / fitScale; }
                        else { follow = false; mapX -= (x - lastX) / zoom; mapZ += (y - lastY) / zoom; }
                    } else scroll[tab] = Math.max(0, Math.min(reach, scroll[tab] - (y - lastY)));
                }
                lastX = x; lastY = y;
            } else {
                Zone z = down; down = null;
                if (action == 1 && z != null && !dragged && z.id != ACT && z.id != KEY && hit(x, y) != null && hit(x, y).id == z.id && hit(x, y).arg == z.arg) { tap(z, x, y); zones.clear(); }   // what was drawn is out of date: nothing to touch until the next draw
            }
            host.redraw();
        }
    }
    private void zoomBy(float k) {
        if (fitStep > 0) fitScale = Math.max(0.03f, Math.min(8, fitScale * k)); else zoom = Math.max(0.04f, Math.min(6, zoom * k));
    }
    private void toggle(String key) { if (!store.ticks.remove(key)) store.ticks.add(key); store.touch(); }

    private void tap(Zone z, float x, float y) {
        int a = z.arg;
        switch (z.id) {
            case TAB: tab = a; editing = false; edited = -1; chosen = null; fitStep = 0; break;
            case OFF: dim = true; break;
            case EDIT: if (edited >= 0) edited = -1; else editing = !editing; break;
            case SLOT: edited = a; break;
            case ADD: store.buttons.add(new ThorStore.Button("", 0)); edited = store.buttons.size() - 1; store.touch(); break;
            case PICK: store.buttons.get(edited).act = a; store.touch(); break;
            case RENAME: type(1, edited, store.buttons.get(edited).name); break;
            case LEFT: case RIGHT: {
                int to = edited + (z.id == LEFT ? -1 : 1);
                if (to >= 0 && to < store.buttons.size()) { store.buttons.add(to, store.buttons.remove(edited)); edited = to; store.touch(); }
                break;
            }
            case DELETE: if (store.buttons.size() > 1) { store.buttons.remove(edited); edited = -1; store.touch(); } break;
            case ZOOM: zoomBy(a == 1 ? 1.5f : 1 / 1.5f); break;
            case FOLLOW: follow = !follow; break;
            case PIN: if (place != null) { store.pin(place.area, ThorStore.PIN_MINE, place.x, place.z, "My pin " + (store.area(place.area).pins.size() + 1)); follow = true; } break;
            case PICTURE: host.pickImage(); break;
            case UNPIN: store.unpin(mapArea, chosen); chosen = null; break;
            case MAPAREA: mapArea = a; follow = false; chosen = null; centre(); break;
            case SIDE: bosses = a == 1; scroll[QUESTS] = 0; break;
            case QUEST: openQuest = openQuest == a ? -1 : a; break;
            case STEP: { ThorStore.Quest q = store.quests.get(a >> 8); toggle(ThorStore.key(q, a & 255)); break; }
            case REGION: openRegion = openRegion == a ? -1 : a; break;
            case BOSS: toggle("boss\t" + store.regions.get(a >> 8).bosses.get(a & 255).flag); break;
            case GFX: if (!testing()) host.graphics(3 - a); break;
            case FPS: if (!testing()) host.fps(CAPS[a]); break;
            case GEN: host.frameGen(a == 1); break;
            case THEME: store.put("theme", a); break;
            case TOGGLE: store.put(TOGGLES[a], store.on(TOGGLES[a], a == 0) ? 0 : 1); break;
            case ORDER: store.put("pouch", (store.num("pouch", 0) + 1) % ORDERS.length); tab = HOME; break;
            case CLEAR: store.put("dropped", 0); store.clearDeath(); break;
            case PAGE: speedPage = a == 1; scroll[SETTINGS] = 0; break;
            case TEST: if (a == 2) { speed.stop("Stopped"); cool.stop("Stopped"); } else host.test(a == 1); break;
            case COOL: if (!testing()) host.cool(a); break;
            case COOLTEST: if (!testing()) host.coolTest(); break;
            case OPTION: if (!testing()) host.option(a); break;
            case DRIVER: host.driver(!driverOn); break;
            case THREADS: host.threads(!threadsOn); break;
            case LIGHTER: host.lighter(); break;
            case REFIT: follow = true; startFit(); break;
            case NOTENEW: type(2, -1, ""); break;
            case NOTE: type(2, a, store.notes.get(a)); break;
            case NOTEDEL: store.notes.remove(a); store.touch(); break;
            case FITOFF: here(a == 1); break;
            case 0: if (tab == MAP && fitStep == 0) choose(x, y); break;
            default: break;
        }
    }
    private void centre() {   // a map the player is not on: the middle of what is known
        double sx = 0, sz = 0; int n = 0;
        for (Long k : store.area(mapArea).cells) { sx += (int) (k >> 32) * 32.0; sz += (int) (long) k * 32.0; n++; }
        if (place != null && place.area <= 62 && mapArea <= 62 && (place.area == 61) == (mapArea == 61)) { mapX = place.x; mapZ = place.z; }   // the same spot, above or below
        else if (n > 0) { mapX = (float) (sx / n); mapZ = (float) (sz / n); }
        else if (mapArea <= 62) { mapX = ORIGIN_X + ThorMapArt.MAP / 2f; mapZ = ORIGIN_Z - ThorMapArt.MAP / 2f; zoom = 0.1f; }
    }
    private void choose(float x, float y) {
        chosen = null; double near = 48;
        for (ThorStore.Pin p : store.area(mapArea).pins) { double d = Math.hypot(sx(p.x) - x, sy(p.z, h - 104) - y); if (d < near) { near = d; chosen = p; } }
    }
    private void here(boolean yes) {
        if (!yes) { fitStep = 0; return; }
        if (place == null) return;
        float[] at = {place.x, place.z, fitX, fitY};
        if (fitStep == 1) { fitA = at; mapArea = place.area; fitStep = 2; return; }
        if (place.area == mapArea && fit(fitA, at, store.area(mapArea))) { fitStep = 0; follow = true; notice = "Picture placed"; }
        else notice = "Those two spots do not line up. Move further away or start over";
        noticeUntil = Long.MAX_VALUE / 2;   // draw gives it a real end
    }
    boolean fitting() { return fitStep > 0; }
}

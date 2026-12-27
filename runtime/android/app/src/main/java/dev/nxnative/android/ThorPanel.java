package dev.nxnative.android;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/** What the second screen shows and where its buttons are (ThorScreen owns the window). Laid out from the view's size, so any second display works. */
final class ThorPanel {
    static final int NONE = -1, MAP = 0, MENU = 1, ITEM = 2, SPELL = 3, UP = 4, LEFT = 5, RIGHT = 6, DOWN = 7, DIM = 8, COUNT = 9;
    private static final String[] TITLES = {"Map", "Menu", "First item", "First spell", "Up", "Left", "Right", "Down", "Screen off"};
    private static final int BG = 0xFF0C0B09, CARD = 0xFF191713, PRESS = 0xFF4A3D1F, LINE = 0xFF3A342A, GOLD = 0xFFD9B667, TEXT = 0xFFF1EADB, SOFT = 0xFFA79D8A,
            HP = 0xFFB23A32, FP = 0xFF3F72B8, ST = 0xFF4E9350;

    ThorMemory.Status status;
    String message = "", perf = "", session = "";
    int deaths, pressed = NONE;
    boolean dim;
    private final RectF[] boxes = new RectF[COUNT];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float w, h, u;

    ThorPanel() { for (int i = 0; i < COUNT; i++) boxes[i] = new RectF(); }

    void size(int width, int height) {
        w = width; h = height; u = Math.min(w / 1080f, h / 1240f);
        float m = 40 * u, g = 20 * u, half = (w - 2 * m - g) / 2;
        float top = 510 * u, bottom = h - m;
        float quick = 130 * u, y2 = top + quick + g;
        boxes[MAP].set(m, top, m + half, top + quick); boxes[MENU].set(m + half + g, top, w - m, top + quick);
        boxes[ITEM].set(m, y2, m + half, y2 + quick); boxes[SPELL].set(m + half + g, y2, w - m, y2 + quick);
        float py = y2 + quick + 74 * u, dimH = 76 * u, ph = (bottom - dimH - g - py - g) / 2, third = (w - 2 * m - 2 * g) / 3;
        boxes[UP].set(m + third + g, py, m + 2 * third + g, py + ph);
        boxes[LEFT].set(m, py + ph / 2 + g / 2, m + third, py + ph * 1.5f + g / 2);
        boxes[RIGHT].set(w - m - third, py + ph / 2 + g / 2, w - m, py + ph * 1.5f + g / 2);
        boxes[DOWN].set(m + third + g, py + ph + g, m + 2 * third + g, py + 2 * ph + g);
        boxes[DIM].set(m, bottom - dimH, w - m, bottom);
    }

    int hit(float x, float y) {
        for (int i = 0; i < COUNT; i++) if (boxes[i].contains(x, y)) return i;
        return NONE;
    }

    private void say(Canvas c, String s, float x, float base, float size, int color, Paint.Align align, boolean bold) {
        text.setTextSize(size * u); text.setColor(color); text.setTextAlign(align); text.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        c.drawText(s, x, base, text);
    }

    private void bar(Canvas c, String name, int now, int max, int color, float y) {
        float x = 130 * u, end = w - 250 * u, bh = 40 * u;
        say(c, name, 40 * u, y + 33 * u, 34, SOFT, Paint.Align.LEFT, true);
        fill.setColor(LINE); r.set(x, y, end, y + bh); c.drawRoundRect(r, 8 * u, 8 * u, fill);
        float at = max > 0 ? Math.min(1f, now / (float) max) : 0;
        if (at > 0) { fill.setColor(color); r.set(x, y, x + (end - x) * at, y + bh); c.drawRoundRect(r, 8 * u, 8 * u, fill); }
        say(c, now + " / " + max, w - 40 * u, y + 33 * u, 34, TEXT, Paint.Align.RIGHT, false);
    }

    void draw(Canvas c) {
        if (dim) { c.drawColor(0xFF000000); return; }
        c.drawColor(BG);
        say(c, perf, 40 * u, 62 * u, 32, SOFT, Paint.Align.LEFT, false);
        say(c, session, w - 40 * u, 62 * u, 32, SOFT, Paint.Align.RIGHT, false);
        if (status != null) {
            bar(c, "HP", status.hp, status.maxHp, HP, 105 * u);
            bar(c, "FP", status.fp, status.maxFp, FP, 170 * u);
            bar(c, "ST", status.stamina, status.maxStamina, ST, 235 * u);
            say(c, "Runes held", 40 * u, 345 * u, 32, SOFT, Paint.Align.LEFT, false);
            say(c, status.runes < 0 ? "--" : String.format(java.util.Locale.US, "%,d", status.runes), 40 * u, 420 * u, 72, GOLD, Paint.Align.LEFT, true);
            say(c, "Deaths this session", w - 40 * u, 345 * u, 32, SOFT, Paint.Align.RIGHT, false);
            say(c, String.valueOf(deaths), w - 40 * u, 420 * u, 72, TEXT, Paint.Align.RIGHT, true);
        } else say(c, message, w / 2, 270 * u, 38, SOFT, Paint.Align.CENTER, false);
        say(c, "Pouch", w / 2, boxes[UP].top - 24 * u, 34, SOFT, Paint.Align.CENTER, true);
        for (int i = 0; i < COUNT; i++) {
            RectF b = boxes[i];
            fill.setColor(pressed == i ? GOLD : LINE); c.drawRoundRect(b, 22 * u, 22 * u, fill);
            r.set(b.left + 3 * u, b.top + 3 * u, b.right - 3 * u, b.bottom - 3 * u);
            fill.setColor(pressed == i ? PRESS : CARD); c.drawRoundRect(r, 19 * u, 19 * u, fill);
            float size = i == DIM ? 32 : 44;
            say(c, TITLES[i], (b.left + b.right) / 2, (b.top + b.bottom) / 2 + size * 0.35f * u, size, i == DIM ? SOFT : TEXT, Paint.Align.CENTER, i != DIM);
        }
    }
}

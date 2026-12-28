package dev.nxnative.android;

import java.util.ArrayList;
import java.util.List;

/**
 * The second screen's buttons as presses on the gamepad, one at a time. Nothing ever waits its turn: a tap while another is under way is dropped, so nothing happens later than it was
 * asked for. Each wait counts from when the press before it was really made. No Android classes: ThorScreen calls step and does the waiting.
 */
final class ThorPress {
    interface Keys { void key(int code, boolean down); }
    private final List<Integer> held = new ArrayList<>(); private int act, at; private int[] now;

    /** steps: a key (0: none, only the wait), 1 down or 0 up, and how long to wait after it, again and again. False: another is under way */
    boolean add(int act, int... steps) {
        if (now != null) return false;
        this.act = act; now = steps; at = 0;
        return true;
    }
    boolean idle() { return now == null; }
    boolean has(int act) { return now != null && this.act == act; }

    /** The next key; returns how long to wait before calling again, -1 when all is done */
    long step(Keys k) {
        if (now == null) return -1;
        if (at >= now.length) { now = null; return -1; }
        int code = now[at]; boolean down = now[at + 1] == 1; long wait = now[at + 2]; at += 3;
        if (code != 0) { k.key(code, down); held.remove((Integer) code); if (down) held.add(code); }
        return wait;
    }
    /** Nothing more, and nothing left held */
    void clear(Keys k) { now = null; for (int c : held) k.key(c, false); held.clear(); }

    /** One press */
    static int[] tap(int code, int hold) { return new int[] {code, 1, hold, code, 0, 40}; }
    /**
     * One pressed while another is held: the pouch, and two-handing. The held one is there well before the other, for the game to have changed what the direction does, and stays
     * well after it, or the game also takes the direction by itself (and changes the item)
     */
    static int[] with(int first, int code, boolean slow) { return new int[] {first, 1, slow ? 480 : 300, code, 1, slow ? 170 : 130, code, 0, slow ? 420 : 260, first, 0, 80}; }
}

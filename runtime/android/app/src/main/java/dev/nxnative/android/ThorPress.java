package dev.nxnative.android;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The second screen's buttons as presses on the gamepad, one after the other: a tap while another is under way waits for its turn. Each wait counts from when the press before it
 * was really made, so a busy moment cannot run two together. No Android classes: ThorScreen calls step and does the waiting.
 */
final class ThorPress {
    interface Keys { void key(int code, boolean down); }
    static final int MAX = 5;   // waiting: more than that is not meant any more
    private static final class Job { int act; int[] steps; }
    private final ArrayDeque<Job> line = new ArrayDeque<>(); private final List<Integer> held = new ArrayList<>();
    private Job now; private int at;

    /** steps: a key, 1 down or 0 up, and how long to wait after it, again and again. False: too many wait already */
    boolean add(int act, int... steps) {
        if (line.size() >= MAX) return false;
        Job j = new Job(); j.act = act; j.steps = steps; line.add(j);
        return true;
    }
    boolean idle() { return now == null && line.isEmpty(); }
    /** Whether this button's press is under way or waits */
    boolean has(int act) { if (now != null && now.act == act) return true; for (Job j : line) if (j.act == act) return true; return false; }

    /** The next key; returns how long to wait before calling again, -1 when all is done */
    long step(Keys k) {
        if (now == null) { now = line.poll(); at = 0; if (now == null) return -1; }
        int code = now.steps[at]; boolean down = now.steps[at + 1] == 1; long wait = now.steps[at + 2];
        k.key(code, down);
        held.remove((Integer) code); if (down) held.add(code);
        at += 3; if (at >= now.steps.length) now = null;
        return wait;
    }
    /** Nothing more, and nothing left held */
    void clear(Keys k) { line.clear(); now = null; for (int c : held) k.key(c, false); held.clear(); }

    /** One press */
    static int[] tap(int code, int hold) { return new int[] {code, 1, hold, code, 0, 70}; }
    /**
     * One pressed while another is held: the pouch, and two-handing. The held one is there well before the other, for the game to have changed what the direction does, and stays
     * well after it, or the game also takes the direction by itself (and changes the item)
     */
    static int[] with(int first, int code, boolean slow) { return new int[] {first, 1, slow ? 480 : 300, code, 1, slow ? 170 : 130, code, 0, slow ? 420 : 260, first, 0, 80}; }
}

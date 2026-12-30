package dev.nxnative.android;

/**
 * The GPU's speed by what the game needs: free to slow down, and at full speed for a while only once the frame rate drops well below its cap, as when riding through the open world.
 * Small dips are let be: full speed made those no better, only hotter. Not held either where it does not help, as then the processor is what the game waits for.
 * One reading a second. No Android classes.
 */
final class ThorPace {
    /** Below this part of the cap a drop is a big one (27.6 of 30), and below the other at once (25.5) */
    static final double BIG = 0.92, DEEP = 0.85;
    boolean full; private int low, held, hold = 15, calm, locked, n; private double sum, from;
    void reset() { full = false; low = held = calm = locked = n = 0; hold = 15; sum = from = 0; }
    /** fps of the last second against the cap. True when full was changed */
    boolean feed(double fps, int cap) {
        double goal = cap > 0 ? cap : 60; if (!(fps > 3) || fps > goal * 1.5) return false;   // loading, or not a reading
        if (!full) {
            if (locked > 0) locked--;
            calm++;
            if (fps >= goal * BIG) { low = 0; from = 0; return false; }
            low += fps < goal * DEEP ? 2 : 1; from = from == 0 ? fps : Math.min(from, fps);
            if (low < 2 || locked > 0) return false;
            hold = calm < 40 ? Math.min(120, hold * 2) : 15;   // soon again: a place that needs it, stay longer
            full = true; held = 0; sum = n = 0; low = 0; return true;
        }
        held++; if (held > 3) { sum += fps; n++; }
        if (n == 4 && sum / n < goal * BIG && sum / n < from + 1) { full = false; locked = 45; calm = 0; low = 0; from = 0; hold = 15; return true; }   // no help
        if (held < hold) return false;
        full = false; calm = 0; low = 0; from = 0; return true;
    }
}

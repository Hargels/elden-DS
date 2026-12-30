package dev.nxnative.android;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * The 3D resolution while the game runs. The engine fixes it at the start by making five instructions of the game's own dynamic resolution load one number (loader.c, elden_resolution);
 * here that number is changed as the frame rate asks: down a little where frames drop below the cap, back up once they hold. The game's own aims at 60 and goes far lower than a 30 cap needs.
 * One reading a second. No Android classes.
 */
final class ThorRes {
    static final int OFF = 0, BUSY = 1, LOW = 2;
    static final int[] FLOORS = {8, 4, 0};   // 75, 62.5 and 50 %: a half and so many 32nds
    private static final long AT = 0x2bcc050L;
    private static final int[] GAME = {0x1e220983, 0x1e210841, 0x1e200840, 0x1e280844, 0x1e290842};
    private final String path; long base; String problem = "";
    private byte[] first; private int top = 16, now = -1, mode, floor = 8;
    private int low, good, wait = 8, since = 99, up = 99, bottom, locked; private double from, sum;
    ThorRes(String path) { this.path = path; }

    static String percent(int k) { double p = 50 + k * 3.125; return (p == Math.rint(p) ? String.valueOf((int) p) : String.format(Locale.US, "%.1f", p)) + "%"; }
    private static int word(int k, int i) { return 0x1e2c1000 + k * 0x2000 | GAME[i] & 31; }   // fmov s, #(0.5 + k / 32)
    private static byte[] bytes(int k) { byte[] b = new byte[20]; for (int i = 0; i < 5; i++) for (int n = 0; n < 4; n++) b[4 * i + n] = (byte) (word(k, i) >>> 8 * n); return b; }
    private byte[] read() throws IOException { byte[] b = new byte[20]; try (RandomAccessFile f = new RandomAccessFile(path, "r")) { f.seek(base + AT); f.readFully(b); } return b; }
    private boolean write(byte[] b) throws IOException {   // all five at once: they are in one line of the processor's cache
        try (RandomAccessFile f = new RandomAccessFile(path, "rw")) { f.seek(base + AT); f.write(b); }
        return java.util.Arrays.equals(b, read());
    }
    /** What is there at the start: the game's own instructions, or one number for all five */
    private boolean find() {
        if (first != null) return true;
        if (base == 0 || !problem.isEmpty()) return false;
        try {
            byte[] b = read(); boolean own = true; for (int i = 0; i < 5; i++) for (int n = 0; n < 4; n++) own &= b[4 * i + n] == (byte) (GAME[i] >>> 8 * n);
            int k = own ? 16 : -1; if (!own) for (int i = 0; i <= 16; i++) if (java.util.Arrays.equals(b, bytes(i))) k = i;
            if (k < 0) { problem = "Not on this version of the game"; return false; }
            first = b; top = k; return true;
        } catch (IOException e) { problem = "Not on this device"; return false; }
    }
    private boolean set(int k) {
        if (k == now) return false;
        try {
            if (!write(k < 0 ? first : bytes(k))) { problem = "Did not take"; return false; }
            now = k; since = 0; return true;
        } catch (IOException e) { problem = "Not on this device"; return false; }
    }
    void want(int mode, int floor) { if (this.mode != mode || this.floor != floor) { low = good = bottom = locked = 0; wait = 8; up = 99; } this.mode = mode; this.floor = floor; }
    /** Whether the next reading may write for the first time */
    boolean fresh() { return first == null && mode != OFF && problem.isEmpty(); }
    boolean changed() { return now >= 0; }
    /** The setting of the game again */
    void rest() { if (now >= 0 && first != null) set(-1); low = good = bottom = 0; }
    String state() {
        if (!problem.isEmpty()) return problem;
        if (mode == OFF) return "Drops a little where frames drop, then goes back up. Works at once, no restart";
        if (first == null) return "Starts once you are in the world";
        if (floor >= top) return "Your 3D resolution is already " + percent(top) + ", so there is nothing to lower";
        return "Now " + percent(now < 0 ? top : now) + (now >= 0 && now < top ? ", normally " + percent(top) : "");
    }

    /** fps of the last second in the world against the cap. True when the resolution was changed */
    boolean feed(double fps, int cap) {
        if (mode == OFF) { if (now < 0) return false; rest(); return true; }
        if (!find()) return false;
        if (floor >= top) return false;
        if (mode == LOW) return set(floor);
        double goal = cap > 0 ? cap : 60; if (!(fps > 3) || fps > goal * 1.5) return false;   // loading, or not a reading
        since++; up++; if (locked > 0) { locked--; return false; }
        int k = now < 0 ? top : now; if (since < 2) return false;   // the second it changed in says little
        if (fps < goal * 0.97) {
            good = 0; low++; boolean deep = fps < goal * 0.9; if (k == top && low == 1) from = fps; else if (k == top) from = Math.min(from, fps);
            if (k == floor) {   // as low as it may go and still slow: worth it only if it gained something
                bottom++; sum += fps; if (bottom < 6) return false;
                boolean help = sum / bottom >= from + 0.8; bottom = 0; sum = 0; if (help) return false;
                locked = 45; low = 0; return set(top);
            }
            if (low < 2 && !deep) return false;
            if (up < 8) wait = Math.min(120, wait * 2);   // it had only just gone up: this place needs it, try later
            low = 0; bottom = 0; sum = 0; up = 99; return set(Math.max(floor, k - (deep ? 3 : 1)));
        }
        low = 0; bottom = 0; sum = 0;
        if (k == top) { if (++good > 60) { wait = 8; good = 0; } return false; }
        if (++good < wait) return false;
        good = 0; up = 0; return set(k + 1);
    }
}

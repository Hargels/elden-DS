package dev.nxnative.android;

import java.util.Locale;

/** What the Stats page shows: a reading a second, kept for five minutes. No Android classes: ThorScreen reads the device, on the data thread, and hands a Now over */
final class ThorStats {
    /** One second's readings; below 0, or null: the device does not say */
    static final class Now {
        int chip = -1, level = -1, battery = -1, gpuMhz = -1; double watts = -1, hours = -1; boolean plugged;
        long used = -1, all = -1; float busy = -1; float[] cores;
    }
    static final int KEEP = 300;
    final float[] fps = new float[KEEP], heat = new float[KEEP];
    int n, peak; private int at; private double sum; private long warm;
    float rate = -1, gpu = -1; Now now = new Now(); double watts = -1;

    void add(Now x, float rate, float gpu) {
        this.rate = rate; this.gpu = gpu; now = x;
        fps[at] = rate; heat[at] = x.chip; at = (at + 1) % KEEP; if (n < KEEP) n++;
        if (x.chip > 0) { peak = Math.max(peak, x.chip); sum += x.chip; warm++; }
        if (x.watts > 0) watts = watts < 0 ? x.watts : watts * 0.9 + x.watts * 0.1; else watts = -1;
    }
    /** The reading i seconds ago, 0 the newest */
    float ago(float[] of, int i) { return of[((at - 1 - i) % KEEP + KEEP) % KEEP]; }
    int average() { return warm == 0 ? -1 : (int) Math.round(sum / warm); }
    int low() { float m = Float.MAX_VALUE; for (int i = 0; i < Math.min(n, 60); i++) { float v = ago(fps, i); if (v >= 1) m = Math.min(m, v); } return m == Float.MAX_VALUE ? -1 : Math.round(m); }
    String brief() { return (rate < 0 ? "--" : String.valueOf(Math.round(rate))) + " fps" + (now.chip > 0 ? "   " + now.chip + "\u00B0C" : ""); }
    /** Hours left at the power drawn lately: what the battery holds in watt hours over watts */
    String left() {
        if (now.plugged) return "Charging";
        if (now.hours <= 0 || watts <= 0) return "";
        int min = (int) (now.hours / watts * 60);
        return min > 1800 ? "" : "about " + (min >= 60 ? min / 60 + "h " : "") + min % 60 + "m";
    }
    static String gb(long bytes) { return String.format(Locale.US, "%.1f", bytes / 1073741824.0); }
}

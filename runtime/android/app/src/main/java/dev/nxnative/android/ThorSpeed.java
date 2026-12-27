package dev.nxnative.android;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Measures, on the player's own device, what runs faster: engine switches the host takes while the game runs, and what each graphics setting costs. No Android classes: ThorScreen
 * feeds it readings and carries out what it asks. The player stands still; each switch is off, on, on, off (so heat and weather cancel out), each graphics setting low between two
 * readings of the usual. A gain counts only when both halves agree.
 */
final class ThorSpeed {
    static final class Option {
        final String key, env, name, note; final boolean safe;
        String result = ""; boolean gain;
        Option(String key, String env, String name, String note, boolean safe) { this.key = key; this.env = env; this.name = name; this.note = note; this.safe = safe; }
        String send(boolean on) { int e = env.indexOf('='); return "env " + (on ? env : env.substring(0, e + 1)); }   // without a value: the engine's own default again
    }
    interface Host { void send(String line); void field(int field, int index); void restore(); void finished(boolean costs); }

    final Option[] options = {
        new Option("push", "DM_VK_PUSH_DELTA=1", "Send only changed graphics data", "Asterwake turns this on for the Thor", true),
        new Option("batch", "DM_ER_ENC_BATCH=3", "Bundle small graphics commands", "", true),
        new Option("local", "DM_ER_PASS_LOCAL=1", "Hand over scenery sooner", "", true),
        new Option("chunk", "DM_VK_CHUNK=128", "Hand work to the GPU in smaller pieces", "", true),
        new Option("clock", "DM_ER_LOAD_FLOOR=0", "Hold the GPU at full speed", "Runs hotter and uses more battery", false),
        new Option("pairs", "DM_ER_PAIRED_OQ=1", "Fewer visibility checks", "Turn off if things pop in or vanish", false)};
    static final int FIELDS = 13;
    final double[] saved = new double[FIELDS]; boolean costed;   // GPU ms a frame each graphics setting costs, from the last test
    String status = "";

    private static final long SETTLE = 3000, READ = 5000;
    private final Host host;
    private int mode, step; private long since; private double gpu, frame; private int n;   // mode 0 idle, 1 switches, 2 graphics
    private double x, z; private boolean placed;
    private String base = "";
    private final List<double[]> blocks = new ArrayList<>();
    final StringBuilder report = new StringBuilder();

    ThorSpeed(Host host) { this.host = host; }

    boolean running() { return mode != 0; }

    /** base: the graphics settings' present indices, a digit each */
    void start(boolean costs, String base, long now) {
        mode = costs ? 2 : 1; step = 0; since = now; blocks.clear(); placed = false; this.base = base; gpu = frame = n = 0;
        report.append(costs ? "graphics cost, from " + base : "switches").append('\n');
        apply();
    }
    private int steps() { return mode == 1 ? options.length * 4 : FIELDS * 2 + 1; }
    private static boolean on(int step) { return step % 4 == 1 || step % 4 == 2; }

    private void apply() {
        if (mode == 1) {
            if (step == 0) for (Option o : options) host.send(o.send(false));
            host.send(options[step / 4].send(on(step)));
        } else {
            if (step > 0) { int f = (step - 1) / 2; host.field(f, step % 2 == 1 ? 0 : base.charAt(f) - '0'); }
        }
    }
    /** Ends a test early (or after a problem) and puts everything back */
    void stop(String why) {
        if (mode == 0) return;
        boolean costs = mode == 2; mode = 0; status = why; report.append("stopped: ").append(why).append('\n');
        if (costs) host.restore();
        host.finished(costs);
    }

    /** One reading: frames a second, GPU ms (below 0: none), and where the player is */
    void feed(long now, boolean live, float fps, float ms, ThorData.Place p) {
        if (mode == 0) return;
        if (!live || p == null) { stop("Stopped: the game was not running. Load your character and try again"); return; }
        if (!placed) { placed = true; x = p.x; z = p.z; }
        if (Math.hypot(p.x - x, p.z - z) > 2.5) { stop("Stopped: you moved. Stand still in a safe spot and try again"); return; }
        int left = (int) ((steps() - step) * (SETTLE + READ) - (now - since)) / 1000;
        status = (mode == 1 ? "Testing " + (step / 4 + 1) + " of " + options.length : "Testing setting " + Math.min(FIELDS, step / 2 + 1) + " of " + FIELDS) + ". Stand still, about " + left / 60 + "m " + Math.max(0, left % 60) + "s left";
        long t = now - since;
        if (t < SETTLE) return;
        if (fps > 1) { frame += 1000.0 / fps; gpu += ms; n++; }
        if (t < SETTLE + READ) return;
        if (n == 0) { stop("Stopped: the game gave no frame times"); return; }
        double[] b = {gpu / n, frame / n};
        blocks.add(b);
        report.append(String.format(Locale.ROOT, "%d %.2f ms GPU %.2f ms frame%n", step, b[0], b[1]));
        gpu = frame = n = 0; since = now; step++;
        if (mode == 1 && step % 4 == 0) judge(step / 4 - 1);
        if (step < steps()) { apply(); return; }
        boolean costs = mode == 2;
        if (costs) costs();
        mode = 0;
        status = costs ? "Done. The bigger the number, the more a setting slows you down here" : "Done. What helped here is on now";
        if (costs) host.restore();
        host.finished(costs);
    }

    /** off, on, on, off: the share won, in GPU time and in frame time, in each half */
    static double[] shares(double[] a, double[] b, double[] c, double[] d, int k) { return new double[] {(a[k] - b[k]) / a[k] * 100, (d[k] - c[k]) / d[k] * 100}; }

    private void judge(int i) {
        Option o = options[i];
        double[] a = blocks.get(4 * i), b = blocks.get(4 * i + 1), c = blocks.get(4 * i + 2), d = blocks.get(4 * i + 3);
        double[] f = shares(a, b, c, d, 1), g = a[0] > 0 && b[0] > 0 && c[0] > 0 && d[0] > 0 ? shares(a, b, c, d, 0) : new double[] {0, 0};
        double fm = (f[0] + f[1]) / 2, gm = (g[0] + g[1]) / 2;
        boolean faster = f[0] > 0.7 && f[1] > 0.7 && fm >= 2, lighter = g[0] > 0.7 && g[1] > 0.7 && gm >= 2.5, slower = f[0] < -0.7 && f[1] < -0.7 && fm <= -2 || g[0] < -0.7 && g[1] < -0.7 && gm <= -2.5;
        o.gain = (faster || lighter) && !slower && fm > -1;
        String s = o.gain ? "Helped" : slower ? "Slower here" : "No clear difference";
        o.result = s + String.format(Locale.US, " (%+.1f%% fps, %+.1f%% GPU time)", (100 / (100 - fm) - 1) * 100, -gm);
        report.append(o.key).append(": ").append(o.result).append('\n');
        host.send(o.send(false));
    }

    private void costs() {
        boolean timed = true; for (double[] b : blocks) timed &= b[0] > 0;
        int k = timed ? 0 : 1;
        for (int f = 0; f < FIELDS; f++) saved[f] = base.charAt(f) == '0' ? 0 : (blocks.get(2 * f)[k] + blocks.get(2 * f + 2)[k]) / 2 - blocks.get(2 * f + 1)[k];
        costed = true;
        for (int f = 0; f < FIELDS; f++) report.append(String.format(Locale.ROOT, "%s %.2f ms%n", EldenGraphics.FIELDS[f], saved[f]));
    }

    /** The settings with the costliest few at their lowest: at most four, each worth half a millisecond or more */
    static String lighter(String base, double[] saved) {
        char[] c = base.toCharArray();
        double[] s = saved.clone();
        for (int k = 0; k < 4; k++) {
            int best = -1;
            for (int f = 0; f < FIELDS; f++) if (s[f] >= 0.5 && (best < 0 || s[f] > s[best])) best = f;
            if (best < 0) break;
            c[best] = '0'; s[best] = 0;
        }
        return new String(c);
    }
}

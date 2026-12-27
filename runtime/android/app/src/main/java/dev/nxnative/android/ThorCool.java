package dev.nxnative.android;

import java.util.Locale;

/**
 * Cooler running, measured: the engine asks the GPU for its highest clock; without that the phone picks one. The player stands still while it is off, on, on, off (heat and weather
 * cancel out) and the battery's own reading says what each half drew. No Android classes: ThorScreen feeds it and sends what it asks.
 */
final class ThorCool {
    interface Host { void coolSend(boolean on); void coolDone(boolean judged, boolean keep); }
    static String line(boolean on) { return "env DM_VK_GPU_FLOOR=" + (on ? "0" : ""); }   // without a value: the engine's own default again

    static final long SETTLE = 10000, READ = 25000;
    private final Host host;
    String status = "", result = ""; final StringBuilder report = new StringBuilder();
    private int step = -1, n, frames; private long since; private double watts, fps, x, z; private boolean placed;
    private final double[] w = new double[4], f = new double[4];

    ThorCool(Host host) { this.host = host; }
    boolean running() { return step >= 0; }
    private static boolean on(int step) { return step == 1 || step == 2; }

    void start(long now) { step = 0; since = now; placed = false; clear(); report.setLength(0); report.append("cooler running\n"); host.coolSend(false); }
    private void clear() { watts = fps = 0; n = frames = 0; }
    void stop(String why) {
        if (step < 0) return;
        step = -1; status = why; report.append("stopped: ").append(why).append('\n');
        host.coolDone(false, false);
    }

    /** One reading; watts below 0: the battery gave none */
    void feed(long now, boolean live, float rate, double power, boolean plugged, ThorData.Place p) {
        if (step < 0) return;
        if (plugged) { stop("Stopped: unplug the charger first, it hides what the game draws"); return; }
        if (!live || p == null) { stop("Stopped: the game was not running. Load your character and try again"); return; }
        if (!placed) { placed = true; x = p.x; z = p.z; }
        if (Math.hypot(p.x - x, p.z - z) > 2.5) { stop("Stopped: you moved. Stand still in a safe spot and try again"); return; }
        long t = now - since;
        int left = (int) Math.max(0, ((4 - step) * (SETTLE + READ) - t) / 1000);
        status = "Measuring power. Stand still, about " + left / 60 + "m " + left % 60 + "s left";
        if (t < SETTLE) return;
        if (power > 0) { watts += power; n++; }
        if (rate > 1) { fps += rate; frames++; }
        if (t < SETTLE + READ) return;
        if (n == 0 || frames == 0) { stop(n == 0 ? "Stopped: this device does not say what the battery gives" : "Stopped: the game gave no frame times"); return; }
        w[step] = watts / n; f[step] = fps / frames;
        report.append(String.format(Locale.ROOT, "%s %.2f W %.1f fps%n", on(step) ? "cool" : "usual", w[step], f[step]));
        clear(); since = now; step++;
        if (step < 4) { host.coolSend(on(step)); return; }
        step = -1;
        double a = (w[0] + w[3]) / 2, b = (w[1] + w[2]) / 2, fa = (f[0] + f[3]) / 2, fb = (f[1] + f[2]) / 2;
        boolean less = w[1] < w[0] * 0.99 && w[2] < w[3] * 0.99 && b < a * 0.97, slow = fb < fa * 0.97;
        result = String.format(Locale.US, "%s: %.1f W, was %.1f W. %.0f fps, was %.0f fps", !less ? "No clear saving" : slow ? "Saves power but slows the game" : "Saves power", b, a, fb, fa);
        status = less && !slow ? "Done. Cooler running is on" : "Done. Left off, it did not help enough here";
        report.append(result).append('\n');
        host.coolDone(true, less && !slow);
    }

    /** Battery current as Android gives it (microamperes; milliamperes on some devices; either sign) and millivolts, in watts; -1: no reading */
    static double power(long current, int millivolts) {
        if (current == Long.MIN_VALUE || current == Integer.MIN_VALUE || current == 0 || millivolts <= 0) return -1;
        double a = Math.abs((double) current); a /= a < 20000 ? 1e3 : 1e6;
        double w = a * millivolts / 1e3;
        return w > 0.3 && w < 60 ? w : -1;
    }

    /** The chip's hottest CPU or GPU sensor in degrees; -1 where the system does not let apps read them */
    static final class Sensors {
        private final java.util.List<java.io.File> files = new java.util.ArrayList<>(); private boolean looked;
        private final java.io.File root;
        Sensors(java.io.File root) { this.root = root; }
        private static String first(java.io.File f) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f))) { String s = r.readLine(); return s == null ? "" : s.trim(); }
            catch (java.io.IOException | RuntimeException e) { return ""; }
        }
        private static int degrees(java.io.File f) {
            try { int v = Integer.parseInt(first(f)); if (v > 1000) v /= 1000; return v > 15 && v < 126 ? v : -1; } catch (NumberFormatException e) { return -1; }
        }
        int read() {
            if (!looked) {
                looked = true;
                java.io.File[] d = root.listFiles();
                if (d != null) for (java.io.File z : d) {
                    if (!z.getName().startsWith("thermal_zone")) continue;
                    String t = first(new java.io.File(z, "type")).toLowerCase(Locale.ROOT);
                    java.io.File v = new java.io.File(z, "temp");
                    if ((t.startsWith("cpu") || t.startsWith("gpu")) && !t.contains("step") && degrees(v) > 0) files.add(v);
                }
            }
            int top = -1; for (java.io.File f : files) top = Math.max(top, degrees(f));
            return top;
        }
    }
}

package dev.nxnative.android;

/**
 * Where the map blocks with a frame of their own (castles, caves, the underground) lie in the open world's. The game walks from one into the other without a stop, so the
 * step across gives the offset: taken only when the player was walking on both sides of it, never after a load, a warp or a death. Kept in the settings ("at-<area>").
 */
final class ThorJoin {
    private static final int NEAR = 5;   // readings, a second
    private final ThorStore store;
    private ThorData.Place last, lastOut;
    private final double[] steps = new double[NEAR]; private int n;
    private int area, world, left; private float ax, az; private double after; private boolean pending;

    ThorJoin(ThorStore store) { this.store = store; }

    private static boolean known(int area) { return area >= 60 && area <= 62; }

    /** The place in the world's frame when its block is known to be there, else as it is */
    private ThorData.Place out(ThorData.Place p) {
        if (known(p.area)) return p;
        String[] s = store.get("at-" + p.area, "").split(",");
        if (s.length != 3) return p;
        try {
            ThorData.Place q = new ThorData.Place();
            int w = Integer.parseInt(s[0]);
            q.block = p.area; q.area = w == 60 && p.area / 10000 == 12 ? 62 : w; q.x = p.x + Float.parseFloat(s[1]); q.z = p.z + Float.parseFloat(s[2]); q.y = p.y;
            return q;
        } catch (NumberFormatException e) { return p; }
    }
    private void clear() { last = lastOut = null; n = 0; pending = false; }

    /** One reading (null: no character, a load, a death) to its place on the map */
    ThorData.Place feed(ThorData.Place p) {
        if (p == null) { clear(); return null; }
        ThorData.Place o = out(p);
        if (last != null && last.area == p.area) {
            double d = Math.sqrt((p.x - last.x) * (p.x - last.x) + (p.y - last.y) * (p.y - last.y) + (p.z - last.z) * (p.z - last.z));
            if (d > 15) { n = 0; pending = false; }   // thrown elsewhere
            else {
                steps[n++ % NEAR] = d;
                if (pending) { after += d; if (--left == 0) { pending = false; if (after > 0.8) { learn(); o = out(p); } } }
            }
        } else if (last != null) {
            double before = 0; for (int i = 0; i < Math.min(n, NEAR); i++) before += steps[i];
            boolean walking = n >= 3 && before > 0.6;
            pending = false;
            if (walking && known(lastOut.area) && !known(p.area)) begin(p.area, lastOut.area, lastOut.x - p.x, lastOut.z - p.z);
            else if (walking && known(p.area) && !known(last.area)) begin(last.area, p.area, p.x - last.x, p.z - last.z);
            if (!pending) n = 0;
        }
        last = p; lastOut = o;
        return o;
    }
    private void begin(int area, int from, float ax, float az) { this.area = area; world = from == 61 ? 61 : 60; this.ax = ax; this.az = az; left = NEAR; after = 0; pending = true; }

    private void learn() {
        String[] s = store.get("at-" + area, "").split(",");
        if (s.length == 3) try { if (Integer.parseInt(s[0]) == world && Math.hypot(Float.parseFloat(s[1]) - ax, Float.parseFloat(s[2]) - az) < 40) return; } catch (NumberFormatException e) { /* written again */ }
        store.put("at-" + area, world + "," + ax + "," + az);
        store.move(area, world == 60 && area / 10000 == 12 ? 62 : world, ax, az);
    }
}

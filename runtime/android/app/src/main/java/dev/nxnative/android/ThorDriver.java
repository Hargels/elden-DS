package dev.nxnative.android;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * What the second screen's Speed page sets for the next start: Asterwake's build of the Turnip driver (assets/thor/turnip-asterwake.zip, tuned on an AYN Thor), which can wait
 * for the GPU once for a group of visibility queries instead of after each (TU_OQ_WFI=2), and game thread priorities (DM_QOS_MAP). The driver is on trial until the player has
 * been in the world with it: three starts that never got there put the earlier driver back.
 */
final class ThorDriver {
    private ThorDriver() {}
    private static final String FOLDER = "Turnip_c5ef4bd_universal_oq", ASSET = "thor/turnip-asterwake.zip";
    private static boolean now, napping;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("thor", Context.MODE_PRIVATE); }   // written in the game's process only
    private static boolean gameProcess() {
        byte[] b = new byte[256];
        try (InputStream in = new FileInputStream("/proc/self/cmdline")) { int n = in.read(b); return n > 0 && new String(b, 0, n, "UTF-8").trim().endsWith(":game"); } catch (IOException e) { return false; }
    }

    /** In every process as it starts, before the driver is loaded: a driver reads its variables then */
    static void early(Application a) {
        try {
            if (!gameProcess()) return;
            SharedPreferences s = p(a);
            if (s.getBoolean("threads", false)) android.system.Os.setenv("DM_QOS_MAP", "1", true);
            if (s.getBoolean("naps", false)) {   // a waiting game thread keeps its core awake for 2 ms before it sleeps: half a millisecond instead
                android.system.Os.setenv("DM_SPIN_POLL", "500", true); android.system.Os.setenv("DM_YIELD_BACKOFF", "250:500", true); napping = true;
            }
            if (!s.getBoolean("driver", false)) return;
            if (!FOLDER.equals(GpuDriver.choice(a, ThorData.TITLE))) { s.edit().putBoolean("driver", false).commit(); return; }   // another one picked in the launcher
            int tries = s.getInt("tries", 0);
            if (tries >= 3) {
                GpuDriver.choice(a, ThorData.TITLE, s.getString("before", null));
                s.edit().putBoolean("driver", false).putBoolean("failed", true).commit();
                return;
            }
            s.edit().putInt("tries", tries + 1).commit();
            android.system.Os.setenv("TU_OQ_WFI", "2", true);
            now = true;
        } catch (Exception e) { android.util.Log.w("ThorDriver", e); }
    }
    static void good(Context c) { if (now && p(c).getInt("tries", 0) != 0) p(c).edit().putInt("tries", 0).commit(); }
    static boolean running() { return now; }
    static boolean chosen(Context c) { return p(c).getBoolean("driver", false); }
    static boolean failed(Context c) { return p(c).getBoolean("failed", false); }
    static boolean napping() { return napping; }
    static boolean naps(Context c) { return p(c).getBoolean("naps", false); }
    static void naps(Context c, boolean on) { p(c).edit().putBoolean("naps", on).commit(); }
    static boolean threads(Context c) { return p(c).getBoolean("threads", false); }
    static void threads(Context c, boolean on) { p(c).edit().putBoolean("threads", on).commit(); }
    static String name(Context c) { String s = c == null ? null : GpuDriver.choice(c, ThorData.TITLE); return now ? FOLDER : s == null ? "default" : s; }

    /** Installs and picks the driver for the next start, or puts the earlier one back. Null, or what went wrong */
    static String choose(Context c, boolean on) {
        SharedPreferences s = p(c);
        try {
            if (on) {
                boolean there = false;
                for (Object i : GpuDriver.installed(c)) there |= ((GpuDriver.Info) i).dir.getName().equals(FOLDER);
                if (!there) try (InputStream in = c.getAssets().open(ASSET)) {
                    String got = GpuDriver.install(c, in, FOLDER).dir.getName();
                    if (!got.equals(FOLDER)) return "It was installed as " + got + ". Pick it in the launcher under GPU driver";
                }
                String before = GpuDriver.choice(c, ThorData.TITLE);
                SharedPreferences.Editor e = s.edit().putBoolean("driver", true).putBoolean("failed", false).putInt("tries", 0);
                if (!FOLDER.equals(before)) { if (before == null) e.remove("before"); else e.putString("before", before); }
                e.commit();
                GpuDriver.choice(c, ThorData.TITLE, FOLDER);
            } else {
                GpuDriver.choice(c, ThorData.TITLE, s.getString("before", null));
                s.edit().putBoolean("driver", false).putBoolean("failed", false).commit();
            }
            return null;
        } catch (IOException | RuntimeException e) { return "It could not be set up: " + e.getMessage(); }
    }
}

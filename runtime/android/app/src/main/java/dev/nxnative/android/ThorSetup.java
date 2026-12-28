package dev.nxnative.android;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the game starts with until the player picks something: the setup that held 30 fps on an AYN Thor Max. Written once, before any page or the game reads it, and only where no
 * graphics setting was picked yet; from then on these are the player's own settings, changed where they always are.
 */
final class ThorSetup {
    private ThorSetup() {}
    /** Everything lowest but shadows and lighting, one step up (EldenGraphics.FIELDS' order; C: custom) */
    static final String GRAPHICS = "C0000011000000", OUTPUT = "720", SCENE = "87.5";
    static final int FPS = 30;
    private static final String DONE = "thor_setup";

    static void first(Context c) {
        try {
            SharedPreferences s = Prefs.of(c);
            if (s.getInt(DONE, 0) > 0) return;
            String at = "@" + ThorData.TITLE;
            SharedPreferences.Editor e = s.edit().putInt(DONE, 1);
            if (!s.contains("er_graphics" + at) && !s.contains("er_output" + at) && !s.contains("er_scene" + at)) {
                e.putString("er_graphics" + at, GRAPHICS); e.putString("er_output" + at, OUTPUT); e.putString("er_scene" + at, SCENE);
                if (!s.contains("fps_cap" + at)) e.putInt("fps_cap" + at, FPS);
            }
            e.commit();
        } catch (RuntimeException e) { android.util.Log.w("ThorSetup", e); }
    }
}

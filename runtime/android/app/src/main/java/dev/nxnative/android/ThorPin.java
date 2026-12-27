package dev.nxnative.android;

import android.content.Context;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.view.View;

/** The title screen's "Add to home screen": the shortcut the game's Storage tab offers, where it is easily found. Gone once the shortcut is there */
final class ThorPin implements View.OnClickListener {
    private final Context c; private final Game g;
    ThorPin(Context c, Game g) { this.c = c; this.g = g; }

    static boolean wanted(Context c, Game g) {
        if (g == null || !Shortcuts.supported(c)) return false;
        try {
            for (ShortcutInfo s : ((ShortcutManager) c.getSystemService("shortcut")).getPinnedShortcuts()) if (s.getId().equals(Shortcuts.id(g))) return false;
        } catch (RuntimeException e) { /* the system does not say: offer it */ }
        return true;
    }
    @Override public void onClick(View v) { Shortcuts.pin(c, g); }
}

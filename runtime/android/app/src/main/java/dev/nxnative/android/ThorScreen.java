package dev.nxnative.android;

import android.app.Activity;
import android.app.Application;
import android.app.Presentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.hardware.display.DisplayManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * The second screen of a dual-screen handheld (AYN Thor): status, frame rate and touch buttons while Elden Ring runs on the first one. NxApp installs it; it follows
 * GameActivity's life. Its window takes no key focus, so the gamepad stays with the game. No lambdas here: the class also goes into a patched APK through dx.
 */
final class ThorScreen implements Application.ActivityLifecycleCallbacks, DisplayManager.DisplayListener, Runnable {
    private static final int TICK = 200;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ThorPanel panel = new ThorPanel();
    private final ThorMemory memory = new ThorMemory("/proc/self/mem");
    private final long born = System.currentTimeMillis() - 5000   /* the process's start: the installer runs in NxApp.onCreate */;
    private Activity game;
    private Presentation window;
    private View view;
    private DisplayManager displays;
    private long begun, busyUntil;
    private int ticks, lastHp = -1;
    private boolean refused;

    static void install(Application app) { app.registerActivityLifecycleCallbacks(new ThorScreen()); }

    private static boolean ours(Activity a) { return a instanceof GameActivity && ThorMemory.TITLE.equals(a.getIntent().getStringExtra("title_id")); }

    @Override public void onActivityResumed(Activity a) {
        if (!ours(a)) return;
        if (game != a) { close(); game = a; }
        if (begun == 0) begun = SystemClock.elapsedRealtime();
        if (displays == null) { displays = (DisplayManager) a.getSystemService(Context.DISPLAY_SERVICE); displays.registerDisplayListener(this, ui); }
        refused = false;
        open();
        ui.removeCallbacks(this); ui.post(this);
    }
    @Override public void onActivityStopped(Activity a) { if (a == game) { ui.removeCallbacks(this); close(); } }
    @Override public void onActivityDestroyed(Activity a) {
        if (a != game) return;
        ui.removeCallbacksAndMessages(null); close();
        if (displays != null) { displays.unregisterDisplayListener(this); displays = null; }
        memory.close(); game = null;
    }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityPaused(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}

    @Override public void onDisplayAdded(int id) { refused = false; open(); }
    @Override public void onDisplayRemoved(int id) { if (window != null && window.getDisplay().getDisplayId() == id) close(); }
    @Override public void onDisplayChanged(int id) {}

    /** The display to use: one Android offers for presentations, never the one the game is on */
    private Display second() {
        int mine = game.getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display d : displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) if (d.getDisplayId() != mine) return d;
        return null;
    }

    private void open() {
        if (window != null || refused || game == null || displays == null) return;
        Display d = second();
        if (d == null) return;
        try {
            Presentation p = new Presentation(game, d, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            Window w = p.getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
            view = new Face(p.getContext());
            view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            p.setContentView(view);
            p.setCancelable(false);
            p.show();
            window = p;
            note("second screen: shown on display " + d.getDisplayId() + " (" + d.getName() + ")");
        } catch (RuntimeException e) {   // InvalidDisplayException among them: the game goes on with one screen
            window = null; view = null; refused = true;
            note("second screen: not shown: " + e);
        }
    }

    private void close() {
        Presentation p = window; window = null; view = null; panel.pressed = ThorPanel.NONE;
        if (p != null) try { p.dismiss(); } catch (RuntimeException e) { note("second screen: " + e); }
    }

    private static void note(String s) {
        try { Native.note(s); } catch (UnsatisfiedLinkError e) { android.util.Log.i("ThorScreen", s); }
    }

    /** The status five times a second, the frame rate and battery once; drawn again only when something changed */
    @Override public void run() {
        ui.postDelayed(this, TICK);
        if (window == null || game == null) return;
        boolean slow = ticks++ % 5 == 0, changed = false;
        if (slow && memory.base == 0 && memory.findBase(LogProvider.dir(game), born)) note("second screen: status on");
        ThorMemory.Status s = memory.status();
        if (s != null) {
            if (lastHp > 0 && s.hp == 0) { panel.deaths++; changed = true; }
            lastHp = s.hp;
        } else lastHp = -1;
        if (s == null ? panel.status != null : !s.same(panel.status)) { panel.status = s; changed = true; }
        if (slow) {
            panel.message = memory.blocked() ? "Status is unavailable in this build" : "Status appears once you are in the world";
            String was = panel.perf + panel.session;
            perf();
            changed |= !was.equals(panel.perf + panel.session);
        }
        if (changed && !panel.dim) view.invalidate();
    }

    private void perf() {
        float[] f = new float[6];
        boolean live = false;
        try { live = Native.fps(f); } catch (UnsatisfiedLinkError e) { /* the host is not loaded yet */ }
        String p = live ? Math.round(f[0]) + " fps" + (f[5] > 0 ? "   GPU " + Math.round(f[5]) + " ms" : "") : "-- fps";
        Intent b = game.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            p += "   " + b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, scale) + "%   " + b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10 + "\u00B0C";
        }
        panel.perf = p;
        long min = (SystemClock.elapsedRealtime() - begun) / 60000;
        panel.session = min / 60 + "h " + min % 60 + "m";
    }

    /** The gamepad that plays as player 1: the buttons here press its keys, so the game sees one controller */
    private int pad() {
        try { for (int id : InputDevice.getDeviceIds()) if (Native.devicePlayer(id) == 0) return id; } catch (UnsatisfiedLinkError e) { /* not started */ }
        return -1;
    }

    private final class Key implements Runnable {
        final int pad, code; final boolean down;
        Key(int pad, int code, boolean down) { this.pad = pad; this.code = code; this.down = down; }
        @Override public void run() { Native.key(pad, code, down); }
    }

    private void press(int pad, int code, int at, int hold) {
        ui.postDelayed(new Key(pad, code, true), at);
        ui.postDelayed(new Key(pad, code, false), at + hold);
        busyUntil = Math.max(busyUntil, SystemClock.uptimeMillis() + at + hold + 60);
    }

    private void act(int what) {
        if (what == ThorPanel.DIM) { panel.dim = true; return; }
        if (SystemClock.uptimeMillis() < busyUntil) return;   // one action at a time
        int pad = pad();
        if (pad == -1) { note("second screen: no gamepad is player 1 yet"); return; }
        switch (what) {
            case ThorPanel.MAP: press(pad, KeyEvent.KEYCODE_BUTTON_SELECT, 0, 120); break;
            case ThorPanel.MENU: press(pad, KeyEvent.KEYCODE_BUTTON_START, 0, 120); break;
            case ThorPanel.ITEM: press(pad, KeyEvent.KEYCODE_DPAD_DOWN, 0, 900); break;    // held: back to the first quick item
            case ThorPanel.SPELL: press(pad, KeyEvent.KEYCODE_DPAD_UP, 0, 900); break;     // held: back to the first memorized spell
            case ThorPanel.UP: pouch(pad, KeyEvent.KEYCODE_DPAD_UP); break;
            case ThorPanel.LEFT: pouch(pad, KeyEvent.KEYCODE_DPAD_LEFT); break;
            case ThorPanel.RIGHT: pouch(pad, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case ThorPanel.DOWN: pouch(pad, KeyEvent.KEYCODE_DPAD_DOWN); break;
            default: break;
        }
    }

    /** The top face button held, a D-pad direction pressed */
    private void pouch(int pad, int direction) {
        press(pad, KeyEvent.KEYCODE_BUTTON_Y, 0, 420);
        press(pad, direction, 170, 150);
    }

    private final class Face extends View {
        Face(Context c) { super(c); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { panel.size(w, h); }
        @Override protected void onDraw(Canvas c) { panel.draw(c); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                if (panel.dim) { panel.dim = false; panel.pressed = ThorPanel.NONE; invalidate(); return true; }   // the first touch only wakes it
                panel.pressed = panel.hit(e.getX(), e.getY());
                if (panel.pressed != ThorPanel.NONE && panel.pressed != ThorPanel.DIM) act(panel.pressed);
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (a == MotionEvent.ACTION_UP && panel.pressed == ThorPanel.DIM && panel.hit(e.getX(), e.getY()) == ThorPanel.DIM) act(ThorPanel.DIM);
                panel.pressed = ThorPanel.NONE; invalidate();
            }
            return true;
        }
    }
}

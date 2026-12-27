package dev.nxnative.android;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;

/**
 * Reads the player's status for the second screen (ThorScreen), Elden Ring Tarnished Edition 1.0.1 only. Read only: nothing in the game is written.
 * The offsets are those of the profile's cheat table (dm/games/0400F5802371E000/cheats). main's base is the one the loader logs ("main: base 0x... size 0x...").
 * Reads go through /proc/self/mem, so an address that is gone gives an error instead of a crash.
 */
final class ThorMemory {
    static final String TITLE = "0400F5802371E000";
    private static final long PLAYER = 0x4623660L, RUNES = 0x4617DE8L;

    static final class Status {
        int hp, maxHp, fp, maxFp, stamina, maxStamina, runes = -1;
        boolean same(Status o) {
            return o != null && hp == o.hp && maxHp == o.maxHp && fp == o.fp && maxFp == o.maxFp && stamina == o.stamina && maxStamina == o.maxStamina && runes == o.runes;
        }
    }

    private final String memPath;
    private RandomAccessFile mem;
    private boolean failed;
    long base;

    ThorMemory(String memPath) { this.memPath = memPath; }

    /** main's base from a game log's text line, 0 when the line is another one */
    static long baseOf(String line) {
        int at = line.indexOf("main: base 0x");
        if (at < 0) return 0;
        int s = at + 13, e = s;
        while (e < line.length() && Character.digit(line.charAt(e), 16) >= 0) e++;
        if (e == s || e - s > 15) return 0;
        return Long.parseLong(line.substring(s, e), 16);
    }

    /** Looks for the base in this run's log: the newest of the title's logs, and only one written since the process started. */
    boolean findBase(File dir, long since) {
        if (base != 0) return true;
        File newest = null;
        File[] all = dir.listFiles();
        if (all == null) return false;
        for (File f : all) {
            String n = f.getName();
            if (!n.startsWith(TITLE + "-") || !n.endsWith(".log") || f.lastModified() < since) continue;
            if (newest == null || n.compareTo(newest.getName()) > 0) newest = f;
        }
        if (newest == null) return false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(newest), "UTF-8"))) {
            String l;
            for (int i = 0; i < 4000 && (l = r.readLine()) != null; i++) if ((base = baseOf(l)) != 0) return true;
        } catch (IOException e) { /* tried again at the next tick */ }
        return false;
    }

    private long read(long address, int bytes) throws IOException {
        if (mem == null) mem = new RandomAccessFile(memPath, "r");
        byte[] b = new byte[bytes];
        mem.seek(address);
        mem.readFully(b);
        long v = 0;
        for (int i = bytes - 1; i >= 0; i--) v = v << 8 | b[i] & 0xff;
        return v;
    }

    private long pointer(long address) throws IOException {
        long p = read(address, 8) & 0x00FFFFFFFFFFFFFFL;   // Android's top-byte tag off
        if (p < 0x10000 || p >= 1L << 48) throw new IOException("no object");
        return p;
    }

    private static boolean pair(int now, int max) { return max > 0 && max < 100000 && now >= 0 && now <= max; }

    /** The status, or null with no character in the world (title screen, loading) or values that make no sense */
    Status status() {
        if (base == 0 || failed) return null;
        Status s = new Status();
        try {
            long p = pointer(pointer(pointer(pointer(base + PLAYER) + 0x1EB90) + 0x190));
            s.hp = (int) read(p + 0x160, 4); s.maxHp = (int) read(p + 0x164, 4);
            s.fp = (int) read(p + 0x170, 4); s.maxFp = (int) read(p + 0x174, 4);
            s.stamina = Math.max(0, (int) read(p + 0x17C, 4)); s.maxStamina = (int) read(p + 0x180, 4);   // stamina may go below zero
        } catch (java.io.FileNotFoundException e) {
            failed = true;   // this build may not read its own memory: the buttons still work
            return null;
        } catch (IOException e) { return null; }
        if (!pair(s.hp, s.maxHp) || !pair(s.fp, s.maxFp) || !pair(s.stamina, s.maxStamina)) return null;
        try {
            int r = (int) read(pointer(pointer(base + RUNES) + 8) + 0x6C, 4);
            if (r >= 0 && r <= 999999999) s.runes = r;
        } catch (IOException e) { /* left unknown */ }
        return s;
    }

    boolean blocked() { return failed; }

    void close() { if (mem != null) try { mem.close(); } catch (IOException e) { /* gone anyway */ } mem = null; }
}

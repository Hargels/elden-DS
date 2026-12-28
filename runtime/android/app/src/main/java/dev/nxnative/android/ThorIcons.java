package dev.nxnative.android;

import android.graphics.Path;

/** The second screen's icons, drawn for it: outlines on a 24 by 24 grid (moves, lines, curves, closes) */
final class ThorIcons {
    static final int HOME = 0, MAP = 1, QUESTS = 2, NOTES = 3, STATS = 4, SETTINGS = 5, OFF = 6, MENU = 7, GEM = 8, SPARK = 9, POUCH = 10, FLASK = 11, HORSE = 12, USE = 13, NEXT = 14, SWORD = 15, SHIELD = 16, BOTH = 17, CROUCH = 18, LOCK = 19, SKILL = 20, JUMP = 21, PLUS = 22, MINUS = 23, PIN = 24, LAYERS = 25, PICTURE = 26, ARROW = 27, TICK = 28;
    private static final String[] LINES = {
        "M 12 3 L 19 6 L 19 11 C 19 16 16 19 12 21 C 8 19 5 16 5 11 L 5 6 L 12 3 Z",
        "M 3 6 L 9 4 L 15 6 L 21 4 L 21 18 L 15 20 L 9 18 L 3 20 L 3 6 Z M 9 4 L 9 18 M 15 6 L 15 20",
        "M 6 4 L 17 4 C 18.1 4 19 4.9 19 6 L 19 18 C 19 19.1 19.9 20 21 20 L 9 20 C 7.34 20 6 18.66 6 17 L 6 4 Z M 6 4 C 4.9 4 4 4.9 4 6 L 4 8 L 6 8 M 10 9 L 15 9 M 10 13 L 15 13",
        "M 20 4 C 13 4 8 8 7 15 L 4 20 M 7 15 C 13 16 18 12 20 4 M 9 14 L 14 9",
        "M 3 12 L 7 12 L 10 5 L 14 19 L 17 12 L 21 12",
        "M 4 7 L 13 7 M 17 7 L 20 7 M 4 17 L 7 17 M 11 17 L 20 17 M 15 5 L 15 9 M 9 15 L 9 19",
        "M 20 14 C 18.5 17.48 14.76 19.43 11.05 18.66 C 7.34 17.9 4.67 14.64 4.66 10.85 C 4.64 7.06 7.29 3.78 11 3 C 7.96 5.49 7.51 9.96 10 13 C 12.49 16.04 16.96 16.49 20 14 Z",
        "M 4 6 L 20 6 M 4 12 L 20 12 M 4 18 L 20 18",
        "M 12 3 L 20 12 L 12 21 L 4 12 L 12 3 Z",
        "M 12 3 L 12 9 M 12 15 L 12 21 M 3 12 L 9 12 M 15 12 L 21 12 M 6 6 L 9 9 M 15 15 L 18 18 M 18 6 L 15 9 M 9 15 L 6 18",
        "M 8 4 L 16 4 L 14 8 C 18 10 20 13 20 16 C 20 19 18 21 12 21 C 6 21 4 19 4 16 C 4 13 6 10 10 8 L 8 4 Z",
        "M 10 3 L 14 3 M 11 3 L 11 8 L 6 17 C 5.66 17.95 5.82 19 6.43 19.81 C 7.03 20.61 8 21.06 9 21 L 15 21 C 16 21.06 16.97 20.61 17.57 19.81 C 18.18 19 18.34 17.95 18 17 L 13 8 L 13 3 M 8 15 L 16 15",
        "M 5 19 L 5 11 C 5 7.13 8.13 4 12 4 C 15.87 4 19 7.13 19 11 L 19 19 L 16 19 L 16 11 C 16 8.79 14.21 7 12 7 C 9.79 7 8 8.79 8 11 L 8 19 L 5 19 Z",
        "M 4 12 L 15 12 M 11 7 L 16 12 L 11 17 M 20 5 L 20 19",
        "M 5 6 L 11 12 L 5 18 M 12 6 L 18 12 L 12 18",
        "M 20 4 L 19 9 L 10 18 L 6 14 L 15 5 L 20 4 Z M 4 13 L 11 20 M 7 17 L 3 21",
        "M 12 3 L 19 5 L 19 11 C 19 16 16 19 12 21 C 8 19 5 16 5 11 L 5 5 L 12 3 Z M 12 3 L 12 21 M 5 11 L 19 11",
        "M 4 4 L 17 17 M 20 4 L 7 17 M 14 19 L 19 14 M 5 14 L 10 19 M 17 17 L 20 20 M 7 17 L 4 20",
        "M 6 6 L 12 11 L 18 6 M 6 13 L 12 18 L 18 13",
        "M 12 3 L 12 7 M 12 17 L 12 21 M 3 12 L 7 12 M 17 12 L 21 12 M 12 16 C 14.21 16 16 14.21 16 12 C 16 9.79 14.21 8 12 8 C 9.79 8 8 9.79 8 12 C 8 14.21 9.79 16 12 16 Z",
        "M 12 3 L 14.6 9 L 21 9.6 L 16.2 13.9 L 17.6 20.2 L 12 17 L 6.4 20.2 L 7.8 13.9 L 3 9.6 L 9.4 9 L 12 3 Z",
        "M 6 11 L 12 6 L 18 11 M 6 18 L 12 13 L 18 18",
        "M 12 5 L 12 19 M 5 12 L 19 12",
        "M 5 12 L 19 12",
        "M 12 21 C 12 21 19 15 19 9 C 19 5.13 15.87 2 12 2 C 8.13 2 5 5.13 5 9 C 5 15 12 21 12 21 Z M 12 11 C 13.1 11 14 10.1 14 9 C 14 7.9 13.1 7 12 7 C 10.9 7 10 7.9 10 9 C 10 10.1 10.9 11 12 11 Z",
        "M 12 3 L 21 8 L 12 13 L 3 8 L 12 3 Z M 3 13 L 12 18 L 21 13",
        "M 4 5 L 20 5 L 20 19 L 4 19 L 4 5 Z M 4 16 L 9 11 L 13 15 L 16 12 L 20 16 M 15 9 L 15.1 9",
        "M 12 2 L 19 21 L 12 16.5 L 5 21 L 12 2 Z",
        "M 12 2 L 22 12 L 12 22 L 2 12 L 12 2 Z"};
    private static final Path[] made = new Path[LINES.length];

    static Path path(int i) {
        if (made[i] != null) return made[i];
        Path p = new Path(); String[] s = LINES[i].split(" ");
        for (int k = 0; k < s.length; ) {
            char op = s[k++].charAt(0);
            if (op == 'Z') { p.close(); continue; }
            float[] v = new float[op == 'C' ? 6 : 2];
            for (int n = 0; n < v.length; n++) v[n] = Float.parseFloat(s[k++]);
            if (op == 'M') p.moveTo(v[0], v[1]); else if (op == 'L') p.lineTo(v[0], v[1]); else p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
        }
        return made[i] = p;
    }
}

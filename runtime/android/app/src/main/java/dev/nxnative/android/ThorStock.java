package dev.nxnative.android;

import java.util.HashMap;
import java.util.HashSet;

/** How much is left of what the buttons hold. A flask has two numbers in the game's item table, one with something in it and one without. No Android classes */
final class ThorStock {
    static final int FINE = 0, LAST = 1, OUT = 2;
    private final HashSet<Integer> many = new HashSet<>();

    private static int kind(int id) { return id >= 1000 && id <= 1025 ? 1000 : id >= 1050 && id <= 1075 ? 1050 : id == 250 || id == 251 ? 250 : 0; }
    static boolean flask(int id) { return kind(id) != 0; }

    /** Each time the counts were read: what there was more than one of can run out */
    void see(HashMap<Integer, Integer> now) { if (now != null) for (java.util.Map.Entry<Integer, Integer> e : now.entrySet()) if (e.getValue() > 1) many.add(e.getKey()); }
    int left(int id, HashMap<Integer, Integer> counts) {
        if (id <= 0 || counts == null) return FINE;
        int k = kind(id); Integer n = counts.get(id);
        if (k != 0) {
            if (k == 250) return id == 251 ? OUT : FINE;   // the physick: one is all there is
            if (id % 2 == 0) return OUT;
            return n == null ? many.contains(id) ? OUT : FINE : n <= 0 ? OUT : n == 1 ? LAST : FINE;
        }
        if (!many.contains(id)) return FINE;   // a tool, or only ever one of it
        return n == null || n <= 0 ? OUT : n == 1 ? LAST : FINE;
    }
}

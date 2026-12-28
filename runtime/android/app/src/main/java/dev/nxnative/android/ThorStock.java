package dev.nxnative.android;

import java.util.HashMap;
import java.util.HashSet;

/** How much is left of what the buttons hold. A flask has two numbers, one with something in it and one without: which is which is learned from a count going down. No Android classes */
final class ThorStock {
    static final int FINE = 0, LAST = 1, OUT = 2;
    boolean even;   // the even numbers are the full flasks (the odd ones, unless seen otherwise)
    private final HashSet<Integer> many = new HashSet<>(); private HashMap<Integer, Integer> was;

    private static int kind(int id) { return id >= 1000 && id <= 1025 ? 1000 : id >= 1050 && id <= 1075 ? 1050 : id == 250 || id == 251 ? 250 : 0; }
    static boolean flask(int id) { return kind(id) != 0; }

    /** Each time the counts were read; true when which flasks are full turned out the other way */
    boolean see(HashMap<Integer, Integer> now) {
        boolean turned = false;
        if (now != null) {
            for (java.util.Map.Entry<Integer, Integer> e : now.entrySet()) {
                int id = e.getKey(), n = e.getValue();
                if (n > 1) many.add(id);
                Integer b = was == null ? null : was.get(id);
                if (kind(id) >= 1000 && b != null && b == n + 1 && (id % 2 == 0) != even) { even = !even; turned = true; }   // drunk from
            }
            was = now;
        }
        return turned;
    }
    int left(int id, HashMap<Integer, Integer> counts) {
        if (id <= 0 || counts == null) return FINE;
        int k = kind(id); Integer n = counts.get(id);
        if (k != 0) {
            if ((id % 2 == 0) != even) return OUT;
            if (k == 250) return FINE;   // the physick: one is all there is
            return n == null ? many.contains(id) ? OUT : FINE : n <= 0 ? OUT : n == 1 ? LAST : FINE;
        }
        if (!many.contains(id)) return FINE;   // a tool, or only ever one of it
        return n == null || n <= 0 ? OUT : n == 1 ? LAST : FINE;
    }
}

package dev.nxnative.android;

/**
 * The second screen's buttons are named here by where they lie on a pad (BUTTON_X the left one: the Switch's Y, which uses items). What the pad's own keys press in the game is the
 * player's choice (Button mapping, by label or by position), so each press goes through that the other way round: the key that presses the wanted Switch button. No Android classes
 */
final class ThorPad {
    static int key(int code, String map, int labelled) {
        int s = PadMap.sourceOfKey(code); if (s < 0) return code;
        int want = PadMap.defaults(0).target[s]; if (want < 0) return code;
        PadMap m = PadMap.parse(map == null || map.isEmpty() ? null : map, labelled);
        if (m.target[s] == want) return code;
        for (int i = 0; i < PadMap.SOURCES.length; i++) if (m.target[i] == want) return PadMap.KEYCODES[i];
        return code;   // nothing presses it
    }
}

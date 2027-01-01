package dev.primordia.neoforge.client;

import dev.primordia.neoforge.PrimordiaClientConfig;

/**
 * Slot names on the first presses (onboarding step 2): the first three times each ability or display key is
 * pressed, its name shows by its slot for two seconds, so a player learns Z is Lunge and Call by pressing it. The
 * counts are kept in the client config, so they don't come back each session.
 */
final class KeyLearning {
    private KeyLearning() {}

    static final int SHOWS = 3;
    static final long TICKS = 40;
    /** Slots 0 to 3 are the abilities, 4 to 7 the displays, then heavy, play-style (and gear), apex and mob. */
    static final int SLOTS = 12;

    private static final long[] until = new long[SLOTS];
    private static int[] counts;

    static void pressed(int slot, long now) {
        int[] c = counts();
        if (c[slot] >= SHOWS) return;
        c[slot]++;
        until[slot] = now + TICKS;
        try {
            PrimordiaClientConfig.KEY_NAMES_SHOWN.set(encode(c));
        } catch (RuntimeException e) {
            // Config not loaded (a dev run): keep the counts for this session only.
        }
    }

    static boolean showing(int slot, long now) {
        return until[slot] > now && until[slot] - now <= TICKS;
    }

    private static int[] counts() {
        if (counts == null) {
            String saved;
            try { saved = PrimordiaClientConfig.KEY_NAMES_SHOWN.get(); } catch (RuntimeException e) { saved = ""; }
            counts = decode(saved);
        }
        return counts;
    }

    static int[] decode(String s) {
        int[] c = new int[SLOTS];
        String[] parts = s == null ? new String[0] : s.split(",");
        for (int i = 0; i < SLOTS && i < parts.length; i++) {
            try { c[i] = Math.max(0, Math.min(SHOWS, Integer.parseInt(parts[i].trim()))); } catch (NumberFormatException ignored) { }
        }
        return c;
    }

    static String encode(int[] c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.length; i++) sb.append(i == 0 ? "" : ",").append(c[i]);
        return sb.toString();
    }
}

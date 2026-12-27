package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * How comfortable a ship is ({@code docs/ship-interiors.md}, "Comfort"): by how many kinds of furniture its players have put in it. Each kind
 * counts once, so a second lamp adds nothing and there is always another corner to furnish. Whoever sleeps or eats aboard is rested by it.
 */
public final class Comfort {
    private Comfort() {}

    /** A kind of furniture, in the order it is suggested. What counts as it is the block tag {@code primordia:comfort/<id>}, and for pictures those on the walls too. */
    public enum Kind {
        LIGHT, RUG, PLANT, SEAT, TABLE, BED, PICTURE, STORAGE, BOOKS, FIRE, BANNER, MUSIC;

        public final String id = name().toLowerCase(Locale.ROOT);
    }

    /** How many kinds each level of rest takes. */
    private static final int[] LEVELS = {3, 6, 9};
    /** How long the rest lasts, in ticks: half a day of the game. */
    public static final int TICKS = 12000;

    /** 0 for none, up to 3. */
    public static int level(int kinds) {
        int n = 0;
        while (n < LEVELS.length && kinds >= LEVELS[n]) n++;
        return n;
    }

    /** How many kinds the first level takes. */
    public static int least() {
        return LEVELS[0];
    }

    /** What healing is multiplied by. */
    public static double heals(int level) {
        return 1 + 0.1 * level;
    }

    /** How much of what makes hungry still does. */
    public static double hungers(int level) {
        return 1 - 0.1 * level;
    }

    /** The first kinds that a ship has none of. */
    public static List<Kind> missing(Collection<Kind> has, int most) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : Kind.values()) if (out.size() < most && !has.contains(k)) out.add(k);
        return out;
    }
}

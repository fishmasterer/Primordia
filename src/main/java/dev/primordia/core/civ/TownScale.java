package dev.primordia.core.civ;

/**
 * How a big town counts. Houses bring their own citizens ({@link dev.primordia.core.civ.folk.Newcomers}), so a town grows past the 40 its numbers
 * were made for. What a town gets and needs for each citizen (the Town Chest's day, Claim Posts, entertainment, lamps) is
 * full up to {@link #FULL} and half for each one after: a big town is worth more than a small one, but not without end.
 */
public final class TownScale {
    private TownScale() {}

    /** Citizens that count in full: what a town needs to become a City. */
    public static final int FULL = 40;

    /** The citizens a town of this many counts as. */
    public static int counted(int citizens) {
        int c = Math.max(0, citizens);
        return c <= FULL ? c : FULL + (c - FULL) / 2;
    }
}

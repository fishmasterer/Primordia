package dev.primordia.core.civ.clan;

/**
 * What a family has made of itself (docs/clans.md).
 *
 * @param renown from battles won, and never lost: how many troops its lord leads
 * @param sway   what its word weighs on its own side: earned in war and spent on armies. It may fall below 0, as in Bannerlord
 */
public record Standing(double renown, double sway) {
    public static final double MOST = 1000;

    public Standing {
        renown = Math.max(0, renown);
        sway = Math.min(MOST, sway);
    }

    public Standing plus(double moreRenown, double moreSway) {
        return new Standing(renown + moreRenown, sway + moreSway);
    }
}

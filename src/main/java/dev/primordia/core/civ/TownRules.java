package dev.primordia.core.civ;

/**
 * Numbers for founding a town. Invented starting values (civilization-stage-research.md section 9 says all its
 * numbers are starting values for a CivEconomySim), except where a source is named.
 */
public final class TownRules {
    private TownRules() {}

    /**
     * Town land: 7x7 chunks around the Totem, up from the tribe's 5x5. Centred on the Totem rather than the Hall, so
     * the tribe's land stays inside the town's (the Hall must stand on tribe land, at most 2 chunks off).
     */
    public static final int CLAIM_RADIUS = 3;
    /** A Great City's land: 9x9 chunks round its Hall, so its wall (59 blocks out) stands on its own ground wherever in its chunk the Hall is. */
    public static final int GREAT_CLAIM_RADIUS = 4;
    /** A Capital's: 13x13, for a wall that ends 93 blocks out. */
    public static final int CAPITAL_CLAIM_RADIUS = 6;

    /** Chunks a size's land goes out from its middle. */
    public static int claimRadius(CitySize size) {
        return size == CitySize.CAPITAL ? CAPITAL_CLAIM_RADIUS : size == CitySize.GREAT_CITY ? GREAT_CLAIM_RADIUS : CLAIM_RADIUS;
    }

    /** Longest town name, as tribe names. */
    public static final int MAX_NAME = 32;
    /** Players and their citizens must be within this many blocks of the Hall to use it, as with the Totem. */
    public static final int USE_RANGE = 8;

    /** Chunks per side of a square claim of this radius (5 for a grown tribe, 7 for a town). */
    public static int side(int radius) {
        return radius * 2 + 1;
    }
}

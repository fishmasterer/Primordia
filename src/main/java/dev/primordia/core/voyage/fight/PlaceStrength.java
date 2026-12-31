package dev.primordia.core.voyage.fight;

import dev.primordia.core.galaxy.DriveRange;

/**
 * How tough the ships met at a star are: by the star's ring, which is how strong a drive it takes to hop there from the home star,
 * and by how many stars the ships' own empire holds. Never by who meets them, so a better ship really is better and going
 * somewhere dangerous is a choice. Pure.
 *
 * <p>The steps are the six of {@link DropRules#MAX_STEP}, but only the first four are met. The best ship a captain can build does
 * about three times what a starter does, and ships at the fourth step are four times as tough, so a fight in the last ring with a
 * good ship is as long as one near home with a plain one, and only a big empire's takes longer ({@code ShipFightTests.placeStrength}).
 */
public final class PlaceStrength {
    private PlaceStrength() {}

    /** The Gloam's ships, wherever they are met: what the last trip's "two strong lines are a fair fight" was worked out against. */
    public static final int GLOAM = 2;
    /** An empire that holds this many stars has won at least two past the most any begins with, and its ships are a step tougher. */
    public static final int BIG_EMPIRE = 6;
    /** The toughest ships there are. */
    public static final int MOST = 3;

    /** A star's ring by its distance from the home star: 0 as far as a level 2 drive hops, 1 as far as a level 4 one, and 2 beyond. */
    public static int ring(double fromHome) {
        return DriveRange.reaches(2, fromHome) ? 0 : DriveRange.reaches(4, fromHome) ? 1 : 2;
    }

    /** How many ships of its own circle an empire's planet, where ships are met at this step. */
    public static int guards(int step) {
        return step >= 2 ? 3 : 2;
    }

    /**
     * The strength step of ships met at a star.
     *
     * @param fromHome how far the star is from the home star
     * @param stars    how many stars the empire whose ships they are holds; 0 for raiders, who have none
     */
    public static int step(double fromHome, int stars) {
        return Math.min(MOST, ring(fromHome) + (stars >= BIG_EMPIRE ? 1 : 0));
    }
}

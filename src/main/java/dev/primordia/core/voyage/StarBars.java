package dev.primordia.core.voyage;

import dev.primordia.core.faction.Stance;

import java.util.OptionalDouble;

/**
 * The three bars a town fills to win a star of an empire's, each 0 to {@link #FULL}, and the door of each (space-remaster
 * stars.md, section 2). They never add up: any one of them wins. Trade is a pact's bar and leads to an offer
 * ({@link Deals#starAnswer}); Force is the star's cities ({@code fight.StarWar}); Influence is time as allies. Pure.
 */
public final class StarBars {
    private StarBars() {}

    public static final int FULL = 100;

    /** Whether a way is open to a town now. Half open says what would open it. */
    public enum Door { OPEN, HALF, SHUT }

    /** The way a star's card opens on: the bar furthest along, and of equal ones the door most open, then the first. */
    public static int leading(int[] bars, Door[] doors) {
        int best = 0;
        for (int i = 1; i < bars.length; i++)
            if (bars[i] > bars[best] || bars[i] == bars[best] && doors[i].ordinal() < doors[best].ordinal()) best = i;
        return best;
    }

    // ---- Trade -------------------------------------------------------------------------------------------------

    /** What one lot sold by hand adds, over the stars a town holds and this many more: Civilization's sum. */
    public static final double PER_LOT = 8;
    public static final int STARS_MORE = 6;
    /** A lot of the spice they crave counts this much. */
    public static final double CRAVED = 1.5;
    /** Lots sold by hand to one empire that count in a day, and how many a mission for it counts as. */
    public static final int LOTS_A_DAY = 10, MISSION_LOTS = 6;
    /** The share of a day's trade a pact adds with no route to one of its posts. */
    public static final double NO_ROUTE = 0.5;
    /** Where a refused offer leaves the bar. */
    public static final int AFTER_REFUSAL = 50;

    /** What a lot sold by hand adds to the bar. */
    public static double lot(boolean craved, int standing, int stars) {
        return PER_LOT * (craved ? CRAVED : 1) * (1 + Math.max(0, standing) / 100.0) / (Math.max(0, stars) + STARS_MORE);
    }

    /** What a mission done for them adds. */
    public static double mission(int standing, int stars) {
        return MISSION_LOTS * lot(false, standing, stars);
    }

    /**
     * What a dawn adds to a pact: the day's best route, by how far the colony that sent it is from the post that bought
     * it ({@link Deals#barRate}); with none, half of what trade from home would.
     */
    public static double dawn(OptionalDouble route, double fromHome) {
        double without = Deals.barRate(fromHome) * NO_ROUTE;
        return route.isPresent() ? Math.max(without, Deals.barRate(route.getAsDouble())) : without;
    }

    /** Trade's door: open with a pact at a standing that would sign one. Below that, sales build standing only. */
    public static Door trade(Stance stance, int meter, boolean pact) {
        if (stance == Stance.WAR || meter < 0) return Door.SHUT;
        return pact && meter >= EmpireRules.PACT_MIN ? Door.OPEN : Door.HALF;
    }

    // ---- Force -------------------------------------------------------------------------------------------------

    /** Ships that open Force, and that half open it, as {@link #ships} counts them. */
    public static final int SHIPS_OPEN = 3, SHIPS_HALF = 2;

    /** Crew of this many pips at both stations make a class B ship fight a class above itself. */
    public static final int CREW_PIPS = 2;

    /** Whether a ship counts as a strong one: class C, a pair of guns, or class B with a good engineer and gunner. */
    public static boolean strong(dev.primordia.core.voyage.ship.ShipClass c, boolean paired, int engineer, int gunner) {
        return paired || c == dev.primordia.core.voyage.ship.ShipClass.C
                || c == dev.primordia.core.voyage.ship.ShipClass.B && engineer >= CREW_PIPS && gunner >= CREW_PIPS;
    }

    /** One number for a town's ships, here and on the Crossing board: a plain ship 1, a strong one 2, and 1 for each that flies with it. */
    public static int ships(boolean strong, int others) {
        return (strong ? 2 : 1) + Math.max(0, others);
    }

    public static Door force(int ships) {
        return ships >= SHIPS_OPEN ? Door.OPEN : ships >= SHIPS_HALF ? Door.HALF : Door.SHUT;
    }

    /** Force's bar: the share of the star's cities that have given up or fallen. */
    public static int cities(int beaten, int all) {
        return all <= 0 ? 0 : Math.min(FULL, FULL * Math.max(0, beaten) / all);
    }

    // ---- Influence ---------------------------------------------------------------------------------------------

    /** What Influence gains: each day as allies, each mission for them, and standing with them in a war when they call. */
    public static final double ALLIED_DAY = 10, MISSION = 10, STOOD_WITH = 20;
    /** Days played between an ally's calls for help, and how many times running a town may say no before its ship goes home. */
    public static final int CALL_DAYS = 6, SNUBS = 2;

    /** A day as allies. {@code gifts} is the empire's quirk: 2 for a generous one. */
    public static double alliedDay(double gifts) {
        return ALLIED_DAY * gifts;
    }

    /** Where the bar stands for an alliance from before there was one: its days so far. */
    public static double soFar(long days, double gifts) {
        return Math.min(FULL, Math.max(0, days) * alliedDay(gifts));
    }

    public static Door influence(Stance stance, int meter) {
        if (stance == Stance.ALLIED) return Door.OPEN;
        return stance != Stance.WAR && meter >= Deals.ALLY_FLOOR ? Door.HALF : Door.SHUT;
    }

    /** A people's bar: the share of its camps or cities that are Allied with the town (the top band, {@code FRIENDLY} in the code). */
    public static int people(int friendly, int all) {
        return cities(friendly, all);
    }
}

package dev.primordia.core.civ.family;

import dev.primordia.core.civ.rival.CityRoutine;
import dev.primordia.core.civ.FamilyRules;

/**
 * Families taken by force (docs/town-families.md): carried off in a raid on their city, or resettled from one a siege has just
 * won. It costs no money, but the city's goodwill, and they come unwilling ({@link Family#unwilling}). Pure.
 */
public final class FamilyForce {
    private FamilyForce() {}

    /** What a raided city thinks less of the town, and each city that stands by it. */
    public static final int CITY = 30, FRIENDS = 10;
    /** How many times its guards' strength makes a raid easy. */
    public static final double EASY = 2;
    /** Loyalty each resettled family costs, and of how many of the city's families one may be. */
    public static final int LOYALTY = 10, ONE_IN = 5;
    /** Citizens on record one family is, and fewer than so many are left alone. */
    public static final int CITIZENS = FamilyRules.FAMILY / CityRoutine.PEOPLE, LEAST = 6;
    /** Days the guards who fell in a lost defence are down. */
    public static final int GUARDS_DOWN = 2;

    /** How a raid would go. */
    public enum Odds {
        BEATEN(0), WINS(1), EASILY(2);

        /** Families it brings home. */
        public final int families;

        Odds(int families) {
            this.families = families;
        }
    }

    /** What squads of this strength do against guards of that; chance has no part in it. */
    public static Odds odds(double squads, double guards) {
        return squads <= 0 || squads < guards ? Odds.BEATEN : squads < guards * EASY ? Odds.WINS : Odds.EASILY;
    }

    /** How many families can be taken from a city of so many citizens before it is left alone. */
    public static int spare(int citizens) {
        return Math.max(0, (citizens - LEAST) / CITIZENS);
    }

    /** How many more may be resettled from a city of so many citizens, after {@code taken} of them were. */
    public static int resettles(int citizens, int taken) {
        int all = citizens / CITIZENS + taken;
        return Math.max(0, Math.min(spare(citizens), Math.max(1, all / ONE_IN) - taken));
    }
}

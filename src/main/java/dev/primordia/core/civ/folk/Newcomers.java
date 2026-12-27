package dev.primordia.core.civ.folk;

import dev.primordia.core.civ.mood.TownMood;

import java.util.Optional;
import java.util.Random;

/**
 * Who comes to live in a town by themselves (docs/townsfolk.md): how many at each dawn, and why nobody does. The places won
 * from rival tribes have no beds of their own and always stay free for the players' own creatures.
 */
public final class Newcomers {
    private Newcomers() {}

    /** One more comes for so many empty places. */
    public static final int FOR_PLACES = 10;
    /** How many more come to a Joyful town, and to one where most Houses are comfortable. */
    public static final int JOYFUL = 2, COMFORTABLE = 1;
    /** Days nobody comes after a lost raid. */
    public static final int SCARED_DAYS = 2;
    /** The fewest and the most who come along with somebody who asked in a city's crowd. */
    public static final int ASKER_LEAST = 2, ASKER_MOST = 4;
    /** With so many of a held city's people among its townsfolk, a town pleases that city every day. */
    public static final int KIN = 4;

    /** Why nobody comes. */
    public enum Stop {
        /** The server has it off. */
        OFF,
        /** The town has no House. */
        HOUSES,
        FULL, FOOD, MOOD, RAID;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Places newcomers may take.
     *
     * @param population citizens now
     * @param cap        the most the town may have
     * @param won        how many of those are places won from rival tribes
     * @param houses     citizens its finished Houses make room for; none, no newcomers
     * @param most       they stop at this many citizens
     */
    public static int places(int population, int cap, int won, int houses, int most) {
        return houses <= 0 ? 0 : Math.max(0, Math.min(cap - won, most) - population);
    }

    /** Whether they stay away because the town lost a raid. */
    public static boolean scared(long raidDay, boolean beaten, long online) {
        return !beaten && raidDay >= 0 && online - raidDay < SCARED_DAYS;
    }

    /** What keeps them away, the first to put right first; empty when they come. */
    public static Optional<Stop> stop(boolean on, int houses, int places, int food, TownMood.Band mood, boolean scared) {
        return !on ? Optional.of(Stop.OFF) : houses <= 0 ? Optional.of(Stop.HOUSES) : food <= 0 ? Optional.of(Stop.FOOD) : !mood.atLeast(TownMood.Band.RESTLESS) ? Optional.of(Stop.MOOD)
                : scared ? Optional.of(Stop.RAID) : places <= 0 ? Optional.of(Stop.FULL) : Optional.empty();
    }

    /** How many come at a dawn when nothing keeps them away: one to a Restless town, more to a Content one with room, and more yet to a Joyful one. */
    public static int coming(int places, TownMood.Band mood, boolean comfortable) {
        int n = 1 + (mood.atLeast(TownMood.Band.CONTENT) ? places / FOR_PLACES : 0) + (mood == TownMood.Band.JOYFUL ? JOYFUL : 0) + (comfortable ? COMFORTABLE : 0);
        return Math.min(places, n);
    }

    /** Whose people one of them is: the number of a held city, or -1 for the town's own kind, who come as often as those of two cities. */
    public static int from(Random r, int held) {
        int n = r.nextInt(held + 2);
        return n < held ? n : -1;
    }
}

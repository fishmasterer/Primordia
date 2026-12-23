package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;

/**
 * A planet's own time of day and how dark its nights are (docs/planet-sky.md). Worked out from the world's game time,
 * the recipe and the nights slept through there, so every client and the server agree and nothing but those slept
 * nights is kept. Only the light and the sky follow it: every timer of the game keeps the world's day.
 *
 * <p>Times are in the game's own units of a day: 0 is sunrise, 6,000 noon, 12,000 sunset, 18,000 midnight, and a
 * day is 24,000 of them however many ticks it lasts.
 */
public final class PlanetClock {
    private PlanetClock() {}

    public static final int UNITS = 24_000, NOON = 6_000, DUSK = 12_600, MIDNIGHT = 18_000;

    /** The sky light of a night at home: the darkest any planet's night is, and the one with one moon or none. */
    public static final int HOME_NIGHT = 4;
    /** The brightest a planet's night is made by what hangs in its sky. */
    public static final int BRIGHTEST_NIGHT = 8;
    /** The game's darkest sky: how far it takes sky light down from 15 at midnight. */
    public static final int HOME_DARKEN = 11;

    /** Where in its day a turning planet is when the world starts, so that near planets don't all dawn together. */
    public static long start(long seed, Day day) {
        long m = seed * 0x9E3779B97F4A7C15L;
        m ^= m >>> 29;
        return Math.floorMod(m, day.length());
    }

    /** How many of the planet's days have gone by: the sun's turns on a turning planet, and its moons' clock on any. */
    public static double days(Day day, long seed, long gameTime, long slept) {
        return (gameTime + slept + start(seed, day)) / (double) day.length();
    }

    /** The planet's time of day in the game's units, counting on from day 0 as the game's own day time does. */
    public static long dayTime(Day day, long seed, long gameTime, long slept) {
        if (day.locked()) return standing(day.spin());
        return Math.floorDiv((gameTime + slept + start(seed, day)) * UNITS, day.length());
    }

    /** Where a sun that never moves stands. */
    public static long standing(Spin spin) {
        return switch (spin) {
            case NOON, TURNING -> NOON;
            case DUSK -> DUSK;
            case NIGHT -> MIDNIGHT;
        };
    }

    /**
     * How many game ticks a night slept through on this planet skips: from now to its next sunrise. Nothing on a
     * world whose sun stands still.
     */
    public static long toDawn(Day day, long seed, long gameTime, long slept) {
        if (day.locked()) return 0;
        long into = Math.floorMod(dayTime(day, seed, gameTime, slept), UNITS);
        if (into == 0) return 0;
        return ceilDiv((UNITS - into) * day.length(), UNITS);
    }

    private static long ceilDiv(long a, long b) {
        return -Math.floorDiv(-a, b);
    }

    /**
     * The sky light at midnight. Two or more moons, a ring or a giant overhead light the night: two moons or a ring a
     * little, three moons or a giant as much as anything does. None makes a night darker than home's.
     */
    public static int nightLight(Sky sky) {
        int lit = Math.max(0, sky.moons().size() - 1) + (sky.ring().kind() == PlanetCharacter.RingKind.NONE ? 0 : 1) + (sky.giant().isPresent() ? 2 : 0);
        return Math.min(BRIGHTEST_NIGHT, HOME_NIGHT + 2 * lit);
    }

    /** The most the sky is ever darkened there, as the game counts it (11 at home): 15 less this is the sky light at midnight. */
    public static int darkest(Sky sky) {
        return HOME_DARKEN - (nightLight(sky) - HOME_NIGHT);
    }

    /**
     * The least daylight there is there, as a share from 0 (home's midnight) to 1 (noon): what a client's light map
     * is raised to at night.
     */
    public static double nightFloor(Sky sky) {
        return (nightLight(sky) - HOME_NIGHT) / (double) HOME_DARKEN;
    }
}

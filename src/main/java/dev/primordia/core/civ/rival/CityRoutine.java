package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityLife;

/**
 * A rival city's townsfolk and their day (0.24.6 playtest: "the cities feel largely unpopulated and they don't use the
 * houses"). Each shown citizen has a home house. In the morning they leave by its door, a few at a time; by day they
 * are at work, at market and about the streets ({@link CityLife}); at dusk they walk home and go in; at night only the
 * watch is out. Only cities a player stands near are shown at all, so the routine costs nothing elsewhere.
 * The city's working folk keep the same hours (0.24.6 playtest: "do the people with jobs like the chief or the
 * townkeeper not go to sleep?"): each worker walks home from its ward building to the nearest house and goes in, the
 * chief retires into the Hall, and the market keeper shuts the stall and keeps a night desk inside the Hall, so a
 * crate can still be delivered after dark.
 * Playtest 19 Dec: a city went empty every night and stayed busy through rain. Now some keep the
 * night watch, the chief stands at the Hall's door after dark, and rain sends everyone else home.
 */
public final class CityRoutine {
    private CityRoutine() {}

    /** People to each of a city's citizens on record, who are its hands and what everything is reckoned by; the rest are their families. */
    public static final int PEOPLE = 2;
    /** The people shown: all of them, at least {@link #MIN_SHOWN}, at most {@link #MAX_SHOWN}. */
    public static final int MIN_SHOWN = 8, MAX_SHOWN = 80;
    /** Time of day (ticks into the day, 0 = sunrise): the first leave home, and the first head back. */
    public static final int LEAVE = 0, HEAD_HOME = 11_000;
    /** How spread out leaving and heading home are, so the street fills and empties over a while. */
    public static final int STAGGER = 1_000;
    /** Close enough to the door to have gone in. */
    public static final double AT_DOOR = 2.0;

    /** Routine indices for the working folk, apart from the townsfolk's 0..{@link #MAX_SHOWN}: their own stagger. */
    public static final int CHIEF = 1_000, KEEPER = 1_001, WORKER = 2_000;

    public static int shown(int citizens) {
        return Math.max(MIN_SHOWN, Math.min(MAX_SHOWN, people(citizens)));
    }

    /** How many people live in a city with this many citizens on record. */
    public static int people(int citizens) {
        return citizens * PEOPLE;
    }

    /** Where a citizen should be: at home (not shown), heading out, out at a spot, or walking home. */
    public enum Phase { HOME, OUT, GOING_HOME }

    /** This citizen's offset into the morning and evening, so they don't all move at once. */
    static int stagger(int index, int salt) {
        return Math.floorMod(index * 397 + salt * 131, STAGGER);
    }

    public static Phase phase(long dayTime, int index) {
        int t = (int) Math.floorMod(dayTime, 24_000L);
        int out = LEAVE + stagger(index, 1), back = HEAD_HOME + stagger(index, 2);
        if (t < out) return Phase.HOME;
        if (t < back) return Phase.OUT;
        if (t < HEAD_HOME + STAGGER + 1_500) return Phase.GOING_HOME; // stragglers until about nightfall
        return Phase.HOME;
    }

    /** Some keep the night watch, and walk the streets and gates all night, so the city is never empty ({@link CityLife.Life#WATCH}). */
    public static boolean nightWatch(int index) {
        return index < MAX_SHOWN && CityLife.life(index) == CityLife.Life.WATCH;
    }

    /**
     * {@link #phase(long, int)} with the watch and the weather: the watch is always out (its post is the streets, rain
     * or not); anyone else out in the rain heads home.
     */
    public static Phase phase(long dayTime, int index, boolean raining) {
        if (nightWatch(index)) return Phase.OUT;
        Phase p = phase(dayTime, index);
        return raining && p == Phase.OUT ? Phase.GOING_HOME : p;
    }

    /** Whether it is the townsfolk's night: the hours a citizen not on watch spends at home. */
    public static boolean night(long dayTime) {
        int t = (int) Math.floorMod(dayTime, 24_000L);
        return t >= HEAD_HOME + STAGGER || t < LEAVE;
    }

    /** Whether a citizen only just left home: shown at its door rather than already out at its spot. */
    public static boolean justLeft(long dayTime, int index) {
        int t = (int) Math.floorMod(dayTime, 24_000L);
        int out = LEAVE + stagger(index, 1);
        return t >= out && t < out + 400;
    }

    /** The house a citizen lives in, of {@code houses}: spread round them all. */
    public static int home(int index, int houses) {
        return houses <= 0 ? -1 : Math.floorMod(index, houses);
    }
}

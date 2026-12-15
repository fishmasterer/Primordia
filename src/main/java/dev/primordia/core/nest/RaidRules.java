package dev.primordia.core.nest;

import dev.primordia.core.social.Reputation;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Nest raids (0.11.0). From level 2, a 10% chance each night, never two nights running, and only while the Nest's
 * owner is online and within 128 blocks of it. Raiders come from a species the owner is Wary of or Hostile with,
 * are announced 30 seconds ahead, and carry off one stack of food if they reach the Nest. No block damage.
 * Impressing the leader ends the raid.
 */
public final class RaidRules {
    private RaidRules() {}

    public static final int MIN_LEVEL = 2;
    public static final double NIGHTLY_CHANCE = 0.10;
    /** The owner must be this close to their Nest for a raid to start or go on. */
    public static final double OWNER_RANGE = 128;
    /** Warning before raiders appear: 30 seconds. */
    public static final int WARNING_TICKS = 30 * 20;
    /** Raiders give up and leave after three minutes. */
    public static final int GIVE_UP_TICKS = 3 * 60 * 20;
    /** Raiders appear this far from the Nest. */
    public static final int SPAWN_MIN = 24, SPAWN_MAX = 32;
    /** A raider this close to the Nest takes the food. */
    public static final double REACH = 2.5;
    /** Food points taken: one stack. */
    public static final int FOOD_TAKEN = 64;
    /** Allied wild creatures this close to the Nest join the defence. */
    public static final double ALLY_RANGE = 32;
    /** DNA for beating the raid off, by either route. */
    public static final int DEFENDED_DNA = 50, CALMED_DNA = 50;
    /** Night in day-time ticks (dusk to dawn); the world calendar's night. */
    public static final int NIGHT_START = dev.primordia.core.clock.WorldCalendar.NIGHT_START,
            NIGHT_END = dev.primordia.core.clock.WorldCalendar.NIGHT_END;

    public static boolean isNight(long dayTime) {
        return dev.primordia.core.clock.WorldCalendar.isNight(dayTime);
    }

    public static long day(long dayTime) {
        return dev.primordia.core.clock.WorldCalendar.day(dayTime);
    }

    /** Whether tonight's roll may happen at all (before the 10% chance). */
    public static boolean eligible(boolean enabled, int level, double ownerDistance, long today, long lastRaidDay) {
        return enabled && level >= MIN_LEVEL && ownerDistance <= OWNER_RANGE && today != lastRaidDay + 1 && today != lastRaidDay;
    }

    public static boolean rolls(double random) {
        return random < NIGHTLY_CHANCE;
    }

    /** Raiders, leader included. */
    public static int raiders(int level) {
        return 2 + Math.max(0, level) / 2;
    }

    /** Food taken from a store holding {@code food}. */
    public static int foodTaken(int food) {
        return Math.max(0, Math.min(food, FOOD_TAKEN));
    }

    /**
     * The raiding species: the one the owner stands lowest with, among those Wary or Hostile that the server knows
     * a body for. Empty means no raid.
     */
    public static Optional<String> raidingSpecies(Map<String, Integer> reputation, Set<String> known) {
        String best = null;
        int lowest = Integer.MAX_VALUE;
        for (var e : reputation.entrySet()) {
            Reputation.Band b = Reputation.band(e.getValue());
            if (b != Reputation.Band.WARY && b != Reputation.Band.HOSTILE) continue;
            if (!known.contains(e.getKey())) continue;
            if (e.getValue() < lowest || (e.getValue() == lowest && e.getKey().compareTo(best) < 0)) {
                lowest = e.getValue();
                best = e.getKey();
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Expected raids an hour with 20-minute days: one roll a night, 10%, and no raid the night after one. The
     * chance of a raid on a given night is p(1 - q) where q is the chance last night was a raid, so q = p / (1 + p).
     */
    public static double raidsPerHour() {
        double p = NIGHTLY_CHANCE;
        return 3 * p / (1 + p);
    }

    /** Expected DNA an hour from raids, for the DNA model. */
    public static double dnaPerHour() {
        return raidsPerHour() * DEFENDED_DNA;
    }
}

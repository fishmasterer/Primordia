package dev.primordia.core.wild;

import dev.primordia.core.progress.CreatureGoals.Bond;
import dev.primordia.core.social.Reputation;

/**
 * Wild herd nests: each wild species has home nests scattered over the map. The herd raises its members there,
 * stays close to it, and greets you by how it sees you: an Allied species lets you rest and heal at its nest, a
 * Dominated one gives up a tribute from its stash, a Wary or Hostile one defends it, and anyone else is watched.
 * Pure numbers, so the core tests can check them.
 */
public final class HerdNestRules {
    private HerdNestRules() {}

    /** How a herd treats a player at its nest. */
    public enum Welcome {
        /** Allied (milestone) or a Friendly/Allied standing: rest and heal here. */
        REST,
        /** Dominated: the herd backs off and leaves you its stash every few days. */
        TRIBUTE,
        /** Neutral: the herd watches you but lets you pass. */
        WATCH,
        /** Wary or Hostile: the herd attacks anyone who comes into its territory, herbivores included. */
        DEFEND
    }

    /** A herd member wanders no further than this from its nest. */
    public static final int HOME_RADIUS = 20;
    /** The herd defends this close to its nest. */
    public static final double TERRITORY = 10;
    /** The nest is active (raises members, greets players) while a player is this close. */
    public static final double ACTIVE_RANGE = 48;
    /** Players within this range discover the nest. */
    public static final double DISCOVER_RANGE = 16;
    /** Members a nest raises, its alpha included. */
    public static final int HERD_SIZE = 4;
    /** Ticks between two new members while the herd is short: one Minecraft hour. */
    public static final int RAISE_TICKS = 1000;
    /** DNA for finding a species' nest for the first time. */
    public static final int DISCOVER_DNA = 15;
    /** Resting: regeneration and how often you may rest (half a day). */
    public static final int REST_SECONDS = 12, REST_COOLDOWN_TICKS = 12000;
    /** Tribute from a Dominated herd, at most every three days per nest. */
    public static final int TRIBUTE_DNA = 25, TRIBUTE_FOOD = 4;
    public static final long TRIBUTE_COOLDOWN_TICKS = 3 * 24000L;
    /** Standing lost for wrecking a herd's nest. */
    public static final int WRECK_PENALTY = -25;
    /** A migration that ends this close to an Allied herd's nest pays this much more (percent). */
    public static final int ALLIED_NEIGHBOUR_RANGE = 64, ALLIED_NEIGHBOUR_BONUS_PERCENT = 50;
    /** Placing a Nest this close to the nest of a species that is Wary of you earns a warning. */
    public static final int HOSTILE_NEIGHBOUR_RANGE = 48;

    /**
     * How a herd welcomes a player. A settled bond wins over the standing meter, because it is the milestone the
     * player worked for; without one, the meter's band decides.
     */
    public static Welcome welcome(Bond bond, Reputation.Band band) {
        if (bond == Bond.ALLIED) return Welcome.REST;
        if (bond == Bond.DOMINATED) return Welcome.TRIBUTE;
        return switch (band) {
            case ALLIED, FRIENDLY -> Welcome.REST;
            case NEUTRAL -> Welcome.WATCH;
            case WARY, HOSTILE -> Welcome.DEFEND;
        };
    }

    /** Which of a biome's {@code speciesPerBiome} species lives at a nest: fixed by where the nest is. */
    public static int speciesIndex(int x, int z, int speciesPerBiome) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (int) Math.floorMod(h, (long) Math.max(1, speciesPerBiome));
    }

    /** True if the nest should raise another member now: short-handed and the last one came long enough ago. */
    public static boolean shouldRaise(int members, long lastRaised, long now) {
        return members < HERD_SIZE && now - lastRaised >= RAISE_TICKS;
    }

    /** True if a Dominated herd's stash is ready for this player again. */
    public static boolean tributeReady(long lastTribute, long now) {
        return lastTribute < 0 || now - lastTribute >= TRIBUTE_COOLDOWN_TICKS;
    }

    /** True if a player at squared distance {@code distSq} is inside the defended territory. */
    public static boolean inTerritory(double distSq) {
        return distSq <= TERRITORY * TERRITORY;
    }

    /** A migration's DNA with the Allied-neighbour bonus, if the new Nest has one. */
    public static int migrationDna(int base, boolean alliedNeighbour) {
        return alliedNeighbour ? base + base * ALLIED_NEIGHBOUR_BONUS_PERCENT / 100 : base;
    }

    /** One line for the nest's status message. */
    public static String describe(Welcome w) {
        return switch (w) {
            case REST -> "They welcome you: rest here to heal yourself and your pack.";
            case TRIBUTE -> "They fear you and leave their nest's stash to you.";
            case WATCH -> "They watch you warily. Befriend three of them to be welcome here.";
            case DEFEND -> "They will defend their nest. Keep your distance or win them over.";
        };
    }
}

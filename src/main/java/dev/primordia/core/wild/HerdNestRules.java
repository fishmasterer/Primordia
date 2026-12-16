package dev.primordia.core.wild;

import dev.primordia.core.progress.CreatureGoals.Bond;
import dev.primordia.core.social.Reputation;

/**
 * Wild herd nests: each wild species has home nests scattered over the map. The herd raises its members there,
 * stays close to it, and greets you by how it sees you. Follows the project's Spore mechanics catalogue: in Spore
 * you heal near the nest of a species you allied or drove extinct, nest-mates attack enemies brought to their
 * nest, an extinct nest empties, and discovered nests are marked by relationship. So Allied and Dominated species
 * let you heal at their nest (and a Dominated herd lays no more), Wary and Hostile ones defend it, the rest
 * watch, and a nest you find is marked on the maps you carry. New members hatch from eggs that sit in the nest,
 * and meat-eaters, players and wild ones alike, can eat them, which the species does not forgive.
 * Pure numbers, so the core tests can check them.
 */
public final class HerdNestRules {
    private HerdNestRules() {}

    /** How a herd treats a player at its nest. */
    public enum Welcome {
        /** Allied or Dominated (milestone) or a Friendly/Allied standing: you and your pack heal near the nest. */
        REST,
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
    /** Ticks between two eggs while the herd is short: one Minecraft hour. */
    public static final int RAISE_TICKS = 1000;
    /** You and your pack heal while this close to a nest that welcomes you, once not hurt for {@link #CALM_TICKS}. */
    public static final double REST_RANGE = 6;
    public static final int CALM_TICKS = 100;
    /** Standing lost for wrecking a herd's nest (like eating a species' egg in Spore). */
    public static final int WRECK_PENALTY = -25;

    /**
     * How a herd welcomes a player. A settled bond wins over the standing meter, because it is the milestone the
     * player worked for; without one, the meter's band decides.
     */
    public static Welcome welcome(Bond bond, Reputation.Band band) {
        if (bond != Bond.NONE) return Welcome.REST; // allied, or hunted into submission: its nest is safe for you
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

    // ---- eggs (Spore: nests hold eggs, and eating one makes the species hate you) -------------------------

    /** Eggs a nest holds at most (and shows in its model). */
    public static final int MAX_EGGS = 3;
    /** Ticks from laying to hatching: two Minecraft hours. */
    public static final int HATCH_TICKS = 2000;
    /** Eating an egg: hunger, saturation and the standing it costs (the same as a kill). */
    public static final int EGG_FOOD = 4;
    public static final float EGG_SATURATION = 0.4f;
    public static final int EGG_PENALTY = Reputation.KILL;
    /** A wild meat-eater of another species this close to a nest may take an egg; the chance per second. */
    public static final double RAIDER_RANGE = 8, RAID_CHANCE = 0.05;

    /**
     * True if the nest should lay an egg now: the herd plus its eggs is short of the herd size, there's room in
     * the nest, the last egg came long enough ago, and the herd hasn't been driven out (emptied).
     */
    public static boolean shouldLay(int members, int eggs, long lastLaid, long now, boolean emptied) {
        return !emptied && eggs < MAX_EGGS && members + eggs < HERD_SIZE && now - lastLaid >= RAISE_TICKS;
    }

    /** True if an egg laid at {@code laidAt} hatches now. */
    public static boolean hatches(long laidAt, long now) {
        return now - laidAt >= HATCH_TICKS;
    }

    /** Only meat-eaters eat eggs. */
    public static boolean eatsEggs(dev.primordia.core.progress.Diet diet) {
        return diet.eatsMeat();
    }

    /** True if a player (or pack creature) last hurt {@code ticksSinceHurt} ago may heal at a welcoming nest. */
    public static boolean canRest(int ticksSinceHurt) {
        return ticksSinceHurt >= CALM_TICKS;
    }

    /** True if a player at squared distance {@code distSq} is inside the defended territory. */
    public static boolean inTerritory(double distSq) {
        return distSq <= TERRITORY * TERRITORY;
    }

    /** One line for the nest's status message. */
    public static String describe(Welcome w) {
        return switch (w) {
            case REST -> "Their nest is safe for you: stay close to it to heal yourself and your pack.";
            case WATCH -> "They watch you warily. Befriend three of them to be welcome here.";
            case DEFEND -> "They will defend their nest. Keep your distance or win them over.";
        };
    }
}

package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.SpaceTuning;

import java.util.Random;

/**
 * Spore's money drop: a ship shot down sometimes drops a little money, the chance set by its kind and the size by
 * the strength it was met at (Spore looks both up by the player's level). Pure.
 *
 * <p>Strength is a step from 0 to {@link #MAX_STEP}, Spore's six levels, by the highest rank present
 * ({@link RankScale#step}); the Gloam's is never under {@link #GLOAM_LEAST}. It is set when the ship comes, never by who fires last, their ship or how many they are.
 *
 * <p>The sums are Spore's ({@code space_tuning.json}): a level has a least and a most, the same for every kind of ship.
 * A drop is a third of what the same ship's strongbox holds when it is taken whole (boarding design 6.1), so shooting a
 * ship to pieces always pays less than taking it.
 */
public final class DropRules {
    private DropRules() {}

    /** The top strength step. */
    public static final int MAX_STEP = SpaceTuning.TOP_LEVEL;
    /** The least strength step a Gloam ship has, whoever meets it: the power at the centre is never a beginner's foe. */
    public static final int GLOAM_LEAST = 1;
    /** A strongbox holds this many times what the ship drops when it is destroyed. */
    public static final int BOX_TIMES = 3;
    /** The reason a downed ship's money is paid with, in the purse's log. */
    public static final String REASON = "ship_drop";

    /** The chance, from 0 to 1, that a ship of this kind drops money when destroyed. A merchant drops cargo instead. */
    public static double chance(ShipKind kind) {
        return switch (kind) {
            case FIGHTER -> 0.25;
            case BOMBER -> 0.40;
            case RAIDER -> 0.60;
            case INTERCEPTOR -> 0.30;
            case GUNSHIP -> 0.50;
            case FLAGSHIP -> 1.0;
            case MERCHANT -> 0.0;
        };
    }

    /** A strength step brought into range. */
    public static int step(int step) {
        return Math.max(0, Math.min(MAX_STEP, step));
    }

    /** What a strongbox holds: {@link #BOX_TIMES} times a roll between the step's least and most. */
    public static int strongbox(int step, Random r) {
        return BOX_TIMES * (least(step) + r.nextInt(most(step) - least(step) + 1));
    }

    /** The money a destroyed ship's strongbox drops: a third of it, a whole number, at least 1. */
    public static int size(int strongbox) {
        return Math.max(1, Math.round(strongbox / (float) BOX_TIMES));
    }

    /** The least and most a drop can be at this step. */
    public static int least(int step) {
        return Math.max(1, SpaceTuning.sumAt("drop_least", step(step)));
    }

    public static int most(int step) {
        return Math.max(least(step), SpaceTuning.sumAt("drop_most", step(step)));
    }

    /** What a destroyed ship drops: 0 most times, else a third of a rolled strongbox. */
    public static int roll(ShipKind kind, int step, Random r) {
        return roll(kind, step, chance(kind), r);
    }

    /** As above with a chance given in place of the kind's (tests use it). */
    public static int roll(ShipKind kind, int step, double chance, Random r) {
        if (chance <= 0 || r.nextDouble() >= chance) return 0;
        return size(strongbox(step, r));
    }
}

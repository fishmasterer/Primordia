package dev.primordia.core.companion;

import dev.primordia.core.progress.StageGoals;

/**
 * Stagger, for big creatures only (deeper combat, step 3): alphas, giants and the apex carry a stagger bar. Hits
 * fill it, twice as fast on the soft side or while the creature is spent; a Roar adds a chunk. When it fills the
 * creature collapses for {@link #COLLAPSE_TICKS}, fully open, and the bar empties. That turns a long fight into a
 * few clear rounds of "play well, earn the opening, unload", and gives co-op partners and a pack a shared goal.
 * Ordinary creatures die too quickly to need it. Pure rules; the entity keeps the bar.
 */
public final class StaggerRules {
    private StaggerRules() {}

    /** The bar holds this share of the creature's max health, in damage dealt (before armour). */
    public static final double CAPACITY_SHARE = 0.25;
    /** The same for a giant or an apex: its armour lets so little through that a quarter filled every few seconds. */
    public static final double HIDE_CAPACITY_SHARE = 0.75;
    /** The same for a champion, which has neither an alpha's herd nor a giant's hide. */
    public static final double CHAMPION_CAPACITY_SHARE = 0.5;
    /** Soft and open hits fill it this many times faster. */
    public static final double WEAK_SPOT_FACTOR = 2;
    /** A Roar in range fills this share of the bar. */
    public static final double ROAR_SHARE = 0.15;
    /** With no hits for this long the bar starts to drain, ticks... */
    public static final int DECAY_DELAY_TICKS = 100;
    /** ...emptying from full over this long, ticks. */
    public static final int DECAY_TICKS = 400;
    /** A full bar knocks the creature down this long (3 s), stunned and open. */
    public static final int COLLAPSE_TICKS = 60;

    /** Only big creatures stagger. */
    public static boolean staggers(StageGoals.Rank rank) {
        return rank == StageGoals.Rank.ALPHA || rank == StageGoals.Rank.GIANT || rank == StageGoals.Rank.APEX;
    }

    public static double capacity(double maxHealth, StageGoals.Rank rank) {
        return Math.max(1, maxHealth * (rank == StageGoals.Rank.GIANT || rank == StageGoals.Rank.APEX ? HIDE_CAPACITY_SHARE : CAPACITY_SHARE));
    }

    public static double championCapacity(double maxHealth) { return Math.max(1, maxHealth * CHAMPION_CAPACITY_SHARE); }

    /** How much a hit of {@code damage} fills the bar. */
    public static double fill(double damage, MoveRules.HitKind hit) {
        if (damage <= 0) return 0;
        boolean weak = hit == MoveRules.HitKind.SOFT || hit == MoveRules.HitKind.OPEN;
        return damage * (weak ? WEAK_SPOT_FACTOR : 1);
    }

    /** The bar after one tick with no hit, {@code sinceHit} ticks after the last one. */
    public static double decay(double bar, double capacity, long sinceHit) {
        if (sinceHit < DECAY_DELAY_TICKS) return bar;
        return Math.max(0, bar - capacity / DECAY_TICKS);
    }
}

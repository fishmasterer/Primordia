package dev.primordia.core.work;

import dev.primordia.core.part.Stats;

/** How well a body does each job. Everything scales from the creature's stats, so evolving a body changes its work. */
public final class JobRules {
    private JobRules() {}

    /** Most builders working one order at a time. */
    public static final int BUILDERS_PER_ORDER = 3;
    /** Active (unfinished) orders one owner may have at once. */
    public static final int ORDERS_PER_OWNER = 8;
    /** Builders take materials from chests and barrels this close to the order's origin. */
    public static final int SUPPLY_RADIUS = 8;
    /** A builder places a block when it is this close (blocks, centre to centre). */
    public static final double REACH = 4.5;
    /** After this long without getting into reach, a builder places from where it stands if it is within {@link #FAR_REACH}. */
    public static final int STUCK_TICKS = 160;
    public static final double FAR_REACH = 10;
    /** Workers look for orders this far from themselves. */
    public static final int ORDER_SEARCH = 64;
    /** Guards stay this close to their post. */
    public static final int GUARD_RADIUS = 12;
    /** Gatherers deposit into containers this close to their post. */
    public static final int DEPOSIT_RADIUS = 6;

    /** Ticks between two placed blocks: stronger bodies work faster, from 30 ticks down to 6. */
    public static int ticksPerBlock(Stats s) {
        double t = 30 - s.attack() * 2.5 - s.speed() * 20;
        return (int) Math.round(clamp(t, 6, 30));
    }

    /** How far from its post a gatherer looks for dropped items: sharper senses see further. */
    public static int gatherRadius(Stats s) {
        return (int) Math.round(clamp(8 + s.perception() * 0.8, 8, 20));
    }

    /** Items a gatherer carries before it heads back: bigger bodies carry more. */
    public static int carryItems(Stats s) {
        return (int) Math.round(clamp(16 + s.health() * 1.5, 16, 64));
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}

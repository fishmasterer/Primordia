package dev.primordia.core.civ;

/**
 * Cheer (research 9.2; cheer-design.md): what citizens drop when you help them in person, and what ringing the bell
 * spends ({@link TownLevel}). Invented starting values for the CivEconomySim, not playtested.
 */
public final class CheerRules {
    private CheerRules() {}

    /** A drop fades after 5 minutes on the ground. */
    public static final int FADE_TICKS = 5 * 60 * 20;
    /** Members this close to a finished building, a defended square or a festival stage share in the drop. */
    public static final int REACH = 48;
    /** Per member present: a finished building, a raid beaten off at home, a crate handed over, a festival star. */
    public static final int BUILDING = 3, RAID = 5, DELIVERY = 1, PER_STAR = 2;

    /**
     * The Crier (job system step 7): while it plays in the square, each member within {@link #CRIER_REACH} gets
     * {@link #CRIER} Cheer every {@link #CRIER_TICKS}, once per town however many criers play.
     */
    public static final int CRIER = 1, CRIER_REACH = 16, CRIER_TICKS = 2_400;

    /** A finished building's drop: one more where the town's mood (its building links) is good. */
    public static int building(int mood) {
        return BUILDING + (mood > 0 ? 1 : 0);
    }

    /** A festival's drop: two per star, none for a festival without stars. */
    public static int festival(int stars) {
        return Math.max(0, stars) * PER_STAR;
    }
}

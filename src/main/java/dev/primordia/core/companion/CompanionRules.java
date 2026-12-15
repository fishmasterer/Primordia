package dev.primordia.core.companion;

/**
 * Numbers for companion abilities, co-op and befriending, kept free of Minecraft so they are tested and tuned
 * in one place.
 */
public final class CompanionRules {
    private CompanionRules() {}

    // ---- abilities --------------------------------------------------------------------------------------

    /** primordia:bite: chance for a hit to be a bite that deals extra damage. */
    public static final double BITE_CHANCE = 0.3, BITE_MULTIPLIER = 1.5;
    /** primordia:sprint: speed multiplier while chasing a target. */
    public static final double SPRINT_MULTIPLIER = 1.35;
    /** primordia:swim: speed multiplier in water (it can also breathe there). */
    public static final double SWIM_MULTIPLIER = 1.6;
    /** primordia:glide: the fastest it falls, in blocks per tick (no fall damage). */
    public static final double GLIDE_MAX_FALL = 0.12;
    /** primordia:glide: horizontal speed a glider builds toward along its look direction, and the push per tick. */
    public static final double GLIDE_SPEED = 0.45, GLIDE_PUSH = 0.03;
    /** primordia:intimidate: radius and how often hostile mobs nearby are weakened. */
    public static final double INTIMIDATE_RADIUS = 6;
    public static final int INTIMIDATE_INTERVAL_TICKS = 40;

    // ---- your own body ---------------------------------------------------------------------------------

    /**
     * Mining speed multiplier for a creature body. Grasping parts (arms) use tools at full strength; without
     * them, held tools work at 70%. Strong jaws or claws dig better bare-handed.
     */
    public static double mineSpeed(boolean hasGraspers, boolean holdingTool, double attack) {
        return mineSpeed(hasGraspers, holdingTool, attack, false, false);
    }

    /** Bare-handed claws dig soft blocks (dirt, sand, gravel) about as fast as a stone shovel. */
    public static final double CLAW_DIG_SOFT = 4.0, CLAW_DIG_OTHER = 1.5;

    /**
     * @param dig       the body has the dig ability (claws)
     * @param softBlock the block is one a shovel is for
     */
    public static double mineSpeed(boolean hasGraspers, boolean holdingTool, double attack, boolean dig, boolean softBlock) {
        if (holdingTool) return hasGraspers ? 1.0 : 0.7;
        double jaws = 1.0 + Math.min(1.0, Math.max(0, attack - 2) * 0.15);
        if (dig) return Math.max(jaws, softBlock ? CLAW_DIG_SOFT : CLAW_DIG_OTHER);
        return jaws;
    }

    // ---- body ---------------------------------------------------------------------------------------------

    /** Legs this long (in blocks, after the body is scaled to its height) step up a full block, like a horse. */
    public static final double LONG_LEG = 0.85;

    /** Step height for a body: vanilla's 0.6, or a full block for long legs. Legless bodies keep 0.6. */
    public static double stepHeight(double worldLegReach) {
        return worldLegReach >= LONG_LEG ? 1.0 : 0.6;
    }

    // ---- co-op ------------------------------------------------------------------------------------------

    /** Each other friendly creature attacking the same target adds this much damage, up to the cap. */
    public static final double PACK_BONUS_PER_ALLY = 0.2, PACK_BONUS_CAP = 1.6;
    public static final double PACK_RADIUS = 10;

    public static double packMultiplier(int alliesOnSameTarget) {
        return Math.min(PACK_BONUS_CAP, 1 + PACK_BONUS_PER_ALLY * Math.max(0, alliesOnSameTarget));
    }

    /** A companion that would die is knocked down for this long; feeding it in time revives it. */
    public static final int DOWNED_TICKS = 60 * 20;
    /** Share of max health a revived companion comes back with. */
    public static final double REVIVE_HEALTH = 0.5;

    /** Befriended creatures that can follow you at once. */
    public static final int MAX_PACK = 3;

    // ---- befriending ------------------------------------------------------------------------------------

    /**
     * Chance that feeding a wild creature befriends it. Food it loves (the diet matches exactly) works better,
     * and every failed try makes the next one more likely, so it never takes forever.
     */
    public static double befriendChance(boolean dietMatchesExactly, int failedTries) {
        double base = dietMatchesExactly ? 0.34 : 0.2;
        return Math.min(1.0, base + 0.12 * Math.max(0, failedTries));
    }
}

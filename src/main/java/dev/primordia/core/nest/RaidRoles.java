package dev.primordia.core.nest;

/**
 * Jobs in a Nest raid (combat-allies-reputation plan, C2): a raid has a plan and a weak point. The leader leads;
 * brutes go for the Nest; spitters hang back at range; skirmishers come round the side. Raiders near a living
 * leader take less damage, and when the leader falls the rest run. Pure rules.
 */
public final class RaidRoles {
    private RaidRoles() {}

    public enum Role { LEADER, BRUTE, SKIRMISHER, SPITTER }

    /** Raiders this close to their living leader take {@link #AURA_DAMAGE_TAKEN} of each hit. */
    public static final double AURA_RANGE = 8, AURA_DAMAGE_TAKEN = 0.8;
    /** Spitters keep this far from what they fight, blocks. */
    public static final double SPIT_MIN = 8, SPIT_MAX = 12;
    /** Skirmishers come at you from the side, this far out, until this close. */
    public static final double FLANK_OFFSET = 4, FLANK_UNTIL = 4;
    /** A brute turns to fight only what hit it in the last this many ticks. */
    public static final int BRUTE_GRUDGE_TICKS = 60;
    /** After the leader falls the rest run this long, then the raid is over. */
    public static final int ROUT_TICKS = 60;

    /** The role of the raider at {@code index} (0 is the leader); a body without spit never spits. */
    public static Role role(int index, boolean canSpit) {
        if (index <= 0) return Role.LEADER;
        return switch (index % 3) {
            case 1 -> Role.BRUTE;
            case 2 -> Role.SKIRMISHER;
            default -> canSpit ? Role.SPITTER : Role.BRUTE;
        };
    }

    /** The damage a raider takes from a hit, with its leader close by or not. */
    public static double damageTaken(double amount, boolean leaderNear) {
        return leaderNear ? amount * AURA_DAMAGE_TAKEN : amount;
    }

    /** A spitter's step: -1 back off, +1 close in, 0 hold, at this distance from its target. */
    public static int spitterStep(double distance) {
        return distance < SPIT_MIN ? -1 : distance > SPIT_MAX ? 1 : 0;
    }
}

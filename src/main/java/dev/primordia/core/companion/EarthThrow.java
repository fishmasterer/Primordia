package dev.primordia.core.companion;

import java.util.Collection;

/**
 * The clawed arm's earth throw (vanilla bridges audit, idea 10, after Mowzie's Mobs; Fable review 24 Dec 2026): a
 * player with claws and no shooting part tears up the ground underfoot and lobs it. It rides the Spit key and heats like
 * a shot, but it is no {@link Shot}: creatures never throw it, so no wild clawed creature gains a ranged attack.
 *
 * <p>Its numbers sit under the acid lob's on purpose: a short reach, a slow pace and three throws to overheat, so it
 * gives a melee body an answer to something out of reach without crowding the spitter.
 */
public final class EarthThrow {
    private EarthThrow() {}

    /** The passive the clawed arm grants. */
    public static final String ABILITY = "primordia:earth_throw";
    public static final String DISPLAY_NAME = "Earth throw";

    /** An arc onto where you look: one every 30 ticks, 0.7 of attack, 3 to overheat, 220 ticks to cool, 14 blocks. */
    public static final FireRule RULE = new FireRule(FireRule.Mode.LOB, 30, 0, 0.7, 0, 3, 220, 14, 0, 0);
    /** Who it hits where it lands, and how hard it shoves them. */
    public static final double RADIUS = 1.5, KNOCKBACK = 0.5, LIFT = 0.1;

    /** Whether the Spit key throws earth on this body: the clawed arm, and no shooting part (which comes first). */
    public static boolean live(Collection<String> abilities) {
        return abilities.contains(ABILITY) && !Shot.isRanged(abilities);
    }

    /** There must be ground to tear up: standing on it, not swimming, not flying. */
    public static boolean canThrow(boolean onGround, boolean swimming, boolean flying) {
        return onGround && !swimming && !flying;
    }

    /** What one throw does to each body it lands on. */
    public static double damage(double attack) {
        return Math.max(Shot.MIN_DAMAGE, attack * RULE.damage());
    }
}

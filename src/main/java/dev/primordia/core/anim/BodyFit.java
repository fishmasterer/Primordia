package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;

/**
 * How a design fits the world when you play as it: its standing height as drawn (between {@link #MIN_HEIGHT} and
 * {@link #MAX_HEIGHT} blocks; the hitbox stops at {@link #HITBOX_HEIGHT}), hitbox width, eye height, and how its
 * proportions change speed and jump. Long legs on a light body run faster and jump higher; a heavy, stocky
 * body or no legs at all is a little slower. The effects are kept small so parts still matter most.
 *
 * @param height          standing height in blocks
 * @param width           hitbox width in blocks
 * @param eyeHeight       camera height above the feet, in blocks (the head end of the body)
 * @param scale           blocks per rig unit (how much the design is scaled to reach its height)
 * @param legReach        mean leg reach in blocks after scaling (0 for legless bodies)
 * @param speedMultiplier multiplies the speed from parts
 * @param jumpBonus       added to jump strength from parts
 */
public record BodyFit(double height, double width, double eyeHeight, double scale, double legReach,
                      double speedMultiplier, double jumpBonus) {
    public static final double MIN_HEIGHT = 0.5, MAX_HEIGHT = 2.5;
    /**
     * A player's hitbox is never bigger than a human's, however big the body is drawn: whatever is built for people lets
     * you through. An open door, a ladder or an open trapdoor leaves only 0.81 of a block, and a doorway is 2 high.
     */
    public static final double MIN_WIDTH = 0.3, MAX_WIDTH = 0.6, HITBOX_HEIGHT = 1.8;
    /** The widest hitbox of a creature that lives among buildings (a companion gets {@link #MAX_WIDTH}, like its player): slim enough for a one-block doorway or tunnel. */
    public static final double CREATURE_DOOR_WIDTH = 0.9;
    /** The tallest hitbox of the same. A creature looks for ways higher than itself, so at a whole 2 blocks no doorway 2 high would do. */
    public static final double CREATURE_DOOR_HEIGHT = 1.95;
    public static final double MIN_SPEED = 0.85, MAX_SPEED = 1.15;
    public static final double MIN_JUMP = -0.06, MAX_JUMP = 0.08;

    public static BodyFit of(Genome g, PartLookup parts) {
        return of(g, new CreatureRig(g, parts));
    }

    public static BodyFit of(Genome g, CreatureRig rig) {
        // An upright torso can reach above the usual body height: the hitbox covers the top of the spine too.
        double top = rig.bodyHeight() + g.maxRadius();
        for (int i = 0; i <= 16; i++) top = Math.max(top, rig.spinePoint(i / 16.0).y() + rig.radiusAt(i / 16.0));
        double raw = Math.max(0.2, top);
        double height = clamp(raw, MIN_HEIGHT, MAX_HEIGHT);
        double k = height / raw;

        double span = 2 * g.maxRadius();
        double reachSum = 0;
        int legs = rig.plan().legs().size();
        for (GaitPlanner.LegPhase lp : rig.plan().legs()) {
            GaitPlanner.Leg leg = lp.leg();
            span = Math.max(span, 2 * (rig.radiusAt(leg.seg()) * 0.8 + rig.splay() * leg.reach()));
            reachSum += leg.reach();
        }
        double meanReach = legs == 0 ? 0 : reachSum / legs;
        double width = clamp(span * k, MIN_WIDTH, MAX_WIDTH);

        Vec3 head = rig.spinePoint(1);
        double eye = clamp((head.y() + rig.radiusAt(1) * 0.4) * k, 0.3 * height, 0.95 * height);

        // Leg length against half the body length; stockiness is thickness against length.
        double len = Math.max(0.2, g.spineLength());
        double legRatio = meanReach / (0.5 * len);
        double bulk = g.maxRadius() / len;
        double speed = legs == 0 ? MIN_SPEED
                : clamp(0.88 + 0.22 * Math.min(legRatio, 1.2) - 0.4 * Math.max(0, bulk - 0.25), MIN_SPEED, MAX_SPEED);
        double jump = legs == 0 ? MIN_JUMP
                : clamp(0.1 * (Math.min(legRatio, 1.4) - 0.6) - 0.2 * Math.max(0, bulk - 0.3), MIN_JUMP, MAX_JUMP);
        return new BodyFit(height, width, eye, k, meanReach * k, speed, jump);
    }

    /** How wide and how long a design is as drawn, in blocks, whatever its hitbox: legs and head too, but no other parts. */
    public static double[] stands(Genome g, CreatureRig rig) {
        double wide = 2 * g.maxRadius(), from = 1e9, to = -1e9;
        for (GaitPlanner.LegPhase lp : rig.plan().legs()) wide = Math.max(wide, 2 * (rig.radiusAt(lp.leg().seg()) * 0.8 + rig.splay() * lp.leg().reach()));
        for (int i = 0; i <= 16; i++) {
            double z = rig.spinePoint(i / 16.0).z(), r = rig.radiusAt(i / 16.0);
            from = Math.min(from, z - r);
            to = Math.max(to, z + r);
        }
        return new double[]{wide, to - from};
    }

    /** What to multiply a player's hitbox height by, for a body drawn at {@code scale} times a human's size: 1 unless it is taller than one. */
    public static double hitboxShare(double scale) { return Math.min(1, HITBOX_HEIGHT / (1.8 * Math.max(0.01, scale))); }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}

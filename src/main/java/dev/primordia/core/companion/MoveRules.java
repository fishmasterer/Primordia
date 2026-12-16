package dev.primordia.core.companion;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Deeper combat, step 1 (see research/combat-depth-design.md): every attack a wild creature makes is a <b>move</b>
 * with three phases.
 *
 * <ol>
 *   <li><b>Tell:</b> the body takes the move's pose and makes its sound. For the last {@link #AIM_LOCK_TICKS} ticks
 *       the creature stops turning, so a late sidestep always works.</li>
 *   <li><b>Strike:</b> hits whatever is in the move's shape at that moment (a cone for a snap, a line for a lunge
 *       or charge).</li>
 *   <li><b>Recovery:</b> the creature is <i>spent</i>: it can't turn, move or start a move, and every hit on it
 *       does {@link #OPEN_MULTIPLIER}x. That is the punish window. A charge into a wall stuns it for longer.</li>
 * </ol>
 *
 * <p>Fairness rules (extending 0.12.0's "no frustration"): nothing that hits a player comes without a tell, and a
 * heavier hit always means a longer tell and a longer opening ({@link Weight}).
 *
 * <p>Which moves a body has comes from its parts, through the abilities those parts give
 * ({@link #movesFor}), never from a model or a part id, so new or redesigned parts get moves by carrying the
 * ability. Pure rules; the entity runs the phases.
 */
public final class MoveRules {
    private MoveRules() {}

    /** Bigger hit, longer warning, longer opening: always. */
    public enum Weight {
        LIGHT(8, 8),
        HEAVY(16, 24),
        SIGNATURE(24, 40);

        /** Ticks of warning before the strike. */
        public final int tell;
        /** Ticks the creature stays spent and open after the strike. */
        public final int recovery;

        Weight(int tell, int recovery) {
            this.tell = tell;
            this.recovery = recovery;
        }
    }

    /** What the body shows during the tell, one pose per move family (read by the animator). */
    public enum Pose { NONE, REAR_BACK, CROUCH, HEAD_LOW }

    public enum Phase { NONE, TELL, STRIKE, RECOVERY, STUNNED }

    /** The moves of step 1. Step 2 adds the part moves (gore sweep, charge for horns, double swipe and so on). */
    public enum Kind {
        /** Any mouth: a quick bite in a narrow cone in front. */
        SNAP(Weight.LIGHT, Pose.REAR_BACK),
        /** Bite parts: a leap in a line that bites the first thing touched, then lands spent. */
        LUNGE(Weight.HEAVY, Pose.REAR_BACK),
        /** Jumper legs: crouch, then a leap; lands spent. */
        POUNCE(Weight.HEAVY, Pose.CROUCH),
        /** Spit gland: a glob from range. */
        SPIT(Weight.LIGHT, Pose.REAR_BACK),
        /** Frills and spikes: a roar that slows and pushes. */
        ROAR(Weight.LIGHT, Pose.REAR_BACK),
        /** The apex's signature: paws the ground, runs a straight line, stuns itself on a wall. */
        CHARGE(Weight.SIGNATURE, Pose.HEAD_LOW);

        public final Weight weight;
        public final Pose pose;

        Kind(Weight weight, Pose pose) {
            this.weight = weight;
            this.pose = pose;
        }

        public static Kind of(int ordinal) {
            Kind[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : SNAP;
        }
    }

    /** The creature stops turning this many ticks before the strike: its aim is locked. */
    public static final int AIM_LOCK_TICKS = 4;
    /** Hits on a spent or stunned creature: guards are off and everything does this much more. */
    public static final double OPEN_MULTIPLIER = 1.5;
    /** A charge that runs into a solid block stuns the charger this long (3 s), fully open. */
    public static final int WALL_STUN_TICKS = 60;
    /** A snap reaches this wide a cone in front (degrees, full angle). */
    public static final double SNAP_CONE = 60;
    /** A leap that is still in the air after this long counts as over (a safety net, ticks). */
    public static final int LEAP_TIMEOUT_TICKS = 40;
    /** The charge runs at this speed (blocks per tick) for its {@code CHARGE_TICKS}: about 11 blocks. */
    public static final double CHARGE_RUN_SPEED = 0.55;
    /** The charge only counts a wall after it has run this many ticks, so a creature starting by a wall isn't stunned. */
    public static final int CHARGE_WALL_GRACE = 3;
    /** A pounce that lands on its target bites for this times the creature's attack. */
    public static final double POUNCE_DAMAGE = 1.5;

    /**
     * The moves a wild body has, from its parts' abilities. Every body can snap; bite parts lunge; jumper legs
     * pounce instead of lunging; a spit gland spits; intimidating parts roar. The apex charge comes from its rank.
     */
    public static List<Kind> movesFor(Set<String> abilities) {
        List<Kind> out = new ArrayList<>();
        out.add(Kind.SNAP);
        if (abilities.contains(Abilities.POUNCE)) out.add(Kind.POUNCE);
        else if (abilities.contains(Abilities.BITE)) out.add(Kind.LUNGE);
        if (abilities.contains(Abilities.SPIT_GLAND)) out.add(Kind.SPIT);
        if (abilities.contains(Abilities.INTIMIDATE)) out.add(Kind.ROAR);
        return out;
    }

    /** Ticks a phase lasts, for the animator's progress; 0 for a phase the move itself ends (the strike). */
    public static int duration(Kind k, Phase p) {
        return switch (p) {
            case TELL -> k.weight.tell;
            case RECOVERY -> k.weight.recovery;
            case STUNNED -> WALL_STUN_TICKS;
            default -> 0;
        };
    }

    /** True once the tell is close enough to the strike that the creature no longer turns. */
    public static boolean aimLocked(int tellTicksLeft) {
        return tellTicksLeft <= AIM_LOCK_TICKS;
    }

    /** A spent or stunned body is open: hits on it do {@link #OPEN_MULTIPLIER}x. */
    public static boolean open(Phase p) {
        return p == Phase.RECOVERY || p == Phase.STUNNED;
    }

    // ---- where things are ---------------------------------------------------------------------------------

    /** Where an attacker stands relative to a body's facing. */
    public enum Zone { FRONT, SIDE, REAR }

    /**
     * Which zone a point {@code (dx, dz)} away from a body facing {@code yawDeg} (Minecraft yaw: 0 = +z, 90 = -x)
     * is in: within 60 degrees of its facing is the front, more than 110 degrees off is the rear (as
     * {@link CompanionRules#isBehind}), the rest is a side.
     */
    public static Zone zone(double yawDeg, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return Zone.FRONT;
        double cos = (-Math.sin(Math.toRadians(yawDeg)) * dx + Math.cos(Math.toRadians(yawDeg)) * dz) / len;
        if (cos < -0.35) return Zone.REAR;
        if (cos >= 0.5) return Zone.FRONT;
        return Zone.SIDE;
    }

    /** Yaw (Minecraft degrees) that faces along {@code (dx, dz)}. */
    public static double yawToward(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Turns {@code from} toward {@code to} by at most {@code maxStep} degrees, the short way round. */
    public static double turnToward(double from, double to, double maxStep) {
        double d = wrap(to - from);
        return from + Math.max(-maxStep, Math.min(maxStep, d));
    }

    /**
     * True if a target whose centre is {@code (dx, dz)} away, with a body {@code targetRadius} blocks across from
     * its centre, is inside a cone {@code coneDeg} wide in front of a body facing {@code yawDeg}. A target already
     * overlapping the attacker ({@code distance <= attackerRadius}) is always in.
     */
    public static boolean inCone(double yawDeg, double dx, double dz, double coneDeg, double targetRadius, double attackerRadius) {
        double dist = Math.hypot(dx, dz);
        if (dist <= attackerRadius) return true;
        double off = Math.abs(wrap(yawToward(dx, dz) - yawDeg));
        double widen = Math.toDegrees(Math.atan2(targetRadius, dist));
        return off <= coneDeg / 2 + widen;
    }

    /**
     * True if a point {@code (dx, dz)} from where a line move started is within {@code halfWidth} of the line
     * running along {@code yawDeg}, ahead of the start and no further than {@code length}.
     */
    public static boolean onLine(double yawDeg, double dx, double dz, double length, double halfWidth) {
        double fx = -Math.sin(Math.toRadians(yawDeg)), fz = Math.cos(Math.toRadians(yawDeg));
        double along = fx * dx + fz * dz;
        if (along < 0 || along > length) return false;
        double across = Math.abs(fx * dz - fz * dx);
        return across <= halfWidth;
    }

    // ---- skill-based bite ---------------------------------------------------------------------------------

    /** Bite parts (fangs, crusher) on a hit that lands on an open target or from behind. */
    public static final double BITE_MULTIPLIER = CompanionRules.BITE_MULTIPLIER;

    /**
     * The bite bonus is earned, not rolled (decided 16 Dec 2026, replacing the 30% chance): a body with bite parts
     * does {@link #BITE_MULTIPLIER}x when the target is open (spent or stunned) or the hit comes from behind it.
     * The same rule holds for creatures biting you, so your own rear is your soft side too.
     */
    public static double biteMultiplier(boolean hasBite, boolean targetOpen, Zone fromWhere) {
        if (!hasBite) return 1;
        return targetOpen || fromWhere == Zone.REAR ? BITE_MULTIPLIER : 1;
    }

    static double wrap(double deg) {
        deg %= 360;
        if (deg >= 180) deg -= 360;
        if (deg < -180) deg += 360;
        return deg;
    }
}

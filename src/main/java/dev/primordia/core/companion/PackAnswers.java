package dev.primordia.core.companion;

import dev.primordia.core.companion.Bond.Tier;
import dev.primordia.core.companion.EvadeRules.Build;
import dev.primordia.core.companion.MoveRules.Kind;

/**
 * What a pack creature does about a wild creature's wind-up: whoever isn't the target walks out of the move's shape, and
 * the target answers with what its body has, as the player's own Evade does ({@link EvadeRules}). It can't answer every
 * time, so the player stays the best dodger in the pack. Pure rules; {@code PackFight} runs them.
 */
public final class PackAnswers {
    private PackAnswers() {}

    public enum Answer {
        NONE,
        /** Walks out of the shape during the wind-up. */
        STEP_OUT,
        /** Sprinting or jumper legs: a sidestep just before the strike. */
        SIDESTEP,
        /** Shell, plates or stout legs: stands and stops a white hit. */
        BRACE,
        /** No part for it: backs away, and may still be caught. */
        BACK_AWAY
    }

    /** A target answers one wind-up this often: 8 s, 6 from Trusted, 4 at Devoted. */
    public static final int EVERY_TICKS = 160, EVERY_TRUSTED = 120, EVERY_DEVOTED = 80;
    /** It hears a wind-up from this close, blocks. */
    public static final double NOTICE = 16;
    /** It sidesteps this many ticks before the strike, or as something running or leaping at it comes this close. */
    public static final int SIDESTEP_BEFORE = 3;
    public static final double SIDESTEP_GAP = 2.5;
    /** It sets itself to brace this many ticks before the strike, and holds this long after for a shot in the air. */
    public static final int BRACE_BEFORE = 6, BRACE_SHOT_TICKS = 25;
    /** How far past the edge of a shape it walks, blocks. */
    public static final double CLEAR = 0.6;
    /** How far a charge's lane is kept clear, blocks. */
    public static final double LANE = 12;

    public static int every(Tier t) {
        return t == Tier.DEVOTED ? EVERY_DEVOTED : t.ordinal() >= Tier.TRUSTED.ordinal() ? EVERY_TRUSTED : EVERY_TICKS;
    }

    /**
     * @param target the move is aimed at it
     * @param inside it stands in the move's shape
     * @param big    the attacker is {@link EvadeRules#tooBig} for it
     * @param ready  its last answer is long enough ago
     */
    public static Answer answer(Kind k, boolean target, boolean inside, Build body, boolean big, boolean ready) {
        if (!target) return MoveRules.wide(k) && inside ? Answer.STEP_OUT : Answer.NONE;
        if (!ready || k == Kind.ROAR || k == Kind.GUARD) return Answer.NONE; // a roar and a bellow are all round and do no harm
        if (body.step() != EvadeRules.Step.SIDESTEP && body.step() != EvadeRules.Step.HEAVY) return Answer.SIDESTEP;
        if (!body.armoured() && !body.sturdy()) return Answer.BACK_AWAY;
        return braced(k, body, big) < 1 ? Answer.BRACE : Answer.STEP_OUT;
    }

    /** The share of a hit that gets through its brace: the player's rule for the same body, with the stamina to spare. */
    public static double braced(Kind k, Build body, boolean big) {
        return EvadeRules.meet(k, big, false, body, Double.MAX_VALUE, false).damage();
    }

    /** Whether a move aimed along {@code yawDeg} would catch a body at {@code (dx, dz)} from it; a charge clears its whole lane. */
    public static boolean inside(Kind k, double yawDeg, double dx, double dz, double attackerRadius, double radius) {
        return k == Kind.CHARGE ? MoveRules.onLine(yawDeg, dx, dz, LANE, attackerRadius + radius)
                : MoveRules.hits(k, yawDeg, dx, dz, 0, attackerRadius, radius, true);
    }

    /**
     * The nearest spot outside the shape, relative to the attacker, for a body standing at {@code (dx, dz)} from it.
     *
     * @return {dx, dz}
     */
    public static double[] wayOut(Kind k, double yawDeg, double dx, double dz, double attackerRadius, double radius) {
        double wide = radius + CLEAR, dist = Math.max(Math.hypot(dx, dz), attackerRadius + radius);
        double furthest = attackerRadius + MoveRules.shape(k).reach() + wide + 0.1;
        double at = dx == 0 && dz == 0 ? Math.toRadians(yawDeg) : Math.atan2(-dx, dz);
        double[] best = {-Math.sin(at) * Math.max(dist, furthest), Math.cos(at) * Math.max(dist, furthest)};
        double least = k == Kind.CHARGE ? Double.MAX_VALUE : Math.hypot(best[0] - dx, best[1] - dz);
        // At its own distance and out to the edge, round the attacker in steps of 10 degrees: the shapes are simple
        // enough that the nearest of these is a good way out of any of them.
        for (int ring = 0; ring <= 4; ring++) {
            double r = dist + (Math.max(dist, furthest) - dist) * ring / 4;
            for (int i = -18; i < 18; i++) {
                double a = at + Math.toRadians(i * 10), x = -Math.sin(a) * r, z = Math.cos(a) * r, far = Math.hypot(x - dx, z - dz);
                if (far >= least || inside(k, yawDeg, x, z, attackerRadius, wide)) continue;
                least = far;
                best = new double[] {x, z};
            }
        }
        return best;
    }

    /** How long a sidestep's untouchable moment lasts against this move: a hop stays over a stomp or a sweep. */
    public static int untouchable(EvadeRules.Step step, Kind k) {
        return step == EvadeRules.Step.HOP && EvadeRules.hopClears(k) ? EvadeRules.HOP_CLEAR_TICKS : step.untouchable;
    }
}

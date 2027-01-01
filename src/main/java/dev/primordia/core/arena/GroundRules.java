package dev.primordia.core.arena;

import dev.primordia.core.companion.BossPhases;

/**
 * An apex that takes new ground as its fight goes on (docs/arenas.md): at the roar that starts a phase it bounds to the next of
 * {@link ArenaPlan#grounds}, and fights there. It goes after nobody further from that ground than {@link #HOLD}; left alone
 * there it shuts its hide and slowly mends, so that whoever fights it has to follow. Pure rules; {@code neoforge.entity.BossGround} runs them.
 */
public final class GroundRules {
    private GroundRules() {}

    /** How far from its ground it minds anyone, blocks across the floor. */
    public static final double HOLD = 24;
    /** With nobody that near for this long no blow from further off does anything to it, ticks. */
    public static final int SHUT_TICKS = 60;
    /** Left alone for this long it starts to mend (20 s). */
    public static final int MEND_TICKS = 400;
    /** What it mends each second, as a share of the health it has for one player. Never past where its phase began. */
    public static final double MEND = 0.004;
    /** With nobody to fight it walks back from further off its ground than this, and bounds back if that takes it longer than {@link #HOP_TICKS}. */
    public static final double BACK = 5;
    public static final int HOP_TICKS = 160;
    /** A bound: blocks a tick across the floor, the shortest and the longest one lasts, and how far it clears the ground under it. */
    public static final double SPEED = 0.9;
    public static final int SHORTEST_TICKS = 24, LONGEST_TICKS = 70;
    public static final double CLEAR = 5;
    /** The highest a bound rises over the straight line. It goes through what stands right where it leaves or lands, and through anything higher than this. */
    public static final double HIGHEST = 30;

    /** The ground it takes in this phase, or null for none: it fights wherever it is. */
    public static ArenaPlan.Spot ground(ArenaPlan plan, int phase) {
        return phase >= 2 && phase - 2 < plan.grounds().size() ? plan.grounds().get(phase - 2) : null;
    }

    /** Whether somebody this far from its ground is one it minds. */
    public static boolean near(double dx, double dz) {
        return dx * dx + dz * dz <= HOLD * HOLD;
    }

    /** How long a bound this far across lasts, ticks. */
    public static int ticks(double far) {
        return (int) Math.max(SHORTEST_TICKS, Math.min(LONGEST_TICKS, Math.ceil(far / SPEED)));
    }

    /** How high over the straight line a bound has to rise at its middle to clear the ground on its way. Places as the plan counts them. */
    public static double rise(ArenaPlan plan, double x0, double y0, double z0, double x1, double y1, double z1) {
        double most = 0;
        for (int i = 5; i < 28; i++) {
            double t = i / 32.0;
            int ground = plan.ground((int) Math.floor(x0 + (x1 - x0) * t), (int) Math.floor(z0 + (z1 - z0) * t));
            most = Math.max(most, (ground - (y0 + (y1 - y0) * t)) / (4 * t * (1 - t)));
        }
        return Math.min(HIGHEST, most + CLEAR);
    }

    /** How high it is this far through a bound, from 0 to 1. */
    public static double height(double y0, double y1, double rise, double t) {
        return y0 + (y1 - y0) * t + 4 * rise * t * (1 - t);
    }

    /** The share of its health it mends no further than in this phase: where the phase began. */
    public static double ceiling(int phase) {
        return phase >= 3 ? BossPhases.APEX_THIRD : BossPhases.APEX_SECOND;
    }
}

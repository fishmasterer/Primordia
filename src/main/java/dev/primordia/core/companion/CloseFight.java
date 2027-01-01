package dev.primordia.core.companion;

import java.util.Set;

/**
 * A fight that is won close up, by stepping through blows and turning them aside, and not by walking backwards: tried on the
 * Dunesting Tyrant first (Jan 2027). An apex in the trial has a body nobody stands inside, and a parry or a sidestep through one of
 * its blows fills much more of its stagger bar. To try another apex, add its body to {@link #TRIAL}.
 */
public final class CloseFight {
    private CloseFight() {}

    /** The bodies ({@code ApexLook.of}) of the apexes in the trial. */
    private static final Set<String> TRIAL = Set.of("dune");

    public static boolean on(String apexBody) { return apexBody != null && TRIAL.contains(apexBody); }

    /** The share of its stagger bar a parry fills, and a sidestep through one of its blows. */
    public static final double PARRY_STAGGER = 0.25, SIDESTEP_STAGGER = 0.10;

    public static double parryStagger(String apexBody) { return on(apexBody) ? PARRY_STAGGER : EvadeRules.PARRY_STAGGER; }

    public static double sidestepStagger(String apexBody) { return on(apexBody) ? SIDESTEP_STAGGER : 0; }

    /** How fast its body moves whoever is inside it out of it, and along it where a wall is in the way, blocks a tick. */
    public static final double PUSH_MOST = 0.45, PUSH_ASIDE = 0.3;

    /**
     * Its body from above is as long as its spine and round at both ends. Where someone's feet are inside it: the way out,
     * and how deep in they are.
     *
     * @param halfLong half its length without the round ends
     * @return {x, z, depth}, the first two of length one, or null for someone outside it
     */
    public static double[] out(double px, double pz, double bx, double bz, double yawDeg, double halfLong, double radius, double targetRadius) {
        double yaw = Math.toRadians(yawDeg), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double along = Math.max(-halfLong, Math.min(halfLong, (px - bx) * fx + (pz - bz) * fz));
        double dx = px - (bx + fx * along), dz = pz - (bz + fz * along), d = Math.hypot(dx, dz), depth = radius + targetRadius - d;
        if (depth <= 0) return null;
        return d < 1e-3 ? new double[]{fz, -fx, depth} : new double[]{dx / d, dz / d, depth};
    }

    /** Half the length of its body without its round ends, for a spine this long and a body this wide. */
    public static double halfLong(double spine, double width) { return Math.max(0, (spine - width) / 2); }

    /** How far off a quicksand pit may be for its horns to throw someone towards it, how hard and how high, blocks a tick. */
    public static final double PIT_RANGE = 14, PIT_THROW = 0.9, PIT_LIFT = 0.42;
}

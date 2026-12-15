package dev.primordia.core.anim;

/**
 * A slightly under-damped spring for the spine's sideways bend. The body curves into turns and the tail
 * swings a little past straight when the turn ends, which reads as weight. One per creature, client side.
 */
public final class SpineSpring {
    static final double STIFFNESS = 40.0;
    static final double DAMPING_RATIO = 0.7;
    public static final double MAX_BEND = 1.0;

    private double bend, velocity;

    /** Bend to aim for, in 1/blocks of curvature, from the creature's turn rate. */
    public static double targetForTurnRate(double radiansPerSecond) {
        return clamp(0.35 * radiansPerSecond);
    }

    public double update(double target, double dtSeconds) {
        double dt = Math.min(dtSeconds, 0.1); // stay stable through lag spikes
        double damping = 2 * Math.sqrt(STIFFNESS) * DAMPING_RATIO;
        double accel = STIFFNESS * (clamp(target) - bend) - damping * velocity;
        velocity += accel * dt; // semi-implicit Euler
        bend = clamp(bend + velocity * dt);
        return bend;
    }

    public double bend() { return bend; }

    private static double clamp(double v) { return Math.max(-MAX_BEND, Math.min(MAX_BEND, v)); }
}

package dev.primordia.core.companion;

import dev.primordia.core.companion.WingRules.Flight;

/**
 * Coming down on water on spread wings, as a swan does: fast and flat it skids over the surface on its feet until its speed is spent,
 * and then sinks in to swim. Steep or slow it goes straight in. Nothing here adds speed or height, and wingbeats don't come back until it is
 * in the water, so nobody crosses a sea on skids. Pure rules, in blocks and ticks, as {@link WingRules}.
 */
public final class SkidRules {
    private SkidRules() {}

    /** Slower than this it doesn't begin, and slower than the other it is over, blocks a tick. */
    public static final double FROM = 0.32, OVER = 0.16;
    /** Coming down steeper than this it dives in, radians. */
    public static final double STEEPEST = Math.toRadians(35);
    /** How far over the water the feet are held: under it the game would make them swim. */
    public static final double OVER_WATER = 0.02;
    /** The share of speed the water takes each tick from a body of middling build; braking; and what the first touch takes at the steepest. */
    static final double DRAG = 0.042, BRAKE = 0.1, TOUCH = 0.35;
    /** Most degrees turned in a tick, the share of the way to the view, and the share of speed a full turn costs. */
    static final double TURN = 3.5, TURN_SHARE = 0.15, TURN_COST = 0.02;

    /** Whether a body that comes down on water like this skids on it. */
    public static boolean begins(Flight f) {
        return f.up() <= 0 && f.fore() >= FROM && Math.atan2(-f.up(), f.fore()) <= STEEPEST;
    }

    /** The first touch: the way down ends, and the steeper it was the more speed goes with it. */
    public static Flight touch(Flight f) {
        double steep = Math.min(1, Math.atan2(-f.up(), Math.max(1e-6, f.fore())) / STEEPEST);
        return new Flight(f.yaw(), f.fore() * (1 - TOUCH * steep), 0, 0);
    }

    public static boolean over(Flight f) { return f.fore() < OVER; }

    /**
     * How much the water holds a body back, about 0.75 to 1.3: a long slim one cuts through it and a big one has more weight to stop.
     *
     * @param slim the body's length against its thickness
     * @param tall how tall it is drawn, blocks
     */
    public static double hold(double slim, double tall) {
        return Math.max(0.75, Math.min(1.3, Math.pow(3 / Math.max(0.5, slim), 0.3) * Math.pow(1.8 / Math.max(0.3, tall), 0.3)));
    }

    /**
     * One tick on the water.
     *
     * @param yaw   where the player looks, Minecraft degrees
     * @param brake digs its feet in
     * @param hold  {@link #hold}
     */
    public static Flight step(Flight f, double yaw, boolean brake, double hold) {
        double off = ((yaw - f.yaw()) % 360 + 540) % 360 - 180, turn = Math.max(-TURN, Math.min(TURN, off * TURN_SHARE));
        double kept = 1 - DRAG * hold - (brake ? BRAKE : 0) - TURN_COST * Math.abs(turn) / TURN;
        return new Flight(f.yaw() + turn, f.fore() * kept, 0, 0);
    }
}

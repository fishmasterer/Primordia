package dev.primordia.core.anim;

/**
 * The editor's test pen: the draft creature on a small floor, walked with the movement keys, so a body can be
 * tried before DNA is spent. Speed and jump come from the draft's stats the same way the game uses them.
 */
public final class TestPen {
    /** Half the floor's width in blocks; the creature can't leave it. */
    public static final double HALF_SIZE = 6;
    /** Vanilla walks about 43 blocks a second per point of movement speed attribute (0.1 is 4.3 blocks/s). */
    public static final double BLOCKS_PER_SPEED = 43;
    public static final double GRAVITY = 32; // blocks/s², close to vanilla
    public static final double TURN_RATE = Math.toRadians(150);

    /** How high the ground is at a place: 0 everywhere. */
    public static final java.util.function.DoubleBinaryOperator FLAT = (x, z) -> 0;
    /** What a body walks up without a jump, as in the game, and half the width that has to fit. */
    private static final double STEP = 0.6, ROOM = 0.35;

    /** The ground's height where it stands. */
    public double floor;
    public double x, z, y, vy, heading, cycle, turnRate;
    public boolean moving;

    /**
     * @param forward -1, 0 or 1 (back, none, forward)
     * @param turn    -1, 0 or 1 (left, none, right)
     * @param speed   movement speed stat
     * @param jump    jump stat, in blocks of jump height
     */
    public void update(double dt, int forward, int turn, boolean jumpPressed, double speed, double jump, double strideFrequency) {
        update(dt, forward, turn, jumpPressed, speed, jump, strideFrequency, FLAT);
    }

    /** @param ground how high the ground is at an x and z: what is higher than a step stops it until it jumps */
    public void update(double dt, int forward, int turn, boolean jumpPressed, double speed, double jump, double strideFrequency, java.util.function.DoubleBinaryOperator ground) {
        dt = Math.min(dt, 0.1);
        turnRate = turn * TURN_RATE;
        heading += turnRate * dt;
        double v = forward * Math.max(0.02, speed) * BLOCKS_PER_SPEED * (forward < 0 ? 0.5 : 1);
        // Each way by itself, so that it slides along what it runs into. What it already stands in never holds it.
        double nx = clamp(x + Math.sin(heading) * v * dt), nz = clamp(z + Math.cos(heading) * v * dt), most = Math.max(y + STEP, under(x, z, ground));
        if (under(nx, z, ground) <= most) x = nx;
        if (under(x, nz, ground) <= most) z = nz;
        floor = under(x, z, ground);
        moving = forward != 0 || turn != 0;
        if (moving) cycle += strideFrequency * dt * (forward < 0 ? -1 : 1);
        if (jumpPressed && y <= floor) vy = Math.sqrt(2 * GRAVITY * Math.max(0.2, jump));
        vy -= GRAVITY * dt;
        y = Math.max(floor, y + vy * dt);
        if (y <= floor) vy = 0;
    }

    public boolean airborne() { return y > floor + 1e-3; }

    /** The highest ground under any corner of the body. */
    private static double under(double x, double z, java.util.function.DoubleBinaryOperator ground) {
        double most = ground.applyAsDouble(x, z);
        for (int i = 0; i < 4; i++) most = Math.max(most, ground.applyAsDouble(x + ((i & 1) == 0 ? ROOM : -ROOM), z + (i < 2 ? ROOM : -ROOM)));
        return most;
    }

    private static double clamp(double v) { return Math.max(-HALF_SIZE, Math.min(HALF_SIZE, v)); }
}

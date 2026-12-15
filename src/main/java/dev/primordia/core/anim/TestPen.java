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

    public double x, z, y, vy, heading, cycle, turnRate;
    public boolean moving;

    /**
     * @param forward -1, 0 or 1 (back, none, forward)
     * @param turn    -1, 0 or 1 (left, none, right)
     * @param speed   movement speed stat
     * @param jump    jump stat, in blocks of jump height
     */
    public void update(double dt, int forward, int turn, boolean jumpPressed, double speed, double jump, double strideFrequency) {
        dt = Math.min(dt, 0.1);
        turnRate = turn * TURN_RATE;
        heading += turnRate * dt;
        double v = forward * Math.max(0.02, speed) * BLOCKS_PER_SPEED * (forward < 0 ? 0.5 : 1);
        x = clamp(x + Math.sin(heading) * v * dt);
        z = clamp(z + Math.cos(heading) * v * dt);
        moving = forward != 0 || turn != 0;
        if (moving) cycle += strideFrequency * dt * (forward < 0 ? -1 : 1);
        if (jumpPressed && y <= 0) vy = Math.sqrt(2 * GRAVITY * Math.max(0.2, jump));
        vy -= GRAVITY * dt;
        y = Math.max(0, y + vy * dt);
        if (y <= 0) vy = 0;
    }

    public boolean airborne() { return y > 1e-3; }

    private static double clamp(double v) { return Math.max(-HALF_SIZE, Math.min(HALF_SIZE, v)); }
}

package dev.primordia.core.companion;

import dev.primordia.core.anim.GaitPlanner;

/**
 * Going over a ledge without stopping: a body that sprints or jumps at one goes up its face and on, with the speed it came with. Told once a
 * tick before the body moves, on the game of whoever moves it; {@code client/ScrambleFeel} looks for the ledge.
 */
public final class Scramble {
    /** The highest ledge anything gets over, blocks from its feet; and how far up the feet of one that is off the ground may still reach. */
    public static final double TALLEST = 2.0, REACH = 1.25;
    /** Falling faster than this, blocks a tick, it can't hold on: a ledge is no way out of a fall. */
    public static final double FALLS = 0.5;
    /** How far its feet go over the edge before it goes on, and the longest it holds on, ticks. */
    static final double CLEAR = 0.05;
    static final int LONGEST = 16;
    /** Ticks before it holds on again. */
    static final int REST = 6;

    /** The highest ledge a body of a height gets over from the ground, or in the air. */
    public static double reach(double height, boolean ground) {
        double most = Math.min(TALLEST, 0.7 + 0.9 * height);
        return ground ? most : Math.min(REACH, most);
    }

    /** How fast a body goes up, blocks a tick: many feet are the quickest, and a heavy body or one with no legs is slow. */
    public static double climbs(GaitPlanner.GaitPlan plan, double height) {
        double quick = switch (plan.gait()) {
            case WAVE -> 0.34;
            case CRAWL -> 0.22;
            default -> 0.28;
        };
        return quick * Math.max(0.75, Math.min(1.1, 1.25 - 0.14 * height));
    }

    private double top, speed, dx, dz, rate;
    private int held, rest;

    public boolean on() { return held > 0; }

    /** Whether it may take hold of a ledge now. */
    public boolean ready() { return held == 0 && rest == 0; }

    /**
     * @param top   the height of the ledge
     * @param speed how fast it came, blocks a tick, and {@code dx}, {@code dz} which way, of length 1
     */
    public void takes(double top, double speed, double dx, double dz, double rate) {
        this.top = top;
        this.speed = speed;
        this.dx = dx;
        this.dz = dz;
        this.rate = rate;
        held = 1;
    }

    /**
     * @param y     where its feet are
     * @param holds whether it is still told to go that way, and nothing has knocked it off
     * @return the speed to give it (x, y, z), or null to leave it be
     */
    public double[] tick(double y, boolean holds) {
        rest = Math.max(0, rest - 1);
        if (held == 0) return null;
        if (!holds || held++ > LONGEST) {
            lets();
            return null;
        }
        double left = top + CLEAR - y;
        if (left <= 1e-3) { // over it
            lets();
            return new double[]{dx * speed, 0, dz * speed};
        }
        // Against the wall, so that it knows it is still there, and on over the edge in the last of it.
        return new double[]{dx * 0.06, Math.min(rate, left), dz * 0.06};
    }

    public void lets() {
        if (held > 0) rest = REST;
        held = 0;
    }
}

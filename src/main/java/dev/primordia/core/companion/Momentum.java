package dev.primordia.core.companion;

import dev.primordia.core.anim.GaitPlanner;

/**
 * How a body gathers speed and loses it on its feet: a light one at once, as Minecraft's player does, and a heavy one over its first strides,
 * with wide turns and a few steps more after it is told to stop. On four legs a long straight sprint becomes a gallop. Nobody's walking or
 * sprinting speed changes, only how it is come by.
 *
 * <p>Told once a tick before the body moves, on the game of whoever moves it.
 */
public final class Momentum {
    /** The share of its speed Minecraft's player keeps from one tick to the next on plain ground, and in the air. */
    public static final double PLAIN = 0.6 * 0.91, AIR = 0.91;
    /** What the heaviest body keeps, what a body without legs keeps at least, and what a gallop adds. */
    public static final double HEAVIEST = 0.82, SLITHERS = 0.76, GALLOPS = 0.08, MOST = 0.86;
    /** How much faster than a sprint a full gallop is, how long a straight sprint takes to become one, and how long it lasts, ticks. */
    public static final double GALLOP = 0.12;
    public static final int BUILDS = 40, LASTS = 160;
    /** So long after a blow, given or taken, it moves as sharply as ever, ticks. */
    public static final int FIGHT = 40;

    /**
     * @param keep    the share of its speed it keeps from tick to tick
     * @param gallops whether it is one of those that gallop
     */
    public record Body(double keep, boolean gallops) {
        public static final Body PLAYER = new Body(PLAIN, false);

        /**
         * @param length spine length and {@code girth} greatest radius, blocks as it is drawn
         */
        public static Body of(GaitPlanner.GaitPlan plan, double length, double girth) {
            double heavy = heavy(length, girth), keep = PLAIN + (HEAVIEST - PLAIN) * heavy;
            return switch (plan.gait()) {
                case CRAWL -> new Body(Math.max(SLITHERS, keep), false);
                case TROT -> new Body(keep, true);
                case WAVE -> new Body(PLAIN + (keep - PLAIN) * 0.7, false); // so many feet hold on better
                default -> new Body(keep, false);
            };
        }

        /** 0 for a body no heavier than Minecraft's player, 1 for a giant. */
        static double heavy(double length, double girth) {
            double bulk = Math.PI * length * girth * girth;
            return Math.max(0, Math.min(1, Math.log(bulk / 0.35) / Math.log(10)));
        }
    }

    /**
     * What happens to it this tick.
     *
     * @param ax      what its legs add to its speed this tick as Minecraft has it, blocks a tick, and {@code az}
     * @param ground  whether it stands on something
     * @param slick   the share of its speed the ground lets it keep: {@link #PLAIN}, or more on ice
     * @param sprints whether it sprints
     * @param sharp   whether it must move as Minecraft's player does: sneaking, bracing, or at an edge it was not told to go over
     * @param blow    whether it hit or was hit
     */
    public record Tick(double ax, double az, boolean ground, double slick, boolean sprints, boolean sharp, boolean blow) {}

    private double friction = PLAIN, top, gallop;
    private int fight, straight, ran;

    /** How much of a gallop it is in, 0 to 1. */
    public double gallop() { return gallop; }

    /**
     * @param vx its speed before its legs add to it, as Minecraft keeps it: after the last tick's friction
     * @return the speed to give it instead
     */
    public double[] tick(Body body, double vx, double vz, Tick t) {
        double was = friction;
        friction = t.ground ? t.slick : AIR;
        fight = t.blow ? FIGHT : Math.max(0, fight - 1);
        double ux = vx / was, uz = vz / was, speed = Math.hypot(ux, uz), push = Math.hypot(t.ax, t.az);
        double gx = t.ax / (1 - friction), gz = t.az / (1 - friction), goal = Math.hypot(gx, gz);
        boolean on = push > 1e-6;
        // In the air a run is held: a leap over a ditch doesn't end it.
        if (t.ground) builds(body, t, ux * gx + uz * gz, speed, goal);
        else if (fight > 0) stops();
        if (!t.ground) return new double[]{vx, vz};
        if (on) top = goal * (1 + GALLOP * gallop);
        // Thrown, dashing or sliding on ice, it moves as Minecraft has it.
        if (t.sharp || fight > 0 || t.slick > PLAIN + 0.01 || speed > top * 1.3 + 0.02) return new double[]{vx, vz};
        double keep = Math.min(MOST, body.keep + GALLOPS * gallop), faster = 1 + GALLOP * gallop;
        return new double[]{ux * keep + gx * faster * (1 - keep) - t.ax, uz * keep + gz * faster * (1 - keep) - t.az};
    }

    private void builds(Body body, Tick t, double along, double speed, double goal) {
        boolean on = body.gallops && t.sprints && !t.sharp && fight == 0 && goal > 0 && speed > 0.75 * goal && along > 0.94 * speed * goal; // within 20 degrees
        if (!on) {
            // A turn costs it some of its gallop, and anything else all of it, over a few steps.
            boolean turns = body.gallops && t.sprints && fight == 0 && along > 0.7 * speed * goal;
            straight = turns ? Math.max(0, straight - 2) : 0;
            gallop = fight > 0 ? 0 : Math.max(0, gallop - (turns ? 0.03 : 0.12));
            if (!t.sprints) ran = Math.max(0, ran - 2);
            return;
        }
        straight++;
        if (gallop > 0.5) ran++;
        boolean winded = ran > LASTS;
        gallop = Math.max(0, Math.min(1, gallop + (winded ? -0.02 : straight > BUILDS / 2 ? 2.0 / BUILDS : 0)));
    }

    private void stops() {
        gallop = 0;
        straight = 0;
    }

    /** When something else moves it: water, a ladder, a mount, wings. */
    public void lets() {
        friction = PLAIN;
        stops();
        top = 0;
    }
}

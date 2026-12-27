package dev.primordia.core.anim;

/**
 * The dummy in the editor's test pen. It stands in for a zombie: each bite that reaches it makes it swing, and after as many as the
 * body needs for a zombie it goes down, then gets up again. Seconds, not ticks.
 */
public final class PracticeDummy {
    /** How far past its own front a body reaches with a bite, and half of how wide the dummy is. */
    static final double REACH = 0.9, HALF = 0.5;
    static final double DOWN = 1.8, SWING = 0.9;

    private int taken;
    private double swing = -1, down = -1, away;
    private boolean snapping;

    /** Bites it has taken since it last got up. */
    public int taken() { return taken; }

    public boolean isDown() { return down >= 0; }

    /** Which way it leans: away from what bit it, as an angle on the ground. */
    public double away() { return away; }

    /**
     * Whether a bite from there reaches it.
     *
     * @param heading which way the body faces, as {@link TestPen#heading}
     * @param front   how far the body's front is from its middle
     */
    public static boolean reached(double x, double z, double heading, double front, double dummyX, double dummyZ) {
        double dx = dummyX - x, dz = dummyZ - z, far = Math.hypot(dx, dz);
        if (far > front + REACH + HALF) return false;
        return far < 0.6 || (dx * Math.sin(heading) + dz * Math.cos(heading)) / far > 0.6;
    }

    /**
     * @param attack how far through a bite the body is, 0 for none
     * @param inReach whether that bite reaches the dummy
     * @param needed bites a zombie takes from this body
     * @return whether a bite landed just now
     */
    public boolean update(double dt, double attack, boolean inReach, double from, int needed) {
        if (swing >= 0 && (swing += dt) >= SWING) swing = -1;
        if (down >= 0 && (down += dt) >= DOWN) {
            down = -1;
            taken = 0;
        }
        boolean lands = attack > 0 && !snapping && inReach && down < 0;
        snapping = attack > 0;
        if (!lands) return false;
        taken++;
        swing = 0;
        away = from;
        if (taken >= needed) down = 0;
        return true;
    }

    /** How far it leans, in radians. */
    public double lean() {
        if (down >= 0) {
            double fall = Math.min(1, down / 0.35), up = Math.min(1, Math.max(0, (down - DOWN + 0.4) / 0.4));
            return Math.PI / 2 * 0.96 * fall * fall * (1 - up * up * (3 - 2 * up));
        }
        return swing < 0 ? 0 : 0.42 * Math.exp(-4 * swing) * Math.sin(swing * 15);
    }
}

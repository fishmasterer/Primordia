package dev.primordia.core.voyage.ship;

/**
 * Carries a ship someone else flies after the places the server names for it, on every other player's screen. The game's own way
 * takes a third of what is left each tick and all of it once a message is late, so an uneven line makes a ship lurch; and
 * headings come in steps of over a degree, which shows on a hull twenty blocks long. This is a spring with just enough drag never
 * to swing past: it evens both out, and stays a few ticks behind. Pure, so that is tested.
 */
public final class Glide {
    /** How hard it is drawn to where it should be: at an even speed it is {@code 2 / PULL} ticks behind. */
    static final double PULL = 0.5;
    /** Farther off than this, in blocks, it was moved and didn't fly. */
    static final double JUMP = 32;

    private final double[] goal = new double[4], at = new double[4], speed = new double[4];
    private boolean on;

    /** Whether it has somewhere to go: false until a first message, and once it is let go. */
    public boolean on() {
        return on;
    }

    /** From here on it goes its own way: its pilot is on this computer. */
    public void letGo() {
        on = false;
    }

    /**
     * The server's word on where it is.
     *
     * @param from where it is drawn now: x, y, z and its heading in degrees
     */
    public void to(double[] from, double x, double y, double z, double yaw) {
        if (!on) {
            System.arraycopy(from, 0, at, 0, 4);
            java.util.Arrays.fill(speed, 0);
            on = true;
        }
        goal[0] = x;
        goal[1] = y;
        goal[2] = z;
        goal[3] = yaw;
    }

    /** Where it was last told to be, as in {@link #to}. */
    public double goal(int k) {
        return goal[k];
    }

    /** One tick on: x, y, z and the heading, which goes the short way round and may pass 360. */
    public double[] step() {
        double dx = goal[0] - at[0], dy = goal[1] - at[1], dz = goal[2] - at[2];
        if (dx * dx + dy * dy + dz * dz > JUMP * JUMP) {
            System.arraycopy(goal, 0, at, 0, 4);
            java.util.Arrays.fill(speed, 0);
            return at.clone();
        }
        for (int k = 0; k < 4; k++) {
            double off = k < 3 ? at[k] - goal[k] : SteerRules.wrap(at[k] - goal[k]);
            double[] next = spring(off, speed[k], PULL);
            at[k] += next[0] - off;
            speed[k] = next[1];
        }
        return at.clone();
    }

    /** How far off a spring is and how fast it moves, a tick on: the exact path of one with just enough drag, so no step is too long for it. */
    static double[] spring(double off, double speed, double pull) {
        double c = speed + pull * off, fall = Math.exp(-pull), next = (off + c) * fall, moves = (speed - pull * c) * fall;
        return Math.abs(next) < 1e-4 && Math.abs(moves) < 1e-4 ? new double[2] : new double[]{next, moves};
    }
}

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
        double fall = Math.exp(-PULL);
        for (int k = 0; k < 4; k++) {
            // The exact path of a critically damped spring over one tick, so no step is ever too long for it.
            double off = k < 3 ? at[k] - goal[k] : SteerRules.wrap(at[k] - goal[k]), was = off, c = speed[k] + PULL * off;
            off = (off + c) * fall;
            speed[k] = (speed[k] - PULL * c) * fall;
            if (Math.abs(off) < 1e-4 && Math.abs(speed[k]) < 1e-4) off = speed[k] = 0;
            at[k] += off - was;
        }
        return at.clone();
    }
}

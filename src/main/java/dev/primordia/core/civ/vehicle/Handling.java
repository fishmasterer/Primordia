package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.SteerRules;

/**
 * How a vehicle answers its helm, and how its body lies as it goes. Modelled on Small Ships for boats (sails in four settings that stay
 * where they are put) and Immersive Aircraft for what flies (it banks into a turn, and a dive is faster than a climb). All numbers are ours.
 *
 * <p>How it lies is looks only: the box it moves as stays level.
 */
public final class Handling {
    private Handling() {}

    // ---- the helm ---------------------------------------------------------------------------------------------

    /** What goes how: each turns by its own rules. */
    public enum Way {
        /** On wheels, or a plane on the ground. */ WHEELS(0.35, 3),
        LEGS(1, 1), BOAT(0.25, 5), BALLOON(0.6, 3), PLANE(0.35, 11);

        /** The share of its turn it has standing still, and the speed at which it has all of it. */
        public final double least, full;

        Way(double least, double full) {
            this.least = least;
            this.full = full;
        }
    }

    /** How much of the way the helm goes to where the keys put it in a tick: a heavy vehicle's is slower. It comes back faster. */
    public static final double HELM = 0.22, HELM_HEAVY = 0.13, HELM_BACK = 0.3;

    /** Where the helm is a tick later, -1 to 1. */
    public static double helm(double at, double keys, boolean heavy) {
        double to = Math.clamp(keys, -1, 1);
        double next = at + (to - at) * (to == 0 ? HELM_BACK : heavy ? HELM_HEAVY : HELM);
        return Math.abs(next - to) < 0.01 ? to : next;
    }

    /** The share of its turn a vehicle has at a speed in blocks a second: turning needs speed, and none is ever stuck without. */
    public static double bite(Way w, double speed) {
        return w.least + (1 - w.least) * Math.min(1, Math.abs(speed) / w.full);
    }

    /** The share of a boat's way sideways that is left after a tick, so it slides a little through a turn. */
    public static final double DRIFT = 0.75;
    /** The share of its way a boat keeps each tick with its sails furled and nobody rowing, and what a driver who lets go rolls on with on land. */
    public static final double COAST = 0.97, ROLL_ON = 0.93;

    // ---- sails ------------------------------------------------------------------------------------------------

    /** The sail settings: 0 is furled and this is full. */
    public static final int FULL_SAIL = 4;
    /** Ticks a key is held for each next setting. */
    public static final int NEXT_SAIL = 8;
    /** What a sailing boat goes with its sails furled and forward held, as a share of its speed: more with oars out. */
    public static final double PADDLE = 0.35, ROW = 0.75, BACK = 0.35;

    /** The sails of one boat, which its helm sets: forward and back a setting at a time, jump all or nothing. */
    public static final class Sails {
        private int set, held, was;
        private boolean jumped;

        public int set() {
            return set;
        }

        public void put(int to) {
            set = Math.clamp(to, 0, FULL_SAIL);
            held = was = 0;
        }

        /** A tick at the helm: {@code keys} over 0 for forward, under for back. */
        public int tick(double keys, boolean jump) {
            int way = keys > 0.1 ? 1 : keys < -0.1 ? -1 : 0;
            held = way == was ? held + 1 : 0;
            was = way;
            if (way != 0 && held % NEXT_SAIL == 0) set = Math.clamp(set + way, 0, FULL_SAIL);
            if (jump && !jumped) set = set > 0 ? 0 : FULL_SAIL;
            jumped = jump;
            return set;
        }
    }

    /** The share of its speed a sailing boat makes for, under 0 for astern. */
    public static double underSail(int set, double keys, boolean oars) {
        double sail = set / (double) FULL_SAIL;
        if (keys > 0) return Math.max(sail, oars ? ROW : PADDLE);
        return keys < 0 && set == 0 ? -BACK : sail;
    }

    // ---- climbing and diving ----------------------------------------------------------------------------------

    /** A plane's speed in a dive and in a climb, as shares of its own. Under {@link AirRules#SPARE}, which is what the server allows. */
    public static final double DIVE = 1.15, CLIMB = 0.88;
    /** What it makes for in a dive with the engine idle. */
    public static final double GLIDE = 0.8;

    /** What a plane's speed tends to with its nose up or down: a climb costs speed but never so much that it falls, and a dive gives some. */
    public static double pitched(double want, double top, int lift) {
        if (lift > 0) return Math.min(want, Math.max(top * CLIMB, Math.min(top, VehicleTuning.TAKE_OFF)));
        if (lift < 0) return want >= top ? top * DIVE : Math.max(want, top * GLIDE);
        return want;
    }

    // ---- how it lies ------------------------------------------------------------------------------------------

    /** The most a plane banks and tips its nose, and a balloon's basket and a boat lean, in degrees. */
    public static final double BANK = 32, NOSE = 24, SWAY = 7, HEEL = 7;

    /** How a body lies: its nose up and its lean to the right in degrees, and how far it is lifted in blocks. */
    public record Lie(double nose, double lean, double rise) {
        public static final Lie LEVEL = new Lie(0, 0, 0);

        public Lie times(double k) {
            return new Lie(nose * k, lean * k, rise * k);
        }
    }

    /**
     * How one in the air lies.
     *
     * @param turned the share of its fastest turn it is in, to the right, -1 to 1
     * @param along  how fast it goes ahead
     * @param up     how fast it rises
     * @param time   in ticks
     */
    public static Lie air(AirRules.Kind k, double turned, double along, double up, double time) {
        double turn = Math.clamp(turned, -1, 1);
        if (k == AirRules.Kind.BALLOON) return new Lie(Math.sin(time * 0.045) * 1.2 - Math.clamp(along, -6, 6) * 0.5, turn * SWAY + Math.sin(time * 0.06 + 1) * 1.4, 0);
        // What it climbs is steeper to look at than it is.
        double nose = Math.toDegrees(Math.atan2(up, Math.max(4, along))) * 1.8;
        return new Lie(Math.clamp(nose, -NOSE, NOSE), turn * BANK, 0);
    }

    /** How rough water is: open sea or not, in rain or thunder. */
    public static double waves(boolean open, boolean rain, boolean thunder) {
        return (open ? 1 : 0.4) * (thunder ? 2 : rain ? 1.4 : 1);
    }

    /**
     * How a boat lies: rocked by waves that run over the water, so that two boats side by side rock together, its bow up with speed, and
     * leaning out of its turns.
     *
     * @param share the share of its speed it goes at
     */
    public static Lie sea(double x, double z, double time, double waves, boolean heavy, double share, double turned) {
        double k = waves * (heavy ? 0.6 : 1), go = Math.clamp(share, 0, 1);
        double nose = k * 2.4 * Math.sin(time * 0.055 + x * 0.3 + z * 0.22) + go * (heavy ? 1.5 : 3);
        double lean = k * 3.2 * Math.sin(time * 0.078 + z * 0.27 - x * 0.16) - Math.clamp(turned, -1, 1) * go * HEEL;
        return new Lie(nose, lean, k * 0.05 * Math.sin(time * 0.055 + x * 0.3 + z * 0.22 + 1));
    }

    /** A place on a body, across to the left, up and along from its foot, as it lies when it tips about {@code middle} over that. */
    public static double[] tipped(Lie l, double middle, double x, double y, double z) {
        double lean = Math.toRadians(l.lean()), nose = Math.toRadians(-l.nose()), h = y - middle;
        double x1 = x * Math.cos(lean) - h * Math.sin(lean), y1 = x * Math.sin(lean) + h * Math.cos(lean);
        return new double[]{x1, middle + l.rise() + y1 * Math.cos(nose) - z * Math.sin(nose), y1 * Math.sin(nose) + z * Math.cos(nose)};
    }

    /** How a body lies from tick to tick: it swings to where it should be and never past it. */
    public static final class Body {
        private final double[] at = new double[3], moves = new double[3], was = new double[3];

        public void tick(Lie to) {
            double[] want = {to.nose(), to.lean(), to.rise()};
            for (int i = 0; i < 3; i++) {
                was[i] = at[i];
                double[] next = SteerRules.roll(at[i], moves[i], want[i]);
                at[i] = next[0];
                moves[i] = next[1];
            }
        }

        /** How springy it is on its wheels in height, and how soon it stops bouncing: a little past where it should be and back. */
        private static final double SPRING = 0.2, DAMP = 0.6;
        /** The furthest it is from where its wheels stand, in blocks. */
        private static final double OFF = 1.2;

        /**
         * On land: it tips as above, but its height is sprung in the world and not over its foot, which goes up a step all at once.
         *
         * @param to   how its wheels would have it, its rise over the foot
         * @param foot how high its foot is now, and {@code from} a tick ago
         */
        public void ride(Lie to, double from, double foot) {
            double high = from + at[2];
            tick(to);
            was[2] = high - from;
            if (Math.abs(foot - from) > 3) { // put somewhere else
                was[2] = at[2] = to.rise();
                moves[2] = 0;
                return;
            }
            lifts += (foot + to.rise() - high) * SPRING - lifts * DAMP;
            at[2] = Math.clamp(high + lifts - foot, -OFF, OFF);
        }

        /** The most it is put up in one tick beyond its springs, in blocks: a wheel that hits a high step is in it for a tick, which is less to see than a jolt. */
        private static final double SHOVE = 0.25;

        /** Up by this much more, where a wheel would be in the ground. */
        public void lift(double by) {
            if (by <= 0) return;
            at[2] += Math.min(by, SHOVE);
            lifts = Math.max(lifts, 0);
        }

        private double lifts;

        public Lie at(double partial) {
            double[] l = new double[3];
            for (int i = 0; i < 3; i++) l[i] = was[i] + (at[i] - was[i]) * partial;
            return new Lie(l[0], l[1], l[2]);
        }
    }
}

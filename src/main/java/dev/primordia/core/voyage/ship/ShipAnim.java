package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;

import java.util.Arrays;
import java.util.List;

/**
 * What moves on a ship. A ship has a few numbers that say what it is doing, its channels ({@link On}), and a box in a module's
 * file says what it does with one of them ({@link Anim}). So a new module, or a maker's, moves without any code of its own.
 *
 * <p>Looks only: a box that moves is hit, measured and joined where it stands still. A ramp that is down is also walked on ({@link dev.primordia.core.voyage.ShipRamp}).
 */
public final class ShipAnim {
    private ShipAnim() {}

    /** What a ship is doing, each 0 to 1 unless it says otherwise. */
    public enum On {
        /** How hard the engines push. */ THROTTLE,
        BOOST,
        /** To its right, -1 to 1. */ TURN,
        /** Up, -1 to 1. */ CLIMB,
        /** Drifting to its right, -1 to 1. */ DRIFT,
        /** Losing speed ahead. */ BRAKE,
        /** Share of its top speed. */ SPEED,
        /** Folded away. */ GEAR,
        /** Closed. */ RAMP,
        /** Docked by it. */ COLLAR,
        /** How far a jump has charged. */ SPOOL,
        /** Power used, of what its reactors make. */ LOAD,
        /** The Ward shield is up. */ SHIELD,
        /** Just hit. */ HIT,
        /** What is in its energy cells, of what they hold. */ ENERGY,
        /** The Star scoop gathers. */ SCOOP,
        /** This tool has just fired. */ FIRE,
        /** Where its pilot looks, against its nose: to the right, -1 to 1 for half a turn either way. */ AIM,
        /** The same, down, -1 to 1 for straight up to straight down. */ TILT
    }

    /** What a box does with a channel. {@code from} is at none of it and {@code to} at all of it. */
    public enum Does {
        /** How bright it is. */ GLOW,
        /** The same, rising and falling, faster with more. */ PULSE,
        /** How much its light flickers. */ FLICKER,
        /** How many degrees it turns in a tick. */ SPIN,
        /** How many degrees it is turned. */ SWING,
        /** How far it is moved. */ SLIDE,
        /** What share of its length there is, from the end it grows out of. */ STRETCH;

        public boolean light() { return this == GLOW || this == PULSE || this == FLICKER; }
    }

    /**
     * One thing a box does, in its module's own cell: along or round {@code way}, and about or from {@code at}. It moves only while
     * its channel is between {@code span}'s two ends, eased in and out if {@code ease}, so one box can wait for another: a door opens
     * before its leg comes down. A {@code sided} box turns the other way on the other side of a ship, as a door hinged at its edge.
     */
    public record Anim(Does does, On on, float from, float to, float[] at, float[] way, float[] span, boolean ease, boolean sided) {
        /** All the way along its channel, at an even pace. */
        public static final float[] WHOLE = {0, 1};

        public Anim(Does does, On on, float from, float to, float[] at, float[] way) {
            this(does, on, from, to, at, way, WHOLE, false, false);
        }

        /** The same in pixels: {@code k} to one across and along, and {@code up} to one in height. */
        public Anim scaled(float k, float up) {
            float by = Math.abs(way[1]) > 0.5f ? up : k;
            return new Anim(does, on, does == Does.SLIDE ? from * by : from, does == Does.SLIDE ? to * by : to, new float[]{at[0] * k, at[1] * up, at[2] * k}, way, span, ease, sided);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Anim a && does == a.does && on == a.on && from == a.from && to == a.to && Arrays.equals(at, a.at) && Arrays.equals(way, a.way)
                    && Arrays.equals(span, a.span) && ease == a.ease && sided == a.sided;
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(new Object[]{does, on, from, to, Arrays.hashCode(at), Arrays.hashCode(way), Arrays.hashCode(span), ease, sided});
        }
    }

    /** As {@link Anim}, on a ship: {@code at} is in pixels of rig space, {@code tool} the one that fires, or null. */
    public record Motion(Does does, On on, float from, float to, float[] at, float[] way, ShipPart tool, float[] span, boolean ease) {
        public Motion(Does does, On on, float from, float to, float[] at, float[] way, ShipPart tool) {
            this(does, on, from, to, at, way, tool, Anim.WHOLE, false);
        }

        public Motion moved(float[] by) {
            return new Motion(does, on, from, to, new float[]{at[0] + by[0], at[1] + by[1], at[2] + by[2]}, way, tool, span, ease);
        }

        /** How far along it is, 0 to 1, when its channel is at {@code v}. */
        public float share(float v) {
            if (span[0] == 0 && span[1] == 1 && !ease) return v;
            float k = Math.max(0, Math.min(1, (v - span[0]) / (span[1] - span[0])));
            return ease ? k * k * (3 - 2 * k) : k;
        }
    }

    /** What a ship is doing at one moment. */
    public static final class Moment {
        /** A ship that nobody flies, all its lamps lit: for the Shipyard, pictures and anything not in the world. */
        public static final Moment STILL = still(0, 0);

        private final float[] at = new float[On.values().length], fired = new float[ShipPart.values().length];
        private final double[] sum = new double[at.length];
        private double time;
        private boolean still;
        /** How far it has sunk on its legs as it touched down, in blocks. */
        public float dip;

        private Moment() {}

        public static Moment still(float gear, float ramp) {
            Moment m = new Moment();
            m.still = true;
            m.at[On.ENERGY.ordinal()] = 1;
            m.at[On.GEAR.ordinal()] = gear;
            m.at[On.RAMP.ordinal()] = ramp;
            return m;
        }

        /** One seen from afar, of which only its speed is known: its engines burn with it. */
        public static Moment going(float gear, float ramp, float speed, double time) {
            Moment m = still(gear, ramp);
            m.still = false;
            m.time = time;
            for (On o : new On[]{On.THROTTLE, On.SPEED}) m.at[o.ordinal()] = Math.max(0, Math.min(1, speed));
            return m;
        }

        public float get(On on) {
            return at[on.ordinal()];
        }

        public double time() {
            return time;
        }

        /** Whether nothing about it moves. */
        public boolean isStill() {
            return still;
        }

        private float value(Motion m) {
            float v = m.on == On.FIRE ? m.tool == null ? 0 : fired[m.tool.ordinal()] : at[m.on.ordinal()];
            return m.from + (m.to - m.from) * m.share(v);
        }

        /** How bright a box is, 0 to 1. */
        public float bright(List<Motion> all) {
            float out = 1;
            if (still) return out;
            for (Motion m : all) {
                float v = value(m);
                switch (m.does) {
                    case GLOW -> out *= v;
                    // A beat in four seconds at no load, two a second at full.
                    case PULSE -> out *= 1 - (1 - v) * (float) (0.5 + 0.5 * Math.sin(time * 0.08 + sum[m.on.ordinal()] * 0.55));
                    case FLICKER -> out *= 1 - v * (float) (0.5 + 0.3 * Math.sin(time * 2.3 + m.at[0]) + 0.2 * Math.sin(time * 5.1 + m.at[1]));
                    default -> {}
                }
            }
            return Math.max(0, Math.min(1, out));
        }

        /** Moves a corner of a box to where it is now. */
        public void place(List<Motion> all, float[] c) {
            for (Motion m : all) switch (m.does) {
                case SLIDE -> along(c, m.way, value(m));
                case STRETCH -> along(c, m.way, (length(m, c)) * (value(m) - 1));
                case SWING -> round(c, m.at, m.way, value(m));
                case SPIN -> round(c, m.at, m.way, spun(m));
                default -> {}
            }
        }

        /**
         * As above, for a ship then drawn {@code tall} times as high, as a vehicle is: what turns is turned as it is seen,
         * or a wheel would come out as an egg.
         */
        public void place(List<Motion> all, float[] c, float tall) {
            if (tall == 1) {
                place(all, c);
                return;
            }
            for (Motion m : all) {
                if (m.does != Does.SWING && m.does != Does.SPIN) {
                    place(List.of(m), c);
                    continue;
                }
                c[1] = m.at[1] + (c[1] - m.at[1]) * tall;
                round(c, m.at, m.way, m.does == Does.SWING ? value(m) : spun(m));
                c[1] = m.at[1] + (c[1] - m.at[1]) / tall;
            }
        }

        /** Turns the way a face looks with its box. */
        public void turn(List<Motion> all, float[] n) {
            for (Motion m : all) if (m.does == Does.SWING || m.does == Does.SPIN) round(n, new float[3], m.way, m.does == Does.SWING ? value(m) : spun(m));
        }

        private float spun(Motion m) {
            return still ? 0 : (float) ((m.from * time + (m.to - m.from) * sum[m.on.ordinal()]) % 360);
        }

        /** Whether a box has shrunk to nothing. */
        public boolean gone(List<Motion> all) {
            for (Motion m : all) if (m.does == Does.STRETCH && value(m) < 0.01f) return true;
            return false;
        }
    }

    /** How far a corner is along what grows, in pixels from where that begins. */
    public static float length(Motion m, float[] c) {
        return (c[0] - m.at[0]) * m.way[0] + (c[1] - m.at[1]) * m.way[1] + (c[2] - m.at[2]) * m.way[2];
    }

    private static void along(float[] c, float[] way, float by) {
        for (int k = 0; k < 3; k++) c[k] += way[k] * by;
    }

    private static void round(float[] c, float[] at, float[] w, float degrees) {
        if (degrees == 0) return;
        double a = Math.toRadians(degrees);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a), x = c[0] - at[0], y = c[1] - at[1], z = c[2] - at[2], dot = (x * w[0] + y * w[1] + z * w[2]) * (1 - cos);
        c[0] = at[0] + x * cos + (w[1] * z - w[2] * y) * sin + w[0] * dot;
        c[1] = at[1] + y * cos + (w[2] * x - w[0] * z) * sin + w[1] * dot;
        c[2] = at[2] + z * cos + (w[0] * y - w[1] * x) * sin + w[2] * dot;
    }

    /** A ship's channels from tick to tick: each goes to what it was last told a little at a time. */
    public static final class Running {
        /** How much of the way each goes in a tick. */
        private static final float[] EASE = new float[On.values().length];
        static {
            Arrays.fill(EASE, 0.25f);
            for (On o : new On[]{On.GEAR, On.RAMP, On.SPOOL, On.HIT}) EASE[o.ordinal()] = 1; // these come eased
            EASE[On.BOOST.ordinal()] = 0.35f;
            EASE[On.AIM.ordinal()] = EASE[On.TILT.ordinal()] = 0.18f; // a turret slews after the eye
            EASE[On.COLLAR.ordinal()] = EASE[On.LOAD.ordinal()] = EASE[On.ENERGY.ordinal()] = 0.1f;
        }
        /** What is left of a recoil after a tick. */
        private static final float RECOIL = 0.72f;
        /** How long a ship takes to settle on its legs, in ticks. */
        public static final int SETTLE = 14;

        private final float[] to = new float[EASE.length], now = new float[EASE.length], was = new float[EASE.length];
        private final double[] sum = new double[EASE.length], sumWas = new double[EASE.length];
        private final float[] fired = new float[ShipPart.values().length], firedWas = new float[fired.length];
        private int ticks, settling = SETTLE + 1;
        private float weight;

        public void tell(On on, double v) {
            to[on.ordinal()] = (float) Math.max(-1, Math.min(1, v));
        }

        public void fire(ShipPart tool) {
            fired[tool.ordinal()] = 1;
        }

        /** It has touched down, this hard, 0 to 1. */
        public void land(float hard) {
            settling = 0;
            weight = 0.05f + 0.13f * Math.max(0, Math.min(1, hard));
        }

        public void tick() {
            for (int i = 0; i < now.length; i++) {
                was[i] = now[i];
                now[i] = ticks == 0 ? to[i] : now[i] + (to[i] - now[i]) * EASE[i];
                if (Math.abs(to[i] - now[i]) < 0.002f) now[i] = to[i];
                sumWas[i] = sum[i];
                sum[i] += now[i];
            }
            for (int i = 0; i < fired.length; i++) {
                firedWas[i] = fired[i];
                fired[i] = fired[i] < 0.02f ? 0 : fired[i] * RECOIL;
            }
            if (settling <= SETTLE) settling++;
            ticks++;
        }

        /** What it is doing this far into the tick. */
        public Moment at(float partial) {
            Moment m = new Moment();
            for (int i = 0; i < now.length; i++) {
                m.at[i] = was[i] + (now[i] - was[i]) * partial;
                m.sum[i] = sumWas[i] + (sum[i] - sumWas[i]) * partial;
            }
            for (int i = 0; i < fired.length; i++) m.fired[i] = firedWas[i] + (fired[i] - firedWas[i]) * partial;
            m.time = ticks + partial;
            double s = Math.max(0, Math.min(1, (settling - 1 + partial) / SETTLE));
            m.dip = settling > SETTLE ? 0 : (float) (weight * Math.sin(Math.PI * Math.sqrt(s)));
            return m;
        }
    }
}

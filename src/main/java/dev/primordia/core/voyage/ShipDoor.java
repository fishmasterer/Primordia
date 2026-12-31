package dev.primordia.core.voyage;

import java.util.Locale;

/**
 * The bay door of a ship as a doorway anyone walks through upright: how large it is, and when it stands open. One rule says so for
 * the door's look, for what the display beside it reads, and for who may walk through, so that the three never disagree.
 */
public final class ShipDoor {
    private ShipDoor() {}

    /** How wide and high the doorway is, in blocks: the same outside on the hull and inside in the wall. */
    public static final double WIDE = 2, HIGH = 2.6;

    /** Whether a creature of this size gets through a ship's doorways, and so may be in its rooms. */
    public static boolean fits(double wide, double high) {
        return wide <= WIDE - 0.1 && high <= HIGH;
    }
    /** A ship that moves less than this in a tick, in blocks, stands still. */
    public static final double STILL = 0.003;

    /** Whether a ship's door stands open, or why it is shut. The first reason that holds is the one given. */
    public enum State {
        OPEN,
        /** It has no bay door, or it is no ship of a player's. */
        NONE, SPACE, DOCKED,
        /** The dry dock is at work on it. */
        WORK, CRIPPLED, FLYING,
        /** On the ground, but not at rest: it turns, creeps or has only just touched down. */
        MOVING,
        /** Its ramp is on its way down. */
        RAMP,
        /** Something stands in the doorway, on one side or the other. */
        BLOCKED;

        /** What the display beside the door reads. */
        public String key() {
            return "voyage.door." + name().toLowerCase(Locale.ROOT);
        }

        public boolean open() {
            return this == OPEN;
        }
    }

    /** How near a doorway the eye is when all it sees is the other side: nearer than that the doorway would be cut by the edge of the picture. */
    private static final double AT_EYE = 0.06;

    /**
     * Whether the whole picture is the other side of a doorway. Before it, that is only so with the eye right in it; behind it, only
     * for someone who walked through and waits for the other side. Anyone else behind it is on the ship's roof or beside its wall.
     *
     * @param side   how far before the doorway the eye is, less than nought behind it
     * @param walked whether they went through it just now
     * @param within whether they are in its upright, neither beside nor over it
     */
    public static boolean fills(double side, boolean walked, boolean within) {
        return within && (side > 0 ? side <= AT_EYE : walked && side > -2);
    }

    /**
     * @param door   whether it has a bay door at all and is a player's ship
     * @param ground whether it stands on the ground this tick, and has for long enough to count as landed
     * @param still  whether it neither moves nor turns
     * @param ramp   how far its ramp is up, 0 for all the way down
     */
    public static State state(boolean door, boolean space, boolean docked, boolean work, boolean crippled, boolean ground, boolean still, double ramp) {
        if (!door) return State.NONE;
        if (space) return State.SPACE;
        if (docked) return State.DOCKED;
        if (work) return State.WORK;
        if (crippled) return State.CRIPPLED;
        if (!ground) return State.FLYING;
        if (!still) return State.MOVING;
        return ramp > 0 ? State.RAMP : State.OPEN;
    }

    // ---- where it stands, and what is the same place on its other side ------------------------------------------

    /**
     * How far out from a ramp's hinge the doorway stands on a hull, in blocks: someone walks through it before they touch the hull
     * behind, which begins 0.05 before the hinge ({@code tools/ship-parts/landers.py}, {@code frame}) and stops them with half their
     * width to go.
     */
    public static final double OUT = 0.42;
    /** How near the side of the doorway the middle of someone may be as they come out of it: half of a player and a little. */
    public static final double JAMB = 0.32;
    /** From how far a doorway is watched, and at how far that ends, in blocks. */
    public static final double NEAR = 12, FAR = 16;
    /** How far past the doorway someone may walk on before the other side has answered, in blocks. */
    public static final double ON = 1.5;
    /** How long someone who came through waits before going back, in ticks: each time is a change of world. */
    public static final int AGAIN = 10;

    /**
     * A doorway as it stands in one world: an upright rectangle {@link #WIDE} by {@link #HIGH}.
     *
     * @param x  the middle of its sill
     * @param ox which way is out of the ship, level and of length one, with {@code oz}: on the hull that is away from it, and in
     *           its rooms into the wall
     */
    public record Frame(double x, double y, double z, double ox, double oz) {
        /** How far out of the ship a place is: nought in the doorway, less inside. */
        public double out(double px, double pz) {
            return (px - x) * ox + (pz - z) * oz;
        }

        /** How far to the side of its middle a place is. */
        public double across(double px, double pz) {
            return (px - x) * oz - (pz - z) * ox;
        }

        /** Whether a place is in the upright doorway, give or take, whatever its distance out. */
        public boolean holds(double px, double py, double pz, double give) {
            return Math.abs(across(px, pz)) <= WIDE / 2 + give && py >= y - 0.6 - give && py <= y + HIGH - 0.3 + give;
        }

        /** How far the feet of someone are from the middle of the doorway. */
        public double apart(double px, double py, double pz) {
            return Math.sqrt((px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z));
        }

        /** The place so far out, so far across and so far up from the middle of the sill. */
        public double[] at(double out, double across, double up) {
            return new double[]{x + ox * out + oz * across, y + up, z + oz * out - ox * across};
        }

        /** How far one turns going through to another doorway, in radians, as {@code Vec3.yRot} takes it. */
        public double turn(Frame to) {
            return Math.atan2(to.ox, to.oz) - Math.atan2(ox, oz);
        }

        /** The same place on the other side: as far out, across and up from that doorway as it is from this. */
        public double[] through(Frame to, double px, double py, double pz) {
            return to.at(out(px, pz), across(px, pz), py - y);
        }

        /** A way to go, a speed or a look, turned as going through turns it. */
        public double[] turned(Frame to, double vx, double vy, double vz) {
            double a = turn(to), cos = Math.cos(a), sin = Math.sin(a);
            return new double[]{vx * cos + vz * sin, vy, vz * cos - vx * sin};
        }

        /** The same doorway seen from its other side: what was out of it is into it. */
        public Frame turned() {
            return new Frame(x, y, z, -ox, -oz);
        }

        /** The way someone faces on the other side, in degrees. */
        public float yaw(Frame to, float yaw) {
            return (float) (yaw - Math.toDegrees(turn(to)));
        }

        /**
         * Whether a step from one place to another goes through the doorway.
         *
         * @param outward out of the ship; else into it
         */
        public boolean crossed(double[] from, double[] to, boolean outward) {
            double a = out(from[0], from[2]), b = out(to[0], to[2]);
            if (outward ? !(a < 0 && b >= 0) : !(a > 0 && b <= 0)) return false;
            double t = a / (a - b);
            return holds(from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t, from[2] + (to[2] - from[2]) * t, 0);
        }

        /**
         * Where someone who goes through at a place stands on the other side: the same place there, but clear of the jambs, and
         * never under the sill.
         */
        public double[] lands(Frame to, double px, double py, double pz) {
            double across = Math.max(-(WIDE / 2 - JAMB), Math.min(WIDE / 2 - JAMB, across(px, pz)));
            return to.at(out(px, pz), across, Math.max(0, py - y));
        }

        /**
         * Where someone on their way through may be before the other side has answered: in a passage as wide as the doorway that
         * runs level from its sill {@link #ON} on, as there is on neither side to walk on yet.
         *
         * @param outward the way they went through
         */
        public double[] held(double px, double py, double pz, boolean outward) {
            double out = out(px, pz), across = Math.max(-(WIDE / 2 - JAMB), Math.min(WIDE / 2 - JAMB, across(px, pz)));
            out = outward ? Math.min(out, ON) : Math.max(out, -ON);
            return at(out, across, Math.max(0, py - y));
        }
    }

    /**
     * The doorway on a hull, in blocks of the ship's own space (unturned, from its middle and foot): {@link #OUT} before its
     * ramp's hinge, in the middle of the ramp, its sill as high as the hinge.
     */
    public static Frame onHull(ShipRamp ramp) {
        boolean alongX = ramp.out()[0] != 0;
        double mid = (ramp.from() + ramp.to()) / 2, ox = ramp.out()[0], oz = ramp.out()[2];
        return new Frame(alongX ? ramp.hinge()[0] + ox * OUT : mid, ramp.hinge()[1], alongX ? mid : ramp.hinge()[2] + oz * OUT, ox, oz);
    }

    /** A doorway of a ship's own space as it stands in the world, for a ship there that faces {@code yaw} degrees. */
    public static Frame placed(Frame rig, double shipX, double shipY, double shipZ, float yaw) {
        double a = -Math.toRadians(yaw), cos = Math.cos(a), sin = Math.sin(a);
        return new Frame(shipX + rig.x * cos + rig.z * sin, shipY + rig.y, shipZ + rig.z * cos - rig.x * sin, rig.ox * cos + rig.oz * sin, rig.oz * cos - rig.ox * sin);
    }

    /**
     * The doorway in the wall of a ship's rooms, from where someone who comes in by the door stands: a block in from the wall,
     * facing the room. It stands in the far face of the wall, so the door's own blocks are a short passage to it.
     *
     * @param yaw the way they face there, in degrees
     */
    public static Frame inWall(double entryX, double floor, double entryZ, float yaw) {
        double a = Math.toRadians(yaw), ox = Math.sin(a), oz = -Math.cos(a);
        return new Frame(entryX + ox * 1.5, floor, entryZ + oz * 1.5, ox, oz);
    }
}

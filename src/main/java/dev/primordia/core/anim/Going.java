package dev.primordia.core.anim;

/**
 * Which way a body really goes, seen from itself, and how it leans for it. In rig blocks and seconds; +x is its left.
 *
 * @param side  how fast it goes to its left
 * @param ahead how fast it goes forwards; below 0 it backs away
 * @param spin  how fast it turns to its left, radians a second
 * @param turn  how far it turns while a foot stands, radians to its left
 * @param sway  how hard it is pushed to its left, -1 to 1: into a turn
 * @param surge how hard it is pushed forwards, -1 to 1: starting off it is above 0, stopping below
 */
public record Going(double side, double ahead, double spin, double turn, double sway, double surge) {
    /** Nothing said: the feet step forwards and the body doesn't lean. */
    public static final Going NONE = new Going(0, 0, 0, 0, 0, 0);

    Going to(Going o, double k) {
        return new Going(side + (o.side - side) * k, ahead + (o.ahead - ahead) * k, spin + (o.spin - spin) * k, turn + (o.turn - turn) * k,
                sway + (o.sway - sway) * k, surge + (o.surge - surge) * k);
    }

    /** Below this speed, blocks a second, a foot's way fades into straight forwards. */
    private static final double FAINT = 0.3;

    /** Which way a foot under this point of the body goes: a vector of length 1 or less, straight forwards for a body that stands. */
    Vec3 way(double x, double z) {
        double vx = side + spin * z, vz = ahead - spin * x, v = Math.sqrt(vx * vx + vz * vz);
        if (v < 1e-6) return new Vec3(0, 0, 1);
        double k = Math.min(1, v / FAINT);
        return new Vec3(k * vx / v, 0, 1 - k + k * vz / v);
    }

    /** Works out a body's lean from its speed, tick by tick: its weight lags behind, and it settles with a little swing. */
    static final class Weight {
        /** How fast the lagging weight catches up in a tick, and the lag that leans a body as far as it goes, blocks a second. */
        private static final double CATCH_UP = 0.18, FULL = 3;
        private static final double STIFFNESS = 120, DAMPING = 2 * 0.55 * Math.sqrt(STIFFNESS), DT = 0.05;
        /** Faster than anything on legs: it was put somewhere else. */
        private static final double JUMPED = 30;
        private double lagX, lagZ, sway, surge, swayV, surgeV;

        double sway() { return sway; }

        double surge() { return surge; }

        /** @param facing which way it faces, radians, as Minecraft's yaw goes; vx and vz are in the world */
        void tick(double vx, double vz, double facing, boolean stands) {
            if (vx * vx + vz * vz > JUMPED * JUMPED) vx = vz = lagX = lagZ = 0;
            double ax = vx - lagX, az = vz - lagZ, sin = Math.sin(facing), cos = Math.cos(facing);
            lagX += ax * CATCH_UP;
            lagZ += az * CATCH_UP;
            double most = Math.max(FULL, Math.sqrt(ax * ax + az * az)), k = stands ? 1 / most : 0;
            swayV += (STIFFNESS * ((ax * cos + az * sin) * k - sway) - DAMPING * swayV) * DT;
            surgeV += (STIFFNESS * ((az * cos - ax * sin) * k - surge) - DAMPING * surgeV) * DT;
            sway += swayV * DT;
            surge += surgeV * DT;
        }
    }
}

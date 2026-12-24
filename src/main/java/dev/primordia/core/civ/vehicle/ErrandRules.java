package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.rival.CoastRules;

/**
 * A crew's way to where it is sent, and what it does about foes there. It drives while anyone is near enough to see it;
 * out of sight it takes the time the road takes and is then there. Pure; every number here is ours.
 */
public final class ErrandRules {
    private ErrandRules() {}

    /** A vehicle this near a player is seen, and drives. */
    public static final double SEEN = 64;
    /** Near enough to where it was sent. */
    public static final double THERE = 4;
    /** A road is longer than the straight line by this much. */
    public static final double WINDING = 1.25;
    /** Seconds without getting on before it finds another way round, out of sight or not. */
    public static final int STUCK = 20;
    /** Degrees it turns aside from what is in its way, and for how many ticks. */
    public static final int ASIDE = 70, ASIDE_TICKS = 40;
    /** How far out from a city's edge it parks: within a horn's reach, a catapult's and a bolt thrower's. */
    public static final int GAP = 8;
    /** Blocks between the places several vehicles park at. */
    public static final int LANE = 6;
    /** Open sea wider than this stops a land vehicle; narrower water it goes round. */
    public static final int SEA = 128;
    private static final int SEA_STEP = 16;
    /** An aggressive crew goes for foes this near its post, and no further from the post than the leash. */
    public static final double CHASE = 40, LEASH = 48;
    /** It stops this near a foe: well inside a bolt's range. */
    public static final double STAND_OFF = 14;

    /** Seconds the way takes at {@code speed} blocks a second. */
    public static double seconds(double distance, double speed) {
        return distance * WINDING / Math.max(0.5, speed);
    }

    /**
     * Where a vehicle from ({@code fromX}, {@code fromZ}) parks by a city: on the side it comes from, {@link #GAP} out from
     * the edge. {@code lane} (any number) sets vehicles that go to the same city apart.
     */
    public static double[] parkBy(int cityX, int cityZ, int footprint, double fromX, double fromZ, int lane) {
        double dx = fromX - cityX, dz = fromZ - cityZ, out = footprint + GAP;
        double along = (Math.floorMod(lane, 5) - 2) * LANE;
        boolean ew = Math.abs(dx) >= Math.abs(dz);
        double side = ew ? dz : dx, far = Math.max(1e-6, ew ? Math.abs(dx) : Math.abs(dz));
        double at = Math.max(-footprint, Math.min(footprint, side / far * out + along));
        return ew ? new double[]{cityX + (dx < 0 ? -out : out), cityZ + at} : new double[]{cityX + at, cityZ + (dz < 0 ? -out : out)};
    }

    /** Whether open sea lies across a land vehicle's way. */
    public static boolean seaBetween(CoastRules.Land land, double x0, double z0, double x1, double z1) {
        double far = Math.hypot(x1 - x0, z1 - z0);
        int run = 0;
        for (double d = 0; d <= far; d += SEA_STEP) {
            double t = far == 0 ? 0 : d / far;
            run = land.sea((int) Math.floor(x0 + (x1 - x0) * t), (int) Math.floor(z0 + (z1 - z0) * t)) ? run + SEA_STEP : 0;
            if (run > SEA) return true;
        }
        return false;
    }

    /** Where a boat lies by a city, the nearest to where it comes from; null if the sea doesn't come that near. */
    public static double[] lieBy(CoastRules.Land land, int cityX, int cityZ, int footprint, double fromX, double fromZ) {
        double[] best = null;
        double least = Double.MAX_VALUE;
        for (int out = footprint + GAP; out <= footprint + GAP + 12; out += 4)
            for (int s = -out; s <= out; s += 4)
                for (int side = 0; side < 4; side++) {
                    int x = cityX + (side == 0 ? -out : side == 1 ? out : s), z = cityZ + (side == 2 ? -out : side == 3 ? out : s);
                    double far = Math.hypot(x - fromX, z - fromZ);
                    if (far < least && land.sea(x, z)) {
                        least = far;
                        best = new double[]{x, z};
                    }
                }
        return best;
    }
}

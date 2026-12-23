package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CityGrid;

/**
 * Where a planet's carts and war parties are (docs/planet-peoples.md, "Cities"): a spot on the straight line from one
 * city's wall to another's, by the time of day alone, so nothing about them is saved and nobody needs to be there.
 * Times are the world's clock, 0 at dawn.
 */
public final class CityRoads {
    private CityRoads() {}

    /** A cart leaves in the morning and is there before dusk. */
    public static final int LEAVES = 1_000, ARRIVES = 11_000;
    /** A war party has made camp by dusk, assaults the gate from then, and has won or gone home by dawn. */
    public static final int CAMPED = 12_000, ASSAULT = 13_000, OVER = 23_000;
    /** In blocks beyond the wall: where a road begins, and where a war party camps, past what a wall engine reaches. */
    public static final int GATE_OUT = 6, CAMP_OUT = 56;

    /** A place on a road and which way it runs, in blocks along x and z. */
    public record Spot(double x, double z, double dx, double dz) {}

    /** The spot {@code share} of the way from {@code out} blocks beyond a city's wall to {@code in} blocks beyond another's. */
    static Spot along(City from, City to, double share, int out, int in) {
        double dx = to.x() - from.x(), dz = to.z() - from.z(), long_ = Math.max(Math.abs(dx), Math.abs(dz));
        // Walls are square, so how far along the line one is crossed is by the longer side.
        double a = (CityGrid.WALL + out) / long_, b = 1 - (CityGrid.WALL + in) / long_;
        double at = a + (b - a) * Math.max(0, Math.min(1, share)), d = Math.hypot(dx, dz);
        return new Spot(from.x() + 0.5 + dx * at, from.z() + 0.5 + dz * at, dx / d, dz / d);
    }

    /** Where the day's cart from one city to another is, or null while none is on the road. */
    public static Spot cart(City from, City to, long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        return t < LEAVES || t >= ARRIVES ? null : along(from, to, (t - LEAVES) / (double) (ARRIVES - LEAVES), GATE_OUT, GATE_OUT);
    }

    /** Where a war party is: marching by day, camped at dusk until the assault, and gone after {@link #OVER}. */
    public static Spot march(City from, City to, long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        return t >= OVER ? null : along(from, to, t / (double) CAMPED, GATE_OUT, CAMP_OUT);
    }

    public static boolean assaults(long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        return t >= ASSAULT && t < OVER;
    }

    /** The side of a city's wall a party from another comes to: the gate its road meets, as steps along x and z. */
    public static int[] gate(City from, City to) {
        int dx = from.x() - to.x(), dz = from.z() - to.z();
        return Math.abs(dx) >= Math.abs(dz) ? new int[]{Integer.signum(dx), 0} : new int[]{0, Integer.signum(dz)};
    }
}

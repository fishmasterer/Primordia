package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Where a planet's spice comes out of the ground: 6 to 10 vents, at spots that follow from the planet's seed alone, so
 * they are known without loading any ground and a chunk that is thrown away grows its vent back. Pure.
 */
public final class Vents {
    private Vents() {}

    public static final int LEAST = 6, MOST = 10;
    /** A colony's Works draws on a vent this close to it. */
    public static final int REACH = 48;
    /** Two vents are never closer than this. */
    static final int APART = 120;
    /** The width planned for on a world with no charted edge. */
    static final int NO_EDGE = 1000;

    /**
     * The vents as x, z pairs. The first two are a short walk from the first landing zone; each keeps off its chunk's
     * border, so its mound stays inside one chunk.
     *
     * @param edge  half the width of the charted area, or 0 for none
     * @param zones landing zones as x, z pairs
     */
    public static List<int[]> spots(long seed, int edge, List<List<Integer>> zones) {
        Random r = new Random(SpiceRules.mix(seed ^ 0x5B1CE5EEDL));
        int n = LEAST + r.nextInt(MOST - LEAST + 1);
        int zx = zones.isEmpty() ? 0 : zones.get(0).get(0), zz = zones.isEmpty() ? 0 : zones.get(0).get(1);
        double far = (edge > 0 ? edge : NO_EDGE) * 0.85;
        List<int[]> out = new ArrayList<>();
        for (int tries = 0; out.size() < n && tries < 2000; tries++) {
            boolean near = out.size() < 2;
            double turn = r.nextDouble() * Math.PI * 2;
            double way = near ? 90 + r.nextDouble() * 130 : Math.sqrt(r.nextDouble()) * far;
            int x = inside((near ? zx : 0) + (int) Math.round(Math.cos(turn) * way)), z = inside((near ? zz : 0) + (int) Math.round(Math.sin(turn) * way));
            boolean clear = true;
            for (int[] o : out) if (sq(o[0] - x) + sq(o[1] - z) < sq(APART)) clear = false;
            for (List<Integer> zone : zones) if (sq(zone.get(0) - x) + sq(zone.get(1) - z) < sq(48)) clear = false;
            if (clear) out.add(new int[]{x, z});
        }
        return out;
    }

    /** Moves a coordinate off its chunk's border. */
    private static int inside(int v) {
        int in = Math.floorMod(v, 16);
        return v - in + Math.max(3, Math.min(12, in));
    }

    private static double sq(double d) {
        return d * d;
    }

    /** The nearest vent to a spot, or null if there are none. */
    public static int[] nearest(List<int[]> vents, double x, double z) {
        int[] best = null;
        for (int[] v : vents) if (best == null || sq(v[0] - x) + sq(v[1] - z) < sq(best[0] - x) + sq(best[1] - z)) best = v;
        return best;
    }

    public static boolean reaches(List<int[]> vents, double x, double z) {
        int[] v = nearest(vents, x, z);
        return v != null && sq(v[0] - x) + sq(v[1] - z) <= sq(REACH);
    }
}

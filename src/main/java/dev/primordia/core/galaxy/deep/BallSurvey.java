package dev.primordia.core.galaxy.deep;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Looks over a world the game makes, home or a story planet's, for a {@link BallMap} of it. A column of such a world is
 * slow to work out, so it goes a row at a time, and whoever runs it can let other work in between. Pure.
 */
public final class BallSurvey {
    /** A world as it was made, before anyone built on it. */
    public interface World {
        /** How high its land or its sea's floor stands, or NaN where there is nothing under the sky. */
        double height(int x, int z);

        /** The colour of the ground there, as from afar. */
        int colour(int x, int z, double height);
    }

    /** One column is looked at for this many spots of the map each way: a map is smoothed over more than that. */
    static final int EVERY = 2;
    public static final int ROWS = BallMap.TALL / EVERY;
    private static final int ACROSS = BallMap.WIDE / EVERY;
    /** How far under the lowest land the open sky under floating land is drawn, in blocks. */
    private static final double DROP = 24;

    private final World world;
    private final int middleX, middleZ;
    private final double half, sea;
    private final double[] heights = new double[ACROSS * ROWS];
    private final int[] colours = new int[ACROSS * ROWS];

    /**
     * @param half how far its land reaches each way from its middle
     * @param sea  the sea's level, or NaN for none
     */
    public BallSurvey(World world, int middleX, int middleZ, double half, double sea) {
        this.world = world;
        this.middleX = middleX;
        this.middleZ = middleZ;
        this.half = half;
        this.sea = sea;
    }

    /** Looks at one row, from the north. */
    public void row(int j) {
        int z = middleZ + (int) Math.round(((j + 0.5) / ROWS * 2 - 1) * half);
        for (int i = 0; i < ACROSS; i++) {
            double u = (i + 0.5) / ACROSS;
            int x = middleX + (int) Math.round((u * 2 - 1) * half);
            // The two ends of the map are worked into each other, as in BallMap.of.
            double near = Math.min(u, 1 - u), over = near < BallMap.SEAM ? 0.5 * (1 - near / BallMap.SEAM) : 0;
            double here = world.height(x, z);
            if (over > 0) {
                int past = u < 0.5 ? x + (int) Math.round(2 * half) : x - (int) Math.round(2 * half);
                double there = world.height(past, z);
                boolean swap = Grain.unit(i * 7919L + j * 104729L) < over;
                if (Double.isNaN(here) || Double.isNaN(there)) here = swap ? there : here;
                else here += (there - here) * over;
                if (swap) x = past;
            }
            heights[j * ACROSS + i] = here;
            colours[j * ACROSS + i] = Double.isNaN(here) ? -1 : world.colour(x, z, here);
        }
    }

    /** The map, once every row has been looked at. */
    public BallMap map() {
        double lowest = Double.MAX_VALUE;
        boolean open = false;
        Map<Integer, Integer> many = new HashMap<>();
        for (int i = 0; i < heights.length; i++) {
            if (Double.isNaN(heights[i])) {
                open = true;
                continue;
            }
            lowest = Math.min(lowest, heights[i]);
            if (!(heights[i] < sea)) many.merge(colours[i], 1, Integer::sum);
        }
        if (lowest == Double.MAX_VALUE) lowest = 0; // nothing there at all
        // Between floating islands the open sky takes the place of a sea.
        double floor = lowest - DROP, level = open ? Double.isNaN(sea) ? lowest - DROP / 2 : Math.max(sea, lowest - DROP / 2) : sea;
        double[] h = new double[BallMap.WIDE * BallMap.TALL];
        int[] at = new int[h.length];
        for (int j = 0; j < BallMap.TALL; j++) for (int i = 0; i < BallMap.WIDE; i++) {
            double x = (i + 0.5) / EVERY - 0.5, y = Math.max(0, Math.min(ROWS - 1, (j + 0.5) / EVERY - 0.5));
            int a = (int) Math.floor(x), b = (int) y;
            double fx = x - a, fy = y - b;
            h[j * BallMap.WIDE + i] = (spot(a, b, floor) * (1 - fx) + spot(a + 1, b, floor) * fx) * (1 - fy) + (spot(a, b + 1, floor) * (1 - fx) + spot(a + 1, b + 1, floor) * fx) * fy;
            at[j * BallMap.WIDE + i] = colours[j / EVERY * ACROSS + i / EVERY];
        }
        List<Integer> most = BallMap.common(many);
        if (most.isEmpty()) most = List.of(0x808080); // all sea
        List<Integer> known = most;
        // A colour too rare to be kept, or a shore's own floor, takes the one nearest to it.
        Map<Integer, Integer> nearest = new HashMap<>();
        return BallMap.of(h, i -> nearest.computeIfAbsent(at[i], c -> nearest(known, c)), most.stream().mapToInt(c -> c).toArray(), level);
    }

    private double spot(int i, int j, double floor) {
        double h = heights[Math.min(ROWS - 1, j) * ACROSS + Math.floorMod(i, ACROSS)];
        return Double.isNaN(h) ? floor : h;
    }

    private static int nearest(List<Integer> known, int c) {
        if (c < 0) return 0;
        int best = 0, least = Integer.MAX_VALUE;
        for (int k = 0; k < known.size(); k++) {
            int o = known.get(k), far = 0;
            for (int s = 0; s <= 16; s += 8) far += ((c >> s & 255) - (o >> s & 255)) * ((c >> s & 255) - (o >> s & 255));
            if (far < least) {
                least = far;
                best = k;
            }
        }
        return best;
    }
}

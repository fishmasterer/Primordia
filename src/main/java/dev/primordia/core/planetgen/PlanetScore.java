package dev.primordia.core.planetgen;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.TerrainScript;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Judges a rolled planet before anyone lands on it, from the ground round its landing pads. The limits come from the
 * first sample planets (project doc "Generated planets: quality review and plan"): the dull ones were flat, one block
 * from edge to edge, nearly all sea, the same place all over, or had nothing in sight of the pad.
 *
 * @param range   the rise from its low ground to its high ground, in blocks (1 spot in 50 lies outside at each end)
 * @param relief  the average rise within a 64-block square
 * @param topOne  the share of its dry ground covered by its commonest block
 * @param sea     the share of it under a sea
 * @param things  how many rocks and plants a chunk holds, small ground plants aside
 * @param sight   how high the tallest thing in sight of a pad stands over the horizon, in degrees, at its worst pad
 * @param region the share of the dry ground inside the charted edge that its largest region covers
 * @param walk   how far a walker gets from a pad, at its worst pad, up to {@link #WALK}: one who climbs a block a
 *               step at most and drops {@link #DROP} at most
 * @param build  the share of the dry ground inside the charted edge level enough for an Outpost and its plan
 */
public record PlanetScore(double range, double relief, double topOne, double sea, double things, double sight, double region, double walk, double build) {
    private static final int STEP = 16, HALF = 20;
    /** How far out from a pad a walker must be able to get. */
    public static final int WALK = 200;
    /** The most a walker drops in one step. */
    static final double DROP = 3;
    /** An Outpost's plan reaches this far from its block, and its ground may rise this much across it. */
    static final int PLAN = 6;
    static final double PLAN_RISE = 3;

    public static PlanetScore of(RolledPlanet planet) {
        TerrainScript script = planet.script();
        Ground ground = new Ground(script);
        DressingField dress = new DressingField(ground.field());
        int n = HALF * 2;
        double[][] h = new double[n + 1][n + 1];
        for (int i = 0; i <= n; i++) for (int j = 0; j <= n; j++) h[i][j] = ground.height((i - HALF) * STEP, (j - HALF) * STEP);
        double[] all = new double[(n + 1) * (n + 1)];
        Map<String, Integer> blocks = new HashMap<>();
        int dry = 0, wet = 0, k = 0;
        for (int i = 0; i <= n; i++) for (int j = 0; j <= n; j++) {
            all[k++] = h[i][j];
            if (planet.sea() > Dressing.NO_SEA && h[i][j] < planet.sea()) {
                wet++;
                continue;
            }
            dry++;
            int x = (i - HALF) * STEP, z = (j - HALF) * STEP;
            var top = dress.surface(x, z, h[i][j], ground.slope(x, z));
            String block = top.top().equals(Dressing.BANDS) ? dress.band(top.region(), x, (int) h[i][j], z) : top.top();
            blocks.merge(block, 1, Integer::sum);
        }
        Arrays.sort(all);
        double relief = 0;
        int squares = 0;
        for (int i = 0; i + 4 <= n; i += 4) for (int j = 0; j + 4 <= n; j += 4) {
            double low = 1e9, high = -1e9;
            for (int a = 0; a <= 4; a++) for (int b = 0; b <= 4; b++) {
                low = Math.min(low, h[i + a][j + b]);
                high = Math.max(high, h[i + a][j + b]);
            }
            relief += high - low;
            squares++;
        }
        int[] things = {0};
        int chunks = 0;
        for (int cx = -8; cx < 8; cx += 2) for (int cz = -8; cz < 8; cz += 2) {
            chunks++;
            dress.things(cx, cz, ground, (t, x, z, size, seed) -> {
                if (t.shape() != Dressing.Shape.COVER) things[0]++;
            });
        }
        int[] regions = new int[script.regions().size() + 1];
        int land = 0, most = 0, level = 0, tried = 0;
        for (int x = -PlanetRecipe.EDGE; x <= PlanetRecipe.EDGE; x += 80) for (int z = -PlanetRecipe.EDGE; z <= PlanetRecipe.EDGE; z += 80) {
            double y = ground.height(x, z);
            if (planet.sea() > Dressing.NO_SEA && y < planet.sea()) continue;
            land++;
            most = Math.max(most, ++regions[dress.region(x, z, y)]);
            // Every other spot, in a checkerboard, is enough to judge a share by.
            if (Math.floorMod(x + z, 160) != 0) continue;
            tried++;
            if (level(ground, x, z, y)) level++;
        }
        double sight = script.pads().isEmpty() ? 0 : 90;
        for (var pad : script.pads()) {
            double eye = ground.height(pad.x(), pad.z()) + 2, best = 0;
            for (int w = 0; w < 48; w++) for (int r = 40; r <= 170; r += 10) {
                double up = ground.height(pad.x() + (int) (Math.cos(w * Math.PI / 24) * r), pad.z() + (int) (Math.sin(w * Math.PI / 24) * r)) - eye;
                best = Math.max(best, Math.toDegrees(Math.atan2(up, r)));
            }
            for (var set : script.set()) {
                double away = Math.hypot(set.x() - pad.x(), set.z() - pad.z());
                if (away < 170) best = Math.max(best, Math.toDegrees(Math.atan2(ground.height(set.x(), set.z()) - eye, away)));
            }
            sight = Math.min(sight, best);
        }
        double walk = script.pads().isEmpty() ? WALK : Double.MAX_VALUE;
        for (var pad : script.pads()) walk = Math.min(walk, walk(ground, pad.x(), pad.z(), planet.sea()));
        return new PlanetScore(all[all.length * 49 / 50] - all[all.length / 50], relief / squares,
                dry == 0 ? 1 : blocks.values().stream().mapToInt(v -> v).max().orElse(0) / (double) dry, wet / (double) (wet + dry), things[0] / (double) chunks, sight, land == 0 ? 1 : most / (double) land, walk, tried == 0 ? 0 : level / (double) tried);
    }

    /** Whether an Outpost's plan round x, z would stand on ground that rises no more than {@link #PLAN_RISE}. */
    private static boolean level(Ground ground, int x, int z, double y) {
        double low = y, high = y;
        for (int corner = 0; corner < 4; corner++) {
            double h = ground.height(x + (corner < 2 ? -PLAN : PLAN), z + (corner % 2 == 0 ? -PLAN : PLAN));
            low = Math.min(low, h);
            high = Math.max(high, h);
        }
        return high - low <= PLAN_RISE;
    }

    /**
     * How far from a pad a walker gets on dry ground, up to {@link #WALK}, two blocks a step: always trying the step
     * that leads furthest out first, so open ground costs a few hundred looks and only a trap is searched all over.
     */
    static double walk(Ground ground, int px, int pz, int sea) {
        final int step = 2, most = 30000;
        Map<Long, Double> heights = new HashMap<>();
        java.util.function.LongToDoubleFunction at = key -> heights.computeIfAbsent(key, k -> ground.height((int) (k.longValue() >> 32) * step + px, (int) k.longValue() * step + pz));
        java.util.PriorityQueue<long[]> open = new java.util.PriorityQueue<>((a, b) -> Long.compare(b[1], a[1]));
        java.util.Set<Long> seen = new java.util.HashSet<>();
        open.add(new long[]{0, 0});
        seen.add(0L);
        double far = 0;
        int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!open.isEmpty() && seen.size() < most) {
            long key = open.poll()[0];
            int i = (int) (key >> 32), j = (int) key;
            double d = Math.hypot(i, j) * step;
            far = Math.max(far, d);
            if (far >= WALK) return WALK;
            double y = at.applyAsDouble(key);
            for (int[] w : ways) {
                long next = ((long) (i + w[0]) << 32) | ((j + w[1]) & 0xFFFFFFFFL);
                if (seen.contains(next)) continue;
                double rise = at.applyAsDouble(next) - y;
                if (rise > step * 1.05 || rise < -DROP) continue;
                if (sea > Dressing.NO_SEA && at.applyAsDouble(next) < sea) continue;
                seen.add(next);
                open.add(new long[]{next, (long) ((i + w[0]) * (long) (i + w[0]) + (j + w[1]) * (long) (j + w[1]))});
            }
        }
        return far;
    }

    /** What is wrong with it, in words; empty for a planet worth landing on. */
    public List<String> faults() {
        List<String> out = new ArrayList<>();
        if (range < 35) out.add("flat");
        if (relief < 13) out.add("gentle");
        if (topOne > 0.72) out.add("one block");
        if (sea > 0.8) out.add("all sea");
        if (things < 0.35) out.add("bare");
        if (sight < 6) out.add("nothing in sight");
        if (region > 0.85) out.add("one region");
        if (walk < WALK) out.add("no way off the pad");
        if (build < 0.2) out.add("nowhere to build");
        return out;
    }
}

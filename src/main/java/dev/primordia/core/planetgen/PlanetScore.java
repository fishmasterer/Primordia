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
 */
public record PlanetScore(double range, double relief, double topOne, double sea, double things, double sight, double region) {
    private static final int STEP = 16, HALF = 20;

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
        int land = 0, most = 0;
        for (int x = -PlanetRecipe.EDGE; x <= PlanetRecipe.EDGE; x += 80) for (int z = -PlanetRecipe.EDGE; z <= PlanetRecipe.EDGE; z += 80) {
            double y = ground.height(x, z);
            if (planet.sea() > Dressing.NO_SEA && y < planet.sea()) continue;
            land++;
            most = Math.max(most, ++regions[dress.region(x, z, y)]);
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
        return new PlanetScore(all[all.length * 49 / 50] - all[all.length / 50], relief / squares,
                dry == 0 ? 1 : blocks.values().stream().mapToInt(v -> v).max().orElse(0) / (double) dry, wet / (double) (wet + dry), things[0] / (double) chunks, sight, land == 0 ? 1 : most / (double) land);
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
        return out;
    }
}

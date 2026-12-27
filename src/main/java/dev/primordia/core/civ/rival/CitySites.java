package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;

import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Which plan suits a spot, and which way it is turned there (docs/big-cities.md): a quay to the water, a drop where the
 * land falls away, and flat ground under all of it. Told by the world's noise alone, so no ground is loaded, and always
 * the same for the same world, spot and seed.
 */
public final class CitySites {
    private CitySites() {}

    /** Blocks between the columns looked at. */
    static final int STEP = 20;
    /** One column in this many may stand out of the rest, a crag or a hole, before the land counts as steep. */
    private static final int ODD = 20;
    /** Land that rises and falls more than this under a plan takes none. */
    public static final int STEEP = 32;
    /** An open edge is looked for this far past the city. */
    private static final int BANK = 40;
    /** A drop's land lies at least this far under the rest. */
    static final int FALL = 6;
    /** What finding its water or its drop is worth to a plan, and not finding it, in blocks of flatter ground. */
    private static final double FOUND = 25, MISSED = 30;
    /** Luck between plans that suit a spot alike, so that a plain doesn't always get the same. */
    private static final double LUCK = 20;
    /** Deep plans look smaller from the road, so there are fewer of them. */
    private static final double DEEP = 6;

    /** Reads each column once, however many plans ask for it. */
    private static final class Ground {
        private static final int HALF = (greatest() + BANK) / STEP + 1, WIDTH = 2 * HALF + 1;

        private final CoastRules.Land land;
        private final int x, z;
        private final int[] height = new int[WIDTH * WIDTH];
        private final byte[] wet = new byte[WIDTH * WIDTH];

        Ground(CoastRules.Land land, int x, int z) {
            this.land = land;
            this.x = x;
            this.z = z;
        }

        private static int greatest() {
            int most = 0;
            for (CityShape s : CityShape.values()) most = Math.max(most, CityGround.on(s, 0).reach(CitySize.CITY));
            return most;
        }

        boolean wet(int i, int k) {
            int at = (i + HALF) * WIDTH + k + HALF;
            if (wet[at] == 0) wet[at] = (byte) (land.roughWet(x + i * STEP, z + k * STEP) || land.marsh(x + i * STEP, z + k * STEP) && DryLand.wet(land, x + i * STEP, z + k * STEP) ? 2 : 1);
            return wet[at] == 2;
        }

        /** The height of the ground, or of the water over it. */
        int height(int i, int k) {
            int at = (i + HALF) * WIDTH + k + HALF;
            if (height[at] == 0) height[at] = 1 + Math.max(0, Math.max(land.seaLevel(), land.rough(x + i * STEP, z + k * STEP)) + 512);
            return height[at] - 513;
        }
    }

    /** The plan for a city at a spot, or empty if none has room there. {@code may} leaves out the plans the world has enough of. */
    public static Optional<CityGround> choose(CoastRules.Land land, int x, int z, long seed, Predicate<CityShape> may) {
        Ground g = new Ground(land, x, z);
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) if (g.wet(i, k)) return Optional.empty(); // the old town stands dry
        if (steep(g)) return Optional.empty();
        Random luck = new Random(seed);
        CityGround best = null;
        double least = Double.MAX_VALUE;
        for (CityShape s : CityShape.values()) {
            double liked = luck.nextDouble() * LUCK + (s.bounds().z1() - s.bounds().z0() > s.bounds().x1() - s.bounds().x0() ? DEEP : 0);
            int first = luck.nextInt(4);
            if (!may.test(s)) continue;
            for (int t = 0; t < 4; t++) {
                CityGround on = CityGround.on(s, first + t);
                double score = liked + score(g, on, least - liked);
                if (score < least) {
                    least = score;
                    best = on;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Whether the middle, which every plan covers, is so steep already that none need be tried: most land that takes none is told by these few columns. */
    private static boolean steep(Ground g) {
        int[] ys = new int[25];
        int n = 0;
        for (int i = -4; i <= 4; i += 2) for (int k = -4; k <= 4; k += 2) ys[n++] = g.height(i, k);
        java.util.Arrays.sort(ys);
        return ys[23] - ys[1] > STEEP;
    }

    /** How badly the land suits a plan, or a number over {@code most} once it is as bad as that. */
    private static double score(Ground g, CityGround on, double most) {
        CityShape s = on.shape().orElseThrow();
        int all = 0, wet = 0, edge = 0, found = 0;
        long sum = 0;
        int[] ys = new int[Ground.WIDTH * Ground.WIDTH];
        CityShape.Rect b = on.bounds(CitySize.CITY);
        int[] keep = CityGround.turned(s.keepX, s.keepZ, on.turn());
        if (g.wet(Math.round((float) keep[0] / STEP), Math.round((float) keep[1] / STEP))) return Double.MAX_VALUE;
        for (int i = Math.floorDiv(b.x0(), STEP) + 1; i * STEP <= b.x1(); i++)
            for (int k = Math.floorDiv(b.z0(), STEP) + 1; k * STEP <= b.z1(); k++) {
                if (on.beyond(i * STEP, k * STEP, CitySize.CITY) > 0) continue;
                if (g.wet(i, k)) wet++;
                int y = g.height(i, k);
                sum += y;
                ys[all++] = y;
            }
        if (wet * DryLand.NEW_SHARE > all) return Double.MAX_VALUE;
        java.util.Arrays.sort(ys, 0, all);
        double score = ys[all - 1 - all / ODD] - ys[all / ODD];
        if (score > Math.min(STEEP, most + FOUND)) return Double.MAX_VALUE;
        if (s.open() == CityShape.Edge.WALL) return score;
        for (int i = Math.floorDiv(b.x0() - BANK, STEP); i * STEP <= b.x1() + BANK; i++)
            for (int k = Math.floorDiv(b.z0() - BANK, STEP); k * STEP <= b.z1() + BANK; k++) {
                double out = on.beyond(i * STEP, k * STEP, CitySize.CITY);
                if (out <= STEP / 2.0 || out > BANK) continue;
                int[] p = CityGround.turned(i * STEP, k * STEP, 4 - on.turn());
                if (s.edgeTowards(p[0], p[1]) != s.open()) continue;
                edge++;
                if (s.open() == CityShape.Edge.QUAY ? g.wet(i, k) : g.height(i, k) <= sum / all - FALL) found++;
            }
        return score + (edge > 0 && found * 2 >= edge ? -FOUND : MISSED);
    }
}

package dev.primordia.core.start;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.stream.IntStream;

/**
 * Where a new world begins (docs/start-valley.md): a ledge over water with a long clear view, picked from the land as the
 * world's seed makes it. Nothing is built or carved to get it. The land is read from noise, so no chunk is loaded. Pure:
 * the game side is {@code neoforge.start}.
 *
 * <p>Two passes. The first reads one column in every {@link #STEP} blocks round 0, 0 and scores every ledge looking in
 * {@link #WAYS} directions. The second reads the best few closely and finds each spot to the block.
 */
public final class StartValley {
    private StartValley() {}

    /** The land by the world's noise. Called from several threads at once. */
    public interface Land {
        /** The first height above the ground, under any water, to within a block or two. */
        int ground(int x, int z);

        /** The same to within ten or so, read far faster: for the first look over the whole land. */
        default int rough(int x, int z) {
            return ground(x, z);
        }

        /** The same to the block, however long it takes: for the spots that are kept. */
        default int exact(int x, int z) {
            return ground(x, z);
        }

        /** Whether open water stands at least this deep here, up to the sea's height: a cave mouth or a dry pit is low ground too. As slow as {@link #exact}. */
        default boolean wet(int x, int z, int deep) {
            return ground(x, z) <= seaLevel() - deep;
        }

        /** The first height above still water. */
        int seaLevel();

        /** Whether somebody may start here: dry land, not a shore, a river or a sea. */
        boolean land(int x, int z);

        /** Whether that land is green and open: grass for a Nest, no snow, no sand, no thick forest. Looked for first. */
        default boolean green(int x, int z) {
            return land(x, z);
        }

        /** Whether nothing else, such as a village, is due to stand here. */
        default boolean free(int x, int z) {
            return true;
        }

        /** Whether water here lies open and not under ice. */
        boolean thawed(int x, int z);
    }

    /**
     * A place to begin. Every height is the first free block above the ground.
     *
     * @param yaw   the way the start looks, as the game counts it: 0 south, 90 west, 180 north, 270 east
     * @param water the middle of the view: open water, its height the first above the bed
     * @param nest  level ground on the shore for the first Nest, by water deep enough to begin in
     * @param beach a low bank between the water and the bones, where the first herd drinks
     * @param site  the flattest open ground in view beyond the water's edge, where the bones stand
     * @param path  the way down from the start to the nest, a spot every few blocks
     */
    public record Found(Spot start, float yaw, Spot water, Spot nest, Spot beach, Spot site, List<Spot> path, double score) {
        public Found {
            path = List.copyOf(path);
        }
    }

    public record Spot(int x, int y, int z) {
        public double distance(Spot o) {
            return Math.hypot(x - o.x, z - o.z);
        }
    }

    /** How far out from 0, 0 a start is looked for, and how coarsely. */
    public static final int REACH = 640, STEP = 16;
    /** Directions a ledge is scored in. */
    public static final int WAYS = 16;
    /** How far the view counts: a little less than what the game draws at 12 chunks. */
    public static final int VIEW = 176;
    /** The ledge stands this far above the water. */
    public static final int LOW = 13, HIGH = 48;
    /** The water lies this far from the ledge. */
    public static final int NEAR = 40, FAR = 112;
    /** The water in the middle of the view is at least this deep, with water this far on every side. */
    public static final int DEEP = 5, ROOM = 4;
    /** How far from the ledge the bones may stand. */
    public static final int SITE_NEAR = 60, SITE_FAR = 150;
    /** How far the bones reach from their middle. */
    public static final int SITE_HALF = 16;
    /** The first Nest stands within this many blocks of water this deep, so that somebody can begin in the sea there. */
    public static final int NEST_WATER = 9, NEST_DEEP = 3;
    /** The way down is walked in steps of this many blocks, climbing or dropping this much at most in each. */
    static final int PACE = 4, CLIMB = 5;
    /** The way down is at most this long, a steep block counting for more: half a minute on foot. */
    static final int WALK = 170;
    /** Ledges read closely at a time, how many times before giving up, and how far apart they are. */
    static final int CLOSE = 8, ROUNDS = 6, APART = 48;
    /** Height of the eyes. */
    static final double EYE = 1.6;

    private record Rough(int i, int j, int way, double score) {}

    /** The best start near 0, 0; empty when no ledge there looks over water. */
    public static Optional<Found> find(Land land) {
        Grid g = new Grid(land);
        List<Rough> all = IntStream.range(g.margin, g.size - g.margin).parallel().boxed().flatMap(i -> {
            List<Rough> row = new ArrayList<>();
            for (int j = g.margin; j < g.size - g.margin; j++) {
                Rough best = null;
                for (int w = 0; w < WAYS; w++) {
                    double s = rough(g, i, j, w);
                    if (s > 0 && (best == null || s > best.score)) best = new Rough(i, j, w, s);
                }
                if (best != null) row.add(best);
            }
            return row.stream();
        }).sorted(Comparator.comparingDouble((Rough r) -> -r.score).thenComparingInt(Rough::i).thenComparingInt(Rough::j)).toList();

        // Green land first; any dry land if there is none.
        Optional<Found> green = best(land, g, all, land::green);
        return green.isPresent() ? green : best(land, g, all, land::land);
    }

    private interface Where {
        boolean ok(int x, int z);
    }

    private static Optional<Found> best(Land land, Grid g, List<Rough> all, Where where) {
        List<Rough> apart = new ArrayList<>();
        for (Rough r : all) {
            if (apart.size() == CLOSE * ROUNDS) break;
            if (apart.stream().allMatch(o -> Math.hypot(o.i - r.i, o.j - r.j) * STEP >= APART) && where.ok(g.at(r.i), g.at(r.j))) apart.add(r);
        }
        for (int from = 0; from < apart.size(); from += CLOSE) {
            List<Found> found = new ArrayList<>(apart.subList(from, Math.min(apart.size(), from + CLOSE)).parallelStream()
                    .map(r -> closer(land, g.at(r.i), g.at(r.j), r.way, where)).flatMap(Optional::stream).toList());
            found.sort(Comparator.comparingDouble((Found f) -> -f.score()).thenComparingInt(f -> f.start().x()).thenComparingInt(f -> f.start().z()));
            for (Found f : found) {
                Optional<Found> whole = down(land, f).flatMap(w -> kept(land, w));
                if (whole.isPresent()) return whole;
            }
        }
        return Optional.empty();
    }

    /** The same with every spot to the block, if they are what they seemed. */
    private static Optional<Found> kept(Land land, Found f) {
        int sea = land.seaLevel();
        Found e = new Found(exact(land, f.start), f.yaw, exact(land, f.water), exact(land, f.nest), exact(land, f.beach), exact(land, f.site), f.path, f.score);
        return e.start.y >= sea + LOW - 3 && e.water.y <= sea - DEEP && land.wet(e.water.x, e.water.z, DEEP) && e.nest.y >= sea && e.nest.y <= sea + 3
                && e.beach.y >= sea && e.beach.y <= sea + 3 && e.site.y > sea ? Optional.of(e) : Optional.empty();
    }

    private static Spot exact(Land land, Spot s) {
        return new Spot(s.x, land.exact(s.x, s.z), s.z);
    }

    /** One column in {@link #STEP}, wide enough that every ledge has its whole view. */
    private static final class Grid {
        final int margin = VIEW / STEP + 1, half = REACH / STEP + margin, size = half * 2 + 1, sea;
        final int[][] h;

        Grid(Land land) {
            sea = land.seaLevel();
            h = new int[size][size];
            IntStream.range(0, size * size).parallel().forEach(n -> h[n / size][n % size] = land.rough(at(n / size), at(n % size)));
        }

        int at(int i) {
            return (i - half) * STEP;
        }

        /** The height at a place {@code far} blocks out from a column. */
        int out(int i, int j, double angle, double far) {
            return h[(int) Math.round(i + StrictMath.cos(angle) * far / STEP)][(int) Math.round(j + StrictMath.sin(angle) * far / STEP)];
        }
    }

    static double angle(int way) {
        return Math.PI * 2 * way / WAYS;
    }

    /** How good a ledge looks from the coarse land; 0 if it is none. */
    private static double rough(Grid g, int i, int j, int way) {
        int up = g.h[i][j] - g.sea;
        if (up < LOW - 4 || up > HIGH + 4) return 0;
        double a = angle(way);
        // Water across the way it looks, wide enough to swim in.
        int water = 0;
        for (int far = NEAR; far <= FAR; far += STEP)
            for (int k = -1; k <= 1; k++) if (g.out(i, j, a + k * 0.28, far) <= g.sea - 3) water++;
        if (water < 4) return 0;
        return score(g.h[i][j], g.sea, a, water / 15.0, (angle, far) -> g.out(i, j, angle, far));
    }

    private interface Out {
        int at(double angle, double far);
    }

    /**
     * The view from a place, 0 to about 1: how much of the land before it can be seen, how much of that is water, higher
     * ground to both sides and beyond, a drop at its feet, and the sunrise.
     */
    private static double score(int ground, int sea, double a, double water, Out out) {
        double eye = ground + EYE;
        int seen = 0, all = 0, beyond = 0;
        double left = 0, right = 0;
        for (int k = -3; k <= 3; k++) {
            double b = a + k * 0.2, horizon = Double.NEGATIVE_INFINITY;
            for (int far = STEP; far <= VIEW; far += STEP) {
                double top = Math.max(out.at(b, far), sea), slope = (top - eye) / far;
                all++;
                if (slope >= horizon - 0.02) seen++;
                horizon = Math.max(horizon, slope);
                if (far > FAR && top > sea + 20) beyond++;
            }
        }
        for (int far = 64; far <= 144; far += 40) {
            left += Math.max(0, out.at(a - 0.95, far) - sea);
            right += Math.max(0, out.at(a + 0.95, far) - sea);
        }
        double view = (double) seen / all;
        if (view < 0.4) return 0;
        double frame = Math.min(1, Math.min(left, right) / 3 / 26), back = Math.min(1, beyond / 14.0);
        double drop = Math.min(1, Math.max(0, ground - Math.max(sea, out.at(a, 2 * STEP))) / 14.0);
        double high = 1 - Math.min(1, Math.abs(ground - sea - 24) / 24.0);
        double sunrise = (StrictMath.cos(a) + 1) / 2; // it rises in the east, +x
        return 0.26 * view + 0.16 * Math.min(1, water * 1.4) + 0.16 * frame + 0.12 * back + 0.14 * drop + 0.08 * high + 0.08 * sunrise;
    }

    /** Finds each spot of one valley to the block; empty if the land turns one of them away. */
    private static Optional<Found> closer(Land land, int cx, int cz, int way, Where where) {
        int sea = land.seaLevel();
        double a = angle(way), ax = StrictMath.cos(a), az = StrictMath.sin(a);
        // The lip of the ledge: level enough to build a Nest on, and as far forward as it stays high.
        Spot start = null;
        double best = Double.NEGATIVE_INFINITY;
        for (int f = -12; f <= 16; f += 2) for (int s = -12; s <= 12; s += 4) {
            int x = (int) Math.round(cx + ax * f - az * s), z = (int) Math.round(cz + az * f + ax * s), y = land.ground(x, z);
            if (y - sea < LOW || y - sea > HIGH) continue;
            double high = 20 + (y - sea) * 0.2 - Math.abs(s) * 0.1; // the most it could be worth
            if (high <= best) continue;
            int lo = y, hi = y;
            for (int dx = -3; dx <= 3; dx += 3) for (int dz = -3; dz <= 3; dz += 3) {
                int h = land.ground(x + dx, z + dz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            if (hi - lo > 3) continue;
            int ahead = land.ground((int) Math.round(x + ax * 10), (int) Math.round(z + az * 10));
            double v = high - 20 + Math.min(10, y - ahead) * 2 - (hi - lo) * 3;
            if (v > best && lip(land, x, y, z, a) && where.ok(x, z) && land.free(x, z)) {
                best = v;
                start = new Spot(x, y, z);
            }
        }
        if (start == null) return Optional.empty();
        Spot at = start;

        // Deep water in front of it, the nearest to the middle of the view.
        Spot middle = null;
        int wet = 0;
        best = Double.NEGATIVE_INFINITY;
        for (int far = NEAR; far <= FAR; far += 6) for (int k = -4; k <= 4; k++) {
            double b = a + k * 0.09;
            int x = (int) Math.round(at.x + StrictMath.cos(b) * far), z = (int) Math.round(at.z + StrictMath.sin(b) * far), y = land.ground(x, z);
            if (y > sea - DEEP - 1 || !open(land, x, z, sea) || !seen(land, at, x, sea, z) || !land.thawed(x, z)) continue;
            wet++;
            double v = Math.min(12, sea - y) * 0.5 - Math.abs(k) - Math.abs(far - 72) * 0.05;
            if (v > best) {
                best = v;
                middle = new Spot(x, y, z);
            }
        }
        if (middle == null) return Optional.empty();
        Spot pool = middle;

        // Open ground in view for the bones: level, dry, and beside the water.
        Spot site = null;
        best = Double.NEGATIVE_INFINITY;
        for (int far = SITE_NEAR; far <= SITE_FAR; far += 10) for (int k = -7; k <= 7; k++) {
            double b = a + k * 0.1;
            int x = (int) Math.round(at.x + StrictMath.cos(b) * far), z = (int) Math.round(at.z + StrictMath.sin(b) * far), y = land.ground(x, z);
            if (y <= sea || y > sea + 24) continue;
            double v = -Math.abs(Math.abs(k) - 3) * 0.7 - Math.abs(far - 105) * 0.05 - Math.hypot(x - pool.x, z - pool.z) * 0.03 - Math.max(0, y - sea - 8) * 0.4;
            if (v <= best) continue;
            int lo = y, hi = y;
            for (int dx = -SITE_HALF; dx <= SITE_HALF; dx += SITE_HALF) for (int dz = -SITE_HALF; dz <= SITE_HALF; dz += SITE_HALF) {
                int h = land.ground(x + dx, z + dz);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            v -= (hi - lo) * 0.8;
            if (v <= best || lo < sea - 1 || hi - lo > 14 || !seen(land, at, x, y + 8, z)) continue;
            if (land.land(x, z) && land.free(x, z)) {
                best = v;
                site = new Spot(x, y, z);
            }
        }
        if (site == null) return Optional.empty();

        Optional<Spot> beach = beach(land, pool, site, sea);
        if (beach.isEmpty()) return Optional.empty();
        double view = score(at.y, sea, a, 0.6, (angle, far) -> land.ground((int) Math.round(at.x + StrictMath.cos(angle) * far), (int) Math.round(at.z + StrictMath.sin(angle) * far)));
        if (view == 0) return Optional.empty();
        // It looks between the water and the bones, so both are in the first view.
        double toWater = StrictMath.atan2(-(pool.x - at.x), pool.z - at.z), toBones = StrictMath.atan2(-(site.x - at.x), site.z - at.z);
        double turn = StrictMath.IEEEremainder(toBones - toWater, Math.PI * 2);
        float yaw = (float) Math.toDegrees(StrictMath.IEEEremainder(toWater + turn / 2, Math.PI * 2));
        return Optional.of(new Found(at, yaw, pool, at, beach.get(), site, List.of(), view * 0.8 + 0.2 * Math.min(1, wet / 20.0)));
    }

    private record Step(int i, int j, double cost, double guess) {}

    /**
     * The way down from the start, to the first place on the shore that will do for a Nest: level, beside deep enough
     * water, and with the bones in view if one such can be walked to. It keeps to dry ground. Empty if there is none.
     */
    private static Optional<Found> down(Land land, Found f) {
        int sea = land.seaLevel(), half = 40, size = half * 2 + 1; // 160 blocks each way
        int[] h = new int[size * size], from = new int[size * size];
        double[] cost = new double[size * size];
        Arrays.fill(h, Integer.MIN_VALUE);
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        PriorityQueue<Step> next = new PriorityQueue<>(Comparator.comparingDouble(Step::guess).thenComparingInt(Step::i).thenComparingInt(Step::j));
        int middle = half * size + half, blind = -1;
        cost[middle] = 0;
        h[middle] = f.start.y;
        from[middle] = -1;
        next.add(new Step(half, half, 0, 0));
        while (!next.isEmpty()) {
            Step s = next.poll();
            int n = s.i * size + s.j, x = f.start.x + (s.i - half) * PACE, z = f.start.z + (s.j - half) * PACE;
            if (s.cost > cost[n]) continue;
            Spot here = new Spot(x, h[n], z);
            if (level(land, f, here, sea)) { // the cheap look first, the water's last
                boolean bones = seen(land, here, f.site.x, f.site.y + 12, f.site.z);
                if ((bones || blind < 0) && watered(land, here, sea)) {
                    if (bones) return Optional.of(led(f, n, from, h, size, half));
                    blind = n;
                }
            }
            for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
                int i = s.i + di, j = s.j + dj, m = i * size + j;
                if ((di == 0 && dj == 0) || i < 0 || j < 0 || i >= size || j >= size) continue;
                if (h[m] == Integer.MIN_VALUE) h[m] = land.ground(f.start.x + (i - half) * PACE, f.start.z + (j - half) * PACE);
                int climb = Math.abs(h[m] - h[n]);
                if (h[m] < sea || climb > CLIMB) continue;
                double c = s.cost + PACE * Math.hypot(di, dj) * (1 + climb * climb * 0.12);
                if (c >= cost[m] || c > WALK) continue;
                cost[m] = c;
                from[m] = n;
                next.add(new Step(i, j, c, c));
            }
        }
        return blind < 0 ? Optional.empty() : Optional.of(led(f, blind, from, h, size, half)); // a good shore, though the bones don't show from it
    }

    /** The valley with the way walked to one column of {@link #down}'s, its Nest spot there. */
    private static Found led(Found f, int to, int[] from, int[] h, int size, int half) {
        List<Spot> path = new ArrayList<>();
        for (int k = to; k >= 0; k = from[k]) path.add(new Spot(f.start.x + (k / size - half) * PACE, h[k], f.start.z + (k % size - half) * PACE));
        Collections.reverse(path);
        return new Found(f.start, f.yaw, f.water, path.get(path.size() - 1), f.beach, f.site, path, f.score);
    }

    /** Whether a Nest does well here: see {@link #down}. */
    private static boolean level(Land land, Found f, Spot at, int sea) {
        if (at.y > sea + 2 || at.distance(f.start) < 24 || at.distance(f.site) < SITE_HALF + 12) return false;
        for (int dx = -3; dx <= 3; dx += 3) for (int dz = -3; dz <= 3; dz += 3)
            if (Math.abs(land.ground(at.x + dx, at.z + dz) - at.y) > 2) return false;
        return true;
    }

    /** Whether water deep enough to begin in lies a few steps from a spot. */
    private static boolean watered(Land land, Spot at, int sea) {
        boolean deep = false;
        for (int k = 0; k < 8 && !deep; k++) {
            int x = (int) Math.round(at.x + StrictMath.cos(angle(k * 2)) * NEST_WATER), z = (int) Math.round(at.z + StrictMath.sin(angle(k * 2)) * NEST_WATER);
            deep = land.ground(x, z) <= sea - NEST_DEEP - 1 && land.thawed(x, z) && pool(land, x, z);
        }
        return deep;
    }

    /** Whether nothing close by stands in the way of the view: no bank higher than the feet, from one side to the other. */
    private static boolean lip(Land land, int x, int y, int z, double a) {
        for (int k = -2; k <= 2; k++) for (int far = 3; far <= 9; far += 3)
            if (land.ground((int) Math.round(x + StrictMath.cos(a + k * 0.45) * far), (int) Math.round(z + StrictMath.sin(a + k * 0.45) * far)) > y + (far < 9 ? 0 : 1)) return false;
        return true;
    }

    /** Whether real water lies here and a little way round, enough to begin in. */
    private static boolean pool(Land land, int x, int z) {
        for (int[] d : new int[][]{{0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}}) if (!land.wet(x + d[0], z + d[1], NEST_DEEP)) return false;
        return true;
    }

    private static boolean open(Land land, int x, int z, int sea) {
        for (int dx = -ROOM; dx <= ROOM; dx += ROOM) for (int dz = -ROOM; dz <= ROOM; dz += ROOM)
            if (land.ground(x + dx, z + dz) > sea - 2) return false;
        return true;
    }

    /** Whether a height at a place shows from the start, over the ground between. */
    static boolean seen(Land land, Spot from, int x, int y, int z) {
        double far = Math.hypot(x - from.x, z - from.z), eye = from.y + EYE;
        for (double d = 3; d < far - 4; d += d < 12 ? 3 : 8) {
            double t = d / far;
            if (land.ground((int) Math.round(from.x + (x - from.x) * t), (int) Math.round(from.z + (z - from.z) * t)) > eye + (y - eye) * t + 0.5) return false;
        }
        return true;
    }

    /** The first low bank on the way from the landing to the bones, or to either side of that way. */
    private static Optional<Spot> beach(Land land, Spot pool, Spot site, int sea) {
        double way = StrictMath.atan2(site.z - pool.z, site.x - pool.x);
        for (int k = 0; k <= 12; k++) {
            double b = way + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * 0.25;
            for (int d = 3; d <= 90; d++) {
                int x = (int) Math.round(pool.x + StrictMath.cos(b) * d), z = (int) Math.round(pool.z + StrictMath.sin(b) * d), y = land.ground(x, z);
                if (y < sea) continue;
                int in = land.ground((int) Math.round(x + StrictMath.cos(b) * 3), (int) Math.round(z + StrictMath.sin(b) * 3));
                if (y <= sea + 1 && in >= sea && in <= sea + 4) return Optional.of(new Spot(x, y, z));
                break; // a steep bank: try beside it
            }
        }
        return Optional.empty();
    }
}

package dev.primordia.core.contest;

import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.contest.RaceRules.Medium;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * The course of a race in one colosseum (docs/championships.md): {@link RaceRules#GATES} gates round the sand, in the air, in the water or on the
 * ground, and a way from each to the next that leads past whatever stands there. All as {@link ColosseumPlan} counts it. The same plan and seed give the same one.
 */
public final class RaceCourse {
    /** Blocks once round, about: for races that nobody sees. */
    public static final double ROUND = 160;
    /** Blocks from the middle that the gates hang at, along x and along z. */
    private static final double WIDE = 28, DEEP = 22;
    /** How high over the ground one in the air hangs, and one in the water. */
    public static final int LOW = 6, HIGH = 14;
    private static final int SHALLOW = 3, DEEPEST = 8;
    /** The highest a way leads over the ground at the gates, and the least room a gate has on all sides. */
    private static final int OVER = 18, ROOM = 2;

    private final ColosseumPlan plan;
    public final Medium in;
    private final double[][] gates = new double[RaceRules.GATES][];
    private final Map<Medium, Way> ways = new EnumMap<>(Medium.class);

    public RaceCourse(ColosseumPlan plan, Medium in, long seed) {
        this.plan = plan;
        this.in = in;
        Random random = new Random(seed);
        for (int i = 0; i < gates.length; i++) gates[i] = hang((i + .5) / gates.length, random);
    }

    private static double[] round(double share) { return new double[] {Math.cos(2 * Math.PI * share) * WIDE, Math.sin(2 * Math.PI * share) * DEEP}; }

    /** A gate near here where there is room for it. */
    private double[] hang(double share, Random random) {
        double[] at = round(share);
        int[] spot = plan.near((int) Math.floor(at[0]), (int) Math.floor(at[1]));
        if (in == Medium.GROUND) return new double[] {spot[0] + .5, plan.floor(spot[0], spot[1]) + 1.5, spot[1] + .5};
        List<Integer> heights = new ArrayList<>();
        for (int h = in == Medium.AIR ? LOW : SHALLOW; h <= (in == Medium.AIR ? HIGH : DEEPEST); h++) heights.add(h);
        Collections.shuffle(heights, random);
        for (int room = ROOM; room >= 0; room--) for (int far = 0; far <= 8; far++) for (int a = -far; a <= far; a++) for (int b = -far; b <= far; b++) {
            if (Math.max(Math.abs(a), Math.abs(b)) != far || !plan.open(spot[0] + a, spot[1] + b) || !ColosseumPlan.onSand(spot[0] + a, spot[1] + b, 3)) continue;
            for (int h : heights) {
                int y = plan.floor(spot[0] + a, spot[1] + b) + h;
                if (roomy(spot[0] + a, y, spot[1] + b, room)) return new double[] {spot[0] + a + .5, y + .5, spot[1] + b + .5};
            }
        }
        throw new IllegalStateException("no room for a gate by " + spot[0] + ", " + spot[1]);
    }

    private boolean roomy(int x, int y, int z, int room) {
        for (int a = -room; a <= room; a++) for (int b = -room; b <= room; b++) for (int c = -room; c <= room; c++) if (!plan.through(x + a, y + c, z + b)) return false;
        return in != Medium.WATER || y + room < 11;
    }

    /** The middle of a gate: x, y and z. */
    public double[] gate(int i) { return gates[i].clone(); }

    /** Where racer {@code i} of {@code n} begins, half a leg before the first gate: x, y, z and yaw in degrees. */
    public double[] start(int i, int n) {
        double[] line = round(0);
        int off = (int) Math.round((i - (n - 1) / 2.0) * 4);
        int[] at = plan.near((int) Math.floor(line[0] + off), (int) Math.floor(line[1]));
        return new double[] {at[0] + .5, plan.floor(at[0], at[1]), at[1] + .5, Math.toDegrees(Math.atan2(-(gates[0][0] - at[0]), gates[0][2] - at[1]))};
    }

    // ---- the way round --------------------------------------------------------------------------------------------------

    /** A line once round that goes through every gate (or under it, on the ground), from the start and back to the last one. */
    public final class Way {
        private final List<double[]> points = new ArrayList<>();
        private final double[] upTo;
        /** Blocks from the start to each gate, and once round from the first gate to itself. */
        private final double[] gateAt = new double[RaceRules.GATES];
        public final double round;
        private final boolean ground;

        private Way(Medium by) {
            ground = by == Medium.GROUND;
            double[] from = round(0);
            int[] at = plan.near((int) Math.floor(from[0]), (int) Math.floor(from[1]));
            double[] start = {at[0] + .5, plan.floor(at[0], at[1]), at[1] + .5};
            points.add(start);
            int[] ends = new int[RaceRules.GATES + 1];
            for (int g = 0; g <= RaceRules.GATES; g++) {
                List<double[]> leg = leg(points.getLast(), feet(g % RaceRules.GATES));
                points.addAll(leg.subList(1, leg.size()));
                ends[g] = points.size() - 1;
            }
            upTo = new double[points.size()];
            for (int i = 1; i < upTo.length; i++) upTo[i] = upTo[i - 1] + off(points.get(i - 1), points.get(i));
            for (int g = 0; g < RaceRules.GATES; g++) gateAt[g] = upTo[ends[g]];
            round = upTo[ends[RaceRules.GATES]] - gateAt[0];
        }

        /** Where a body's feet are in a gate. */
        private double[] feet(int g) {
            return ground ? new double[] {gates[g][0], plan.floor((int) Math.floor(gates[g][0]), (int) Math.floor(gates[g][2])), gates[g][2]} : new double[] {gates[g][0], gates[g][1] - .5, gates[g][2]};
        }

        /** Blocks from the start at which a racer is at the {@code n}th gate they pass, from 0. */
        public double to(int n) { return gateAt[n % RaceRules.GATES] + n / RaceRules.GATES * round; }

        /** Where somebody is who has gone so far: x, y and z of their feet. */
        public double[] at(double far) {
            double end = gateAt[0] + round;
            if (far > end) far = gateAt[0] + (far - gateAt[0]) % round;
            int i = Arrays.binarySearch(upTo, Math.max(0, far));
            if (i < 0) i = -i - 2;
            i = Math.min(i, points.size() - 2);
            double[] a = points.get(i), b = points.get(i + 1);
            double k = RaceRules.clamp((far - upTo[i]) / Math.max(1e-9, upTo[i + 1] - upTo[i]), 0, 1);
            double[] out = {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
            if (ground) out[1] = plan.floor((int) Math.floor(out[0]), (int) Math.floor(out[2]));
            return out;
        }
    }

    /** The way of those who go like this on this course: along its gates, or on the ground under them. */
    public Way way(Medium by) { return ways.computeIfAbsent(by, Way::new); }

    private static double off(double[] a, double[] b) { return Math.hypot(Math.hypot(a[0] - b[0], a[2] - b[2]), a[1] - b[1]); }

    private record Cell(int x, int y, int z) {
        static Cell of(double[] at) { return new Cell((int) Math.floor(at[0]), (int) Math.floor(at[1] + 1e-6), (int) Math.floor(at[2])); }

        double[] feet() { return new double[] {x + .5, y, z + .5}; }
    }

    private boolean free(Cell c, boolean ground) {
        if (ground) return plan.open(c.x, c.z) && c.y == plan.floor(c.x, c.z);
        return ColosseumPlan.onSand(c.x, c.z, 1.5) && c.y >= plan.floor(c.x, c.z) && c.y <= (in == Medium.WATER ? 10 : OVER) && plan.through(c.x, c.y, c.z) && plan.through(c.x, c.y + 1, c.z);
    }

    private boolean free(int x, int y, int z, boolean ground) { return free(new Cell(x, ground ? plan.floor(x, z) : y, z), ground); }

    /** Whether nothing is in the way straight from one spot to the other, a little to either side too. */
    private boolean straight(double[] a, double[] b, boolean ground) {
        double far = off(a, b), dx = (b[0] - a[0]) / Math.max(1e-9, far), dz = (b[2] - a[2]) / Math.max(1e-9, far);
        int was = Integer.MIN_VALUE;
        for (double d = 0; d <= far; d += .25) {
            double y = a[1] + (b[1] - a[1]) * d / Math.max(1e-9, far);
            for (double side = -.6; side <= .6; side += .6) {
                int x = (int) Math.floor(a[0] + dx * d - dz * side), z = (int) Math.floor(a[2] + dz * d + dx * side);
                if (!free(x, (int) Math.floor(y + 1e-6), z, ground)) return false;
                if (ground && side == 0) {
                    int floor = plan.floor(x, z);
                    if (was != Integer.MIN_VALUE && Math.abs(floor - was) > 1) return false;
                    was = floor;
                }
            }
        }
        return true;
    }

    /** From one spot to the next: straight if that can be, else the shortest way round, with its corners cut. */
    private List<double[]> leg(double[] from, double[] to) {
        boolean ground = in == Medium.GROUND || from[1] == plan.floor((int) Math.floor(from[0]), (int) Math.floor(from[2])) && to[1] == plan.floor((int) Math.floor(to[0]), (int) Math.floor(to[2]));
        if (straight(from, to, ground)) return List.of(from, to);
        Cell start = Cell.of(from), end = Cell.of(to);
        Map<Cell, Double> cost = new HashMap<>();
        Map<Cell, Cell> by = new HashMap<>();
        record Open(Cell c, double least) {}
        PriorityQueue<Open> open = new PriorityQueue<>(java.util.Comparator.comparingDouble(Open::least));
        cost.put(start, 0.0);
        open.add(new Open(start, 0));
        while (!open.isEmpty()) {
            Cell c = open.poll().c;
            if (c.equals(end)) break;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int h = ground ? 0 : -1; h <= (ground ? 0 : 1); h++) {
                if (a == 0 && b == 0 && h == 0) continue;
                Cell n = new Cell(c.x + a, ground ? plan.floor(c.x + a, c.z + b) : c.y + h, c.z + b);
                if (!free(n, ground) || ground && Math.abs(n.y - c.y) > 1 || a != 0 && b != 0 && (!free(c.x + a, n.y, c.z, ground) || !free(c.x, n.y, c.z + b, ground))) continue;
                if (h != 0 && (a != 0 || b != 0) && (!free(c.x, n.y, c.z, false) || !free(n.x, c.y, n.z, false) || !free(c.x + a, c.y, c.z, false) || !free(c.x, c.y, c.z + b, false))) continue;
                double step = Math.sqrt(a * a + b * b + h * h);
                for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!free(n.x + s[0], n.y, n.z + s[1], ground)) step += .6; // not along a wall if there is room
                double so = cost.get(c) + step;
                if (so >= cost.getOrDefault(n, Double.MAX_VALUE)) continue;
                cost.put(n, so);
                by.put(n, c);
                open.add(new Open(n, so + off(n.feet(), end.feet())));
            }
        }
        if (!by.containsKey(end)) throw new IllegalStateException("no way from " + start + " to " + end);
        List<double[]> all = new ArrayList<>();
        for (Cell c = end; c != null; c = by.get(c)) all.add(c.feet());
        Collections.reverse(all);
        all.set(0, from);
        all.set(all.size() - 1, to);
        List<double[]> out = new ArrayList<>(List.of(from));
        for (int i = 0; i < all.size() - 1; ) {
            int j = all.size() - 1;
            while (j > i + 1 && !straight(all.get(i), all.get(j), ground)) j--;
            out.add(all.get(j));
            i = j;
        }
        return out;
    }
}

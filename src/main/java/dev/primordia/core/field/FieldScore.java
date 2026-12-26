package dev.primordia.core.field;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Judges whether a battlefield is fit to fight on, from its plan alone, for every size and every pair of sides armies
 * may come from. As with planets ({@code PlanetScore}), a plan with a fault is thrown back and tried again.
 *
 * @param faults what is wrong with it, empty if nothing is
 * @param steep  the share of the largest field nobody can walk on: more than a block up from its neighbour
 * @param tilt   the greatest difference in mean height between two zones that face each other
 */
public record FieldScore(List<String> faults, double steep, double tilt) {
    private static final int HALF = FieldSize.LARGE.half(), SIDE = HALF * 2 + 1;

    public static FieldScore of(FieldPlan p) {
        int[] ground = new int[SIDE * SIDE];
        for (int z = -HALF; z <= HALF; z++) for (int x = -HALF; x <= HALF; x++) ground[(z + HALF) * SIDE + x + HALF] = p.ground(x, z);
        List<String> faults = new ArrayList<>();
        int steep = 0, land = 0;
        for (int z = -HALF; z < HALF; z++) for (int x = -HALF; x < HALF; x++) {
            int y = at(ground, x, z);
            if (y < FieldPlan.WATER) continue;
            land++;
            if (step(at(ground, x + 1, z), y) || step(at(ground, x, z + 1), y)) steep++;
        }
        double share = steep / (double) Math.max(1, land), tilt = 0;
        if (share > 0.03) faults.add("steep");
        for (FieldSize size : FieldSize.values()) {
            for (FieldSide side : FieldSide.values()) {
                if (!p.open(side)) continue;
                double[] here = zone(ground, side, size), there = zone(ground, side.across(), size);
                if (here[1] > 0) faults.add("wet zone " + side + " " + size);
                if (here[2] > 0.02) faults.add("rough zone " + side + " " + size);
                tilt = Math.max(tilt, Math.abs(here[0] - there[0]));
                double room = room(p, ground, side, size), theirs = room(p, ground, side.across(), size);
                if (room < 0.72) faults.add("cramped zone " + side + " " + size);
                if (side.ordinal() < 2 && Math.abs(room - theirs) > 0.15) faults.add("uneven room " + side + " " + size);
                if (!sees(p, ground, side, size)) faults.add("middle hidden from " + side + " " + size);
                if (side.ordinal() < 2 && !crosses(ground, side, size)) faults.add("no way over " + side + " " + size);
            }
        }
        if (tilt > 3) faults.add("tilted");
        return new FieldScore(List.copyOf(faults), share, tilt);
    }

    /** Whether nobody can walk from one height to the other. Ground under water is as high as the water: they wade or swim. */
    private static boolean step(int a, int b) {
        return Math.abs(Math.max(a, FieldPlan.WATER) - Math.max(b, FieldPlan.WATER)) > 1;
    }

    private static int at(int[] ground, int x, int z) {
        return ground[(z + HALF) * SIDE + x + HALF];
    }

    /** A zone's mean height, its wet spots, and the share of it nobody can step along. */
    private static double[] zone(int[] ground, FieldSide s, FieldSize size) {
        double sum = 0;
        int wet = 0, rough = 0, n = 0;
        for (int out = size.between / 2; out < size.between / 2 + FieldSize.ZONE_DEEP; out++) for (int side = -FieldSize.ZONE_HALF; side <= FieldSize.ZONE_HALF; side++) {
            int x = s.x * out + s.z * side, z = s.z * out + s.x * side, y = at(ground, x, z);
            sum += y;
            n++;
            if (y < FieldPlan.WATER) wet++;
            if (step(at(ground, x + 1, z), y) || step(at(ground, x, z + 1), y)) rough++;
        }
        return new double[]{sum / n, wet, rough / (double) n};
    }

    /** The share of the ground in and round a zone, and before it, that is open and dry: room to form up, turn and move out. */
    private static double room(FieldPlan p, int[] ground, FieldSide s, FieldSize size) {
        int open = 0, n = 0, front = size.between / 2;
        for (int out = front - 24; out < front + FieldSize.ZONE_DEEP; out += 2) for (int side = -FieldSize.ZONE_HALF - 16; side <= FieldSize.ZONE_HALF + 16; side += 2) {
            int x = s.x * out + s.z * side, z = s.z * out + s.x * side;
            n++;
            if (at(ground, x, z) >= FieldPlan.WATER && !p.wooded(x, z)) open++;
        }
        return open / (double) n;
    }

    /** Whether what lies in the middle can be seen, over the ground, from somewhere along a zone's front. */
    private static boolean sees(FieldPlan p, int[] ground, FieldSide s, FieldSize size) {
        FieldPlan.Feature f = p.features().getFirst();
        int front = size.between / 2;
        for (int side = -24; side <= 24; side += 12) {
            int x = s.x * front + s.z * side, z = s.z * front + s.x * side;
            double eye = at(ground, x, z) + 2.6;
            switch (f.kind()) {
                case RIVER, MARSH -> { // some of its water
                    for (int i = -40; i <= 40; i += 4) for (int j = -40; j <= 40; j += 4) if (at(ground, i, j) < FieldPlan.WATER && clear(ground, x, eye, z, i, FieldPlan.WATER + 1, j)) return true;
                }
                case SEA -> {
                    return true; // the hill over the shore is what is raced for, and it stands above everything
                }
                default -> {
                    double top = at(ground, f.x(), f.z()) + (f.kind() == FieldPlan.Kind.HILL ? 4 : 5); // a hill by its brow, stones and walls by their tops
                    if (f.kind() == FieldPlan.Kind.RIDGE || clear(ground, x, eye, z, f.x(), top, f.z())) return true; // a ridge crosses the whole view
                }
            }
        }
        return false;
    }

    private static boolean clear(int[] ground, double x, double y, double z, double tx, double ty, double tz) {
        int n = (int) Math.ceil(Math.hypot(tx - x, tz - z));
        for (int i = 1; i < n; i++) {
            double t = i / (double) n;
            if (at(ground, (int) Math.floor(x + (tx - x) * t), (int) Math.floor(z + (tz - z) * t)) + 1 > y + (ty - y) * t) return false;
        }
        return true;
    }

    /** Whether troops can walk, through water no deeper than one block and a block up or down at a time, from one zone to the one across, inside the field. */
    private static boolean crosses(int[] ground, FieldSide s, FieldSize size) {
        int half = size.half(), from = size.between / 2;
        boolean[] seen = new boolean[SIDE * SIDE];
        ArrayDeque<int[]> next = new ArrayDeque<>();
        next.add(new int[]{s.x * from, s.z * from});
        while (!next.isEmpty()) {
            int[] c = next.poll();
            if (c[0] * s.x + c[1] * s.z <= -from) return true;
            for (FieldSide d : FieldSide.values()) {
                int x = c[0] + d.x, z = c[1] + d.z, i = (z + HALF) * SIDE + x + HALF;
                if (Math.abs(x) >= half || Math.abs(z) >= half || seen[i] || ground[i] < FieldPlan.WATER - 1 || step(ground[i], at(ground, c[0], c[1]))) continue;
                seen[i] = true;
                next.add(new int[]{x, z});
            }
        }
        return false;
    }
}

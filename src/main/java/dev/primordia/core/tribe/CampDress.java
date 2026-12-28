package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How a player's camp looks after itself: which ground is worn, and where its torches, seats, racks, gate and fence
 * stand. Worked out from what the tribe has (its fire, its huts, how many it is) and nothing else, so the same camp
 * always gets the same plan and only grows with the tribe. Pure; {@code neoforge.tribe.CampLand} puts it in the world,
 * a little at a time, and never over anything a player built.
 *
 * <p>Coordinates are blocks from the Totem. The camp has a front, one of the four ways: the gate stands there, the fence
 * runs to both sides of it, and the ground behind stays open.
 */
public final class CampDress {
    private CampDress() {}

    /** A thing of the camp. {@code tall} ones need a free block over them. */
    public enum Kind {
        TORCH, SEAT, HIDE_RACK, FOOD_RACK, BASKET, WOOD_PILE, BONE_PILE, FENCE, GATE, DRUM, SPEARS, DUMMY, STUMP
    }

    /** The four ways a thing or the camp's front can look: north, east, south, west, as quarter turns. */
    public static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /** @param way the way its front looks, a quarter turn count; @param look which of its shapes (a fence's last two are corners, their outer sides {@code way} and the next way on) */
    public record Thing(Kind kind, int x, int z, int way, int look) {}

    /** A hut's outer blocks, and the block before its doorway. */
    public record Hut(int x0, int z0, int x1, int z1, int doorX, int doorZ, boolean larder) {
        boolean near(int x, int z, int by) { return x >= x0 - by && x <= x1 + by && z >= z0 - by && z <= z1 + by; }
    }

    /** @param front the way the nearest rival lies, a quarter turn count */
    public record Site(int fireX, int fireZ, int front, List<Hut> huts, int members, long seed) {}

    public record Cell(int x, int z) {}

    /** @param wear every worn block, 1 (scuffed) to 3 (bare), from the fire outward; @param radius of the clearing */
    public record Plan(Map<Cell, Integer> wear, List<Thing> things, int radius, int stage) {}

    /** How far the camp has come, 0 to 3: by its huts or by its people, whichever says more. */
    public static int stage(int huts, int members) {
        if (huts >= 5 || members >= 12) return 3;
        if (huts >= 3 || members >= 8) return 2;
        return huts >= 1 || members >= 4 ? 1 : 0;
    }

    /** How high the wood pile stands, 0 (one log) to 3, for the logs in store: some, a quarter of a stack, three quarters. */
    public static int pile(int logs) { return logs <= 0 ? 0 : logs < 16 ? 1 : logs < 48 ? 2 : 3; }

    private static final int[] RADIUS = {5, 8, 11, 13};
    /** No camp clears more ground than this round its Totem. */
    public static final int MOST = 17;

    /** The way of the four that {@code dx, dz} points most. */
    public static int way(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? 1 : 3 : dz > 0 ? 2 : 0;
    }

    public static Plan plan(Site s) { return new Planner(s).plan(); }

    // ---- desire paths -------------------------------------------------------------------------------------------------

    /**
     * What a kin's step does to the ground outside the clearing: the wear after it, given the wear now, how much of the
     * ground beside it is worn (0 to 4) and a roll of 0 to 1. New ground wears seldom and ground beside a path soon, so
     * feet that keep going the same way draw a line and feet that wander leave nothing.
     */
    public static int step(int wear, int beside, double roll) {
        double chance = switch (wear) {
            case 0 -> beside == 0 ? 0.012 : 0.05;
            case 1 -> beside == 0 ? 0.01 : 0.03;
            case 2 -> beside < 2 ? 0 : 0.012;
            default -> 0;
        };
        return roll < chance ? wear + 1 : wear;
    }

    // ---- the plan -----------------------------------------------------------------------------------------------------

    private static final class Planner {
        final Site s;
        final int stage, radius;
        final List<double[]> paths = new ArrayList<>(); // x0 z0 x1 z1 half width, how worn
        final List<Thing> things = new ArrayList<>();
        final double fx, fz;

        Planner(Site s) {
            this.s = s;
            stage = stage(s.huts.size(), s.members);
            int r = RADIUS[stage];
            for (Hut h : s.huts)
                for (int[] c : new int[][]{{h.x0, h.z0}, {h.x0, h.z1}, {h.x1, h.z0}, {h.x1, h.z1}}) r = Math.max(r, (int) Math.ceil(Math.hypot(c[0], c[1])) + 2);
            radius = Math.min(MOST, r);
            fx = s.fireX;
            fz = s.fireZ;
        }

        /** A point {@code out} blocks along the camp's front and {@code side} to its right, from the Totem. */
        double[] at(double out, double side) {
            int[] w = WAYS[s.front];
            return new double[]{w[0] * out - w[1] * side, w[1] * out + w[0] * side};
        }

        Plan plan() {
            paths.add(new double[]{0, 0, fx, fz, 1.6, 1});
            for (Hut h : s.huts) paths.add(new double[]{fx, fz, h.doorX, h.doorZ, 1.0, .95});
            double[] gate = at(radius, 0), beyond = at(radius + 7, 0);
            if (stage >= 1) paths.add(new double[]{fx, fz, gate[0], gate[1], 1.3, 1});
            if (stage >= 2) paths.add(new double[]{gate[0], gate[1], beyond[0], beyond[1], 1.1, .8});
            things();
            return new Plan(wear(), List.copyOf(things), radius, stage);
        }

        // ---- ground

        Map<Cell, Integer> wear() {
            Map<Cell, Integer> out = new LinkedHashMap<>();
            List<Cell> cells = new ArrayList<>();
            int reach = radius + 9;
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) cells.add(new Cell(x, z));
            cells.sort(Comparator.comparingDouble(c -> Math.hypot(c.x - fx, c.z - fz)));
            for (Cell c : cells) {
                int w = wear(c.x, c.z);
                if (w > 0) out.put(c, w);
            }
            return out;
        }

        int wear(int x, int z) {
            // The noise bends where every patch ends, so no edge is a circle or a straight line.
            double wobble = (noise(x, z, 3.1, 1) - .5) * 2.4 + (noise(x, z, 1.7, 2) - .5) * 1.2;
            double v = fall(Math.hypot(x - fx, z - fz) + wobble, 3.4 + stage * .5, 3.2);
            v = Math.max(v, fall(Math.hypot(x, z) + wobble, 1.8 + stage * .3, 2.4));
            for (Hut h : s.huts) {
                if (h.near(x, z, 0)) return 3;
                double dx = Math.max(0, Math.max(h.x0 - x, x - h.x1)), dz = Math.max(0, Math.max(h.z0 - z, z - h.z1));
                v = Math.max(v, .72 * fall(Math.hypot(dx, dz) + wobble * .5, .9, 1.8));
                v = Math.max(v, fall(Math.hypot(x - h.doorX, z - h.doorZ) + wobble * .6, 1.2, 1.8));
            }
            for (double[] p : paths) v = Math.max(v, p[5] * fall(off(p, x, z) + wobble * .55, p[4], 1.5));
            for (Thing t : things) if (t.kind == Kind.DUMMY) v = Math.max(v, fall(Math.hypot(x - t.x, z - t.z) + wobble * .5, 2.1, 1.6));
                else if (t.kind != Kind.FENCE && t.kind != Kind.STUMP) v = Math.max(v, .7 * fall(Math.hypot(x - t.x, z - t.z), .8, 1.4));
            return v > .74 ? 3 : v > .42 ? 2 : v > .14 ? 1 : 0;
        }

        static double fall(double d, double full, double over) { return Math.max(0, Math.min(1, 1 - (d - full) / over)); }

        /** How far a block is from a path, which winds a little on its way. */
        double off(double[] p, double x, double z) {
            double dx = p[2] - p[0], dz = p[3] - p[1], len = Math.max(.001, Math.hypot(dx, dz));
            double t = Math.max(0, Math.min(1, ((x - p[0]) * dx + (z - p[1]) * dz) / (len * len)));
            double bend = Math.sin(t * Math.PI * Math.max(1, Math.round(len / 7))) * Math.min(1.1, len * .08);
            return Math.hypot(x - (p[0] + dx * t - dz / len * bend), z - (p[1] + dz * t + dx / len * bend));
        }

        double noise(double x, double z, double cell, int salt) {
            double gx = x / cell, gz = z / cell;
            int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
            double u = gx - x0, w = gz - z0;
            u = u * u * (3 - 2 * u);
            w = w * w * (3 - 2 * w);
            int k = salt + (int) (s.seed & 0xffff) * 7;
            return (CampPlan.h(x0, k, z0, 5) * (1 - u) + CampPlan.h(x0 + 1, k, z0, 5) * u) * (1 - w) + (CampPlan.h(x0, k, z0 + 1, 5) * (1 - u) + CampPlan.h(x0 + 1, k, z0 + 1, 5) * u) * w;
        }

        // ---- things

        void things() {
            gateAndFence();
            // Round the fire: seats across from each other, never in the way to the gate, and two drums.
            double front = Math.atan2(WAYS[s.front][1], WAYS[s.front][0]);
            double[] seats = {.75, -.75, 2.35, -2.35};
            for (int i = 0; i < (stage == 0 ? 2 : 4); i++) {
                double a = front + seats[i];
                int x = (int) Math.round(fx + Math.cos(a) * 3.7), z = (int) Math.round(fz + Math.sin(a) * 3.7);
                put(Kind.SEAT, x, z, Math.abs(x - fx) > Math.abs(z - fz) ? 1 : 0, i % 2, 1.6, 1);
            }
            if (stage >= 1) for (int side = -1; side <= 1; side += 2) near(Kind.DRUM, fx + Math.cos(front + side * 1.57) * 4.6, fz + Math.sin(front + side * 1.57) * 4.6, 0, 1.8, 0);
            torches();
            for (Hut h : s.huts) if (h.larder) {
                near(Kind.BASKET, h.doorX + Math.signum(h.doorZ - mid(h.z0, h.z1)) * 2, h.doorZ + Math.signum(h.doorX - mid(h.x0, h.x1)) * 2, 0, 1.4, 0);
                near(Kind.FOOD_RACK, h.doorX * .8 - (h.doorZ - fz) * .4, h.doorZ * .8 + (h.doorX - fx) * .4, 0, 2.2, 1);
            }
            if (things.stream().noneMatch(t -> t.kind == Kind.BASKET)) near(Kind.BASKET, -WAYS[s.front][0] * 2.4 + WAYS[s.front][1] * 1.4, -WAYS[s.front][1] * 2.4 + WAYS[s.front][0] * 1.4, 0, 1.4, 0);
            double[] p = at(-radius * .35, radius * .6);
            near(Kind.WOOD_PILE, p[0], p[1], 0, 2.4, 0);
            if (stage >= 1) {
                p = at(radius * .3, -radius * .62);
                near(Kind.HIDE_RACK, p[0], p[1], 0, 2.4, 1);
            }
            if (stage >= 2) {
                p = at(radius * .62, radius * .5);
                near(Kind.DUMMY, p[0], p[1], 0, 2.6, 0);
                Thing d = last(Kind.DUMMY);
                if (d != null) near(Kind.SPEARS, d.x + 2.6, d.z + .5, 0, 2, 0);
                p = at(-radius * .78, -radius * .5);
                near(Kind.BONE_PILE, p[0], p[1], 0, 2.4, 0);
            }
            if (stage >= 3) {
                p = at(-radius * .1, -radius * .8);
                near(Kind.HIDE_RACK, p[0], p[1], 0, 2.4, 1);
                p = at(-radius * .7, radius * .2);
                near(Kind.FOOD_RACK, p[0], p[1], 0, 2.4, 1);
            }
            // Where the wood came from: stumps out past the open side.
            for (int i = 0; i < stage * 2; i++) {
                double a = front + Math.PI + (i - stage + .5) * .5 + (CampPlan.h(i, 1, 0, (int) s.seed) - .5) * .4, r = radius + 2.5 + CampPlan.h(i, 2, 0, (int) s.seed) * 3;
                near(Kind.STUMP, Math.cos(a) * r, Math.sin(a) * r, 0, 2.6, i % 4);
            }
        }

        static double mid(int a, int b) { return (a + b) / 2.0; }

        /** Two of each: at the gate, then along the way in, then by each hut's door. */
        void torches() {
            if (stage >= 2) for (int side = -1; side <= 1; side += 2) {
                double[] p = at(radius + 1, side * 5);
                near(Kind.TORCH, p[0], p[1], 0, 1.2, 0);
            }
            double fire = s.fireX * WAYS[s.front][0] + s.fireZ * WAYS[s.front][1];
            for (int side = -1; side <= 1; side += 2) {
                double[] p = stage == 0 ? at(-1, side * 3) : at(fire + (radius - fire) * .55, side * 2.8);
                near(Kind.TORCH, p[0], p[1], 0, 1.2, 0);
            }
            for (Hut h : s.huts) {
                // Beside the door, on the side nearer the fire.
                boolean alongX = h.doorZ < h.z0 || h.doorZ > h.z1;
                int step = alongX ? fx < h.doorX ? -2 : 2 : fz < h.doorZ ? -2 : 2;
                near(Kind.TORCH, h.doorX + (alongX ? step : 0), h.doorZ + (alongX ? 0 : step), 0, 1.2, 0);
            }
            if (stage >= 1) {
                double[] p = at(-3, 3);
                near(Kind.TORCH, p[0], p[1], 0, 1.2, 0);
                p = at(-3, -3);
                near(Kind.TORCH, p[0], p[1], 0, 1.2, 0);
            }
        }

        void gateAndFence() {
            if (stage < 2) return;
            int[] w = WAYS[s.front];
            // Someone walking in looks back along the front: their left post is on our right.
            for (int side = -2; side <= 2; side += 4) {
                double[] p = at(radius, side);
                put(Kind.GATE, (int) Math.round(p[0]), (int) Math.round(p[1]), s.front, side < 0 ? 1 : 0, 0, 0);
            }
            // Straight and square, as anyone builds a fence: along the front, round two corners and back along the sides.
            int wide = Math.max(6, (int) Math.round(radius * .8)), back = Math.min(radius - 1, stage >= 3 ? 9 : 4);
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 3; i < wide; i++) fence(radius, side * i, s.front, i);
                fence(radius, side * wide, side > 0 ? s.front : s.front + 3 & 3, CORNER);
                for (int i = 1; i <= back; i++) fence(radius - i, side * wide, s.front + side & 3, i + 1);
            }
        }

        /** One block of fence. {@code step} counts along it, so that what hangs on it comes at even distances. */
        void fence(int out, int side, int way, int step) {
            double[] p = at(out, side);
            put(Kind.FENCE, (int) Math.round(p[0]), (int) Math.round(p[1]), way, step == CORNER ? 4 : step % 8 == 6 ? 1 : step % 4 == 0 ? 3 : step % 2 * 2, 0, 0);
        }

        static final int CORNER = -1;

        Thing last(Kind k) { return things.isEmpty() || things.get(things.size() - 1).kind != k ? null : things.get(things.size() - 1); }

        /** Looks for room at a spot and then round it, nearest first; {@code clear} is the way to the next thing. */
        void near(Kind k, double x, double z, int look, double clear, int wide) {
            for (int r = 0; r <= (k == Kind.TORCH ? 2 : 4); r++)
                for (int i = 0; i < Math.max(1, r * 8); i++) {
                    double a = 2 * Math.PI * i / Math.max(1, r * 8);
                    int bx = (int) Math.round(x + Math.cos(a) * r), bz = (int) Math.round(z + Math.sin(a) * r);
                    int toFire = way(fx - bx, fz - bz);
                    if (put(k, bx, bz, toFire, look, clear, wide)) return;
                }
        }

        /** Sets it down if there is room: off the paths, clear of huts and of every other thing. */
        boolean put(Kind k, int x, int z, int way, int look, double clear, int wide) {
            boolean edge = k == Kind.FENCE || k == Kind.GATE;
            for (Hut h : s.huts) if (h.near(x, z, edge ? 0 : 1 + wide)) return false;
            if (!edge) {
                if (Math.hypot(x, z) < 1.9 + wide * .6 || Math.hypot(x - fx, z - fz) < 2.9) return false;
                if (k != Kind.SEAT) for (double[] p : paths) if (off(p, x, z) < .9 + p[4] * .5 + wide * .5) return false;
                for (Hut h : s.huts) if (Math.hypot(x - h.doorX, z - h.doorZ) < 1.5) return false;
                if (k == Kind.TORCH) for (Thing t : things) if (t.kind == Kind.TORCH && Math.hypot(x - t.x, z - t.z) < 4.6) return false; // light enough there
                for (Thing t : things) if (Math.hypot(x - t.x, z - t.z) < Math.max(clear, t.kind == Kind.SEAT || t.kind == Kind.HIDE_RACK || t.kind == Kind.FOOD_RACK || t.kind == Kind.GATE ? 2.3 : 1.2)) return false;
            }
            things.add(new Thing(k, x, z, way, look));
            return true;
        }
    }
}

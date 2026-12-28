package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

import java.util.ArrayList;
import java.util.List;

/** The Shaking Mesa: a canyon floor of rock stacks, with boulders and an old mine's rails on the ledge round it. */
final class MesaLand {
    private MesaLand() {}

    private static final String[] BANDS = {"red_terracotta", "orange_terracotta", "orange_terracotta", "terracotta", "yellow_terracotta", "white_terracotta", "orange_terracotta", "terracotta", "brown_terracotta", "orange_terracotta", "red_sandstone"};
    /** Stacks: x, z, how tall and how wide. */
    private static final int[][] STACKS = {{12, 4, 14, 3}, {-15, 10, 13, 3}, {-20, -13, 15, 3}, {19, -15, 16, 3}, {2, -27, 14, 3}, {29, 14, 12, 3}, {-31, -1, 13, 3}};
    private static final int LEDGE = 11;
    /** Boulders on the ledge, by the angle they stand at. */
    private static final double[] BOULDERS = {3.6, 4.15, 5.1, 5.75, 0.25, 2.9};
    private static final int CARTS = 2;

    private static double wall(ArenaCanvas c, double x, double z) {
        return Math.hypot(x, z) + c.noise(x, z, 0.1, 2) * 5 - 2.5;
    }

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.bands((x, z) -> {
            double d = wall(c, x, z), h = (c.noise(x, z, 0.14, 1) * 2.2 - 0.9) * ArenaCanvas.calm(out, x, z);
            if (z > 26 && Math.abs(x) < 24) return h + Math.max(0, d - 54) * 2; // the way in
            if (d > 38) h = LEDGE;
            if (d > 50) h = 22 + 3 * c.noise(x, z, 0.1, 3);
            if (d > 60) h = 34 + 12 * c.noise(x, z, 0.05, 4);
            return h;
        }, (x, y, z) -> c.noise(x, z, 0.2, 5) < 0.72 || y > 5 ? "red_sand" : "orange_terracotta", BANDS);
        for (int[] s : STACKS) {
            stack(c, s);
            out.add(Kind.STACK, s[0], 0, s[1], s[3], 0, 1);
        }
        ways(c);
        rails(c, out);
        for (int i = 0; i < BOULDERS.length; i++) {
            double a = BOULDERS[i];
            int r = 36;
            while (r < 48 && c.ground((int) (Math.cos(a) * r), (int) (Math.sin(a) * r)) < LEDGE - 1) r++;
            int x = (int) (Math.cos(a) * (r + 2)), z = (int) (Math.sin(a) * (r + 2)), y = c.ground(x, z);
            c.ball(x, y + 1, z, 2.6, 2.6, 0.1, true, (p, q, s) -> c.noise(p + q, s, 0.5, 6) > 0.5 ? "terracotta" : "red_sandstone");
            out.add(Kind.BOULDER, x, y, z, 3, (int) Math.round(Math.toDegrees(Math.atan2(x, -z)) + 360) % 360, i < 3 ? 1 : i - 1);
        }
        for (int i = 0; i < 14; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(18, 46);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), y = c.ground(x, z);
            if (y > 3 || z > 26) continue;
            for (int h = 0; h < 2 + i % 3; h++) c.set(x, y + h, z, "cactus");
            c.set(x, y - 1, z, "red_sand");
        }
        c.plants(26, "red_sand", (x, z) -> ArenaCanvas.calm(out, x, z) < 1 ? 1 : 0, "dead_bush");
    }

    private static void stack(ArenaCanvas c, int[] s) {
        for (int y = -2; y < s[2]; y++) c.disc(s[0], y, s[1], s[3] * (1.05 - 0.5 * Math.sin(Math.max(0, y) * 2.8 / s[2])), BANDS[Math.floorMod(y + s[0], BANDS.length)]);
        c.ball(s[0], s[2] + 0.5, s[1], s[3] * 1.5, 1.6, 0, true, (x, y, z) -> "red_sandstone");
    }

    /** Two slopes of fallen rock from the floor up to the ledge. */
    private static void ways(ArenaCanvas c) {
        for (double a : new double[]{2.55, 0.6}) for (int i = 0; i <= 60; i++) {
            double r = 22 + i * 0.4, h = LEDGE * Math.min(1, i / 48.0);
            for (int w = -5; w <= 5; w++) {
                double turn = a + w * 0.5 / r;
                int x = (int) Math.round(Math.cos(turn) * r), z = (int) Math.round(Math.sin(turn) * r);
                for (int y = -1; y < h; y++) c.fill(x, y, z, y + 1 >= h ? "red_sand" : BANDS[Math.floorMod(y, BANDS.length)]);
            }
        }
    }

    /** The rails run right round the ledge, on trestles where it opens. */
    private static void rails(ArenaCanvas c, ArenaPlan.Layout out) {
        int r = 45;
        List<int[]> way = new ArrayList<>();
        for (int i = 0; i <= 2200; i++) {
            double a = 2.25 + i / 2200.0 * (Math.PI * 2 - 1.36);
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            int[] last = way.isEmpty() ? null : way.getLast();
            if (last != null && x == last[0] && z == last[1]) continue;
            if (last != null && x != last[0] && z != last[1]) way.add(new int[]{x, last[1]}); // rails turn, they do not cut corners
            way.add(new int[]{x, z});
        }
        for (int[] w : way) bed(c, w[0], w[1]);
        for (int i = 0; i < way.size(); i++) {
            int[] at = way.get(i), from = way.get(Math.max(0, i - 1)), to = way.get(Math.min(way.size() - 1, i + 1));
            boolean north = from[1] < at[1] || to[1] < at[1], south = from[1] > at[1] || to[1] > at[1], west = from[0] < at[0] || to[0] < at[0], east = from[0] > at[0] || to[0] > at[0];
            String shape = (north || south) && (east || west) ? (north ? "north" : "south") + "_" + (east ? "east" : "west") : north || south ? "north_south" : "east_west";
            c.set(at[0], LEDGE, at[1], "rail[shape=" + shape + "]");
        }
        for (int i = 0; i < CARTS; i++) {
            int[] at = way.get(way.size() * (i + 1) / (CARTS + 1));
            out.add(Kind.CART, at[0], LEDGE, at[1], 2, 0, i + 1);
        }
    }

    private static void bed(ArenaCanvas c, int x, int z) {
        for (int w = -1; w <= 1; w++) for (int l = -1; l <= 1; l++) {
            for (int y = LEDGE; y < LEDGE + 4; y++) c.set(x + w, y, z + l, ArenaCanvas.AIR);
            c.fill(x + w, LEDGE - 1, z + l, "dark_oak_planks");
        }
        c.set(x, LEDGE - 1, z, "gravel");
        c.fill(x, LEDGE - 2, z, "dark_oak_planks");
        if (Math.floorMod(x + z, 6) == 0) for (int y = LEDGE - 3; y > -3 && c.free(x, y, z); y--) c.set(x, y, z, "stripped_spruce_log[axis=y]");
    }
}

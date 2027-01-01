package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Falling Mountain: a floor under steep terraces, with loose stone running down them and a gorge beside it. */
final class SlopeLand {
    private SlopeLand() {}

    private static final String[] BANDS = {"stone", "andesite", "stone", "tuff", "stone", "packed_mud", "andesite", "granite"};
    /** Fins of rock: x, z, half their length, how tall, and the angle they run at in degrees. */
    private static final int[][] FINS = {{12, 9, 5, 7, 70}, {-20, 11, 5, 7, 115}, {5, -14, 5, 7, 15}, {-14, -8, 4, 6, 50}, {-34, 16, 5, 7, 90}, {44, -11, 4, 6, 80}, {42, 13, 4, 6, 105}};
    private static final int[][] SCREES = {{-24, 0}, {8, 0}};
    private static final int[][] PENS = {{-8, 1}, {-34, 2}, {16, 3}};
    /** Where the Screeback goes at its second phase and at its third: over the bridge onto the far bank, and up on the terraces over the boulder pens. */
    private static final int[][] GROUNDS = {{43, 1}, {-1, -40}};
    private static final int BRIDGE_Z = 0, GORGE = 6, DEEP = -16;

    private static double gorge(double z) {
        return 28 + 3 * Math.sin(z * 0.1);
    }

    private static double terrace(ArenaCanvas c, double x, double z) {
        double k = -z - 18 + c.noise(x, z, 0.1, 1) * 5 - 2 + Math.abs(x + 6) * 0.06;
        double h = 0;
        for (double from : new double[]{0, 9, 18, 27}) if (k > from) h += 3.4 + Math.min(3, (k - from) * 0.4);
        return h;
    }

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.startX = -6;
        out.apexX = -4;
        out.apexZ = -4;
        c.bands((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.12, 2) * 2.4 - 0.9) * ArenaCanvas.calm(out, x, z) + terrace(c, x, z);
            if (d > 54) h += Math.pow(d - 54, 1.25) * (0.5 + 0.8 * c.noise(x, z, 0.06, 3));
            if (Math.abs(x - gorge(z)) < GORGE + c.noise(x, z, 0.35, 4) * 1.5 && Math.abs(z) < 58) h = DEEP;
            return h;
        }, (x, y, z) -> y < -8 ? "gravel" : c.noise(x, z, 0.2, 5) > (y < 4 ? 0.36 : 0.28) ? "grass_block" : c.noise(x, z, 0.3, 6) > 0.5 ? "gravel" : "stone", BANDS);
        for (int z = -60; z <= 60; z++) { // a stream at the bottom, so nobody is killed by falling in, and ladders out of it
            for (int x = 14; x < 44; x++) for (int y = DEEP; y < DEEP + 4; y++) c.fill(x, y, z, "water");
        }
        for (int z : new int[]{-12, 14}) for (int s = -1; s <= 1; s += 2) ladder(c, z, s);
        for (int i = 0; i < SCREES.length; i++) {
            scree(c, SCREES[i][0]);
            out.add(Kind.SCREE, SCREES[i][0] + 2, 6, -26, 9, 0, 1);
        }
        for (int[] f : FINS) {
            fin(c, f);
            out.add(Kind.FIN, f[0], 0, f[1], f[2], f[4] % 180, 1);
        }
        for (int[] p : PENS) pen(c, p[0], p[1], out);
        bridge(c);
        out.add(Kind.BRIDGE, (int) Math.round(gorge(BRIDGE_Z)), 0, BRIDGE_Z, GORGE + 3, 90, 1);
        for (int[] g : GROUNDS) {
            stand(c, g[0], g[1]);
            out.ground(g[0], g[1]);
        }
        for (int i = 0; i < 120; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(36, 80);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), y = c.ground(x, z);
            if (Math.hypot((x - out.startX) / 2.4, z - out.startZ) < 9 || y < 0 || Math.abs(x - gorge(z)) < 10 || Math.hypot(x - GROUNDS[0][0], z - GROUNDS[0][1]) < 7 || Math.hypot(x - GROUNDS[1][0], z - GROUNDS[1][1]) < 7 || r < 50 && z < -10 && (Math.abs(x + 22) < 8 || Math.abs(x - 10) < 8)) continue;
            LakeLand.spruce(c, x, y, z, 8 + c.dice.nextInt(6));
        }
        c.plants(4, "grass_block", (x, z) -> Math.hypot(x - out.apexX, z - out.apexZ) < 6 ? 1 : 0, "short_grass", "short_grass", "fern");
    }

    /** Open, level ground for it to land on and fight from. */
    private static void stand(ArenaCanvas c, int x0, int z0) {
        int y0 = c.ground(x0, z0);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            if (x * x + z * z > 12) continue;
            for (int y = y0 - 4; y < y0; y++) if (!ArenaCanvas.solid(c.get(x0 + x, y, z0 + z))) c.set(x0 + x, y, z0 + z, y == y0 - 1 ? "coarse_dirt" : "stone");
            if (ArenaCanvas.solid(c.get(x0 + x, y0 - 1, z0 + z)) && c.noise(x0 + x, z0 + z, 0.7, 13) > 0.55) c.set(x0 + x, y0 - 1, z0 + z, "gravel");
            for (int y = y0; y < y0 + 9; y++) c.set(x0 + x, y, z0 + z, ArenaCanvas.AIR);
        }
    }

    private static void ladder(ArenaCanvas c, int z, int side) {
        int x = (int) Math.round(gorge(z));
        while (c.free(x, -2, z) && Math.abs(x) < 60) x += side;
        int foot = x - side;
        for (int y = DEEP; y < 6; y++) {
            if (!ArenaCanvas.solid(c.get(x, y, z))) {
                if (y >= -1) break;
                c.set(x, y, z, "stone");
            }
            c.set(foot, y, z, "ladder[facing=" + (side > 0 ? "west" : "east") + (y < DEEP + 4 ? ",waterlogged=true]" : "]"));
        }
    }

    /** A tongue of loose stone down through the terraces, no steeper than a run up it. */
    private static void scree(ArenaCanvas c, int x0) {
        for (int z = -46; z <= -8; z++) {
            double t = (-8 - z) / 38.0, high = t * 23, wide = 3 + 3 * (1 - t);
            for (int w = -7; w <= 7; w++) {
                if (Math.abs(w) > wide + c.noise(w, z, 0.5, 7)) continue;
                int x = x0 + w + (int) Math.round(2 * Math.sin(z * 0.15)), top = (int) Math.round(high);
                for (int y = top; y < top + 12; y++) c.set(x, y, z, ArenaCanvas.AIR);
                for (int y = -2; y < top; y++) c.set(x, y, z, y < top - 2 ? "stone" : c.noise(x, z, 0.6, 8) > 0.6 ? "cobblestone" : c.noise(x, z, 0.5, 9) > 0.6 ? "andesite" : "gravel");
            }
        }
    }

    private static void fin(ArenaCanvas c, int[] f) {
        double a = Math.toRadians(f[4]);
        for (double i = -f[2]; i <= f[2]; i += 0.5) for (int w = 0; w < 2; w++) {
            int x = (int) Math.round(f[0] + Math.cos(a) * i - Math.sin(a) * w), z = (int) Math.round(f[1] + Math.sin(a) * i + Math.cos(a) * w);
            double tall = f[3] * (1 - i * i / f[2] / f[2] * 0.5) + c.noise(i, f[3] + f[0], 0.6, 10) * 1.6;
            for (int y = -2; y < tall; y++) c.set(x, y, z, c.noise(i, y, 0.4, 11) > 0.55 ? "andesite" : y % 4 == 0 ? "polished_andesite" : "stone");
        }
    }

    /** Boulders behind a fence of logs, at the edge of a terrace over the floor. */
    private static void pen(ArenaCanvas c, int x0, int from, ArenaPlan.Layout out) {
        int z0 = -31, y0 = 0;
        for (int x = -5; x <= 5; x++) y0 = Math.max(y0, c.ground(x0 + x, z0));
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 1; z++) {
            for (int y = y0 - 5; y < y0; y++) c.set(x0 + x, y, z0 + z, "stone");
            for (int y = y0; y < y0 + 7; y++) c.set(x0 + x, y, z0 + z, ArenaCanvas.AIR);
        }
        for (int s = -5; s <= 5; s += 5) for (int y = 0; y < 4; y++) c.set(x0 + s, y0 + y, z0 + 1, "spruce_log[axis=y]");
        for (int x = -5; x <= 5; x++) for (int y = 0; y < 4; y++) c.fill(x0 + x, y0 + y, z0 + 1, y % 2 == 0 ? "stripped_spruce_log[axis=x]" : ArenaCanvas.AIR);
        for (int[] b : new int[][]{{-3, 2}, {2, 2}, {0, 3}}) c.ball(x0 + b[0], y0 + b[1] - 1 + (b[1] == 3 ? 2 : 0), z0 - 2, 2, 2, 0, false, (x, y, z) -> c.noise(x + y, z, 0.5, 12) > 0.5 ? "cobblestone" : "stone");
        out.add(Kind.PEN, x0, y0, z0, 5, 0, from);
    }

    private static void bridge(ArenaCanvas c) {
        int mid = (int) Math.round(gorge(BRIDGE_Z)), half = GORGE + 3;
        for (int s = -1; s <= 1; s += 2) for (int l = half - 1; l < half + 5; l++) for (int z = -3; z <= 3; z++) { // level ground at both ends
            for (int y = -4; y < 0; y++) c.set(mid + s * l, y, BRIDGE_Z + z, y == -1 ? "coarse_dirt" : "stone");
            for (int y = 0; y < 7; y++) c.set(mid + s * l, y, BRIDGE_Z + z, ArenaCanvas.AIR);
        }
        for (int x = -half; x <= half; x++) {
            int dip = (int) Math.round(-2.0 * (1 - (double) x * x / half / half));
            for (int z = -1; z <= 1; z++) c.set(mid + x, dip - 1, BRIDGE_Z + z, "spruce_planks");
            for (int z = -2; z <= 2; z += 4) {
                c.set(mid + x, dip - 1, BRIDGE_Z + z, "stripped_spruce_log[axis=x]");
                c.set(mid + x, dip, BRIDGE_Z + z, "spruce_fence");
            }
        }
        for (int s = -1; s <= 1; s += 2) for (int z = -2; z <= 2; z += 4) for (int y = -1; y < 3; y++) c.set(mid + s * (half + 1), y, BRIDGE_Z + z, "spruce_log[axis=y]");
    }
}

package dev.primordia.core.arena;

/** What stands and lies on the sand of a colosseum: things to fight round, to climb and to hide behind, none of them so wide that they shut off the view. */
final class ColosseumGround {
    private final ArenaCanvas c;
    private final ColosseumBowl bowl;

    ColosseumGround(ArenaCanvas c, ColosseumBowl bowl) {
        this.c = c;
        this.bowl = bowl;
    }

    /** A rise {@code high} blocks tall that runs out {@code wide} blocks from its middle; a hollow if {@code high} is below 0. */
    static double hill(double x, double z, double cx, double cz, double wide, double high) {
        double d = Math.min(1, Math.hypot(x - cx, z - cz) / wide);
        return high * (1 - d * d * (3 - 2 * d));
    }

    /** A long rise from one spot to another. */
    static double ridge(double x, double z, double ax, double az, double bx, double bz, double wide, double high) {
        double t = Math.clamp(((x - ax) * (bx - ax) + (z - az) * (bz - az)) / (Math.pow(bx - ax, 2) + Math.pow(bz - az, 2)), 0, 1);
        return hill(x, z, ax + (bx - ax) * t, az + (bz - az) * t, wide, high);
    }

    private int y(double x, double z) {
        return bowl.floor((int) Math.round(x), (int) Math.round(z));
    }

    /** A bare tree, bent by the wind, with a few forked boughs high enough to walk under. */
    void deadTree(int x, int z, double tall, double lean, String wood) {
        double a = lean, y = y(x, z) - 1, px = x, pz = z;
        for (int i = 0; i < 6; i++) { // roots
            double r = i * Math.PI / 3 + lean;
            c.trunk(wood, x, y + 2, z, x + Math.cos(r) * 4, y(x + Math.cos(r) * 4, z + Math.sin(r) * 4) - .5, z + Math.sin(r) * 4, .8, .3);
        }
        for (int i = 1; i <= 5; i++) {
            double nx = px + Math.cos(a) * tall * .09, nz = pz + Math.sin(a) * tall * .09, ny = y + tall / 5;
            c.trunk(wood, px, y, pz, nx, ny, nz, 1.75 - i * .27, 1.5 - i * .27);
            px = nx;
            pz = nz;
            y = ny;
            a += .5;
            if (i >= 2) for (int k = 0; k < 2; k++) {
                double b = lean + i * 2.1 + k * 2.7, len = tall * (.62 - i * .07), mx = px + Math.cos(b) * len * .6, mz = pz + Math.sin(b) * len * .6, my = y + len * .22;
                c.trunk(wood, px, y, pz, mx, my, mz, .9, .6);
                c.trunk(wood, mx, my, mz, mx + Math.cos(b + .7) * len * .5, my + len * .4, mz + Math.sin(b + .7) * len * .5, .5, .1);
                c.trunk(wood, mx, my, mz, mx + Math.cos(b - .7) * len * .45, my + len * .15, mz + Math.sin(b - .7) * len * .45, .4, .1);
            }
        }
    }

    /** A few rocks sunk in the ground, the first the biggest. */
    void rocks(int x, int z, double big, ArenaCanvas.Brush stone) {
        c.ball(x, y(x, z), z, big, big * 1.05, .12, true, stone);
        c.ball(x + big * 1.1, y(x + big, z), z + big * .5, big * .6, big * .55, .12, true, stone);
        c.ball(x - big * .6, y(x, z + big), z + big * 1.1, big * .45, big * .4, .12, true, stone);
    }

    /** A trunk that has come down, its broken end lifted off the ground. */
    void log(double ax, double az, double bx, double bz, double thick, String wood, String moss) {
        double ay = y(ax, az) + thick - .8, by = y(bx, bz) + thick + 1.4;
        c.trunk(wood, ax, ay, az, bx, by, bz, thick, thick * .75);
        for (int i = 0; i < 5; i++) {
            double a = i * 1.26;
            c.trunk(wood, ax, ay, az, ax - (bx - ax) * .1 + Math.cos(a) * 3, ay + Math.sin(a) * 3 + .6, az - (bz - az) * .1 + Math.cos(a) * 2, .9, .1);
        }
        for (int x = (int) Math.min(ax, bx) - 3; x <= Math.max(ax, bx) + 3; x++) for (int z = (int) Math.min(az, bz) - 3; z <= Math.max(az, bz) + 3; z++) for (int y = 9; y > -1; y--) {
            if (!c.get(x, y, z).startsWith(wood)) continue;
            if (c.free(x, y + 1, z) && c.noise(x, z, .5, 60) > .55) c.set(x, y + 1, z, moss);
            break;
        }
    }

    /** A pillar that has broken off, and the piece that fell from it. */
    void column(int x, int z, int tall, double way, String shaft, String foot) {
        int y = y(x, z);
        c.disc(x, y - 1, z, 2.8, foot);
        c.disc(x, y, z, 2.6, foot);
        for (int h = 1; h < tall; h++) for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) if (Math.hypot(a, b) < 2.1 && h < tall - 2 + c.noise(a * 3, b * 3 + x, .4, 61) * 4) c.set(x + a, y + h, z + b, h % 5 == 4 ? foot : shaft);
        double ax = x + Math.cos(way) * 5, az = z + Math.sin(way) * 5, bx = x + Math.cos(way) * 11, bz = z + Math.sin(way) * 11;
        c.beam(ax, y(ax, az) + 1, az, bx, y(bx, bz) + 1, bz, 1.7, 1.7, (p, q, r) -> Math.floorMod(p + r, 5) == 4 ? foot : shaft);
    }

    /** The ribs and skull of something big that lost here long ago. */
    void bones(double x, double z, double way, double big) {
        double dx = Math.cos(way), dz = Math.sin(way);
        for (int i = 0; i < 5; i++) for (int s = -1; s <= 1; s += 2) {
            double px = x + dx * i * big * .8, pz = z + dz * i * big * .8, size = big * (1.15 - Math.abs(i - 1.5) * .16);
            double[] was = null;
            for (int k = 0; k <= 8; k++) {
                double a = k / 8.0 * Math.PI * .78, side = s * Math.sin(a) * size * .8 + s * .4, up = y(px, pz) - 1 + (1 - Math.cos(a)) * size * .72;
                double[] p = {px - dz * side, up, pz + dx * side};
                if (was != null) c.beam(was[0], was[1], was[2], p[0], p[1], p[2], .6 - k * .05, .5 - k * .05, (q, w, e) -> "bone_block[axis=y]");
                was = p;
            }
        }
        double hx = x + dx * big * 5, hz = z + dz * big * 5, hy = y(hx, hz) + big * .3;
        c.ball(hx, hy, hz, big * .62, big * .5, 0, true, (q, w, e) -> "bone_block[axis=y]");
        c.beam(hx, hy, hz, hx + dx * big * 1.1, hy - big * .2, hz + dz * big * 1.1, big * .4, big * .25, (q, w, e) -> "bone_block[axis=y]");
        for (int s = -1; s <= 1; s += 2) c.ball(hx + dx * big * .3 - dz * s * big * .45, hy + big * .15, hz + dz * big * .3 + dx * s * big * .45, .9, .9, 0, true, (q, w, e) -> "black_concrete");
    }

    /** A ring of low wall with gaps, as of a house that is gone. */
    void ruin(int x, int z, int wide, int deep, int tall, ArenaCanvas.Brush stone) {
        for (int a = -wide; a <= wide; a++) for (int b = -deep; b <= deep; b++) {
            if (Math.abs(a) != wide && Math.abs(b) != deep) continue;
            double n = c.noise(x + a, z + b, .28, 62);
            int top = Math.abs(a) == wide && Math.abs(b) == deep ? tall + 1 : (int) Math.round(tall * (n * 2 - .5)), y = bowl.floor(x + a, z + b);
            for (int h = -1; h < top; h++) c.set(x + a, y + h, z + b, stone.at(x + a, y + h, z + b));
        }
    }

    /** Small things on one column in {@code every}, where the ground is {@code soil}. */
    void strew(int every, String soil, String... kinds) {
        for (int x = -(int) ColosseumBowl.LONG; x <= ColosseumBowl.LONG; x++) for (int z = -(int) ColosseumBowl.SHORT; z <= ColosseumBowl.SHORT; z++) {
            if (c.dice.nextInt(every) != 0 || !ColosseumPlan.onSand(x, z, 1)) continue;
            int y = bowl.floor(x, z);
            if (c.free(x, y, z) && c.get(x, y - 1, z).startsWith(soil)) c.set(x, y, z, kinds[c.dice.nextInt(kinds.length)]);
        }
    }
}

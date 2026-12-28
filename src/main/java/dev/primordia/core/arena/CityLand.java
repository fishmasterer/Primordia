package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Sunken City: a square of columns before a drowned palace, all of it under water. */
final class CityLand {
    private CityLand() {}

    /** The highest block of the sea over it. */
    static final int SURFACE = 44;
    private static final String BRICK = "prismarine_bricks", DARK = "dark_prismarine";
    private static final int[][] COLUMNS = {{-13, -12, 17}, {13, -12, 17}, {-13, -24, 17}, {13, -24, 15}, {-28, 2, 14}, {27, 0, 16}, {-24, 22, 12}, {25, 20, 13}, {-33, -18, 18}, {34, -17, 18}};
    private static final int[][] CLAMS = {{11, 13}, {-18, 10}, {21, -17}, {-2, -19}, {-31, 14}, {33, 11}};
    private static final int[][] AIRS = {{-20, 0}, {19, 6}, {0, -30}, {-6, 23}};
    private static final int[][] KELP = {{-30, 22}, {33, 26}, {-36, -4}, {38, -6}, {-22, -31}, {24, -31}, {0, 44}};

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        c.drowned = true;
        c.land((x, z) -> {
            double d = Math.hypot(x, z), h = (c.noise(x, z, 0.1, 1) * 2.8 - 1.2) * ArenaCanvas.calm(out, x, z);
            if (d > 46) h += (d - 46) * 0.5 * (0.4 + c.noise(x, z, 0.07, 2) * 1.6);
            return d > 66 ? h + Math.pow(d - 66, 1.75) : h;
        }, (x, y, z) -> Math.abs(x) < 6 && z < 30 && z > -34 && c.noise(x, z, 0.4, 3) > 0.32 ? BRICK : c.noise(x, z, 0.2, 4) > 0.66 ? "gravel" : y > 14 ? "stone" : "sand", "sandstone", "stone");
        palace(c);
        for (int i = 0; i < COLUMNS.length; i++) {
            int[] p = COLUMNS[i];
            column(c, p[0], c.ground(p[0], p[1]) - 1, p[1], p[2], i == 3 || i > 5 && i % 2 == 0);
            out.add(Kind.COLUMN, p[0], 0, p[1], 2, 0, 1);
        }
        c.beam(-13, 19, -12, 0, 23, -12, 1.4, 1.4, (x, y, z) -> BRICK);
        c.beam(13, 19, -12, 0, 23, -12, 1.4, 1.4, (x, y, z) -> BRICK);
        c.beam(-13, 19, -12, -13, 19, -24, 1.2, 1.2, (x, y, z) -> BRICK);
        for (int i = 0; i < CLAMS.length; i++) {
            int[] p = CLAMS[i];
            int y = c.ground(p[0], p[1]);
            clam(c, p[0], y, p[1]);
            out.add(Kind.CLAM, p[0], y, p[1], 3, 0, i < 3 ? 1 : i - 1);
        }
        coral(c, out);
        for (int[] k : KELP) for (int i = 0; i < 34; i++) {
            int x = k[0] + (int) (c.dice.nextGaussian() * 3), z = k[1] + (int) (c.dice.nextGaussian() * 3), y = c.ground(x, z), tall = 6 + c.dice.nextInt(14);
            if (y > 12 || !c.free(x, y, z) || Math.hypot(x / 2.2, z - out.startZ) < 8) continue;
            for (int h = 0; h < tall && c.free(x, y + h, z); h++) c.set(x, y + h, z, h == tall - 1 ? "kelp" : "kelp_plant");
        }
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) for (int y = ArenaPlan.LOW; y <= SURFACE; y++) c.fill(x, y, z, "water");
        for (int i = 0; i < AIRS.length; i++) {
            int[] p = AIRS[i];
            int y = c.ground(p[0], p[1]);
            c.disc(p[0], y - 1, p[1], 1.4, "magma_block");
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int h = y; h <= SURFACE; h++) if (c.get(p[0] + x, h, p[1] + z).equals("water")) c.set(p[0] + x, h, p[1] + z, "bubble_column[drag=false]");
            out.add(Kind.AIR, p[0], y, p[1], 3, 0, 1);
        }
        // The current runs in a ring over the square; each piece carries on to the next.
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            int x = (int) Math.round(Math.cos(a) * 21), z = (int) Math.round(-3 + Math.sin(a) * 19);
            double dx = -Math.sin(a), dz = Math.cos(a);
            out.add(Kind.CURRENT, x, 9 + (int) Math.round(3 * Math.sin(a * 2)), z, 5, (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) + 360) % 360, 1);
        }
    }

    private static void column(ArenaCanvas c, int x, int y, int z, int tall, boolean broken) {
        c.disc(x, y, z, 2.6, DARK);
        c.disc(x, y + 1, z, 2.6, DARK);
        for (int h = 2; h < tall; h++) c.disc(x, y + h, z, 1.7, h % 5 == 0 ? DARK : BRICK);
        if (broken) return;
        c.disc(x, y + tall, z, 2.5, DARK);
        c.disc(x, y + tall + 1, z, 3, BRICK);
    }

    /** Walls with tall windows and a dome, much of it fallen in. */
    private static void palace(ArenaCanvas c) {
        for (int x = -30; x <= 30; x++) for (int z = -66; z < -38; z++) for (int y = -2; y < 36; y++) {
            boolean wall = Math.abs(x) > 28 || z > -41 || y == 20 || y == 21;
            if (y > 21) {
                double q = x * x / 196.0 + (z + 52) * (z + 52) / 144.0 + (y - 21) * (y - 21) / 180.0;
                wall = q > 0.74 && q < 1.05;
            }
            if (!wall || z > -41 && y > 0 && y < 16 && Math.floorMod(x + 32, 9) > 1 && Math.floorMod(x + 32, 9) < 7 || y > 1 && c.noise(x + z, y, 0.16, 5) > 0.76) continue;
            c.fill(x, y, z, y > 21 && (x + y) % 6 == 0 && c.noise(x, y, 0.5, 6) > 0.5 ? "sea_lantern" : Math.floorMod(y + x / 2, 6) == 0 ? DARK : c.noise(x, y, 0.3, 7) > 0.3 ? BRICK : "prismarine");
        }
        for (int[] l : new int[][]{{-18, -46}, {0, -50}, {18, -46}}) c.ball(l[0], c.ground(l[0], l[1]) + 1, l[1], 1.4, 1.4, 0, true, (x, y, z) -> "sea_lantern");
    }

    private static void clam(ArenaCanvas c, int x, int y, int z) {
        for (int i = -4; i <= 4; i++) {
            double long0 = 4.4 * (1 - i * i / 40.0);
            for (int l = -2; l <= long0 - 1; l++) {
                c.set(x + i, y - 1, z + l, "purpur_block");
                for (int h = 0; h < 4; h++) c.set(x + i, y + h, z + l, ArenaCanvas.AIR);
            }
            if (Math.abs(i) == 4 || i % 2 == 0) c.set(x + i, y, z + (int) (long0 - 1), "purpur_block");
            for (int h = 0; h < long0 + 1; h++) c.set(x + i, y + h, z - 2 - h / 2, i % 2 == 0 ? "purpur_pillar[axis=y]" : "purpur_block"); // the open lid
        }
        for (int i = -2; i <= 2; i++) for (int l = -1; l <= 1; l++) c.set(x + i, y - 1, z + l, "pink_concrete");
        c.set(x, y, z, "pearlescent_froglight[axis=y]");
    }

    private static void coral(ArenaCanvas c, ArenaPlan.Layout out) {
        String[] kinds = {"tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block"};
        for (int i = 0; i < 110; i++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(20, 58);
            int x = (int) (Math.cos(a) * r), z = (int) (Math.sin(a) * r), y = c.ground(x, z);
            boolean busy = Math.abs(x) < 8 || y > 12 || Math.hypot(x / 2.2, z - out.startZ) < 9;
            for (int[] p : CLAMS) busy |= Math.hypot(x - p[0], z - p[1]) < 7;
            for (int[] p : AIRS) busy |= Math.hypot(x - p[0], z - p[1]) < 5;
            if (busy) continue;
            String kind = kinds[i % 5];
            if (i % 3 == 0) c.ball(x, y, z, c.roll(1.6, 3), c.roll(1.4, 2.6), 0.3, false, (p, q, s) -> kind);
            else for (int k = 0; k < 5; k++) {
                double b = c.roll(0, Math.PI * 2), tall = c.roll(2, 5);
                c.beam(x, y, z, x + Math.cos(b) * tall * 0.7, y + tall, z + Math.sin(b) * tall * 0.7, 0.4, 0.4, (p, q, s) -> kind);
            }
        }
    }
}

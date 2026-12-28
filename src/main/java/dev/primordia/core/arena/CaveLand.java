package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/** The Hanging Dark: one great hall with stone teeth in its roof, ledges round its walls and a chasm across it. */
final class CaveLand {
    private CaveLand() {}

    private static final int PIT = -14;
    /** Teeth in the roof that can fall: x, z and how long. The rest of the roof's teeth are fixed. */
    private static final int[][] TEETH = {{-14, -10, 12}, {9, -14, 13}, {-6, 11, 11}, {17, 13, 12}, {-24, 3, 12}, {25, -4, 11}, {2, -27, 12}, {-19, 22, 11}};
    private static final int[][] CRYSTALS = {{-19, -16}, {15, -9}, {13, 17}, {-14, 14}, {-2, -22}, {31, 8}};
    private static final String[] GLOW = {"pearlescent_froglight[axis=y]", "sea_lantern", "ochre_froglight[axis=y]", "sea_lantern", "ochre_froglight[axis=y]", "pearlescent_froglight[axis=y]"};
    private static final int[] WINDS = {-20, 6, 28};
    /** The ledges: how high each is, and the angles it runs between. */
    private static final double[][] LEDGES = {{7, 3.0, 4.5}, {11, 4.65, 6.1}, {7, 0.15, 1.05}};
    private static final int LEDGE_FROM = 36;

    /** The middle line of the chasm. */
    private static double line(double x) {
        return 4 * Math.sin(x * 0.12 + 0.5) + 1;
    }

    private static boolean chasm(ArenaCanvas c, double x, double z) {
        for (double bridge : new double[]{-8, 17, -34}) if (Math.abs(x - bridge) < 2.6) return false; // ways over
        return Math.abs(x) < 43 && Math.abs(z - line(x)) < 2.6 + 1.2 * c.noise(x, z, 0.3, 1);
    }

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.apexZ = -13;
        out.startZ = 34;
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) {
            double d = Math.hypot(x, z) + 5 * c.noise(x, z, 0.12, 2) - 2.5;
            if (d > 66) continue; // nobody sees past the rock
            double roof = d > 54 ? 0 : 33 - Math.pow(d / 54, 4) * 14 + 6 * c.noise(x, z, 0.12, 3);
            boolean pit = chasm(c, x, z);
            for (int y = PIT - 4; y < roof + 6 || d > 54 && y < 40; y++) {
                boolean open = y >= 0 && y < roof || pit && y >= PIT && y < 0;
                if (!open) c.set(x, y, z, pit && y == PIT - 1 ? "magma_block" : rock(c, x, y, z));
            }
        }
        ledges(c);
        for (int[] t : TEETH) {
            int top = roof(c, t[0], t[1]);
            tooth(c, t[0], top, t[1], t[2], 3, -1);
            out.add(Kind.TOOTH, t[0], top - t[2], t[1], 3, 0, 1);
        }
        int fixed = 0;
        while (fixed < 90) {
            int x = (int) c.roll(-50, 50), z = (int) c.roll(-50, 50);
            if (Math.hypot(x, z) > 50) continue;
            fixed++;
            boolean near = false;
            for (int[] t : TEETH) near |= Math.hypot(x - t[0], z - t[1]) < 7;
            int top = roof(c, x, z);
            if (!near && top > 16) tooth(c, x, top, z, 3 + c.dice.nextInt(8), c.roll(0.6, 2.2), -1);
        }
        for (int[] s : new int[][]{{34, -14, 8}, {-32, -9, 9}, {24, -29, 9}, {-25, -29, 10}, {38, 22, 7}, {-38, 20, 8}}) tooth(c, s[0], -1, s[1], s[2], 2.8, 1);
        for (int i = 0; i < CRYSTALS.length; i++) {
            int[] p = CRYSTALS[i];
            crystal(c, p[0], 0, p[1], GLOW[i], 1);
            out.add(Kind.CRYSTAL, p[0], 0, p[1], 3, 0, 1);
        }
        for (double a : new double[]{3.4, 4.2, 5.0, 5.8, 0.6}) { // bigger ones up on the ledges, out of the fight, so it is never pitch black
            int x = (int) (Math.cos(a) * 45), z = (int) (Math.sin(a) * 45);
            int y = c.ground(x, z);
            crystal(c, x, y, z, a < 4.5 ? "sea_lantern" : "pearlescent_froglight[axis=y]", 1.7);
        }
        for (int i = 0; i < WINDS.length; i++) out.add(Kind.WIND, WINDS[i], PIT, (int) Math.round(line(WINDS[i])), 3, 0, new int[]{1, 1, 2}[i]);
        for (int x = -52; x <= 52; x++) for (int z = -52; z <= 52; z++) if (c.dice.nextInt(26) == 0 && c.free(x, 0, z) && !c.free(x, -1, z)) c.set(x, -1, z, c.dice.nextInt(3) == 0 ? "glowstone" : "moss_block");
    }

    private static String rock(ArenaCanvas c, int x, int y, int z) {
        return c.noise(x + y * 0.7, z + y * 0.3, 0.13, 4) > 0.66 ? "dripstone_block" : c.noise(x, z + y, 0.2, 5) > 0.6 ? "tuff" : y < 9 ? "deepslate" : "stone";
    }

    /** The lowest block of the roof here. */
    private static int roof(ArenaCanvas c, int x, int z) {
        int y = 14;
        while (y < ArenaPlan.HIGH && c.free(x, y, z)) y++;
        return y;
    }

    private static void ledges(ArenaCanvas c) {
        for (double[] l : LEDGES) for (int x = -56; x <= 56; x++) for (int z = -56; z <= 56; z++) {
            double a = Math.atan2(z, x), d = Math.hypot(x, z);
            if (a < 0) a += Math.PI * 2;
            if (a < l[1] || a > l[2] || d > 56) continue;
            double from = LEDGE_FROM + 4 * c.noise(x, z, 0.12, 6);
            // Each end runs down to the floor, so there is a way up on foot.
            double end = Math.min(a - l[1], l[2] - a) * 40, high = Math.min(l[0], Math.max(0, end - 1) * 0.55);
            if (d < from) continue;
            for (int y = 0; y < high; y++) if (y > high - 4 - (d - from) * 0.5 || high < l[0]) c.fill(x, y, z, c.noise(x, z + y, 0.3, 7) > 0.5 ? "dripstone_block" : "tuff");
        }
    }

    /** A tooth from {@code y}, hanging ({@code way} -1) or standing (1). */
    private static void tooth(ArenaCanvas c, int px, int y, int pz, int tall, double wide, int way) {
        for (int i = -2; i < tall; i++) {
            double r = wide * (1 - Math.max(0, i) / (double) tall);
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.hypot(x, z) <= r + 0.2) c.set(px + x, y + i * way, pz + z, "dripstone_block");
        }
        c.fill(px, y + tall * way, pz, "pointed_dripstone[thickness=tip,vertical_direction=" + (way < 0 ? "down" : "up") + "]");
    }

    private static void crystal(ArenaCanvas c, int px, int y, int pz, String glow, double big) {
        c.disc(px, y - 1, pz, 2, "calcite");
        for (int i = 0; i < 7; i++) {
            double a = i * 0.9 + px, lean = i == 0 ? 0 : 0.35 + i % 3 * 0.25, tall = (i == 0 ? 4.5 : 3.2 - i % 3 * 0.6) * big;
            c.beam(px, y, pz, px + Math.cos(a) * Math.sin(lean) * tall, y + Math.cos(lean) * tall, pz + Math.sin(a) * Math.sin(lean) * tall, 0.3 * big, 0, (x, h, z) -> glow);
        }
    }
}

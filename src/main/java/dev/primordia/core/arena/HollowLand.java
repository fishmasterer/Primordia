package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

/**
 * The Drowned Hollow: islands and lily pads in dark water, held back by an old dam. Most of it is shallows a block deep, with mud
 * flats at the water's edge, so that it is fought on foot; only the pools round the apex and the run to the dam are deep.
 */
final class HollowLand {
    private HollowLand() {}

    /** The highest block of the water, and of what is left of it once the gate is open. */
    static final int WATER = -2, DRAINED = -5;
    private static final int[][] ISLES = {{-18, 14, 8}, {18, 16, 7}, {23, -8, 7}, {-26, -8, 7}, {3, -24, 6}, {-2, 20, 5}, {34, 8, 6}, {-36, 12, 6}};
    private static final int[][] PADS = {{8, 14, 3}, {-10, 5, 4}, {12, 3, 4}, {-7, -12, 4}, {10, -12, 3}, {-30, 3, 4}, {29, 4, 3}, {-13, -22, 3}, {17, -21, 4}, {-9, 14, 3}};
    private static final int[][] VENTS = {{17, 6}, {-16, 4}, {5, -17}, {-24, -17}};
    private static final int[][] TREES = {{-24, -13}, {25, -12}, {-39, 14}, {37, 10}, {-20, 33}, {25, 31}};
    /** The deep pools round the apex, each under a lily pad: where, and how wide. */
    private static final int[][] POOLS = {{-10, 5, 6}, {12, 3, 6}, {-7, -12, 6}, {10, -12, 5}};
    private static final int DAM_Z = -40;

    static void lay(ArenaCanvas c, ArenaPlan.Layout out) {
        out.startZ = 35;
        out.apexZ = -1;
        c.land((x, z) -> {
            // Shallows a block deep, with a mud flat here and there that lies level with the water.
            double d = Math.hypot(x, z), h = -2 + (c.noise(x, z, 0.1, 1) - 0.56) * 2.2;
            for (int[] p : POOLS) h = Math.min(h, -4.6 + Math.pow(Math.hypot(x - p[0], z - p[1]) / p[2], 4) * 3);
            for (int[] i : ISLES) h = Math.max(h, 0.4 + c.noise(x, z, 0.2, 2) - Math.pow(Math.hypot(x - i[0], z - i[1]) / i[2], 4) * 1.6);
            h = Math.max(h, Math.min(0.4 + c.noise(x, z, 0.2, 2), (d - 38) * 0.6 - 3)); // the bank all round
            h = Math.max(h, 0.6 - Math.pow(Math.hypot(x / 2.4, z - out.startZ) / 7, 4));
            if (z < -24 && Math.abs(x) < 30) h = Math.min(h, Math.max(-3.5, -2 - (-24 - z) * 0.1));
            if (Math.hypot(x - out.apexX, z - out.apexZ) < 8) h = Math.min(h, -2.4);
            if (d > 52) h += Math.pow(d - 52, 1.2) * (0.3 + 0.7 * c.noise(x, z, 0.06, 3));
            return h;
        }, (x, y, z) -> y < -2 || c.noise(x, z, 0.3, 4) > 0.62 ? "mud" : c.noise(x, z, 0.2, 5) > 0.6 ? "moss_block" : "grass_block", "mud", "stone");
        dam(c);
        out.add(Kind.DAM, 0, 12, DAM_Z, 5, 0, 1);
        for (int[] t : TREES) mangrove(c, t[0], t[1], 16);
        for (int i = 0; i < 26; i++) {
            double a = i * Math.PI / 13 + c.roll(-0.1, 0.1), r = i % 2 == 0 ? 57 : 72;
            if (Math.sin(a) < -0.75 && r < 60) continue;
            mangrove(c, (int) (Math.cos(a) * r), (int) (Math.sin(a) * r), 20 + i % 4 * 3);
        }
        for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) {
            for (int y = WATER; y > ArenaPlan.LOW && c.free(x, y, z); y--) c.set(x, y, z, "water");
            double d = Math.hypot(x, z);
            if (d > 80 && d < 84) for (int y = 0; y < 38 + 6 * c.noise(x, z, 0.3, 6); y++) c.fill(x, y, z, "mangrove_leaves[persistent=true]");
        }
        for (int i = 0; i < PADS.length; i++) {
            int[] p = PADS[i];
            pad(c, p[0], p[1], p[2]);
            out.add(Kind.LILY_PAD, p[0], WATER + 1, p[1], p[2], 0, 1);
        }
        for (int i = 0; i < VENTS.length; i++) {
            int[] v = VENTS[i];
            for (int y = 0; y > -8; y--) if (ArenaCanvas.solid(c.get(v[0], y, v[1]))) {
                c.disc(v[0], y, v[1], 1, "slime_block");
                break;
            }
            out.add(Kind.GAS, v[0], WATER + 1, v[1], 3, 0, Math.max(1, i));
        }
        c.plants(3, "grass_block", (x, z) -> 0, "short_grass", "fern", "short_grass");
        c.plants(5, "moss_block", (x, z) -> 0, "moss_carpet", "fern", "brown_mushroom");
        for (int i = 0; i < 90; i++) { // small pads, and lights among the trees
            int x = (int) c.roll(-45, 45), z = (int) c.roll(-38, 34);
            if (c.get(x, WATER, z).equals("water") && c.free(x, WATER + 1, z)) c.set(x, WATER + 1, z, "lily_pad");
        }
    }

    /** One block thick and round, with a notch: strong enough to stand on. */
    private static void pad(ArenaCanvas c, int px, int pz, int wide) {
        double notch = px * 1.3 + pz;
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) {
            double d = Math.hypot(x, z), a = Math.atan2(z, x) - notch;
            a = Math.abs(a - Math.PI * 2 * Math.round(a / (Math.PI * 2)));
            if (d > wide + 0.3 || a < 0.35 && d > 1) continue;
            if (c.free(px + x, WATER + 1, pz + z)) c.set(px + x, WATER + 1, pz + z, d > wide - 0.7 ? "lime_terracotta" : a % 0.8 < 0.16 ? "lime_concrete" : "green_concrete");
        }
    }

    static void mangrove(ArenaCanvas c, int x, int z, int tall) {
        for (int k = 0; k < 7; k++) {
            double a = k * 0.9 + x, mx = x + Math.cos(a) * 3.4, mz = z + Math.sin(a) * 3.4;
            c.trunk("mangrove_log", x, 9, z, mx, 5.5, mz, 0.8, 0.6);
            c.trunk("mangrove_log", mx, 5.5, mz, x + Math.cos(a) * 6, -6, z + Math.sin(a) * 6, 0.5, 0.5);
        }
        c.trunk("mangrove_log", x, 7, z, x + 1, tall, z, 1.9, 1.3);
        for (int k = 0; k < 6; k++) {
            double a = k * 1.05 + z;
            double bx = x + Math.cos(a) * 6, bz = z + Math.sin(a) * 6;
            c.trunk("mangrove_log", x, tall - 2, z, bx, tall + 2, bz, 0.6, 0.6);
            c.ball(bx, tall + 3 + k % 2 * 2, bz, 5, 2.6, 0.5, false, (p, q, r) -> "mangrove_leaves[persistent=true]");
        }
        c.ball(x, tall + 5, z, 6, 3, 0.4, false, (p, q, r) -> "mangrove_leaves[persistent=true]");
        for (int k = 0; k < 16; k++) {
            double a = c.roll(0, Math.PI * 2), r = c.roll(3, 9);
            int vx = (int) Math.round(x + Math.cos(a) * r), vz = (int) Math.round(z + Math.sin(a) * r), y = tall + 1;
            while (y < tall + 9 && c.free(vx, y, vz)) y++;
            if (c.get(vx, y, vz).contains("leaves")) for (int h = 1, n = 4 + c.dice.nextInt(8); h <= n && c.free(vx, y - h, vz); h++) c.set(vx, y - h, vz, "vine[north=true]");
        }
    }

    private static void dam(ArenaCanvas c) {
        for (int x = -40; x <= 40; x++) for (int z = DAM_Z - 3; z <= DAM_Z + 2; z++) {
            int top = 11 + (Math.abs(x) < 8 ? 2 : 0);
            for (int y = -8; y < top + (z == DAM_Z - 3 || z == DAM_Z + 2 ? 1 : 0); y++) {
                boolean gate = Math.abs(x) < 4 && y >= -4 && y < 7;
                if (gate && z != DAM_Z) c.set(x, y, z, y <= WATER || z < DAM_Z ? "water" : ArenaCanvas.AIR);
                else if (gate) c.set(x, y, z, y < 4 ? "dark_oak_planks" : y % 3 == 0 ? "iron_block" : "dark_oak_planks");
                else c.set(x, y, z, y >= top ? "mossy_stone_brick_wall[up=true]" : c.noise(x + z, y, 0.35, 7) > 0.5 ? "mossy_stone_bricks" : c.noise(x, y, 0.5, 8) > 0.3 ? "stone_bricks" : "cracked_stone_bricks");
            }
        }
        for (int s = -1; s <= 1; s += 2) for (int y = 13; y < 20; y++) c.disc(s * 7, y, DAM_Z, 1.4, "mossy_stone_bricks");
        c.trunk("dark_oak_log", -7, 20, DAM_Z, 7, 20, DAM_Z, 1, 1);
        for (int s = -2; s <= 2; s += 4) for (int y = 13; y < 19; y++) c.set(s, y, DAM_Z, "chain[axis=y]");
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 26; i++) for (int w = 0; w < 3; w++) { // steps up both ends of it
            int x = s * (36 - i), y = Math.min(11, i / 2);
            for (int h = -4; h < y; h++) c.set(x, h, DAM_Z + 3 + w, "mossy_stone_bricks");
            if (i % 2 == 0 && y < 11) c.set(x, y, DAM_Z + 3 + w, "stone_brick_slab[type=bottom]");
            if (i >= 22) c.set(x, 11, DAM_Z + 2, ArenaCanvas.AIR);
        }
    }
}

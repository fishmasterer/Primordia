package dev.primordia.core.fx;

import dev.primordia.core.fx.GrantFx.At;
import dev.primordia.core.moment.Ease;

/** The props of {@link GrantFx} for the nine apexes that came after the first four. {@code k} is ticks since the power landed. */
final class MoreGrantFx {
    private MoreGrantFx() {}

    private static final String STRAW = "block/hay_block_side", EAR = "block/hay_block_top", ICE = "block/packed_ice", SNOW = "block/snow";
    private static final String[] TURF = {"block/dirt", "block/moss_block", "block/coarse_dirt", "block/dirt", "block/rooted_dirt"};
    private static final String[] LEAVES = {"block/azalea_leaves", "block/moss_block", "block/flowering_azalea_leaves"};
    private static final String[] CLIFF = {"block/stone", "block/stone", "block/mossy_cobblestone", "block/andesite", "block/stone", "block/andesite", "block/stone"};
    private static final String[] CAVE = {"block/deepslate", "block/deepslate", "block/tuff", "block/deepslate", "block/cobbled_deepslate", "block/deepslate", "block/tuff"};
    private static final String[] ORES = {"block/deepslate_diamond_ore", "block/deepslate_gold_ore", "block/deepslate_emerald_ore", "block/deepslate_redstone_ore", "block/deepslate_lapis_ore", "block/deepslate_iron_ore"};
    private static final String[] CORAL = {"block/tube_coral_block", "block/brain_coral_block", "block/bubble_coral_block", "block/fire_coral_block", "block/horn_coral_block"};

    private static double hash(int i, int k) { return GrantFx.hash(i, k); }

    static void draw(At a, String body, boolean friend, double k) {
        switch (body) {
            case "mantis" -> { if (friend) field(a, k); else scythe(a, k); }
            case "hart" -> { if (friend) tree(a, k); else toss(a, k); }
            case "sun" -> { if (friend) mane(a, k); else fire(a, k); }
            case "dune" -> { if (friend) chest(a, k); else sting(a, k); }
            case "colossus" -> { if (friend) ramp(a, k); else boulder(a, k); }
            case "stalker" -> { if (friend) vine(a, k); else drop(a, k); }
            case "bellow" -> { if (friend) ores(a, k); else snuff(a, k); }
            case "elder" -> { if (friend) bubble(a, k); else wave(a, k); }
            case "ribwalker" -> { if (friend) grasp(a, k); else hands(a, k); }
            default -> {}
        }
    }

    /** One of the apexes' own effects, at a place from the player. */
    private static void fx(At a, ApexFx what, Dye dye, double x, double y, double z, double age, int seed, double... v) {
        double[] p = a.of(x, y, z);
        float[] f = new float[ApexFx.MOST];
        for (int i = 0; i < v.length; i++) f[i] = (float) v[i];
        what.draw(a.pen(), dye, p[0], p[1], p[2], f, age, seed, null);
    }

    /** A piece {@code along} a pole that stands at x, y, z and leans by {@code tip} towards {@code yaw}, radians. */
    private static void pole(At a, String block, double x, double y, double z, double along, double yaw, double tip, double w, double h, double d, int cut, double tone) {
        a.box(block, x + along * Math.sin(yaw) * Math.sin(tip), y + along * Math.cos(tip), z + along * Math.cos(yaw) * Math.sin(tip), w, h, d, yaw, tip, cut, tone);
    }

    /** Pieces thrown up all round a place. */
    private static void spray(At a, String[] of, double x, double y, double z, int n, double out, double up, double size, double k, int seed) {
        if (k < 0) return;
        for (int i = 0; i < n; i++) {
            double an = 2 * Math.PI * hash(i, seed), far = out * (0.35 + 0.65 * hash(i, seed + 1));
            a.thrown(of[i % of.length], new double[]{x + 0.3 * Math.cos(an), y, z + 0.3 * Math.sin(an)}, new double[]{Math.cos(an) * far, up * (0.5 + 0.7 * hash(i, seed + 2)), Math.sin(an) * far}, size * (0.45 + 0.75 * hash(i, seed + 3)), k, i, false);
        }
    }

    // ---- Goldenreap -----------------------------------------------------------------------------------------------------------

    /** Ripe wheat all about the player; one swing lays it down, and it is sown again. */
    private static void field(At a, double k) {
        for (int i = 0; i < 330; i++) {
            double x = -7 + 15 * hash(i, 1), z = -7 + 9.2 * hash(i, 2), r = Math.hypot(x, z);
            if (r < 0.9) continue;
            double cut = 1.5 + 13 * ((Math.atan2(x, z) + 2 * Math.PI) % (2 * Math.PI)) / (2 * Math.PI), high = 0.75 + 0.3 * hash(i, 3), sway = 0.07 * Math.sin(k * 0.12 + x), lean = 6.28 * hash(i, 4);
            if (r > 5.6 || k < cut) {
                pole(a, STRAW, x, 0, z, high / 2, lean, sway, 0.055, high, 0.055, i, 1);
                pole(a, EAR, x, 0, z, high, lean, sway, 0.13, 0.26, 0.13, i, 1.1);
                continue;
            }
            a.box(STRAW, x, 0.07, z, 0.06, 0.14, 0.06, lean, 0, i, 0.8);
            double grows = 0.34 * Ease.soft(cut + 14, cut + 30, k);
            a.box("block/lime_concrete_powder", x + 0.12, grows / 2, z, 0.05, grows, 0.05, lean, 0, i, 1);
            if (i % 2 == 0) a.thrown(EAR, new double[]{x, 0.6, z}, new double[]{-x * 0.012 + 0.04 * hash(i, 5), 0.16 + 0.2 * hash(i, 6), -z * 0.012}, 0.16 + 0.16 * hash(i, 7), k - cut, i, false);
        }
    }

    private static void scythe(At a, double k) {
        for (int n = 0; n < 3; n++) {
            double t = k - 1 - 5 * n, g = a.s().grown();
            int side = n % 2 == 0 ? 1 : -1;
            if (t >= 0 && t < BladeFx.TICKS + 6) fx(a, ApexFx.SLASH, Dye.GOLD, 0, 0.75 + 0.2 * n, 0, t * 0.75, 7 + n, a.s().yaw() - 74, (3.4 + 0.5 * n) * g, -80 * side, 80 * side, 12 * side, 0.4 * g, 1.5 * g);
        }
        for (int i = 0; i < 70; i++) { // the grass it went through
            double an = -0.5 + 2.4 * hash(i, 1), r = 1 + 3.6 * hash(i, 2), late = 2 + 10 * hash(i, 3), x = Math.sin(an) * r, z = Math.cos(an) * r - 0.4;
            if (k > late) a.thrown(i % 3 == 0 ? EAR : i % 3 == 1 ? "block/moss_block" : STRAW, new double[]{x, 0.3, z}, new double[]{0.05 + 0.1 * hash(i, 4), 0.12 + 0.22 * hash(i, 5), 0.08 * (hash(i, 6) - 0.5)}, 0.08 + 0.17 * hash(i, 7), k - late, i, false);
        }
    }

    // ---- the Rootcrown Hart --------------------------------------------------------------------------------------------------

    /** A whole tree goes over behind the player, and a young one comes up where it stood. */
    private static void tree(At a, double k) {
        double x = -1.7, z = -1.9, yaw = -1.95, down = Ease.in(3, 25, k), bump = k > 25 ? 0.07 * Math.exp(-(k - 25) * 0.18) * Math.abs(Math.sin((k - 25) * 0.45)) : 0, tip = 1.5 * down - bump;
        a.box("block/oak_log", x, 0.3, z, 0.95, 0.6, 0.95, yaw, 0, 1, 1);
        a.box("block/oak_log_top", x, 0.605, z, 0.93, 0.02, 0.93, yaw, 0, 1, 1.1);
        for (int i = 0; i < 6; i++) pole(a, "block/oak_log", x, 0.55, z, 0.5 + i, yaw, tip, 0.9, 1, 0.9, 0, 1);
        double up = Math.cos(tip), out = Math.sin(tip);
        for (int i = 0; i < 74; i++) {
            double an = 2.39996 * i, h = 4.1 + 3.4 * hash(i, 1), r = (h > 6.6 ? 1 : 1.9) * Math.sqrt(hash(i, 2)), side = Math.cos(an) * r, front = Math.sin(an) * r, size = 0.85 + 0.35 * hash(i, 3);
            double ax = h * out + front * up, y = Math.max(size * 0.35, 0.55 + h * up - front * out);
            a.box(i % 9 == 0 ? "block/flowering_azalea_leaves" : "block/azalea_leaves", x + ax * Math.sin(yaw) + side * Math.cos(yaw), y, z + ax * Math.cos(yaw) - side * Math.sin(yaw), size, size, size, yaw + i % 4 * 0.1, tip, i, 1);
        }
        spray(a, new String[]{"block/oak_planks", "block/oak_log"}, x, 0.6, z, 22, 0.12, 0.2, 0.18, k, 20);
        for (int i = 0; i < 46; i++) { // where it comes down
            double h = 7 * hash(i, 31), an = 6.28 * hash(i, 32);
            if (k > 24) a.thrown(LEAVES[i % 3], new double[]{x + h * Math.sin(yaw), 0.3, z + h * Math.cos(yaw)}, new double[]{0.1 * Math.cos(an), 0.12 + 0.24 * hash(i, 33), 0.1 * Math.sin(an) + 0.03}, 0.1 + 0.2 * hash(i, 34), k - 24, i, false);
        }
        double young = Ease.out(38, 48, k);
        a.box("block/oak_log", x + 0.9, 0.3 * young, z + 0.8, 0.1 * young, 0.6 * young, 0.1 * young, 0.4, 0, 2, 1);
        for (int i = 0; i < 5; i++) a.box("block/azalea_leaves", x + 0.9 + 0.17 * Math.cos(i * 1.3), (0.5 + 0.1 * i) * young, z + 0.8 + 0.17 * Math.sin(i * 1.3), 0.34 * young, 0.3 * young, 0.34 * young, i, 0, i, 1.15);
    }

    private static void toss(At a, double k) {
        for (int n = 0; n < 2; n++) {
            double[] f = foe("hart", n, 0);
            double t = k - (n == 0 ? 3 : 5);
            if (t < 0) continue;
            fx(a, ApexFx.BURST, Dye.EARTH, f[0], 0, f[2], t, 5 + n, 1.3);
            spray(a, TURF, f[0], 0.1, f[2], 24, 0.13, 0.42, 0.32, t, 40 + 10 * n);
            for (int i = 0; i < 7; i++) { // roots that came up after them
                double an = i * 0.9 + n, out = Ease.out(0, 6, t) * (1 - 0.8 * Ease.soft(34, 60, t)), tip = 0.55 + 0.25 * hash(i, 9);
                for (int j = 0; j < 4; j++) pole(a, "block/oak_log", f[0] + 0.25 * Math.sin(an), -0.1, f[2] + 0.25 * Math.cos(an), (0.2 + 0.42 * j) * out, an, tip * (1 + 0.12 * j), (0.26 - 0.055 * j) * out, 0.48 * out, (0.26 - 0.055 * j) * out, i, 0.9);
            }
        }
    }

    // ---- the Sunmane Sovereign ------------------------------------------------------------------------------------------------

    /** A mane of light opens behind the player, and the dry grass bows away from the call. */
    private static void mane(At a, double k) {
        double out = Ease.out(0, 9, k), breath = 1 + 0.03 * Math.sin(k * 0.12);
        for (int i = 0; i < 26; i++) {
            double an = 2 * Math.PI * i / 26 + k * 0.004, far = (i % 2 == 0 ? 1.55 : 1.05) * out * breath, thick = i % 2 == 0 ? 0.24 : 0.17;
            for (int j = 0; j < 3; j++) {
                double r = 1.5 + far * (j + 0.5) / 3;
                String b = j == 0 ? "block/gold_block" : j == 1 ? "block/shroomlight" : "block/orange_wool";
                a.box(b, -0.1 + r * Math.sin(an), 1.45 + r * Math.cos(an), -1.9, thick * (1 - 0.24 * j) * out, far / 3 * 1.02, 0.12, Math.PI / 2, an, i, 1.25);
            }
        }
        for (int i = 0; i < 150; i++) { // savanna grass
            double x = -7 + 15 * hash(i, 1), z = -6.5 + 8.6 * hash(i, 2), r = Math.hypot(x, z);
            if (r < 1.1) continue;
            double hit = k - r * 1.7, bow = 1.05 * Ease.out(0, 4, hit) * (1 - Ease.soft(8, 34, hit)) + 0.08 * Math.sin(k * 0.1 + x), high = 0.4 + 0.35 * hash(i, 3);
            pole(a, i % 4 == 0 ? EAR : STRAW, x, 0, z, high / 2, Math.atan2(x, z), bow, 0.06, high, 0.06, i, 0.95);
        }
        for (int i = 0; i < 40; i++) { // dust the call drives before it
            double an = 2 * Math.PI * hash(i, 11), late = 2 + 4 * hash(i, 12);
            if (k > late) a.thrown(i % 2 == 0 ? "block/sand" : "block/red_sand", new double[]{Math.cos(an) * 1.3, 0.1, Math.sin(an) * 1.3}, new double[]{Math.cos(an) * 0.2, 0.05 + 0.1 * hash(i, 13), Math.sin(an) * 0.2}, 0.07 + 0.12 * hash(i, 14), k - late, i, false);
        }
    }

    private static void fire(At a, double k) {
        FxPen pen = a.pen();
        pen.dye = Dye.FIRE;
        double g = a.s().grown();
        for (int row = 0; row < 9; row++) for (int i = 0; i < 5 + row; i++) { // it runs out over the grass in a fan
            double r = 1.1 + row * 0.72, late = 2 + row * 1.7, t = k - late;
            if (t < 0) continue;
            double an = 1.42 + ((i + 0.5) / (5 + row) - 0.5) * 1.25, own = (row * 7 + i) * 0.618 % 1, high = (1.15 - 0.03 * row) * (0.6 + 0.6 * own) * Ease.out(0, 4, t) * (1 - 0.72 * Ease.soft(16, 60, t));
            double[] p = a.of(Math.sin(an) * r, 0, Math.cos(an) * r);
            FireFx.flame(pen, p[0], p[1], p[2], high * g, own, k);
        }
        if (k < BladeFx.TICKS + 6) fx(a, ApexFx.CLAWS, Dye.FIRE, 0, 0.9, 0, k * 0.8, 4, a.s().yaw() - 76, 3.2 * g, -75, 75, 14, 0.5 * g, 1.5 * g);
        for (int i = 0; i < 44; i++) { // embers
            double late = 3 + 30 * hash(i, 1), an = 0.9 + 1.1 * hash(i, 2), r = 1 + 5.5 * hash(i, 3), t = k - late;
            if (t < 0 || t > 40) continue;
            a.cube(i % 2 == 0 ? "block/shroomlight" : "block/ochre_froglight_side", Math.sin(an) * r + 0.2 * Math.sin(t * 0.2 + i), 0.3 + t * (0.05 + 0.05 * hash(i, 4)), Math.cos(an) * r, 0.11 * (1 - t / 40), i, t * 0.2, i, true);
        }
    }

    // ---- the Dunesting Tyrant -------------------------------------------------------------------------------------------------

    /** The player snaps up a whole chest and swings it over their head. */
    private static void chest(At a, double k) {
        double up = Ease.soft(4, 13, k), over = Ease.out(4, 15, k), x = -0.15 + 0.1 * Math.sin(k * 0.11) * up, y = 0.44 + 1.28 * over + 0.03 * Math.sin(k * 0.2) * up, z = 1.35 - 0.75 * up, yaw = 0.25 + 0.06 * Math.sin(k * 0.13) * up, tip = -0.12 * Math.sin(Math.PI * up);
        double open = 0.42 * Ease.out(13, 17, k) * (1 - 0.6 * Ease.soft(17, 26, k));
        a.box("block/oak_planks", x, y, z, 0.92, 0.58, 0.92, yaw, tip, 2, 1.05);
        for (int e = -1; e <= 1; e += 2) for (int f = -1; f <= 1; f += 2) a.box("block/dark_oak_planks", x + 0.42 * e * Math.cos(yaw) + 0.42 * f * Math.sin(yaw), y, z - 0.42 * e * Math.sin(yaw) + 0.42 * f * Math.cos(yaw), 0.13, 0.62, 0.13, yaw, tip, 3, 1);
        double lx = x - 0.46 * Math.sin(yaw), lz = z - 0.46 * Math.cos(yaw), ly = y + 0.3, c = Math.cos(-open), n = Math.sin(-open); // the lid turns about its back edge
        double fy = 0.46 * -n + 0.13 * c, ff = 0.46 * c + 0.13 * n;
        a.box("block/dark_oak_planks", lx + ff * Math.sin(yaw), ly + fy, lz + ff * Math.cos(yaw), 0.96, 0.26, 0.96, yaw, -open, 4, 1.1);
        a.box("block/iron_block", x + 0.49 * Math.sin(yaw), y + 0.27 + 0.7 * Math.sin(open), z + 0.49 * Math.cos(yaw), 0.17, 0.26, 0.09, yaw, 0, 1, 1.1);
        if (open > 0.05) a.box("block/gold_block", x, y + 0.31, z, 0.8, 0.1, 0.8, yaw, 0, 2, 1.3);
        String[] goods = {"block/gold_block", "block/diamond_block", "block/emerald_block", "block/gold_block", "block/raw_gold_block"};
        for (int i = 0; i < 14; i++) if (k > 13) {
            double an = 6.28 * hash(i, 1);
            a.thrown(goods[i % 5], new double[]{x, y + 0.4, z}, new double[]{0.07 * Math.cos(an), 0.13 + 0.1 * hash(i, 2), 0.07 * Math.sin(an) + 0.02}, 0.1 + 0.08 * hash(i, 3), k - 13, i, true);
        }
        fx(a, ApexFx.BURST, Dye.SAND, -0.15, 0, 1.2, k, 3, 1.4);
        spray(a, new String[]{"block/sand", "block/red_sand", "block/sandstone_top"}, -0.15, 0.1, 1.2, 34, 0.13, 0.3, 0.2, k, 50);
    }

    /** A great tail comes over the player's back and down on what stands before them. */
    private static void sting(At a, double k) {
        double hit = Ease.in(0, 3.5, k), back = Ease.soft(24, 46, k), quiver = 0.05 * Math.sin(k * 2.1) * Math.exp(-Math.max(0, k - 4) * 0.12);
        double[] from = {-0.7, 0.2, -1.3}, high = {-0.3 + 0.5 * hit, 5.6 - 0.6 * hit, -0.6}, raised = {1.6, 3.7, 0.3}, struck = {2.35, 0.75, 1.05}, end = new double[3];
        double go = hit * (1 - back);
        for (int i = 0; i < 3; i++) end[i] = raised[i] + (struck[i] - raised[i]) * go;
        double[] was = null;
        for (int i = 0; i <= 16; i++) {
            double u = i / 16.0, v = 1 - u, size = 0.62 - 0.3 * u;
            double[] p = new double[3];
            for (int n = 0; n < 3; n++) p[n] = v * v * from[n] + 2 * u * v * high[n] + u * u * end[n];
            p[1] += quiver * u;
            if (was != null) {
                double dx = p[0] - was[0], dy = p[1] - was[1], dz = p[2] - was[2], flat = Math.hypot(dx, dz), yaw = Math.atan2(dx, dz), pitch = Math.atan2(flat, dy), l = Math.sqrt(flat * flat + dy * dy);
                boolean tip = i > 14;
                a.box(tip ? "block/blackstone" : i % 2 == 0 ? "block/orange_terracotta" : "block/cut_red_sandstone", (p[0] + was[0]) / 2, (p[1] + was[1]) / 2, (p[2] + was[2]) / 2, tip ? 0.5 - 0.2 * (i - 14) : size, l * 1.12, tip ? 0.5 - 0.2 * (i - 14) : size, yaw, pitch, i, i % 2 == 0 ? 1 : 1.12);
                if (!tip && i % 2 == 0) a.box("block/blackstone", (p[0] + was[0]) / 2, (p[1] + was[1]) / 2, (p[2] + was[2]) / 2, size * 0.5, l * 0.5, size * 1.25, yaw, pitch, i, 1);
            }
            was = p;
        }
        double t = k - 3.5;
        if (t < 0) return;
        spray(a, new String[]{"block/lime_concrete_powder", "block/verdant_froglight_side"}, struck[0], struck[1], struck[2], 26, 0.12, 0.24, 0.17, t, 60);
        spray(a, new String[]{"block/sand", "block/red_sand", "block/sandstone_top"}, struck[0], 0.1, struck[2], 40, 0.15, 0.34, 0.34, t, 70);
        fx(a, ApexFx.BURST, Dye.SAND, struck[0], 0, struck[2], t, 9, 1.5);
    }

    // ---- the Frostmane Colossus -----------------------------------------------------------------------------------------------

    /** Snow builds a way up and off, one step after the other. */
    private static void ramp(At a, double k) {
        for (int i = 0; i < 14; i++) {
            double t = k - 1 - 1.7 * i, in = Ease.out(0, 5, t), x = -1.35 - 0.46 * i, y = 0.2 + 0.4 * i, z = -0.6 - 0.3 * i;
            if (t < 0) continue;
            double yaw = -2.0, low = y - 1.6 * (1 - in);
            for (int s = -1; s <= 1; s++) a.box(SNOW, x + 0.95 * s * Math.cos(yaw), low, z - 0.95 * s * Math.sin(yaw), 0.95 * in, 0.42 * in, 0.72 * in, yaw, 0, i + s + 1, 1);
            a.box("block/blue_ice", x, low - 0.27 * in, z, 2.7 * in, 0.16 * in, 0.6 * in, yaw, 0, i, 1);
            for (int s = -1; s <= 1; s += 2) { // a rail of clear ice along both sides
                a.box("block/blue_ice", x + 1.4 * s * Math.cos(yaw), low + 0.12 * in, z - 1.4 * s * Math.sin(yaw), 0.2 * in, 0.5 * in, 0.7 * in, yaw, 0, i, 1.5);
                if (i % 3 == 1) a.cube("block/sea_lantern", x + 1.4 * s * Math.cos(yaw), low + 0.55 * in, z - 1.4 * s * Math.sin(yaw), 0.22 * in, yaw, 0.6, i, true);
            }
            for (int s = 0; s < 3 && i > 1; s++) { // icicles under it
                double l = (0.35 + 0.8 * hash(i, 20 + s)) * in, off = -1 + s + 0.4 * hash(i, 30 + s);
                a.box(ICE, x + off * Math.cos(yaw), low - 0.2 - l / 2, z - off * Math.sin(yaw), 0.16, l, 0.16, yaw, 0, i, 1);
                a.box("block/blue_ice", x + off * Math.cos(yaw), low - 0.2 - l, z - off * Math.sin(yaw), 0.08, 0.3 * in, 0.08, yaw, 0, i, 1.1);
            }
            for (int j = 0; j < 3; j++) a.thrown(SNOW, new double[]{x, y, z}, new double[]{0.1 * (hash(i, 40 + j) - 0.5), 0.1 + 0.1 * hash(i, 44 + j), 0.12 * (hash(i, 48 + j) - 0.3)}, 0.1 + 0.12 * hash(i, 52 + j), t, i, false);
        }
        fx(a, ApexFx.BURST, Dye.SNOW, 0, 0, 0.4, k, 3, 1.4);
        snowfall(a, k);
    }

    private static void snowfall(At a, double k) {
        for (int i = 0; i < 60; i++) {
            double fall = (hash(i, 61) + k * (0.006 + 0.005 * hash(i, 62))) % 1;
            a.cube(SNOW, -6 + 13 * hash(i, 63) + 0.3 * Math.sin(k * 0.05 + i), 5.5 * (1 - fall), -5 + 7.5 * hash(i, 64), 0.05 + 0.04 * hash(i, 65), i, k * 0.03, i, false);
        }
    }

    /** A lump of ice as big as they are goes over the player's head, through whoever is there, and shatters. */
    private static void boulder(At a, double k) {
        double lands = 8, ends = 15, u = Math.min(1, k / lands), v = Ease.line(lands, ends, k), x = -0.4 + 3.7 * u + 2.4 * v, y = 2.7 + 1.5 * Math.sin(Math.PI * Math.min(1, u * 1.05)) - 2.0 * u * u, z = -0.4 + 1.1 * u - 0.3 * v, roll = k * 0.32;
        if (k < ends) {
            String[] skin = {ICE, "block/blue_ice", ICE};
            for (int i = 0; i < 3; i++) a.box(skin[i], x, Math.max(0.72, y), z, 1.35 - 0.06 * i, 1.35 - 0.06 * i, 1.35 - 0.06 * i, Math.PI / 2 + 0.5 * i, roll + 0.8 * i, i, 1.05);
            a.box(SNOW, x, Math.max(0.72, y) + 0.1, z, 1.2, 1.2, 1.2, 1.9, roll + 2.1, 4, 1.05);
        }
        if (k > lands) for (int i = 0; i < 16; i++) { // spikes stand up where it went
            double t = k - lands - i * 0.45, in = Ease.out(0, 4, t), px = 2.9 + 0.2 * i, l = (0.5 + 0.9 * hash(i, 1)) * in, yaw = 6.28 * hash(i, 2), pz = 0.75 - 0.02 * i + 0.9 * (hash(i, 3) - 0.5);
            if (t < 0) continue;
            pole(a, i % 3 == 0 ? "block/blue_ice" : ICE, px, -0.05, pz, l * 0.4, yaw, 0.35, 0.3 * in, l * 0.8, 0.3 * in, i, 1);
            pole(a, ICE, px, -0.05, pz, l * 0.95, yaw, 0.35, 0.16 * in, l * 0.5, 0.16 * in, i, 1.15);
        }
        spray(a, new String[]{SNOW, ICE}, 3.3, 0.1, 0.7, 30, 0.14, 0.26, 0.26, k - lands, 70);
        spray(a, new String[]{ICE, "block/blue_ice", ICE, SNOW}, 5.7, 0.7, 0.4, 46, 0.19, 0.3, 0.46, k - ends, 80);
        snowfall(a, k);
    }

    // ---- the Vinefang Stalker --------------------------------------------------------------------------------------------------

    /** A ledge, and a vine that rolls down it to the player's feet and bursts into flower. */
    private static void vine(At a, double k) {
        GrantFx.wall(a, -10, 1, -2, CLIFF, 0, 0);
        double x = -2.35, z = -1.8, top = 7.4, low = top - (top - 0.1) * Ease.in(0, 9, k);
        for (int i = 0; i < 38; i++) {
            double y = top - 0.2 * i;
            if (y < low) break;
            double sway = 0.12 * Math.sin(y * 1.1 + k * 0.06) + 0.3 * Math.sin(y * 0.6) * Math.exp(-Math.max(0, k - 9) * 0.1);
            for (int s = -1; s <= 1; s += 2) a.box(s < 0 ? "block/lime_terracotta" : "block/moss_block", x + sway + 0.17 * s * Math.sin(y * 2.2), y, z + 0.12 + 0.1 * s * Math.cos(y * 2.2), 0.26, 0.24, 0.24, 0, 0, i, 1.35);
            double since = k - 9 - (top - y) * 0.9, in = Ease.out(0, 7, since);
            for (int s = -1; s <= 1; s += 2) if (hash(i, 2 + s) > 0.2) a.box("block/azalea_leaves", x + sway + s * 0.46 * in, y + 0.05, z + 0.12, 0.62 * in, 0.36 * in, 0.14, 0, 0, i, 1.5);
            if (i % 4 == 1) {
                double fx = x + sway + (i % 8 == 1 ? 0.3 : -0.3);
                for (int q = 0; q < 2; q++) a.box("block/pink_wool", fx, y, z + 0.3, (q == 0 ? 0.46 : 0.2) * in, (q == 0 ? 0.2 : 0.46) * in, 0.12, 0, 0, i, 1.5);
                a.cube("block/shroomlight", fx, y, z + 0.4, 0.16 * in, 0, 0, i, true);
            }
        }
        if (k < 11) a.box("block/lime_terracotta", x, Math.max(0.3, low), z + 0.2, 0.7 * (1 - k / 16), 0.6 * (1 - k / 16), 0.5, 0, 0, 3, 1);
        for (int v = 0; v < 6; v++) for (int j = 0; j < 4 + 3 * hash(v, 5); j++) a.box("block/azalea_leaves", -8.6 + 1.25 * v, 6.7 - 0.5 * j, -1.92, 0.42 - 0.05 * j, 0.52, 0.12, 0, 0, v + j, 0.9);
        for (int i = 0; i < 34; i++) { // leaves shaken down
            double t = k - 2 - 16 * hash(i, 1), y = 6.5 - t * (0.05 + 0.04 * hash(i, 2));
            if (t > 0 && y > 0.05) a.box(LEAVES[i % 3], -4.5 + 6.5 * hash(i, 3) + 0.3 * Math.sin(t * 0.12 + i), y, -1.4 + 1.6 * hash(i, 4), 0.16, 0.05, 0.13, t * 0.1 + i, 0.5 * Math.sin(t * 0.15), i, 1.1);
        }
    }

    /** The ground gives where the player comes down. */
    private static void drop(At a, double k) {
        double t = k - 5;
        for (int i = 0; i < 26; i++) { // leaves fall with them
            double y = 5 - Math.max(0, k) * (0.12 + 0.1 * hash(i, 1)) - 1.5 * hash(i, 2);
            if (y > 0.05) a.box(LEAVES[i % 3], -1.6 + 3.6 * hash(i, 3), y, -1.6 + 2.6 * hash(i, 4), 0.2, 0.06, 0.16, k * 0.2 + i, 0.6 * Math.sin(k * 0.3 + i), i, 1.1);
        }
        if (t < 0) return;
        fx(a, ApexFx.SPLASH, Dye.LEAF, 0, 0, 0, t, 5, 1.1 * a.s().grown(), 1.6 * a.s().grown());
        for (int ring = 0; ring < 2; ring++) for (int i = 0; i < 9 + 5 * ring; i++) { // slabs of ground stand on edge about them
            double an = 2 * Math.PI * (i + 0.5 * ring) / (9 + 5 * ring), r = 1.35 + 0.85 * ring, in = Ease.out(ring * 2, 5 + ring * 2, t), tip = (0.75 - 0.2 * ring) * in;
            a.box(i % 3 == 0 ? "block/rooted_dirt" : i % 3 == 1 ? "block/dirt" : "block/moss_block", Math.sin(an) * r, 0.12 * in, Math.cos(an) * r, 0.8, 0.24 * in, 0.62, an + Math.PI, tip, i, 1);
        }
        spray(a, TURF, 0, 0.1, 0, 44, 0.17, 0.34, 0.36, t, 80);
        spray(a, LEAVES, 0, 0.4, 0, 30, 0.13, 0.4, 0.2, t, 90);
    }

    // ---- the Nightbellow --------------------------------------------------------------------------------------------------------

    /** A cave's face, in which one ore after another lights up as the click gets there. */
    private static void ores(At a, double k) {
        for (int x = -10; x <= 13; x++) for (int y = 0; y < 8; y++) {
            boolean ore = hash(x, y * 3 + 1) > 0.76 && y > 0;
            double r = Math.hypot(x, y - 1.3);
            if (!ore) {
                a.box(CAVE[(int) (7 * hash(x, y))], x, y + 0.5, -5.5 - 0.25 * hash(x, y + 40), 1, 1, 1, 0, 0, 0, 0.8);
                continue;
            }
            double lit = Ease.out(0, 5, k - 3 - r * 1.35), pulse = 1 + 0.05 * Math.sin(k * 0.12 + x);
            String b = ORES[(int) (6 * hash(x, y + 9))];
            if (lit > 0.3) a.cube(b, x, y + 0.5, -5.45, (1 + 0.12 * lit) * pulse, 0, 0, 0, true);
            else a.box(CAVE[0], x, y + 0.5, -5.5, 1, 1, 1, 0, 0, 0, 0.8);
        }
        for (int n = 0; n < 3; n++) { // the clicks themselves, on their way over the rock
            double t = k - 1 - 5 * n, r = t * 0.62;
            if (t < 0 || r > 13) continue;
            int count = 30 + (int) (r * 8);
            for (int i = 0; i < count; i++) {
                double an = 2 * Math.PI * i / count, y = 1.3 + r * Math.sin(an), x = r * Math.cos(an);
                if (y > 0.05 && y < 8.2 && x > -10 && x < 13) a.cube("block/sea_lantern", x, y, -4.9, 0.12 * (1 - r / 16), an, 0.6, i, true);
            }
        }
    }

    private static final double[][] TORCHES = {{-1.5, 0.9}, {1.6, 2.0}, {3.4, 1.6}, {-2.6, -0.8}, {5.2, -0.6}, {1.5, -1.6}};

    /** Every torch about them goes out, one after the other. */
    private static void snuff(At a, double k) {
        for (int i = 0; i < TORCHES.length; i++) {
            double x = TORCHES[i][0], z = TORCHES[i][1], out = 9 + 5 * i, t = k - out;
            a.box("block/oak_log", x, 0.45, z, 0.13, 0.9, 0.13, 0.3 * i, 0, i, 0.9);
            a.box("block/spruce_log", x, 0.08, z, 0.4, 0.16, 0.4, 0.3 * i, 0, i, 0.8);
            if (t < 0) {
                double[] p = a.of(x, 0.9, z);
                a.pen().dye = Dye.FIRE;
                FireFx.flame(a.pen(), p[0], p[1], p[2], 0.95 * a.s().grown() * (1 + 0.15 * Math.sin(k * 0.9 + i)) * (1 - 0.75 * Ease.soft(-4, 0, t)), i * 0.37 % 1, k);
                continue;
            }
            a.cube("block/magma", x, 0.95, z, 0.13, 0.3, 0, i, t < 14);
            for (int j = 0; j < 9; j++) { // a thread of smoke
                double age = t - j * 2.2;
                if (age > 0 && age < 40) a.cube(j % 2 == 0 ? "block/gray_concrete_powder" : "block/light_gray_concrete_powder", x + 0.16 * Math.sin(age * 0.16 + i), 1 + age * 0.055, z + 0.1 * Math.cos(age * 0.13), 0.2 * Math.sin(Math.PI * Math.min(1, age / 40 + 0.12)), age * 0.1, 0.3, j, false);
            }
        }
        for (int i = 0; i < 70; i++) { // the dark itself, drawn in about them
            double in = Ease.soft(4, 30, k), an = i * 2.39996 + k * 0.03, r = 4.4 - 2.9 * in + 0.5 * hash(i, 1), y = 0.15 + 2.3 * hash(i, 2) + 0.12 * Math.sin(k * 0.1 + i);
            a.cube(i % 3 == 0 ? "block/black_concrete_powder" : i % 3 == 1 ? "block/black_wool" : "block/purple_concrete", Math.sin(an) * r, y, Math.cos(an) * r, (0.1 + 0.16 * hash(i, 3)) * in, an, k * 0.05 + i, i, false);
        }
    }

    // ---- the Tidecrown Elder ----------------------------------------------------------------------------------------------------

    /** A bubble round the player, who floats in it, with fish about them. */
    private static void bubble(At a, double k) {
        double big = 1.75 * Ease.out(0, 9, k) * (1 + 0.025 * Math.sin(k * 0.22)), cy = 0.55 + 1.05 * Ease.out(0, 14, k);
        for (int i = 0; i < 132; i++) { // its rim, as whoever looks on sees it
            double an = 2 * Math.PI * i / 132, r = big * (1 + 0.03 * Math.sin(an * 3 + k * 0.16) + 0.015 * Math.sin(an * 5 - k * 0.23));
            boolean glint = Math.abs(an - 0.55) < 0.32 || Math.abs(an - 5.6) < 0.1;
            a.cube(glint ? "block/quartz_block_top" : i % 3 == 0 ? "block/sea_lantern" : "block/light_blue_concrete", r * Math.sin(an), Math.max(0.05, cy + r * Math.cos(an)), 0.25, glint ? 0.13 : 0.095, 0, an, i, true);
        }
        for (int i = 0; i < 26; i++) { // and the shine inside it
            double an = -0.95 + 0.85 * i / 25.0, r = big * 0.8;
            a.cube("block/quartz_block_top", r * Math.sin(an), cy + r * Math.cos(an), 0.8, 0.1 * Math.sin(Math.PI * (i + 1) / 27.0), 0, an, i, true);
        }
        for (int i = 0; i < 70; i++) {
            double y = 1 - 2 * (i + 0.5) / 70, r = Math.sqrt(1 - y * y), an = i * 2.39996 + k * 0.012;
            a.cube(i % 2 == 0 ? "block/sea_lantern" : "block/light_blue_concrete", Math.sin(an) * r * big, Math.max(0.04, cy + y * big), Math.cos(an) * r * big, 0.045, an, y, i, true);
        }
        for (int i = 0; i < 44; i++) { // small ones, on their way up
            double life = 30 + 30 * hash(i, 1), u = (k / life + hash(i, 2)) % 1, s = 0.07 + 0.14 * hash(i, 3);
            if (k < life * u) continue;
            a.cube(i % 3 == 0 ? "block/sea_lantern" : "block/light_blue_concrete", -5.5 + 12 * hash(i, 4) + 0.15 * Math.sin(k * 0.15 + i), 0.1 + 5.2 * u, -4 + 5.5 * hash(i, 5), s, i, 0.5, i, true);
        }
        for (int i = 0; i < 24; i++) { // a reef comes up behind them
            double x = -6.5 + 13.5 * i / 23.0, in = Ease.out(2 + 0.4 * i, 12 + 0.4 * i, k), h = (0.5 + 1.7 * hash(i, 11)) * in, z = -4.6 - 1.4 * hash(i, 12);
            for (int j = 0; j < 3; j++) a.box(CORAL[(i * 3 + j) % 5], x + (hash(i, 13 + j) - 0.5) * 0.7, h * (0.2 + 0.32 * j), z + 0.25 * j, (0.95 - 0.24 * j) * in, h * 0.48, (0.95 - 0.24 * j) * in, i + j, 0, i, 1);
        }
        String[][] scales = {{"block/orange_wool", "block/white_wool"}, {"block/yellow_wool", "block/blue_wool"}, {"block/light_blue_wool", "block/yellow_wool"}};
        for (int i = 0; i < 9; i++) {
            double an = i * 0.7 + k * (0.035 + 0.006 * (i % 3)) + 0.3, r = 2.5 + 0.35 * (i % 3), y = 0.9 + 0.32 * (i * 5 % 7) + 0.1 * Math.sin(k * 0.1 + i), in = Ease.out(6 + i, 14 + i, k), x = Math.sin(an) * r, z = Math.cos(an) * r * 0.8, way = an + Math.PI / 2, beat = 0.5 * Math.sin(k * 0.6 + i);
            a.box(scales[i % 3][0], x, y, z, 0.13 * in, 0.25 * in, 0.4 * in, way, 0, i, 1.7);
            a.box(scales[i % 3][1], x, y, z, 0.14 * in, 0.26 * in, 0.09 * in, way, 0, i, 1.8);
            a.box(scales[i % 3][1], x - 0.28 * in * Math.sin(way), y, z - 0.28 * in * Math.cos(way), 0.04 * in + 0.02, 0.24 * in, 0.2 * in, way + beat, 0, i, 1.7);
        }
    }

    private static void wave(At a, double k) {
        for (int n = 0; n < 2; n++) { // two rings of water run out, one behind the other
            double t = k - 3 - 11 * n, r = 0.8 + 0.27 * t, up = Ease.out(0, 5, t) * (1 - Ease.soft(17, 32, t));
            if (t < 0 || up < 0.03) continue;
            int count = 20 + (int) (r * 7);
            for (int i = 0; i < count; i++) {
                double an = 2 * Math.PI * i / count, x = Math.sin(an), z = Math.cos(an), front = Ease.soft(0.1, 0.9, z), wide = 2 * Math.PI * r / count * 1.12;
                double high = (1.9 - 0.5 * n) * up * (1 - 0.62 * front) * (1 + 0.14 * Math.sin(an * 5 + k * 0.4));
                for (int j = 0; j < 4; j++) { // it stands up, and curls over at the top
                    double u = (j + 0.5) / 4, out = r + 0.75 * high * u * u, size = high / 4;
                    double[] p = a.of(x * out, high * u, z * out);
                    double g = a.s().grown();
                    a.pen().box(j == 3 ? "block/light_blue_concrete" : j == 2 ? "block/packed_ice" : j == 1 ? "block/blue_ice" : "block/blue_concrete", p[0], p[1], p[2], wide * g, size * 1.05 * g, (0.42 - 0.07 * j) * g, a.turn() + an, 0.5 * u, i + j, 0.75 + 0.08 * j, true);
                }
                a.cube(i % 2 == 0 ? "block/sea_lantern" : "block/quartz_block_top", x * (r + 0.85 * high), high * (1 + 0.04 * Math.sin(i * 2.1 + k)), z * (r + 0.85 * high), 0.17 * up, an, 0.5, i, true);
            }
        }
        for (int i = 0; i < 90; i++) { // spray off its crest
            double an = 2 * Math.PI * hash(i, 1), late = 4 + 20 * hash(i, 2), r = 1 + (late - 3) * 0.24;
            if (k > late) a.thrown(i % 3 == 0 ? SNOW : i % 3 == 1 ? "block/light_blue_concrete_powder" : "block/packed_ice", new double[]{Math.sin(an) * r, 1.3, Math.cos(an) * r}, new double[]{0.13 * Math.sin(an), 0.1 + 0.2 * hash(i, 3), 0.13 * Math.cos(an)}, 0.07 + 0.16 * hash(i, 4), k - late, i, false);
        }
    }

    // ---- the Ashen Ribwalker ----------------------------------------------------------------------------------------------------

    /** The stones the hand sets one on another, from the player. */
    private static final double[][] ARCH = {{-4.6, 0.5}, {-4.6, 1.5}, {-4.6, 2.5}, {-3.75, 3.2}, {-2.75, 3.45}, {-1.75, 3.2}, {-0.95, 2.5}};

    /** A great hand comes up beside the player and builds, far out of their own reach. */
    private static void grasp(At a, double k) {
        FxPen pen = a.pen();
        double g = a.s().grown(), step = 6.5, from = 9, n = (k - from) / step;
        int at = (int) Math.floor(n);
        double u = n - at;
        double[] rest = {-2.7, 0.0}, over = at >= 0 && at < ARCH.length ? ARCH[at] : null;
        double lean = over == null ? 0 : Math.sin(Math.PI * Math.min(1, u)) * (over[0] - rest[0]) * 0.35;
        double[] p = a.of(rest[0] + lean, 0, -1.5);
        pen.dye = Dye.SOUL;
        for (int i = 0; i < 8; i++) FireFx.flame(pen, p[0] + Math.sin(i * 0.785) * 0.7 * g, p[1], p[2] + Math.cos(i * 0.785) * 0.7 * g, 0.7 * g * Ease.out(0, 5, k), i * 0.618 % 1, k);
        double grip = over == null ? 0.25 : u < 0.55 ? 0.62 : 0.3;
        FireFx.fingers(pen, p[0], p[1], p[2], 0.98 * g, Ease.out(0, 7, k), grip, a.turn(), k * 0.25);
        for (int i = 0; i < ARCH.length; i++) {
            double t = k - from - step * i, in = Ease.soft(0, step * 0.8, t);
            if (t < 0) continue;
            double x = rest[0] + (ARCH[i][0] - rest[0]) * in, y = 2 + (ARCH[i][1] - 2) * in + 0.9 * Math.sin(Math.PI * in);
            a.cube(i == 4 ? "block/chiseled_polished_blackstone" : "block/polished_blackstone_bricks", x, y, -2.1, 0.98, 0.35 * (1 - in), 0.7 * (1 - in), 0, false);
            if (t < step + 8) a.cube("block/sea_lantern", x, y + 0.7, -1.7, 0.1 * (1 - Ease.soft(step, step + 8, t)), t * 0.3, 0.6, i, true);
        }
        fx(a, ApexFx.BURST, Dye.ASH, rest[0], 0, -1.5, k, 4, 1.5);
        ash(a, k);
    }

    private static void ash(At a, double k) {
        for (int i = 0; i < 40; i++) {
            double u = (hash(i, 1) + k * (0.006 + 0.004 * hash(i, 2))) % 1;
            a.cube(i % 3 == 0 ? "block/sea_lantern" : "block/gray_concrete_powder", -6 + 13 * hash(i, 3) + 0.3 * Math.sin(k * 0.06 + i), 5 * u, -5 + 7 * hash(i, 4), 0.08 * Math.sin(Math.PI * u), i, k * 0.04, i, i % 3 == 0);
        }
    }

    private static final double[][] MORE = {{-2.2, -1.3, 0.55}, {1.3, -2.6, 0.5}, {6.4, -1.2, 0.6}, {-3.7, 0.4, 0.45}, {3.1, -2.2, 0.42}};

    private static void hands(At a, double k) {
        FxPen pen = a.pen();
        double g = a.s().grown();
        for (int i = 0; i < 3 + MORE.length; i++) {
            boolean holds = i < 3;
            double[] f = holds ? foe("ribwalker", i, k) : null;
            double x = holds ? f[0] : MORE[i - 3][0], z = holds ? f[2] : MORE[i - 3][1], r = holds ? 1.0 : MORE[i - 3][2], t = k - (holds ? 2 + 3 * i : 7 + 3 * i);
            if (t < 0) continue;
            double up = Ease.out(0, 4, t) - 0.35 * Ease.soft(58, 78, t), shut = holds ? 0.75 * Ease.soft(3, 7, t) : 0.25 + 0.25 * Math.sin(k * 0.12 + i);
            double[] p = a.of(x, 0, holds ? z - 0.35 : z);
            pen.dye = Dye.SOUL;
            for (int j = 0; j < 7; j++) FireFx.flame(pen, p[0] + Math.sin(j * 0.9) * r * g, p[1], p[2] + Math.cos(j * 0.9) * r * g, 0.75 * g * Ease.out(0, 4, t) * (1 - 0.5 * Ease.soft(20, 60, t)), j * 0.618 % 1, k);
            FireFx.fingers(pen, p[0], p[1], p[2], r * g, up, shut, a.turn() + 0.5 * (i % 3 - 1), k * 0.4);
            fx(a, ApexFx.BURST, Dye.ASH, x, 0, z, t, 11 + i, holds ? 1.2 : 0.8);
        }
        ash(a, k);
    }

    // ---- those who are in the way -------------------------------------------------------------------------------------------------

    /** As {@link GrantFx#foe}, or null for one of the first four. */
    static double[] foe(String body, int i, double k) {
        if (body.equals("bellow")) { // they lose the player, and look about for them
            double lost = Ease.soft(12, 26, k), way = i == 0 ? 1 : -1;
            return new double[]{(i == 0 ? 2.5 : 4.3) + 0.4 * Ease.soft(24, 60, k), 0, i == 0 ? 1.1 : 0.1, 90 + lost * 75 * Math.sin(k * 0.075 + 2.4 * i) * way, 0};
        }
        if (body.equals("ribwalker")) {
            double[][] held = {{2.2, 0.7}, {4.7, 0.2}, {-2.5, 0.4}};
            double t = Math.max(0, k - 5 - 3 * i), up = 0.85 * Ease.out(0, 6, t);
            return new double[]{held[i][0], up + 0.03 * Math.sin(k * 0.5 + i) * Ease.soft(0, 6, t), held[i][1], i == 2 ? -40 : 35 + 15 * i, 9 * Math.sin(k * 0.55 + i * 2) * Ease.soft(0, 6, t)};
        }
        double[][] ways = switch (body) { // from where, how fast, and when
            case "mantis" -> new double[][]{{2.5, 1.1, 0.16, 0.36, 0.03, 2}, {4, 0.2, 0.11, 0.32, -0.05, 7}};
            case "hart" -> new double[][]{{1.9, 0.9, 0.05, 0.5, 0, 3}, {3.7, 0.2, 0.07, 0.46, 0.02, 5}};
            case "sun" -> new double[][]{{2.9, 0.9, 0.13, 0.34, 0.02, 4}, {4.5, 0.1, 0.09, 0.36, -0.05, 8}};
            case "dune" -> new double[][]{{2.4, 1.05, 0.17, 0.3, 0.02, 4}, {4.3, 0, 0.09, 0.32, -0.05, 6}};
            case "colossus" -> new double[][]{{3.4, 0.8, 0.12, 0.38, 0.04, 8}, {4.9, 0.3, 0.09, 0.42, -0.07, 12}};
            case "stalker" -> new double[][]{{-1.8, 0.6, -0.12, 0.36, 0, 5}, {1.9, 0.9, 0.13, 0.38, 0.02, 5}};
            case "elder" -> new double[][]{{1.9, 1, 0.17, 0.3, 0.03, 7}, {3.4, 0, 0.15, 0.28, -0.03, 12}, {-2, 0.6, -0.14, 0.3, 0, 7}};
            default -> null;
        };
        if (ways == null) return null;
        double[] w = ways[i % ways.length];
        double f = Math.max(0, k - w[5]), g = 0.018, all = w[3] / g, u = Math.min(f, all), y = Math.max(0, w[3] * u - g * u * u), side = w[2] < 0 ? 1 : -1;
        return new double[]{w[0] + w[2] * u, y, w[1] + w[4] * u, w[2] < 0 ? -90 : i == 0 ? 75 : 110, side * -450 * u / all};
    }
}

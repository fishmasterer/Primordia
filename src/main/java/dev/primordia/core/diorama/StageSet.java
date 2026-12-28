package dev.primordia.core.diorama;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What stands behind a creature where its stage has a place of its own: a tribe's Totem with its tents, or a town's Hall on its square. Pure.
 * It is laid out for a body four blocks long and grows with it. The viewer is on the side z points to, and it is turned to them at the end.
 */
public final class StageSet {
    private StageSet() {}

    /** The tint of what gives light of its own, on top of its colour. */
    public static final int LIT = 0x1000000;
    private static final int PLAIN = 0xFFFFFF;
    /** How far aside the Totem stands. */
    private static final double TOTEM = -2.6;

    /** How large everything is for a creature so many blocks across. */
    public static double scale(double size) { return Math.max(0.4, Math.min(2, size / 4)); }

    /** How far from the middle the ground is trodden. */
    public static double bare(double size) { return 9 * scale(size); }

    public static List<NestBed.Piece> camp(double size, Vec3 back) {
        Yard y = new Yard(scale(size));
        // The Totem, with a face on each of its blocks.
        y.box(TOTEM - 1.1, 0, -8.6, TOTEM + 1.1, 0.5, -6.4, "cobblestone", 0xD8D0C4);
        String[] skins = {"stripped_spruce_log", "orange_terracotta", "stripped_oak_log", "red_terracotta", "stripped_spruce_log"};
        for (int i = 0; i < skins.length; i++) {
            double at = 0.5 + i * 1.15, half = i % 2 == 0 ? 0.6 : 0.7;
            y.box(TOTEM - half, at, -7.5 - half, TOTEM + half, at + 1.15, -7.5 + half, skins[i], PLAIN);
            if (i % 2 == 1) {
                for (int s = -1; s <= 1; s += 2) y.box(TOTEM + s * 0.32 - 0.14, at + 0.6, -6.85, TOTEM + s * 0.32 + 0.14, at + 0.88, -6.7, "glowstone", LIT | 0xFFE2A0);
                y.box(TOTEM - 0.4, at + 0.2, -6.85, TOTEM + 0.4, at + 0.36, -6.72, "bone_block", PLAIN);
            }
        }
        y.box(TOTEM - 2.9, 4.6, -7.8, TOTEM + 2.9, 5.0, -7.2, "spruce_log", PLAIN);
        y.box(TOTEM - 0.4, 6.25, -7.9, TOTEM + 0.4, 7.0, -7.1, "bone_block", PLAIN);
        for (int s = -1; s <= 1; s += 2) y.box(TOTEM + s * 2.4 - 0.4, 3.2, -7.65, TOTEM + s * 2.4 + 0.4, 4.6, -7.55, "red_wool", PLAIN);
        tent(y, 7.5, -10, 5.4, 4.2);
        tent(y, 13.5, -12.5, 4.6, 3.6);
        tent(y, -10.5, -12, 5, 3.9);
        // A fire between them, with its stones.
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9;
            y.box(2.9 + 0.85 * Math.cos(a) - 0.2, 0, -6.6 + 0.85 * Math.sin(a) - 0.2, 2.9 + 0.85 * Math.cos(a) + 0.2, 0.28, -6.6 + 0.85 * Math.sin(a) + 0.2, "cobblestone", PLAIN);
        }
        y.box(2.5, 0, -7, 3.3, 0.55, -6.2, "shroomlight", LIT | 0xFFB45A);
        y.box(2.65, 0.55, -6.85, 3.15, 1.05, -6.35, "shroomlight", LIT | 0xFFD27A);
        y.box(2.8, 1.05, -6.7, 3, 1.4, -6.5, "shroomlight", LIT | 0xFFEFB0);
        return y.turned(back);
    }

    /** Two hides leaning on a ridge, open to the viewer, with a pole at the front. */
    private static void tent(Yard y, double cx, double cz, double wide, double high) {
        int steps = 9;
        for (int i = 0; i < steps; i++) {
            double in = wide / 2 * i / steps, lo = high * i / steps, up = high * (i + 1) / steps;
            for (int s = -1; s <= 1; s += 2) {
                double x = cx + s * (wide / 2 - in), thick = wide / 2 / steps + 0.08;
                y.box(Math.min(x, x - s * thick), lo, cz - 2, Math.max(x, x - s * thick), up, cz + 2, i % 4 == 1 ? "white_terracotta" : "brown_terracotta", i % 4 == 1 ? PLAIN : 0xFFE4C4);
            }
            if (i < steps - 1) y.box(cx - wide / 2 + in, lo, cz - 2, cx + wide / 2 - in, up, cz - 1.9, "brown_terracotta", 0xB09880);
        }
        y.box(cx - 0.12, 0, cz + 1.8, cx + 0.12, high + 0.7, cz + 2.04, "stripped_spruce_log", PLAIN);
    }

    public static List<NestBed.Piece> town(double size, Vec3 back) {
        Yard y = new Yard(scale(size));
        double z = -9.4;
        // The square, as rings of stone that end raggedly.
        String[] stones = {"stone_bricks", "stone_bricks", "cobblestone", "andesite", "stone_bricks"};
        for (int x = -13; x < 13; x++) for (int a = -9; a < 8; a++) {
            int h = Math.floorMod(x * 73856093 ^ a * 19349663, 97);
            if (Math.abs(x + 0.5) > 9 && h % 3 == 0) continue;
            int grey = 0xD4 + h % 5 * 8;
            y.box(x, 0, a, x + 1, 0.03, a + 1, stones[h % 5], grey << 16 | grey - 6 << 8 | grey - 22);
        }
        y.box(-9, 0, z - 1.5, 9, 1.25, z + 0.25, "stone_bricks", PLAIN);
        y.box(-8.5, 1.25, z - 1, 8.5, 6, z, "white_terracotta", 0xFFF0DC);
        for (double x : new double[]{-8.5, -5.5, -2.5, 1.5, 4.5, 7.5}) y.box(x, 1, z, x + 1, 6, z + 0.25, "stripped_dark_oak_log", PLAIN);
        y.box(-9, 5.75, z - 0.2, 9, 6.4, z + 0.4, "stripped_dark_oak_log", PLAIN);
        for (int i = 0; i < 6; i++) y.box(-10 + i * 0.62, 6.4 + i * 0.72, z - 1.5, 10 - i * 0.62, 7.12 + i * 0.72, z + 1 - i * 0.28, "dark_oak_planks", 0xF0E6E6);
        // The door stands lit, up three steps.
        y.box(-1.5, 1.25, z, 1.5, 4.9, z + 0.2, "dark_oak_planks", PLAIN);
        for (int s = 0; s < 2; s++) y.box(-1.25 + s * 1.3, 1.25, z + 0.2, -0.05 + s * 1.3, 4.6, z + 0.26, "orange_concrete_powder", LIT | 0xF0D0A0);
        for (int i = 0; i < 3; i++) y.box(-2.5 - i * 0.25, 0, z + 0.25 + i * 0.5, 2.5 + i * 0.25, 1.05 - i * 0.35, z + 0.75 + i * 0.5, "stone_bricks", 0xF0F0F0);
        for (double x : new double[]{-7, -4, 3, 6}) {
            y.box(x - 0.1, 2.7, z, x + 1.1, 4.6, z + 0.08, "orange_concrete_powder", LIT | 0xFFE4B8);
            y.box(x + 0.44, 2.7, z + 0.08, x + 0.56, 4.6, z + 0.14, "spruce_planks", PLAIN);
            y.box(x - 0.1, 3.58, z + 0.08, x + 1.1, 3.7, z + 0.14, "spruce_planks", PLAIN);
        }
        for (int s = -1; s <= 1; s += 2) {
            y.box(s * 2 - 0.5, 2.1, z + 0.3, s * 2 + 0.5, 5, z + 0.36, "blue_wool", 0xD8E0FF);
            y.box(s * 2 - 0.6, 5, z + 0.25, s * 2 + 0.6, 5.13, z + 0.42, "gold_block", PLAIN);
            for (double[] r : new double[][]{{0.12, 0.42}, {0.27, 0.27}, {0.42, 0.12}}) y.box(s * 2 - r[0], 3.55 - r[1], z + 0.36, s * 2 + r[0], 3.55 + r[1], z + 0.39, "gold_block", LIT | 0xF0C050);
            // A lantern on its post.
            double x = s * 10.4;
            y.box(x - 0.17, 0, z + 4, x + 0.17, 3.4, z + 4.34, "stripped_dark_oak_log", PLAIN);
            y.box(x - 0.3, 3.4, z + 3.87, x + 0.3, 4, z + 4.47, "shroomlight", LIT | 0xFFD488);
            y.box(x - 0.36, 4, z + 3.81, x + 0.36, 4.12, z + 4.53, "dark_oak_planks", PLAIN);
        }
        return y.turned(back);
    }

    /** Lays boxes in pieces no larger than a block, so that a block's picture keeps its size on them. */
    private static final class Yard {
        private final double k;
        private final List<NestBed.Piece> out = new ArrayList<>();

        Yard(double k) { this.k = k; }

        void box(double x0, double y0, double z0, double x1, double y1, double z1, String block, int tint) {
            double[] from = {x0 * k, y0 * k, z0 * k}, to = {x1 * k, y1 * k, z1 * k};
            int[] n = new int[3];
            for (int i = 0; i < 3; i++) n[i] = Math.max(1, (int) Math.ceil(to[i] - from[i] - 1e-6));
            for (int a = 0; a < n[0]; a++) for (int b = 0; b < n[1]; b++) for (int c = 0; c < n[2]; c++) {
                if (a > 0 && a < n[0] - 1 && b > 0 && b < n[1] - 1 && c > 0 && c < n[2] - 1) continue; // nobody sees inside
                int[] at = {a, b, c};
                double[] mid = new double[3], half = new double[3];
                for (int i = 0; i < 3; i++) {
                    double lo = from[i] + at[i], hi = Math.min(to[i], lo + 1);
                    mid[i] = (lo + hi) / 2;
                    half[i] = (hi - lo) / 2;
                }
                out.add(new NestBed.Piece(new OrientedBox(new Vec3(mid[0], mid[1], mid[2]), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), half[0], half[1], half[2], OrientedBox.Paint.WHITE), block, tint));
            }
        }

        List<NestBed.Piece> turned(Vec3 back) {
            double turn = Math.atan2(-back.x(), -back.z());
            return out.stream().map(p -> new NestBed.Piece(p.box().turned(turn, 0), p.block(), p.tint())).toList();
        }
    }
}

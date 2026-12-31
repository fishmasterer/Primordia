package dev.primordia.core.fx;

import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.StarBeats;

/** What stands where a star is won ({@link StarBeats}): the table it is signed over at, the banners of a beaten city, the fire they sing round. */
public final class StarFx {
    private StarFx() {}

    private static final String WOOD = "block/dark_oak_planks", GOLD = "block/gold_block", PAPER = "block/white_wool", WAX = "block/red_wool", STONE = "block/cobblestone", LIT = "block/sea_lantern";
    /** How high over the ground the small star turns. */
    public static final double MODEL = 2.05;

    /** @param x the middle of it and the ground there, less the view's place; {@code dye} the town's colour */
    public static void draw(FxPen pen, double x, double y, double z, Light way, String dye, double t) {
        switch (way) {
            case TRADE -> {
                pen.box(WOOD, x, y + 0.82, z, 1.7, 0.14, 1.7, 0, 0, 0, 1, false);
                for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) pen.box(WOOD, x + a * 0.7, y + 0.38, z + b * 0.7, 0.15, 0.76, 0.15, 0, 0, 4, 0.9, false);
                for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) for (int j = 0; j < 2 + (a + 2 * b & 1); j++) pen.box(GOLD, x + a * 0.55, y + 0.94 + j * 0.09, z + b * 0.55, 0.2, 0.08, 0.2, a + j, 0, j, 1, false);
                pen.box(PAPER, x, y + 0.905, z, 0.7, 0.03, 0.5, 0.12, 0, 5, 1, false);
                if (t > CityBeats.SEALED) pen.box(WAX, x + 0.17, y + 0.93, z + 0.12, 0.13, 0.05, 0.13, 0.4, 0, 6, 1, false);
                double up = 0.05 * Math.sin(t * 1.6), size = 0.36 * Ease.out(0.1, 0.9, t);
                if (size > 0.02) pen.box(LIT, x, y + MODEL + up, z, size, size, size, t * 0.9, 0.5, 0, 1, true);
                for (int i = 0; i < 3 && size > 0.02; i++) { // its worlds
                    double a = t * (1.5 - 0.35 * i) + i * 2.1, r = (0.45 + 0.22 * i) * size / 0.36;
                    pen.box(i == 0 ? "block/red_terracotta" : i == 1 ? "block/moss_block" : "block/packed_ice", x + Math.cos(a) * r, y + MODEL + up, z + Math.sin(a) * r, 0.11, 0.11, 0.11, a, 0, i, 1, true);
                }
            }
            case INFLUENCE -> {
                for (int i = 0; i < 8; i++) pen.box(STONE, x + 0.75 * Math.cos(i * 0.785), y + 0.12, z + 0.75 * Math.sin(i * 0.785), 0.34, 0.26, 0.34, i, 0, i, 1, false);
                for (int i = 0; i < 3; i++) pen.box("block/spruce_planks", x, y + 0.16 + 0.1 * i, z, 1.05, 0.18, 0.18, i * 1.05, 0, i, 0.7, false);
                for (int i = 0; i < 9; i++) { // flames, which rise and shrink
                    double u = (i / 9.0 + t * 0.9) % 1, a = i * 2.4;
                    pen.box(i % 3 == 0 ? "block/gold_block" : "block/magma", x + Math.cos(a) * 0.2 * (1 - u), y + 0.35 + 0.95 * u, z + Math.sin(a) * 0.2 * (1 - u), 0.3 * (1 - u), 0.3 * (1 - u), 0.3 * (1 - u), a + t, 0, i, 1, true);
                }
            }
            default -> {
                double k = Ease.in(CityBeats.FALLEN, CityBeats.PLANTED, t);
                CityFx.planted(pen, x + 3.8, y, z - 1.5, 3.6, 1.6, 1.1, PAPER, t); // theirs is white
                if (t > CityBeats.FALLEN) CityFx.planted(pen, x, y + 3.5 * (1 - k), z, 6, 2.8, 1.9, "block/" + dye + "_wool", t);
            }
        }
    }
}

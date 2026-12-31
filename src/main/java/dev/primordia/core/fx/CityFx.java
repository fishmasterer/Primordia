package dev.primordia.core.fx;

import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;

/**
 * What stands and falls in the scene of a city won, cut from the game's own blocks ({@link CityBeats}): the great banners on its Hall, the one the
 * winner plants, the table it is sealed at, and the flags that go up behind the ring. All of it is only drawn, so nothing is left behind.
 */
public final class CityFx {
    private CityFx() {}

    private static final String POLE = "block/dark_oak_planks", GOLD = "block/gold_block", PAPER = "block/white_wool", WAX = "block/red_wool";
    /** Flags that go up over the city. */
    public static final int FLAGS = 10;
    private static final int COINS = 60;

    /** Where each flag stands, by the ring's reach: x and z. */
    public static double[] flag(int i, double far) {
        double a = i * 0.628 + 0.3, r = far * (0.32 + 0.34 * hash(i, 1));
        return new double[]{Math.cos(a) * r, Math.sin(a) * r};
    }

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private static String wool(String colour) { return "block/" + colour + "_wool"; }

    /**
     * @param x     the plan's middle and the bottom of its pavement, less the view's place
     * @param was   the dye of the banners it flew, and {@code now} of those it will
     * @param tops  the height over the plan each flag stands at
     */
    public static void draw(FxPen pen, double x, double y, double z, Light way, String was, String now, LightRing ring, double[] tops, double t, double from) {
        double turns = CityBeats.turns(way, from);
        boolean above = t >= turns;
        for (int s = -1; s <= 1; s += 2) {
            // Influence has them pulled down by hand, one end first; Force lets them fall. The ring turns what still hangs.
            double falls = above ? 0 : way == Light.FORCE ? Ease.in(0.3 + 0.2 * (s + 1), CityBeats.FALLEN, t) : way == Light.INFLUENCE ? Ease.in(CityBeats.PULLED + 0.25 * (s + 1), CityBeats.PULLED + 1.2, t) : 0;
            boolean ours = above && Math.hypot(7 * s, 9.4) <= ring.radius(t);
            if (falls < 1 && (!above || ours || way == Light.TRADE)) hung(pen, x + 7 * s, y + 11.2 - 11 * falls, z - 9.2, 2, 4.6 * (1 - 0.55 * falls), wool(ours ? now : was), t + s, falls * s * 0.9);
        }
        if (!above && way == Light.FORCE && t > CityBeats.FALLEN) {
            double k = Ease.in(CityBeats.FALLEN, CityBeats.PLANTED, t);
            planted(pen, x + 0.6, y + 1 + 3.5 * (1 - k), z + 3.4, 6.6, 2.8, 1.9, wool(now), t);
        }
        if (!above && way == Light.TRADE) table(pen, x + 0.1, y + 1, z + 5.2, t);
        if (above) for (int i = 0; i < FLAGS && i < tops.length; i++) {
            double[] f = flag(i, ring.far());
            double late = Math.hypot(f[0], f[1]) / ring.far(), up = Ease.out(0, 0.5, t - ring.starts() - ring.lasts() * late * 0.85);
            if (up > 0.02 && !Double.isNaN(tops[i])) planted(pen, x + f[0], y + tops[i] - 3.6 * (1 - up), z + f[1], 3.6, 3, 1.8, wool(now), t + i);
        }
        if (above && way == Light.TRADE) for (int i = 0; i < COINS; i++) {
            double u = (hash(i, 2) + (t - turns) * 0.22) % 1, a = hash(i, 3) * 6.283, r = Math.sqrt(hash(i, 4)) * ring.far() * 0.7;
            pen.box(GOLD, x + Math.cos(a) * r, y + 30 - 28 * u, z + Math.sin(a) * r, 0.4, 0.4, 0.09, t * 5 + i, 0, i, 1, true);
        }
    }

    /** A long cloth that hangs flat on a wall and stirs, with a pale stripe down its middle. */
    private static void hung(FxPen pen, double x, double y, double z, double wide, double high, String cloth, double t, double tilt) {
        pen.box(POLE, x, y, z, wide + 0.4, 0.14, 0.14, 0, 0, 1, 1, false);
        for (int i = 0; i < 5; i++) for (int j = 0; j < 4; j++) {
            double h = high / 4, w = wide / 5, stir = 0.05 * (j + 1) * Math.sin(t * 2.4 + i * 0.8 - j * 0.7);
            pen.box(i == 2 ? PAPER : cloth, x + (i - 2) * w + tilt * (j + 0.5) * 0.3, y - (j + 0.5) * h, z + 0.08 + Math.abs(stir), w, h, 0.06, 0, 0, i + j * 5, 1, false);
        }
    }

    /** A flag on its pole, blown out to the east. */
    private static void planted(FxPen pen, double x, double y, double z, double high, double wide, double deep, String cloth, double t) {
        pen.box(POLE, x, y + high / 2, z, 0.18, high, 0.18, 0, 0, 2, 1, false);
        pen.box(GOLD, x, y + high + 0.1, z, 0.28, 0.28, 0.28, 0.78, 0, 3, 1, false);
        int n = 9;
        for (int i = 0; i < n; i++) {
            double w = wide / n, u = (i + 0.5) / n, wave = 0.34 * u * Math.sin(t * 6 - i * 0.75);
            pen.box(i / 3 == 1 ? PAPER : cloth, x + 0.1 + (i + 0.5) * w, y + high - deep / 2 - 0.1 - 0.12 * u, z + wave, w * 1.04, deep, 0.07, -0.34 * Math.cos(t * 6 - i * 0.75) * u, 0, i, 1, false);
        }
    }

    /** The table with coins and a treaty, and the seal that comes down on it. */
    private static void table(FxPen pen, double x, double y, double z, double t) {
        pen.box(POLE, x, y + 0.82, z, 2.5, 0.14, 1.3, 0, 0, 0, 1, false);
        for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) pen.box(POLE, x + a * 1.1, y + 0.38, z + b * 0.5, 0.15, 0.76, 0.15, 0, 0, 4, 0.9, false);
        for (int i = 0; i < 6; i++) for (int j = 0; j < 2 + i % 3; j++) pen.box(GOLD, x - 0.75 + (i % 3) * 0.26, y + 0.94 + j * 0.09, z - 0.35 + (i / 3) * 0.3, 0.2, 0.08, 0.2, hash(i, j), 0, i + j, 1, false);
        pen.box(PAPER, x + 0.45, y + 0.905, z + 0.05, 0.7, 0.03, 0.5, 0.12, 0, 5, 1, false);
        if (t > CityBeats.SEALED) pen.box(WAX, x + 0.62, y + 0.93, z + 0.17, 0.13, 0.05, 0.13, 0.4, 0, 6, 1, false);
        double down = Ease.in(CityBeats.SEALED - 0.35, CityBeats.SEALED, t), up = Ease.soft(CityBeats.SEALED + 0.12, CityBeats.SEALED + 0.6, t);
        if (t > CityBeats.SEALED - 0.6 && up < 1) pen.box(GOLD, x + 0.62, y + 1.03 + 0.8 * (1 - down) + 0.8 * up, z + 0.17, 0.12, 0.24, 0.12, 0.4, 0, 7, 1, false);
    }
}

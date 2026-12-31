package dev.primordia.core.fx;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.moment.GrantBeats.Stage;

/**
 * What flies, falls and stands about the player as they first make an apex's move ({@link GrantBeats}): rock they burst out of, a vein
 * that drops, an anchor, plates of a shell. Places are counted from the player, in the stage's own directions. It is all worked out
 * from the time, so it is the same however often it is drawn.
 */
public final class GrantFx {
    private GrantFx() {}

    private static final String[] CLAY = {"block/red_terracotta", "block/orange_terracotta", "block/terracotta", "block/red_sandstone", "block/orange_terracotta", "block/yellow_terracotta", "block/terracotta", "block/brown_terracotta", "block/red_terracotta"};
    private static final String[] STONE = {"block/stone", "block/stone", "block/andesite", "block/stone", "block/tuff", "block/andesite", "block/stone"};
    private static final String[] PLATES = {"block/cyan_terracotta", "block/deepslate_tiles", "block/cyan_terracotta", "block/prismarine"};
    private static final String IRON = "block/iron_block", ORE = "block/iron_ore", LOOSE = "block/raw_iron_block";

    /** Ticks a rolled up player goes round before they open again. */
    public static final int ROLLS = 34;

    static double hash(int i, int k) {
        double v = Math.sin(i * 127.1 + k * 311.7) * 43758.5453;
        return v - Math.floor(v);
    }

    /** One frame's worth: the pen, where the view is, the stage and the player on it. */
    record At(FxPen pen, Stage s, double[] cam, double[] mark, double turn) {
        double[] of(double x, double y, double z) {
            double[] w = s.at(mark[0] + x, y, mark[1] + z);
            return new double[]{w[0] - cam[0], w[1] - cam[1], w[2] - cam[2]};
        }

        void cube(String block, double x, double y, double z, double size, double yaw, double pitch, int cut, boolean bright) {
            double[] w = of(x, y, z);
            pen.cube(block, w[0], w[1], w[2], size * s.grown(), turn + yaw, pitch, cut, bright);
        }

        void box(String block, double x, double y, double z, double w, double h, double d, double yaw, double pitch, int cut, double tone) {
            double[] p = of(x, y, z);
            double g = s.grown();
            pen.box(block, p[0], p[1], p[2], w * g, h * g, d * g, turn + yaw, pitch, cut, tone, false);
        }

        /** Something thrown: it flies, comes down, and lies there. */
        void thrown(String block, double[] from, double[] way, double size, double ticks, int i, boolean bright) {
            double g = 0.022, y = from[1] + way[1] * ticks - g * ticks * ticks, rest = size / 2;
            double lands = (way[1] + Math.sqrt(Math.max(0, way[1] * way[1] + 4 * g * (from[1] - rest)))) / (2 * g), k = Math.min(ticks, lands), spin = k * (0.1 + 0.2 * hash(i, 5));
            cube(block, from[0] + way[0] * k, Math.max(rest, y), from[2] + way[2] * k, size, spin + i, ticks > lands ? 0 : spin * 1.3, i, bright);
        }
    }

    /** @param cam where the view is; everything is drawn from there. @param mark where the player stands on the stage. @param t seconds since the scene began */
    public static void draw(FxPen pen, Stage s, double[] cam, double[] mark, String body, boolean friend, double t) {
        At a = new At(pen, s, cam, mark, BlockFx.turn(s.yaw()));
        double k = (t - GrantBeats.LANDS) * 20;
        if (body.equals("wreck") && !friend) shell(a, k);
        if (k < 0) return;
        switch (body) {
            case "mire" -> tongue(a, friend, k);
            case "ravager" -> { if (friend) tunnel(a, k); else furrow(a, k); }
            case "scree" -> { if (friend) vein(a, k); else ball(a, k); }
            case "wreck" -> { if (friend) anchor(a, k); }
            default -> MoreGrantFx.draw(a, body, friend, k);
        }
    }

    // ---- the Miremother ---------------------------------------------------------------------------------------------------

    /** Things her tongue brings: from where each hangs. */
    private static final double[][] CAUGHT = {{-1.7, 1.95, 1.3}, {-2.15, 1.5, 1}, {-1.35, 2.2, 0.8}, {-1.1, 1.25, 1.5}, {-1.95, 1.05, 1.6}};
    public static final int THINGS = CAUGHT.length;
    private static final double[] MOUTH = {-0.55, 0.85, 0.6};

    private static double reach(double k) { return Ease.out(0, 5, k) * (1 - Ease.soft(12, 24, k)); }

    /** Where the {@code i}th thing is, from the player, or null once it is eaten. */
    public static double[] thing(int i, double t) {
        double k = (t - GrantBeats.LANDS) * 20, in = Ease.soft(13 + i * 0.5, 24 + i * 0.8, k);
        if (k < 0 || in >= 1) return null;
        double[] c = CAUGHT[i], out = new double[3];
        for (int n = 0; n < 3; n++) out[n] = c[n] + (MOUTH[n] - c[n]) * in;
        out[1] += 0.08 * Math.sin(k * 0.3 + i * 2) + 0.5 * Math.sin(Math.PI * in);
        return out;
    }

    private static void tongue(At a, boolean friend, double k) {
        double r = reach(k);
        if (r < 0.04) return;
        double[] foe = foe("mire", 0, GrantBeats.LANDS + k / 20), from = friend ? MOUTH : new double[]{0.75, 0.85, 0.35};
        double[] to = friend ? new double[]{-1.75, 1.7, 1.25} : new double[]{foe[0] - 0.5, foe[1] + 0.5, foe[2]};
        double u = friend ? r : Ease.out(0, 4, k);
        if (!friend && k > 24) return;
        double[] m = a.of(from[0], from[1], from[2]), e = a.of(from[0] + (to[0] - from[0]) * u, from[1] + (to[1] - from[1]) * u, from[2] + (to[2] - from[2]) * u);
        MireFx.tongue(a.pen, m[0], m[1], m[2], e[0], e[1], e[2], k + 6, 1);
    }

    // ---- the Redcrag Ravager ------------------------------------------------------------------------------------------------

    /** A wall of rock behind the player, with the hole they have just come out of. */
    private static void tunnel(At a, double k) {
        wall(a, -8, 11, -5, CLAY, 1, 3);
        // The hole goes on into the dark.
        for (int d = 1; d < 6; d++) for (int y = 0; y < 4; y++) for (int x = -2; x <= 2; x++)
            if (Math.abs(x) == 2 || y == 3) a.box(CLAY[y % CLAY.length], x, y + 0.5, -5.5 - d, 1, 1, 1, 0, 0, 0, Math.max(0.15, 0.7 - d * 0.13));
        for (int y = 0; y < 3; y++) for (int x = -1; x <= 1; x++) a.box("block/black_concrete", x, y + 0.5, -11, 1, 1, 0.1, 0, 0, 0, 0.4);
        for (int i = 0; i < 46; i++) {
            double an = Math.PI * hash(i, 1), out = 0.05 + 0.13 * hash(i, 2);
            a.thrown(CLAY[i % CLAY.length], new double[]{Math.cos(an) * 1.2, 0.5 + Math.sin(an) * 1.7, -4.4 + hash(i, 3)}, new double[]{Math.cos(an) * out, 0.1 + 0.26 * hash(i, 4), 0.06 + 0.2 * hash(i, 6)},
                    0.16 + 0.44 * hash(i, 7) * hash(i, 8), k + 3, i, false);
        }
    }

    /** One face of blocks {@code front} blocks off, higher and lower along its top, with a hole {@code half} blocks to each side of the player. */
    static void wall(At a, int from, int to, int front, String[] skin, int half, int high) {
        for (int x = from; x <= to; x++) {
            int edge = Math.min(x - from, to - x), top = 7 + (int) (3 * hash(x, 9)) - (edge < 3 ? (3 - edge) * 2 : 0);
            for (int y = 0; y < top; y++) {
                if (high > 0 && Math.abs(x) <= half && y < high) continue;
                String b = skin[(y + (hash(x, y) > 0.8 ? 1 : 0)) % skin.length];
                a.box(high == 0 && ore(x, y) ? ORE : b, x, y + 0.5, front - 0.5, 1, 1, 1, 0, 0, 0, 1);
            }
        }
    }

    private static void furrow(At a, double k) {
        double[] p = a.of(0.3, 0, 0.1);
        ApexFx.FURROW.draw(a.pen, Dye.EARTH, p[0], p[1], p[2], new float[]{(float) (a.s.yaw() - 76), 0.8f, (float) (7.5 * a.s.grown()), 1, 0, 0, 0}, k, 7, null);
        for (int i = 0; i < 34; i++) {
            double along = 0.6 + 6.4 * hash(i, 1), side = hash(i, 2) < 0.5 ? -1 : 1, late = along * 0.7;
            if (k < late) continue;
            a.thrown(CLAY[i % 4], new double[]{along, 0.2, along * 0.25 + side * 0.3}, new double[]{0.03 + 0.05 * hash(i, 3), 0.16 + 0.22 * hash(i, 4), side * (0.02 + 0.09 * hash(i, 5))}, 0.14 + 0.36 * hash(i, 6), k - late, i, false);
        }
    }

    // ---- the Screeback -------------------------------------------------------------------------------------------------------

    private static boolean ore(int x, int y) { return Math.abs(y + 0.5 - 2.6 - Math.sin(x * 0.8) * 1.5) < 1.05 && x > -6 && x < 9; }

    /** A face of rock whose vein lets go all at once. */
    private static void vein(At a, double k) {
        wall(a, -8, 11, -5, STONE, 0, 0);
        for (int i = 0; i < 30; i++) {
            double x = -5.5 + 13 * i / 29.0, late = 3 + 16 * hash(i, 1), y = 2.6 + Math.sin(x * 0.8) * 1.5 + hash(i, 2) - 0.5, shake = k < late ? 0.05 * Math.sin(k * 2.3 + i) : 0;
            a.thrown(i % 3 == 0 ? LOOSE : ORE, new double[]{x + shake, y, -4.7}, new double[]{(hash(i, 3) - 0.5) * 0.08, 0.06 + 0.12 * hash(i, 4), 0.09 + 0.14 * hash(i, 5)}, 0.4 + 0.28 * hash(i, 6), Math.max(0, k - late), i, i % 3 == 0);
        }
        for (int i = 0; i < 20; i++) a.thrown("block/cobblestone", new double[]{-7 + 16 * hash(i, 11), 2 + 4 * hash(i, 12), -4.8}, new double[]{0, 0.04, 0.05 + 0.1 * hash(i, 13)}, 0.12 + 0.14 * hash(i, 14), Math.max(0, k - 2 - 20 * hash(i, 15)), i, false);
    }

    /** Whether the player is a ball now, and nothing else of them shows. */
    public static boolean rolled(String body, boolean friend, double t) {
        double k = (t - GrantBeats.LANDS) * 20;
        return body.equals("scree") && !friend && k >= 0 && k < ROLLS;
    }

    /** Where the ball is, from where the player stands: once round, and back. */
    private static double[] round(double k) {
        double u = Ease.soft(-6, ROLLS, k) * 1.06 - 0.06, an = 2 * Math.PI * Math.max(0, u);
        return new double[]{1.5 * Math.sin(an), 0, 1.7 * (1 - Math.cos(an)) * 0.7};
    }

    private static void ball(At a, double k) {
        if (k < ROLLS) {
            double[] p = round(k), q = round(k + 0.5), w = a.of(p[0], 0, p[2]);
            double yaw = Math.toDegrees(Math.atan2(-(q[0] - p[0]), q[2] - p[2]));
            ApexFx.BALL.draw(a.pen, Dye.EARTH, w[0], w[1], w[2], new float[]{(float) (a.s.yaw() + yaw), (float) (1.6 * a.s.grown()), 0.5f, 0, 0, 0, 0}, k, 7, null);
        }
        for (int i = 0; i < 26; i++) { // it opens, and the slates go everywhere
            double an = Math.PI * 2 * i / 26, out = 0.08 + 0.1 * hash(i, 1);
            if (k >= ROLLS) a.thrown(STONE[i % STONE.length], new double[]{Math.cos(an) * 0.6, 0.9, Math.sin(an) * 0.6}, new double[]{Math.cos(an) * out, 0.1 + 0.16 * hash(i, 2), Math.sin(an) * out}, 0.12 + 0.24 * hash(i, 3), k - ROLLS, i, false);
            double[] p = round(i * 1.3); // grit it throws up behind it
            if (k > i * 1.3) a.thrown("block/gravel", new double[]{p[0], 0.1, p[2]}, new double[]{(hash(i, 4) - 0.5) * 0.12, 0.1 + 0.12 * hash(i, 5), (hash(i, 6) - 0.5) * 0.12}, 0.1 + 0.14 * hash(i, 7), k - i * 1.3, i, false);
        }
    }

    // ---- the Wreckback -------------------------------------------------------------------------------------------------------

    /** Where the anchor comes down, from the player: on their other side from the apex. */
    public static final double[] DROPS = {-1.75, 0, 0.7};
    private static final double BIG = 1.15;
    private static final String DARK = "block/anvil", CRUST = "block/oxidized_copper";

    private static void anchor(At a, double k) {
        double up = k < 3 ? 6 * (1 - k / 3) * (1 - k / 3) : 0, x = DROPS[0], z = DROPS[2], y = up - 0.08, s = BIG, tilt = 0.25, c = Math.cos(tilt), n = Math.sin(tilt);
        a.box(DARK, x, y + 0.95 * s, z, 0.17 * s, 1.75 * s, 0.17 * s, tilt, 0, 1, 1);
        a.box("block/dark_oak_planks", x, y + 1.5 * s, z, 1.1 * s, 0.15 * s, 0.15 * s, tilt, 0, 2, 1.1);
        for (int e = -1; e <= 1; e += 2) {
            double[][] arm = {{0.2, 0.1, 0.36, 0.2}, {0.46, 0.2, 0.26, 0.2}, {0.64, 0.36, 0.17, 0.26}, {0.74, 0.58, 0.15, 0.3}};
            for (double[] q : arm) a.box(DARK, x + c * q[0] * s * e, y + q[1] * s, z - n * q[0] * s * e, q[2] * s, q[3] * s, 0.17 * s, tilt, 0, 3, 1);
            a.box(CRUST, x + c * 0.68 * s * e, y + 0.76 * s, z - n * 0.68 * s * e, 0.32 * s, 0.16 * s, 0.26 * s, tilt, 0, 5, 1);
            a.box(CRUST, x + c * 0.52 * s * e, y + 1.5 * s, z - n * 0.52 * s * e, 0.12 * s, 0.22 * s, 0.22 * s, tilt, 0, 6, 0.9);
        }
        a.cube("block/sea_lantern", x, y + 1.98 * s, z, 0.22 * s, tilt + k * 0.04, 0.6, 1, true);
        double[] top = {x, y + 1.85 * s, z}, held = {-0.2, 0.85, 0.2};
        for (int i = 0; i < 20; i++) { // its chain hangs from there to whoever dropped it
            double u = (i + 0.5) / 20, sag = -Math.sin(Math.PI * u) * 0.35 * Ease.soft(0, 8, k);
            a.box(IRON, top[0] + (held[0] - top[0]) * u, Math.max(0.05, top[1] + (held[1] - top[1]) * u + sag), top[2] + (held[2] - top[2]) * u, i % 2 == 0 ? 0.16 : 0.07, i % 2 == 0 ? 0.07 : 0.16, 0.16, Math.atan2(held[0] - top[0], held[2] - top[2]), 0, i, 0.55);
        }
        if (k < 3) return;
        for (int i = 0; i < 40; i++) {
            double an = Math.PI * 2 * hash(i, 1), out = 0.05 + 0.13 * hash(i, 2);
            a.thrown(i % 3 == 0 ? "block/prismarine" : i % 3 == 1 ? "block/sand" : "block/blue_ice", new double[]{x + Math.cos(an) * 0.6, 0.1, z + Math.sin(an) * 0.6}, new double[]{Math.cos(an) * out, 0.14 + 0.26 * hash(i, 3), Math.sin(an) * out}, 0.1 + 0.24 * hash(i, 4), k - 3, i, false);
        }
    }

    private static void shell(At a, double k) {
        if (k < -14) return;
        for (int row = 0; row < 4; row++) for (int i = 0; i < 11; i++) {
            int n = row * 11 + i;
            double an = (i + row * 0.5) * Math.PI * 2 / 11, el = -0.1 + row * 0.42, x = Math.cos(an) * Math.cos(el), z = Math.sin(an) * Math.cos(el), y = Math.sin(el);
            if (k < 0) { // they come in from all round and shut
                double in = Ease.out(-14 + row, -3 + row, k), r = 1.3 + 3.2 * (1 - in), size = 0.86 * in;
                a.box(PLATES[(row + i) % 4], x * r, 0.75 + y * r + (1 - in) * 0.6, z * r, size, size * 0.8, 0.16, Math.PI / 2 - an, -el, n, 1);
            } else {
                double out = 0.14 + 0.12 * hash(n, 1);
                a.thrown(PLATES[(row + i) % 4], new double[]{x * 1.4, 0.75 + y * 1.4, z * 1.4}, new double[]{x * out, 0.1 + y * 0.2 + 0.1 * hash(n, 2), z * out}, 0.2 + 0.26 * hash(n, 3), k + 1, n, false);
            }
        }
    }

    // ---- those who are in the way ----------------------------------------------------------------------------------------------

    /** How many foes a fighting move has to throw about. */
    public static int foes(String body, boolean friend) { return friend ? 0 : body.equals("mire") ? 1 : body.equals("ribwalker") || body.equals("elder") ? 3 : 2; }

    /** Where a foe is, from the player: x, y, z, which way it faces and how far it has rolled over, degrees. */
    public static double[] foe(String body, int i, double t) {
        double k = (t - GrantBeats.LANDS) * 20;
        if (body.equals("mire")) { // caught, held a moment, and yanked in
            double in = Ease.in(8, 19, k), down = Ease.in(17, 24, k);
            return new double[]{5.2 - 3.3 * in, (0.9 * Ease.soft(2, 9, k) + 0.7 * Math.sin(Math.PI * in)) * (1 - down), 1.4 - 0.6 * in, 100, -14 + 90 * down};
        }
        double[] own = MoreGrantFx.foe(body, i, k);
        if (own != null) return own;
        double[][] ways = switch (body) { // from where, and how fast
            case "ravager" -> new double[][]{{4.4, 0, 0.6, 0.12, 0.42, -0.02, 6}, {3.2, 0, 1.4, 0.05, 0.36, 0.1, 4}};
            case "scree" -> new double[][]{{-1.4, 0, 1, -0.13, 0.36, 0, 24}, {1.6, 0, 1.2, 0.12, 0.38, 0.04, 5}};
            default -> new double[][]{{-1.9, 0, 0.8, -0.13, 0.36, 0, 0}, {1.9, 0, 1.3, 0.1, 0.36, 0.06, 0}};
        };
        double[] w = ways[i % 2];
        double f = Math.max(0, k - w[6]), g = 0.018, all = w[4] / g, u = Math.min(f, all), y = Math.max(0, w[4] * u - g * u * u);
        return new double[]{w[0] + w[3] * u, y, w[2] + w[5] * u, i == 0 ? 70 : -120, (i == 0 ? 450 : -450) * u / all};
    }
}

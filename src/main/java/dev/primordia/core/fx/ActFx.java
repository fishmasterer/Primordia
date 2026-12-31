package dev.primordia.core.fx;

import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.moment.ActBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing.Light;

/**
 * What a grand act looks like ({@link ActBeats}): the strike over a city and the sign that stays. Solid things are cut from the game's own
 * blocks, the rest is light. All of it is only drawn, so nothing is left behind, and it is a plain function of the seconds. Nothing hides the
 * ground: the cloud hangs {@link #CLOUD} blocks up, and the rest is small.
 */
public final class ActFx {
    private ActFx() {}

    /** How high over the ground the cloud of a Dark Sky hangs. */
    public static final double CLOUD = 28;
    private static final String COIN = "block/gold_block", POLE = "block/dark_oak_planks", SACK = "block/orange_concrete_powder";

    /**
     * Where one falls.
     *
     * @param x     the middle of the place and the ground there, less the view's own place
     * @param far   how far its land goes from there
     * @param seed  what makes this one like no other, and the same for everyone
     * @param spots x and z of what it is about, from the middle: the buildings that fall, or the gates with the way out as two more numbers
     * @param few   half of it, for a phone or a player who wants few particles
     * @param still no lightning
     * @param plain a scene of its own follows, so no ring of light runs from here
     */
    public record Place(double x, double y, double z, double far, int seed, double[][] spots, boolean few, boolean still, boolean plain, Tops tops) {
        int some(int n) { return few ? n * 2 / 5 : n; }

        public double top(double dx, double dz) {
            double h = tops.top(dx, dz);
            return Double.isNaN(h) || Math.abs(h) > 60 ? 0 : h;
        }

        /** The {@code i}th place it is about, or one of its own where there are fewer. */
        public double[] spot(int i) {
            return i < spots.length ? spots[i] : own(i);
        }

        /** One of the places that are always the same for this city. */
        double[] own(int i) {
            double a = 6.283 * hash(i, 1), r = Math.sqrt(hash(i, 2)) * Math.min(far, 70) * 0.85;
            return new double[]{Math.cos(a) * r, Math.sin(a) * r};
        }

        double hash(int a, int b) {
            double v = Math.sin((a + seed % 97) * 127.1 + b * 311.7) * 43758.5453;
            return v - Math.floor(v);
        }

        /** Smooth numbers round 0, about 1 wide. */
        double off(int a, int b) { return hash(a, b) + hash(a, b + 50) - 1; }
    }

    /** How high what one looks down on is there, over the ground at the middle; NaN where it isn't known. */
    public interface Tops {
        double top(double dx, double dz);

        /** How far a dove has flown off from whoever ran at it, 0 to 1. */
        default double flies(int dove) { return 0; }
    }

    /** Puts the gates in order, the nearest to a place first: what happens at one gate alone would be missed from any other side. */
    public static void nearest(double[][] gates, double x, double z) {
        java.util.Arrays.sort(gates, java.util.Comparator.comparingDouble(g -> Math.hypot(g[0] - x, g[1] - z)));
    }

    // ---- solid things -------------------------------------------------------------------------------------------------------

    /** @param t the seconds since it struck; @param k how much of it is there, 0 to 1 */
    public static void solids(FxPen pen, GrandAct act, Place p, double t, double k) {
        if (k < 0.02 || t < 0) return;
        switch (act) {
            case STONEFALL -> stones(pen, p, t);
            case BROKEN_GATES -> gates(pen, p, t);
            case DARK_SKY -> cloud(pen, p, t, k);
            case DEAD_CALM -> calm(pen, p, t, k);
            case FAT_PURSE -> purses(pen, p, t, k);
            case QUIET_DAY -> doves(pen, p, t, k);
            case GOLDEN_WEEK -> week(pen, p, t, k);
            default -> { }
        }
    }

    /** Where a stone is at a second: x, y, z and how much of its fall is over. It comes in on a slant, from 60 up. */
    static double[] stone(Place p, int i, double t) {
        double[] at = p.spot(i);
        double u = Ease.line(ActBeats.lands(i) - ActBeats.FALLS, ActBeats.lands(i), t), up = 1 - u * (0.45 + 0.55 * u), high = 60;
        return new double[]{at[0] + SLANT_X * high * up, p.top(at[0], at[1]) + high * up, at[1] + SLANT_Z * high * up, u};
    }

    private static final double SLANT_X = 0.5, SLANT_Z = -0.24;

    private static double size(Place p, int i) { return 3 + 2 * p.hash(i, 3); }

    private static void stones(FxPen pen, Place p, double t) {
        for (int i = 0; i < ActBeats.STONES; i++) {
            double[] s = stone(p, i, t);
            double size = size(p, i), since = t - ActBeats.lands(i);
            if (s[3] > 0 && s[3] < 1) for (int j = 0; j < 6; j++)
                pen.box(j % 2 == 0 ? "block/magma" : "block/blackstone", p.x + s[0] + size * 0.3 * p.off(i * 7 + j, 4), p.y + s[1] + size * 0.3 * p.off(i * 7 + j, 5), p.z + s[2] + size * 0.3 * p.off(i * 7 + j, 6),
                        size * 0.6, size * 0.6, size * 0.6, t * 3 + j * 1.3, t * 2 + j, j, 1, j % 2 == 0);
            if (since < 0 || since > 1.6) continue;
            double[] at = p.spot(i);
            double y = p.top(at[0], at[1]);
            for (int j = 0; j < p.some(20); j++) { // what it throws up
                double a = 6.283 * p.hash(i * 31 + j, 7), out = (2 + 5 * p.hash(i * 31 + j, 8)) * since, up = (6 + 7 * p.hash(i * 31 + j, 9)) * since - 9 * since * since;
                double b = (0.35 + 0.6 * p.hash(i * 31 + j, 10)) * (1 - Ease.soft(1.1, 1.6, since));
                pen.box(j % 3 == 0 ? "block/blackstone" : "block/cobblestone", p.x + at[0] + Math.cos(a) * out, p.y + y + 0.4 + up, p.z + at[1] + Math.sin(a) * out, b, b, b, a + since * 6, since * 5, j, 1, false);
            }
        }
    }

    private static void gates(FxPen pen, Place p, double t) {
        double s = t - ActBeats.BURST, left = 1 - Ease.soft(ActBeats.CLEARED - 1.2, ActBeats.CLEARED, t);
        if (s < 0 || left < 0.02) return;
        for (int g = 0; g < p.spots.length; g++) {
            double[] at = p.spots[g];
            if (at.length < 4) continue;
            double ox = at[2], oz = at[3];
            int all = p.some(g == 0 ? 90 : 25); // the nearest comes first
            for (int j = 0; j < all; j++) {
                int h = g * 100 + j;
                boolean back = j % 3 == 1; // some of it is thrown out at whoever stands there
                double u = Math.min(s, 0.9 + 0.6 * p.hash(h, 3)), side = 3 * p.off(h, 1), in = (back ? -4 : 0) - (back ? 4 + 7 * p.hash(h, 2) : -3 - 11 * p.hash(h, 2)) * u, size = (0.5 + 0.8 * p.hash(h, 6)) * left;
                double y = Math.max(size / 2, 0.4 + 3.6 * p.hash(h, 4) + (4 + 6 * p.hash(h, 8)) * u - 9 * u * u), spin = 7 * u * p.off(h, 5);
                boolean plank = j % 3 != 0;
                pen.box(plank ? j % 2 == 0 ? "block/spruce_planks" : "block/dark_oak_log" : "block/cobblestone", p.x + at[0] - ox * in + oz * side * (1 + 1.6 * u), p.y + 1 + y, p.z + at[1] - oz * in + ox * side * (1 + 1.6 * u),
                        size, plank ? size * 0.45 : size, plank ? size * 1.8 : size, spin + j, y <= size ? 0 : spin, j, 1, false);
            }
        }
    }

    /** Grey motes that fall and stop in the air, and smoke that stands as straight pillars over the roofs. */
    private static void calm(FxPen pen, Place p, double t, double k) {
        double u = Math.min(t, ActBeats.STILL), fallen = 5 * (u - u * u / (2 * ActBeats.STILL)), comes = Ease.soft(0, 0.7, t) * k, wide = Math.min(p.far, 80);
        for (int i = 0; i < p.some(170); i++) {
            double a = 6.283 * p.hash(i, 1), r = Math.sqrt(p.hash(i, 2)) * wide, size = (0.1 + 0.12 * p.hash(i, 3)) * comes;
            pen.box("block/white_wool", p.x + Math.cos(a) * r, p.y + 2 + 17 * p.hash(i, 4) + 5 - fallen, p.z + Math.sin(a) * r, size, size, size, i, i * 0.7, i, 1, false);
        }
        double up = Ease.soft(0.8, 3, t) * k;
        for (int i = 0; i < 9; i++) {
            double a = i * 0.698 + 0.5 * p.off(i, 8), r = Math.min(p.far, 60) * (0.35 + 0.4 * p.hash(i, 9));
            double[] at = {Math.cos(a) * r, Math.sin(a) * r};
            double top = p.top(at[0], at[1]);
            if (top < 4) continue; // no roof there
            for (int j = 0; j < 6; j++) pen.box("block/light_gray_wool", p.x + at[0], p.y + top + (j + 0.5) * 2.6 * up, p.z + at[1], (0.55 + 0.03 * j) * up, 2.6 * up, (0.55 + 0.03 * j) * up, 0, 0, j + i, 0.95, false);
        }
    }

    /** The gate it is told at, else a place south of the middle: x, z and the way out. */
    private static double[] gate(Place p) { return p.spots.length > 0 && p.spots[0].length > 3 ? p.spots[0] : new double[]{0, p.far, 0, 1}; }

    /** How far before a gate a Fat Purse lies: clear of its towers. */
    public static final double AT = 11;

    /** Where one of a Fat Purse's four purses lies before the gate, x and z. */
    static double[] purse(Place p, int i) {
        double[] g = gate(p);
        double out = AT + 1.6 * (i % 2) - 0.8, side = (i - 1.5) * 2;
        return new double[]{g[0] + g[2] * out + g[3] * side, g[1] + g[3] * out + g[2] * side};
    }

    private static void purses(FxPen pen, Place p, double t, double k) {
        for (int i = 0; i < 4; i++) {
            double s = t - ActBeats.DROPS - i * ActBeats.NEXT;
            if (s < -0.7) continue;
            double[] at = purse(p, i);
            double y = s < 0 ? 13 * -s * (1 - s) : 0.5 * Math.abs(Math.sin(Math.min(s, 0.5) * 6.283)) * Math.exp(-s * 3), ground = Math.clamp(p.top(at[0], at[1]), -3, 4);
            double x = p.x + at[0], z = p.z + at[1], b = 1.3 * Math.max(0.02, k), h = b * (s > 0 ? 1 - 0.3 * Math.exp(-s * 5) : 1);
            y += p.y + ground;
            pen.box(SACK, x, y + 0.36 * h, z, b, 0.72 * h, b, i * 0.8, 0, i, 1, false);
            pen.box(SACK, x, y + 0.84 * h, z, 0.5 * b, 0.26 * b, 0.5 * b, i * 0.8, 0, i, 0.8, false);
            pen.box(COIN, x, y + 0.72 * h, z, 0.6 * b, 0.1 * b, 0.6 * b, i * 0.8, 0, i, 1, true);
            if (s >= 0) for (int j = 0; j < p.some(16); j++) {
                double u = Math.min(s, 0.75), a = 6.283 * p.hash(i * 20 + j, 1), out = (1 + 1.7 * p.hash(i * 20 + j, 2)) * u / 0.75;
                pen.box(COIN, x + Math.cos(a) * out, y + Math.max(0.05, 3.4 * u - 4.6 * u * u), z + Math.sin(a) * out, 0.24 * k, 0.06 * k, 0.24 * k, a + (s < 0.75 ? s * 9 : 0), 0, j, 1, true);
            }
        }
    }

    public static final int ON_ROOFS = 9, ON_SQUARE = 4;

    /** Where one of the doves sits, x and z. */
    public static double[] dove(Place p, int i) {
        double a = i < ON_ROOFS ? 0.698 * i + 0.3 * p.off(i, 1) : 1.571 * i + 0.6, r = i < ON_ROOFS ? 9 + 14 * p.hash(i, 2) : 4 + 2 * p.hash(i, 2);
        if (i < ON_ROOFS) for (double q = 5; q < 26; q += 1) if (p.top(Math.cos(a) * q, Math.sin(a) * q) > 4) { // the first roof that way
            r = q + 1;
            break;
        }
        return new double[]{Math.cos(a) * r, Math.sin(a) * r};
    }

    /** White birds that come down on the roofs and the square, and sit there. */
    private static void doves(FxPen pen, Place p, double t, double k) {
        for (int i = 0; i < ON_ROOFS + ON_SQUARE; i++) {
            double[] at = dove(p, i);
            double a = Math.atan2(at[1], at[0]), u = Ease.soft(ActBeats.DOVES + 0.15 * i, ActBeats.DOVES + 2.2 + 0.15 * i, t), away = Math.max(1 - k, p.tops.flies(i));
            if (u <= 0.001 || away > 0.99) continue;
            double x = p.x + at[0] + (1 - u) * 26 * Math.cos(a + 1) + away * 22 * Math.cos(a), z = p.z + at[1] + (1 - u) * 26 * Math.sin(a + 1) + away * 22 * Math.sin(a), y = p.y + p.top(at[0], at[1]) + 20 * (1 - u) * (1 - u) + 18 * away;
            boolean flies = u < 0.98 || away > 0.02;
            double way = away > 0.02 ? a : a + 1 + Math.PI, yaw = flies ? Math.PI / 2 - way : a * 3 + Math.round(Math.sin(t * 0.5 + i)) * 0.6, sin = Math.sin(yaw), cos = Math.cos(yaw);
            double nod = flies ? 0 : 0.05 * Math.max(0, Math.sin(t * 2.2 + i * 2)), flap = flies ? 0.35 * Math.sin(t * 16 + i) : 0;
            double big = 1.7;
            pen.box("block/white_wool", x, y + 0.2 * big, z, 0.26 * big, 0.24 * big, 0.46 * big, yaw, 0, i, 1, false);
            pen.box("block/white_wool", x + sin * 0.27 * big, y + (0.42 - nod) * big, z + cos * 0.27 * big, 0.18 * big, 0.2 * big, 0.18 * big, yaw, 0, i, 1, false);
            pen.box("block/orange_wool", x + sin * 0.4 * big, y + (0.4 - nod) * big, z + cos * 0.4 * big, 0.05 * big, 0.05 * big, 0.1 * big, yaw, 0, i, 1, false);
            for (int s = -1; s <= 1; s += 2) {
                double out = s * (flies ? 0.36 : 0.15) * big;
                pen.box("block/white_wool", x + cos * out, y + (0.25 + flap * 0.6) * big, z - sin * out, (flies ? 0.5 : 0.06) * big, (flies ? 0.05 : 0.2) * big, 0.32 * big, yaw, 0, i, 0.92, false);
            }
        }
    }

    /** How far from the middle the edge of the cloud is. A larger city has larger pieces, not more. */
    public static double cloudWide(double far) { return Math.clamp(far + 6, 30, 120); }

    private static void cloud(FxPen pen, Place p, double t, double k) {
        double wide = cloudWide(p.far), shut = Ease.soft(0, ActBeats.SHUT, t);
        int n = p.some(460);
        double each = wide * (p.few ? 0.135 : 0.09);
        double[] flash = p.still ? null : ActBeats.flashes(t);
        for (int i = 0; i < n; i++) {
            double r = Math.sqrt((i + 0.5) / n), here = Ease.soft(1 - r - 0.15, 1 - r + 0.35, shut * 1.35); // it closes from its rim inwards
            if (here < 0.02) continue;
            double a = i * 2.39996 + 0.012 * t, out = r * wide + (1 - shut) * wide * 0.4 * r, size = each * (0.75 + 0.65 * p.hash(i, 2)) * here * (0.35 + 0.65 * k);
            double y = CLOUD + size * 0.4 + 5 * (1 - r) * p.hash(i, 3) + 2.6 * p.hash(i, 4) + 0.4 * Math.sin(t * 0.6 + i) + 12 * (1 - k);
            double lit = flash != null && (i + (int) flash[0] * 3) % 9 == 0 ? 0.6 * flash[1] : 0;
            pen.box(i % 5 == 0 ? "block/purple_concrete_powder" : i % 2 == 0 ? "block/black_concrete_powder" : "block/gray_concrete_powder", p.x + Math.cos(a) * out, p.y + y, p.z + Math.sin(a) * out,
                    size, size * 0.75, size, Math.round(p.hash(i, 5) * 4) * 0.4 + 0.012 * t, 0, i, Math.min(1, (0.38 + 0.3 * p.hash(i, 6)) * (i % 5 == 0 ? 0.65 : 1) + lit), false);
        }
    }

    private static void week(FxPen pen, Place p, double t, double k) {
        double pours = 1 - Ease.soft(ActBeats.STRIKE - 1.5, ActBeats.STRIKE, t), wide = Math.min(p.far, 70);
        for (int i = 0; i < p.some(320); i++) {
            double u = (p.hash(i, 1) + t * 0.13) % 1, a = 6.283 * p.hash(i, 2), r = Math.sqrt(p.hash(i, 3)) * wide * 0.85;
            double size = 0.3 * Ease.soft(0, 0.8, t) * (i % 10 == 0 ? Math.max(pours, k * 0.8) : pours); // a few go on under the sign
            if (size > 0.02) pen.box(COIN, p.x + Math.cos(a) * r, p.y + 32 - 31 * u, p.z + Math.sin(a) * r, size, size, 0.08, t * 5 + i, 0, i, 1, true);
        }
        double up = Ease.out(2.2, 3.6, t) * k;
        if (up < 0.03) return;
        for (int s = 0; s < 4; s++) { // strings of bunting that cross high over the bell, from post to post
            double a = s * 0.7854 + 0.39, r = 9.5, high = 6.2 * up;
            double[] foot = new double[2];
            for (int e = 0; e < 2; e++) {
                double dx = Math.cos(a) * (e == 0 ? -r : r), dz = Math.sin(a) * (e == 0 ? -r : r), top = p.top(dx, dz);
                foot[e] = top < 5 ? 0 : top; // a house there holds it up instead
                if (top < 5) pen.box(POLE, p.x + dx, p.y + top + (high + 1 - top) / 2, p.z + dz, 0.18, Math.max(0.1, high + 1 - top), 0.18, 0, 0, s + e, 1, false);
            }
            for (int j = 1; j < 20; j++) {
                double u = j / 20.0, d = r * (2 * u - 1), y = p.y + Ease.mix(Math.max(foot[0] * up, high + 1), Math.max(foot[1] * up, high + 1), u) - 1.2 * Math.sin(u * Math.PI) - 0.02 * s, wave = 0.16 * Math.sin(t * 3 + j + s);
                pen.box(j % 2 == 0 ? "block/yellow_wool" : j % 4 == 1 ? "block/white_wool" : "block/orange_wool", p.x + Math.cos(a) * d, y - 0.24, p.z + Math.sin(a) * d, 0.42 * up, 0.46 * up, 0.05, -a, wave, j, 1, false);
            }
        }
        for (int s = 0; s < 4; s++) { // stalls, where the square has room
            double a = s * 1.5708 + 0.785, dx = Math.cos(a) * 6.4, dz = Math.sin(a) * 6.4, top = p.tops.top(dx, dz);
            if (Double.isNaN(top) || top < 0.4 || top > 1.4) continue;
            double y = p.y + top, x = p.x + dx, z = p.z + dz;
            pen.box("block/oak_planks", x, y + 0.45 * up, z, 2 * up, 0.9 * up, 0.8 * up, a, 0, s, 1, false);
            for (int j = -2; j <= 2; j++) pen.box(j % 2 == 0 ? "block/yellow_wool" : "block/white_wool", x + Math.cos(a) * 0.46 * j, y + 2.3 * up, z - Math.sin(a) * 0.46 * j, 0.46 * up, 0.1, 1.5 * up, a, 0.22, j + 2, 1, false);
            for (int j = -1; j <= 1; j += 2) pen.box(POLE, x + Math.cos(a) * j, y + 1.15 * up, z - Math.sin(a) * j, 0.12, 2.3 * up, 0.12, a, 0, j + 1, 1, false);
            for (int j = 0; j < 4; j++) pen.box(COIN, x + Math.cos(a) * (0.36 * j - 0.54), y + 0.98 * up, z - Math.sin(a) * (0.36 * j - 0.54), 0.24, 0.14 * up, 0.24, j, 0, j, 1, true);
        }
    }

    // ---- light ----------------------------------------------------------------------------------------------------------------

    public static void lights(LightPen pen, GrandAct act, Place p, double t, double k) {
        if (k < 0.02 || t < 0) return;
        switch (act) {
            case STONEFALL -> trails(pen, p, t);
            case DARK_SKY -> storm(pen, p, t, k);
            case BROKEN_GATES -> {
                double s = t - ActBeats.BURST;
                if (s > 0 && s < 1.6) for (double[] g : p.spots) {
                    pen.glow(p.x + g[0] + g[2] * 4, p.y + 3, p.z + g[1] + g[3] * 4, 10, 0xFFC080, 1 - Ease.soft(0, 1.1, s));
                    if (!p.plain) pen.ring(p.x + g[0], p.y + 1.1, p.z + g[1], 1 + 12 * Ease.out(0, 1.6, s), 1.4, 1.2, Light.FORCE.mid, 0.8 * (1 - s / 1.6));
                }
            }
            case DEAD_CALM -> { // the last of the wind runs once round inside the wall
                double u = t / ActBeats.STILL, half = Math.max(8, Math.hypot(gate(p)[0], gate(p)[1]) - 2);
                if (u < 1.25) for (int i = 0; i < p.some(60); i++) {
                    double back = u - i * 0.004, on = (back % 1) * 4;
                    if (back < 0 || back > 1) continue;
                    int side = (int) on;
                    double along = ((on - side) * 2 - 1) * half, x = side == 0 ? along : side == 1 ? half : side == 2 ? -along : -half, z = side == 0 ? -half : side == 1 ? along : side == 2 ? half : -along;
                    pen.beam(p.x + x, p.y + 1, p.z + z, p.x + x, p.y + 9, p.z + z, 0.7, Light.TRADE.mid, 0.6 * (1 - i / 60.0), 0);
                }
            }
            case FAT_PURSE -> {
                double[] g = gate(p);
                double s = t - ActBeats.GUARDS + 0.3, x = p.x + g[0] + g[2] * AT, z = p.z + g[1] + g[3] * AT;
                if (s > 0 && s < 1.2) pen.ring(x, p.y + 1.1, z, 0.5 + 4.5 * Ease.out(0, 1.2, s), 1.2, 0.7, Light.TRADE.mid, 0.8 * (1 - s / 1.2));
                for (int i = 0; i < 12; i++) {
                    double[] at = purse(p, i % 4);
                    pen.spark(p.x + at[0] + 1.6 * p.off(i, 1), p.y + Math.clamp(p.top(at[0], at[1]), -3, 4) + 0.3 + p.hash(i, 3), p.z + at[1] + 1.6 * p.off(i, 2), 0.12, 0xFFFFFF, 0xFFD860, k * Ease.soft(1, 2, t) * Math.pow(Math.max(0, Math.sin(t * 2.4 + i * 2.1)), 8));
                }
            }
            case QUIET_DAY -> {
                double s = t - ActBeats.WALKS, far = Math.min(p.far, 40);
                if (s > 0) pen.ring(p.x, p.y + 1.1, p.z, 0.5 + ActBeats.PACE * s, 3, 1.6, Light.INFLUENCE.mid, 0.4 * Ease.soft(0, 0.4, s) * (1 - Ease.soft(far - 12, far, ActBeats.PACE * s)));
                pen.glow(p.x, p.y + 5, p.z, 5, 0xFFE9A0, 0.35 * Ease.soft(0, 0.2, t) * (1 - Ease.soft(0.4, 1.8, t)));
            }
            case GOOD_WORD -> word(pen, p, t, k);
            case GOLDEN_WEEK -> {
                double s = Ease.soft(0, 1, t) * (1 - Ease.soft(ActBeats.STRIKE - 1.6, ActBeats.STRIKE, t)), wide = Math.min(p.far, 60);
                for (int i = 0; i < 15; i++) {
                    double a = i * 0.42 + 0.03 * t;
                    pen.beam(p.x, p.y + 60, p.z - 8, p.x + Math.cos(a) * wide * 0.9, p.y, p.z + Math.sin(a) * wide * 0.8, 1.7, 0xFFDC80, 0.42 * s, 0.4);
                }
                int coins = p.some(200);
                for (int i = 0; i < coins; i++) {
                    double u = (p.hash(i, 5) + t * 0.11) % 1, a = 6.283 * p.hash(i, 6), r = Math.sqrt(p.hash(i, 7)) * wide * 0.85;
                    pen.spark(p.x + Math.cos(a) * r, p.y + 30 - 28 * u, p.z + Math.sin(a) * r, 0.24, 0xFFF6D0, 0xFFD050, Math.sin(Math.PI * u) * 0.9 * Math.max(s, i % 10 == 0 ? k * 0.7 : 0));
                }
                if (p.spots.length > 0) pen.glow(p.x + p.spots[0][0], p.y + 3, p.z + p.spots[0][1], 6, 0xFFDC80, 0.3 * s);
            }
            default -> { }
        }
    }

    private static void trails(LightPen pen, Place p, double t) {
        for (int i = 0; i < ActBeats.STONES; i++) {
            double[] s = stone(p, i, t);
            double size = size(p, i), since = t - ActBeats.lands(i);
            if (s[3] > 0 && s[3] < 1) {
                pen.glow(p.x + s[0], p.y + s[1], p.z + s[2], size * 2.2, 0xFF7A20, 0.45);
                int tail = p.some(26);
                for (int j = 0; j < tail; j++) {
                    double b = size * 0.5 + j * 26.0 / tail, q = 1 - j / (tail + 4.0);
                    pen.spark(p.x + s[0] + SLANT_X * b + 0.4 * p.off(i * 30 + j, 11), p.y + s[1] + b, p.z + s[2] + SLANT_Z * b + 0.4 * p.off(i * 30 + j, 12), 0.6 * q, j * 4 < tail ? 0xFFF0C0 : 0xFFB060, j * 2 < tail ? 0xFF8A30 : 0xA03A18, 0.85 * q);
                }
            } else if (since >= 0 && since < 0.8) {
                double[] at = p.spot(i);
                double y = p.y + p.top(at[0], at[1]);
                pen.glow(p.x + at[0], y + 1, p.z + at[1], 8, 0xFF8A30, 0.9 * (1 - Ease.out(0, 0.7, since)));
                pen.ring(p.x + at[0], y + 0.1, p.z + at[1], 0.5 + 5 * Ease.out(0, 0.8, since), 1, 0.8, 0xFF9A40, 0.7 * (1 - since / 0.8));
            }
        }
    }

    private static void storm(LightPen pen, Place p, double t, double k) {
        double wide = cloudWide(p.far), shut = Ease.soft(ActBeats.SHUT * 0.5, ActBeats.SHUT, t);
        for (int i = 0; i < 30; i++) { // a violet ring glows on its underside
            double a = i * 0.2094 + t * 0.05, pulse = 0.6 + 0.4 * Math.sin(t * 1.3 + i * 1.9);
            pen.glow(p.x + Math.cos(a) * wide * 0.86, p.y + CLOUD - 1, p.z + Math.sin(a) * wide * 0.86, wide * 0.13, 0x8A5AFF, 0.24 * shut * k * pulse);
        }
        double[] f = p.still ? null : ActBeats.flashes(t);
        if (f == null) return;
        int n = (int) f[0];
        double a = 6.283 * p.hash(n, 21), r = wide * 0.6 * Math.sqrt(p.hash(n, 22)), x = Math.cos(a) * r, z = Math.sin(a) * r, ground = p.top(x, z), y = CLOUD + 1;
        int steps = 5;
        for (int j = 0; j < steps; j++) {
            double nx = x + (j == steps - 1 ? 0.6 : 2.6) * p.off(n * 9 + j, 23), nz = z + 2.6 * p.off(n * 9 + j, 24), ny = CLOUD + 1 - (CLOUD + 1 - ground) * (j + 1) / steps;
            pen.beam(p.x + x, p.y + y, p.z + z, p.x + nx, p.y + ny, p.z + nz, 0.42, 0xE8DCFF, f[1] * k, 1);
            pen.glow(p.x + nx, p.y + ny, p.z + nz, 4, 0xB08AFF, 0.4 * f[1] * k);
            x = nx;
            y = ny;
            z = nz;
        }
        pen.glow(p.x + x, p.y + y + 0.5, p.z + z, 8, 0xB08AFF, 0.6 * f[1] * k);
    }

    private static final String[] NOTE = {"..###", "..#.#", "..#.#", ".##.#", "###.#", "###..", ".#..."};

    /** Lines of notes that weave from the gate through the street, and windows that are warm where they have been. */
    private static void word(LightPen pen, Place p, double t, double k) {
        for (int line = 0; line < 4; line++) tune(pen, p, line, t - 0.25 * line, k * (1 - Ease.soft(ActBeats.SINGS, ActBeats.SINGS + 1, t)));
        double later = t - ActBeats.STRIKE;
        if (later > 0) tune(pen, p, (int) (later / ActBeats.AGAIN) % 4, later % ActBeats.AGAIN - 8, k * 0.8);
        for (int i = 0; i < 14; i++) {
            double a = i * 0.4488 + 0.2, r = 5;
            while (r < Math.min(p.far, 30) && p.top(Math.cos(a) * r, Math.sin(a) * r) < 4) r += 1;
            if (r < Math.min(p.far, 30)) pen.glow(p.x + Math.cos(a) * (r - 1.2), p.y + 2.8 + i % 2 * 3, p.z + Math.sin(a) * (r - 1.2), 2.2, 0xFFB850, (0.34 + 0.05 * Math.sin(t * 2 + i)) * Ease.soft(1 + 0.25 * i, 1.8 + 0.25 * i, t) * k);
        }
    }

    /** One line of them, so many seconds after it came in. */
    private static void tune(LightPen pen, Place p, int line, double s, double k) {
        if (s < 0 || k < 0.02) return;
        double[] g = gate(p);
        double long_ = Math.hypot(g[0], g[1]) + 14;
        for (int i = 0; i < p.some(10); i++) {
            double on = ActBeats.TUNE * s - i * 1.8, here = k * Ease.soft(0, 3, on) * (1 - Ease.soft(long_ - 6, long_, on));
            if (here < 0.02) continue;
            double side = (line - 1.5) * 2.4 * Ease.soft(4, 20, on) + 1.6 * Math.sin(on * 0.35 + line * 1.6), y = 6.5 + 2.3 * Math.sin(on * 0.28 + line * 2);
            double x = p.x + g[0] - g[2] * on + g[3] * side, z = p.z + g[1] - g[3] * on + g[2] * side;
            int rgb = i % 2 == 0 ? Light.INFLUENCE.hot : Light.INFLUENCE.mid;
            for (int r = 0; r < 7; r++) for (int c = 0; c < 5; c++) if (NOTE[r].charAt(c) == '#') pen.pixel(x, p.y + y, z, (c - 2) * 0.11, (3 - r) * 0.11, 0.11, rgb, here);
            pen.glow(x, p.y + y, z, 0.9, Light.INFLUENCE.mid, 0.2 * here);
        }
    }

    /** The plates of a shell: three rings of ten. */
    public static final int PLATES = 30;

    /** Which plate stands towards a place, from the middle of the shell. */
    public static int plate(double x, double z) { return 10 + Math.floorMod((int) Math.round(Math.atan2(z, x) / 0.6283), 10); }

    /**
     * Plates of light, only their edges, that fly in and close round a vehicle, front first. Then little of them is left but a glint now and then.
     * @param yaw  the way it faces, Minecraft's degrees
     * @param r    how far its shell stands from its middle
     * @param left the seconds it still lasts
     * @param hit  the plate last hit, or -1, and {@code since} how long ago
     * @param near whether whoever looks is near enough for more than the glint
     */
    public static void hull(LightPen pen, double x, double y, double z, double yaw, double r, double t, double left, int hit, double since, boolean near) {
        if (t < 0 || left < -1) return;
        double front = Math.toRadians(yaw) + Math.PI / 2, flash = Ease.line(ActBeats.CLOSED - 0.05, ActBeats.CLOSED, t) * (1 - Ease.soft(ActBeats.CLOSED, ActBeats.CLOSED + 0.6, t));
        double rest = left < ActBeats.FLICKERS && left > 0 ? 0.15 + 0.35 * Math.max(0, Math.sin(left * 11) * Math.sin(left * 4.3)) : 0.15, drop = Math.max(0, -left);
        if (near) for (int i = 0; i < PLATES; i++) {
            int ring = i / 10 - 1;
            double a = i % 10 * 0.6283 + (ring == 0 ? 0 : 0.314), late = 0.35 * (1 - Math.cos(a - front)) / 2, in = Ease.in(late, late + ActBeats.CLOSED - 0.35, t), out = r + 6 * (1 - in);
            double k = i == hit ? Math.max(rest, 1 - Ease.soft(0, 0.8, since)) : rest;
            k = (Math.max(k, Math.max(flash, t < ActBeats.CLOSED ? 0.7 * in : 0.7 * (1 - Ease.soft(ActBeats.CLOSED, ActBeats.CLOSED + 0.8, t))))) * (1 - Ease.soft(0, 1, drop));
            double[][] c = new double[4][];
            for (int q = 0; q < 4; q++) {
                double b = a + (q == 0 || q == 3 ? -0.29 : 0.29), up = (ring + (q < 2 ? -0.46 : 0.46)) * 0.62;
                c[q] = new double[]{x + Math.cos(b) * Math.cos(up) * out, Math.max(y - r * 0.6, y + Math.sin(up) * r * 0.9 - 3 * drop * drop), z + Math.sin(b) * Math.cos(up) * out};
            }
            for (int q = 0; q < 4; q++) pen.beam(c[q][0], c[q][1], c[q][2], c[(q + 1) % 4][0], c[(q + 1) % 4][1], c[(q + 1) % 4][2], 0.05, 0xFFE2C8, k, 1);
        }
        if (flash > 0) pen.glow(x, y, z, r * 1.8, 0xFFD0B0, 0.5 * flash);
        double s = (t - ActBeats.CLOSED) % 3 / 0.9; // a glint runs along the hull every 3 seconds
        if (t < ActBeats.CLOSED || s > 1 || left < 0) return;
        double on = Ease.mix(r * 0.7, -r * 0.7, s);
        pen.glow(x + Math.cos(front) * on, y + r * 0.35, z + Math.sin(front) * on, 0.9, 0xFFFFFF, 0.8 * Math.sin(Math.PI * s));
    }

    /** The line of light that goes up from whoever calls, from their feet. */
    public static void call(LightPen pen, Light way, double x, double y, double z, double t) {
        double from = 0.3 + ActBeats.LINE * ActBeats.foot(t), to = 0.3 + ActBeats.LINE * ActBeats.head(t), here = Ease.soft(ActBeats.SOUNDS - 0.2, ActBeats.SOUNDS + 0.1, t) * (1 - Ease.soft(2, 2.4, t));
        pen.ring(x, y + 0.08, z, 0.5 + 2.4 * Ease.out(ActBeats.SOUNDS, 1.8, t), 0.8, 0.5, way.mid, 0.8 * here);
        pen.glow(x, y + 1, z, 2.2, way.mid, 0.5 * here);
        if (to - from < 0.5) return;
        pen.beam(x, y + from, z, x, y + to, z, 0.7, way.mid, 0.6, 0.6);
        pen.beam(x, y + from, z, x, y + to, z, 0.16, way.hot, 1, 1);
        pen.glow(x, y + to, z, 1.6, way.hot, 0.6 * (1 - ActBeats.foot(t)));
    }
}

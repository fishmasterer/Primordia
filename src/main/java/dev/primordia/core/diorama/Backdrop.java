package dev.primordia.core.diorama;

import dev.primordia.core.look.Img;

/**
 * Paints what lies behind the editor's stage, in pixels: the sky (which stays put) and the skyline (which wraps round, so it
 * can turn with the creature). Far hills are paler, as if seen through a lot of air.
 */
public final class Backdrop {
    private Backdrop() {}

    public static final int SKY_W = 320, SKY_H = 180, LAND_W = 640, LAND_H = 120;
    /** The skyline picture's row where the ground starts: all below it is the haze of the plain. */
    public static final int HORIZON = 72;
    private static final int WHITE = 0xFFFFFF;

    /** The sky overhead at an hour, as rgb; planets pass their own daytime colour. */
    static int top(Setting s, Daylight h, int day) {
        if (!s.open()) return h == Daylight.NIGHT ? mix(day, 0, 0.35) : day;
        return switch (h) { case DAY -> day; case DUSK -> mix(day, 0x4A3A6E, 0.72); case NIGHT -> mix(day, 0x080C20, 0.88); };
    }

    static int horizon(Setting s, Daylight h, int day) {
        if (!s.open()) return h == Daylight.NIGHT ? mix(day, 0, 0.35) : day;
        return switch (h) { case DAY -> day; case DUSK -> mix(day, 0xE8874E, 0.75); case NIGHT -> mix(day, 0x24365C, 0.88); };
    }

    public static Img sky(Setting s, Daylight h) { return sky(s, h, s.top, s.horizon); }

    /** @param top the sky's own daytime colour overhead, @param low at the horizon */
    public static Img sky(Setting s, Daylight h, int top, int low) {
        Img out = new Img(SKY_W, SKY_H);
        int a = top(s, h, top), b = horizon(s, h, low);
        double line = SKY_H * 0.46;
        for (int y = 0; y < SKY_H; y++) for (int x = 0; x < SKY_W; x++) {
            // A dither of one step keeps the bands of a slow gradient from showing.
            double t = Math.min(1, (y + ((x + y) & 1) * 0.8) / line);
            out.set(x, y, 0xFF000000 | mix(a, b, Math.pow(t, 1.4)));
        }
        if (s.open()) {
            if (h != Daylight.DAY) stars(out, h == Daylight.NIGHT ? 170 : 40, h == Daylight.NIGHT ? 0.85 : 0.4);
            lamp(out, h);
            clouds(out, h == Daylight.NIGHT ? mix(b, WHITE, 0.12) : h == Daylight.DUSK ? 0xF4B08A : WHITE, h == Daylight.NIGHT ? 0.25 : 0.55);
        } else if (s == Setting.END) stars(out, 120, 0.5);
        else if (s == Setting.SEABED) shafts(out, h);
        else if (s == Setting.CAVES) glowWorms(out);
        return out;
    }

    private static void stars(Img out, int n, double bright) {
        for (int i = 0; i < n; i++) {
            int x = (int) (hash(i, 1, 5) * SKY_W), y = (int) (Math.pow(hash(i, 2, 5), 1.5) * SKY_H * 0.45);
            blend(out, x, y, WHITE, bright * (0.3 + 0.7 * hash(i, 3, 5)));
        }
    }

    /** The sun or moon: square, as the game's are, in the upper left where the key light comes from. */
    private static void lamp(Img out, Daylight h) {
        int cx = 78, cy = h == Daylight.DUSK ? 62 : 26, half = h == Daylight.DUSK ? 7 : 6;
        int colour = h == Daylight.DAY ? 0xFFF6D0 : h == Daylight.DUSK ? 0xFFD08A : 0xE6ECFA;
        for (int y = 0; y < SKY_H; y++) for (int x = 0; x < SKY_W; x++) {
            double d = Math.hypot(x - cx, y - cy);
            if (d < 60) blend(out, x, y, colour, Math.pow(1 - d / 60, 2) * (h == Daylight.NIGHT ? 0.2 : 0.4));
            if (Math.abs(x - cx) < half && Math.abs(y - cy) < half) blend(out, x, y, colour, 1);
        }
    }

    private static void clouds(Img out, int colour, double much) {
        for (int y = 6; y < SKY_H * 0.42; y++) for (int x = 0; x < SKY_W; x++) {
            int bx = x / 6, by = y / 3;
            double n = noise(bx * 0.14, by * 0.42, 41, 0) * 0.7 + noise(bx * 0.4, by * 0.9, 43, 0) * 0.3;
            if (n > 0.56) blend(out, x, y, colour, much * Math.min(1, (n - 0.56) * 9) * (1 - 0.5 * y / (SKY_H * 0.42)));
        }
    }

    /** Light coming down through water. */
    private static void shafts(Img out, Daylight h) {
        double k = h == Daylight.DAY ? 0.3 : h == Daylight.DUSK ? 0.16 : 0.07;
        for (int y = 0; y < SKY_H; y++) for (int x = 0; x < SKY_W; x++) {
            double n = noise((x + y * 0.45) * 0.045, 0, 47, 0);
            blend(out, x, y, 0xBFF2F0, k * Math.max(0, n - 0.4) * 1.6 * (1 - y / (double) SKY_H));
        }
    }

    private static void glowWorms(Img out) {
        for (int i = 0; i < 60; i++) {
            int x = (int) (hash(i, 1, 9) * SKY_W), y = (int) (hash(i, 2, 9) * SKY_H * 0.4);
            blend(out, x, y, 0x7FE8D8, 0.25 + 0.5 * hash(i, 3, 9));
        }
    }

    public static Img land(Setting s, Daylight h) { return land(s, h, s.horizon, s.hills); }

    /**
     * The colour far things fade into: that of the sky at the horizon, or over open sea a little greyer than the sky, so
     * the line where the sea ends shows.
     *
     * @param low the sky's own daytime colour at the horizon
     */
    public static int haze(Setting s, Daylight h, int low, boolean sea) {
        int haze = horizon(s, h, low);
        return sea ? mix(haze, h == Daylight.NIGHT ? 0x101C30 : 0x4F7F92, 0.42) : haze;
    }

    /** The skyline: three rows of it, each nearer one darker, over the haze of the plain. Clear above; its two ends meet. */
    public static Img land(Setting s, Daylight h, int low, int hills) {
        Img out = new Img(LAND_W, LAND_H);
        int haze = horizon(s, h, low);
        double lit = !s.open() ? 1 : h == Daylight.DAY ? 1 : h == Daylight.DUSK ? 0.62 : 0.3;
        int near = mix(0, hills, lit);
        for (int y = HORIZON; y < LAND_H; y++) for (int x = 0; x < LAND_W; x++)
            out.set(x, y, 0xFF000000 | mix(haze, near, 0.3 + 0.5 * (y - HORIZON) / (LAND_H - HORIZON)));
        for (int row = 0; row < 3; row++) {
            int colour = mix(haze, near, 0.22 + row * 0.24);
            for (int x = 0; x < LAND_W; x++) {
                int from = (int) (HORIZON + row * 4 - tall(s.skyline, x, row));
                for (int y = Math.max(0, from); y < HORIZON + row * 4 + 6; y++) {
                    // The foot of each row sinks into the haze in front of it.
                    double sink = Math.max(0, (y - HORIZON - row * 4 + 10) / 16.0);
                    out.set(x, y, 0xFF000000 | mix(colour, haze, Math.min(1, sink) * 0.5));
                }
                if (s.skyline == Setting.Skyline.CAVE) {
                    int to = (int) (10 + row * 3 + spikes(x, row + 7) * 0.9);
                    for (int y = 0; y < to; y++) out.set(x, y, 0xFF000000 | colour);
                }
            }
        }
        return out;
    }

    /** How tall the skyline is at a column, in pixels: in steps of a few pixels, like land made of blocks. */
    private static double tall(Setting.Skyline kind, int x, int row) {
        int step = 2 + row;
        int bx = x / step, per = LAND_W / step;
        double u = bx / (double) per;
        double roll = wave(u, row, 3) * 0.6 + wave(u, row + 10, 8) * 0.4;
        double base = switch (kind) {
            case HILLS -> 8 + roll * 24;
            case TREES -> 12 + roll * 14;
            case DUNES -> 5 + Math.abs(wave(u, row, 4) - 0.5) * 30;
            case MESAS -> 6 + Math.floor(Math.max(0, roll - 0.35) * 4) * 14;
            case PEAKS -> 14 + Math.pow(roll, 1.6) * 58 * (1 - row * 0.25);
            case KELP, CAVE -> 6 + roll * 10;
            case PILLARS -> 4 + roll * 8;
            case ISLES -> roll > 0.52 ? 8 + (roll - 0.52) * 50 : -40;
        };
        if (kind == Setting.Skyline.TREES || (kind == Setting.Skyline.HILLS && hash(x / 60, row, 71) > 0.55)) base += trees(x, row);
        if (kind == Setting.Skyline.KELP) base += hash(x / step, row, 73) > 0.72 ? 10 + 26 * hash(x / step, row, 74) : 0;
        if (kind == Setting.Skyline.CAVE) base += spikes(x, row);
        if (kind == Setting.Skyline.PILLARS && hash(x / 14, row, 75) > 0.62) base += 20 + 44 * hash(x / 14, row, 76);
        return Math.floor(base / step) * step;
    }

    /** Crowns of blocky trees: a wide middle and a narrow top. */
    private static double trees(int x, int row) {
        int wide = 12 + row * 4, i = x / wide, at = x % wide;
        if ((i + 1) * wide > LAND_W) return 0;
        double tall = 7 + 9 * hash(i, row, 72) + row * 2, off = Math.abs(at - wide / 2.0) / (wide / 2.0);
        return off < 0.35 ? tall : off < 0.75 ? tall * 0.65 : 0;
    }

    private static double spikes(int x, int row) {
        int wide = 20, i = x / wide;
        double off = Math.abs(x % wide - wide / 2.0) / (wide / 2.0), tall = hash(i, row, 77) > 0.45 ? 8 + 22 * hash(i, row, 78) : 0;
        return Math.max(0, tall * (1 - off * 1.3));
    }

    /** Smooth noise round a circle, so column 0 follows on from the last. */
    private static double wave(double u, int seed, int freq) {
        return noise(u * freq, 0, seed * 31 + freq, freq);
    }

    /** Smooth value noise, 0 to 1; {@code wrap} above 0 makes it repeat every so many steps along x. */
    static double noise(double x, double y, int seed, int wrap) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        int x1 = xi + 1;
        if (wrap > 0) {
            xi = Math.floorMod(xi, wrap);
            x1 = Math.floorMod(x1, wrap);
        }
        double a = hash(xi, yi, seed) * (1 - fx) + hash(x1, yi, seed) * fx, b = hash(xi, yi + 1, seed) * (1 - fx) + hash(x1, yi + 1, seed) * fx;
        return a * (1 - fy) + b * fy;
    }

    static double hash(int a, int b, int seed) {
        int n = a * 374761393 + b * 668265263 + seed * 982451653;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0xFFFF) / 65535.0;
    }

    private static void blend(Img out, int x, int y, int rgb, double a) {
        if (a > 0 && x >= 0 && y >= 0 && x < out.w() && y < out.h()) out.set(x, y, 0xFF000000 | mix(out.get(x, y), rgb, Math.min(1, a)));
    }

    static int mix(int a, int b, double t) {
        int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t),
                l = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | l;
    }
}

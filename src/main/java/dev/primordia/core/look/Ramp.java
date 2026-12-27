package dev.primordia.core.look;

/**
 * The style guide's five-step, hue-shifted colour ramp. Parts are painted in five greys; each grey becomes one
 * step of the ramp built from the player's colour (the mid step). Lighter steps turn toward yellow and lose a
 * little saturation; darker steps turn toward blue-purple and gain saturation, so shading never looks muddy.
 */
public final class Ramp {
    private Ramp() {}

    /** The only grey values artists paint with, lightest first: highlight, light, mid, shadow, deep. */
    public static final int[] GREYS = {240, 190, 140, 95, 55};
    public static final int HIGHLIGHT = 0, LIGHT = 1, MID = 2, SHADOW = 3, DEEP = 4;

    /** Hue (degrees) that light steps turn toward, and the one shadows turn toward. */
    static final double WARM = 55, COOL = 245;

    /** The ramp step for a painted grey: the nearest of the five levels. */
    public static int step(int grey) {
        int best = 0;
        for (int i = 1; i < GREYS.length; i++) if (Math.abs(GREYS[i] - grey) < Math.abs(GREYS[best] - grey)) best = i;
        return best;
    }

    /** Five RGB colours, highlight to deep, for a chosen colour. */
    public static int[] of(int rgb) {
        double[] hsv = hsv(rgb);
        // Clamp first so white, black and neon still shade.
        double h = hsv[0], s = clamp(hsv[1], 0.2, 0.75), v = clamp(hsv[2], 0.3, 0.85);
        int[] out = new int[5];
        out[MID] = rgb(h, s, v);
        out[LIGHT] = rgb(turn(h, WARM, 12), clamp(s - 0.07, 0, 1), clamp(v + 0.12, 0, 1));
        out[HIGHLIGHT] = rgb(turn(h, WARM, 22), clamp(s - 0.15, 0, 1), clamp(v + 0.24, 0, 1));
        out[SHADOW] = rgb(turn(h, COOL, h < 70 ? 5 : 16), clamp(s + 0.05, 0, 1), v * 0.76);
        out[DEEP] = rgb(turn(h, COOL, h < 70 ? 9 : 30), clamp(s + 0.06, 0, 1), v * 0.53);
        return out;
    }

    /** The same ramp with its steps drawn in toward the middle one: soft shading, for skins in a calm pattern. */
    public static int[] soft(int[] ramp) {
        int[] out = new int[5];
        for (int i = 0; i < 5; i++) {
            int a = ramp[i], b = ramp[MID], c = 0;
            for (int sh = 0; sh <= 16; sh += 8) c |= (int) Math.round(((a >> sh) & 255) * 0.55 + ((b >> sh) & 255) * 0.45) << sh;
            out[i] = c;
        }
        return out;
    }

    /**
     * A colour at a fractional step, rounded to the nearest half step: whole steps are the ramp's own colours and
     * half steps are mixed from their two neighbours, which gives nine tones per colour for shading and hide texture.
     */
    public static int tone(int[] ramp, double t) {
        t = Math.round(clamp(t, 0, DEEP) * 2) / 2.0;
        int i = (int) Math.floor(t);
        if (i >= DEEP || t == i) return ramp[Math.min(DEEP, i)];
        int a = ramp[i], b = ramp[i + 1];
        return ((((a >> 16) & 255) + ((b >> 16) & 255)) / 2 << 16) | ((((a >> 8) & 255) + ((b >> 8) & 255)) / 2 << 8)
                | (((a & 255) + (b & 255)) / 2);
    }

    /** The fractional step for a painted grey: the five levels map to whole steps, greys between them to fractions. */
    public static double toneOf(int grey) {
        if (grey >= GREYS[0]) return 0;
        for (int i = 0; i < DEEP; i++) {
            if (grey >= GREYS[i + 1]) return i + (double) (GREYS[i] - grey) / (GREYS[i] - GREYS[i + 1]);
        }
        return DEEP;
    }

    /** The colour at full value, for glow accents. */
    public static int glow(int rgb) {
        double[] hsv = hsv(rgb);
        return rgb(hsv[0], clamp(hsv[1], 0.35, 0.9), 1.0);
    }

    /** Turns hue {@code h} toward {@code target} by at most {@code deg} degrees along the shorter way round. */
    static double turn(double h, double target, double deg) {
        double d = ((target - h + 540) % 360) - 180;
        double step = Math.copySign(Math.min(Math.abs(d), deg), d);
        return (h + step + 360) % 360;
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double[] hsv(int rgb) {
        double r = ((rgb >> 16) & 255) / 255.0, g = ((rgb >> 8) & 255) / 255.0, b = (rgb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        double h = 0;
        if (d > 1e-9) {
            if (max == r) h = 60 * (((g - b) / d) % 6);
            else if (max == g) h = 60 * ((b - r) / d + 2);
            else h = 60 * ((r - g) / d + 4);
        }
        if (h < 0) h += 360;
        return new double[]{h, max <= 0 ? 0 : d / max, max};
    }

    static int rgb(double h, double s, double v) {
        double c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c;
        double r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return (to8(r + m) << 16) | (to8(g + m) << 8) | to8(b + m);
    }

    private static int to8(double f) { return (int) Math.round(clamp(f, 0, 1) * 255); }
}

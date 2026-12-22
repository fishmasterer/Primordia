package dev.primordia.core.genome;

import java.util.ArrayList;
import java.util.List;

/**
 * What the editor's paint picker works with: hue, saturation and value against 0xRRGGBB, the coat patterns a
 * player can choose, and a short list of recently used colours.
 */
public final class PaintColours {
    private PaintColours() {}

    /** Coat patterns the body painter draws, in the order the picker steps through them. */
    public static final List<String> PATTERNS = List.of("solid", "gradient", "stripes", "spots", "saddle", "ridge", "mottled", "banded_tail");

    /** How many recent colours the picker keeps. */
    public static final int RECENT = 8;

    /** 0xRRGGBB from hue (0..1, wraps), saturation and value (0..1). */
    public static int fromHsv(double h, double s, double v) {
        h = h - Math.floor(h);
        s = clamp(s);
        v = clamp(v);
        double f = h * 6;
        int i = (int) Math.floor(f) % 6;
        double frac = f - Math.floor(f);
        double p = v * (1 - s), q = v * (1 - frac * s), t = v * (1 - (1 - frac) * s);
        double r, g, b;
        switch (i) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    /** {hue, saturation, value}, each 0..1, of 0xRRGGBB. Grey has hue 0. */
    public static double[] toHsv(int rgb) {
        double r = ((rgb >> 16) & 0xFF) / 255.0, g = ((rgb >> 8) & 0xFF) / 255.0, b = (rgb & 0xFF) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        double h = 0;
        if (d > 1e-9) {
            if (max == r) h = ((g - b) / d) / 6;
            else if (max == g) h = ((b - r) / d + 2) / 6;
            else h = ((r - g) / d + 4) / 6;
            if (h < 0) h += 1;
        }
        return new double[]{h, max == 0 ? 0 : d / max, max};
    }

    /** The pattern {@code step} places after {@code current} (unknown patterns count as solid). */
    public static String nextPattern(String current, int step) {
        int i = Math.max(0, PATTERNS.indexOf(current == null ? "solid" : current));
        return PATTERNS.get(Math.floorMod(i + step, PATTERNS.size()));
    }

    /** {@code recent} with {@code rgb} moved to the front, at most {@link #RECENT} long. */
    public static List<Integer> remember(List<Integer> recent, int rgb) {
        List<Integer> out = new ArrayList<>(recent.size() + 1);
        out.add(rgb & 0xFFFFFF);
        for (int c : recent) if (c != (rgb & 0xFFFFFF) && out.size() < RECENT) out.add(c);
        return List.copyOf(out);
    }

    /** 0xRRGGBB from "RRGGBB" or "#RRGGBB", or -1 if it isn't one. */
    public static int parseHex(String s) {
        if (s == null) return -1;
        s = s.strip();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return -1;
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static double clamp(double x) { return Math.max(0, Math.min(1, x)); }

    private static int channel(double x) { return (int) Math.round(clamp(x) * 255); }
}

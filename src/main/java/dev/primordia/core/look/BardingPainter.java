package dev.primordia.core.look;

import dev.primordia.core.look.Barding.Piece;
import dev.primordia.core.look.Barding.Plate;
import dev.primordia.core.look.Barding.Role;
import dev.primordia.core.look.Barding.Style;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Paints {@link Barding}: every face pixel by pixel, at twice the body's fineness, in six tones taken from the armour's own texture. So
 * iron is iron's colours, leather takes its dye, and a resource pack's or another mod's armour looks like itself.
 */
public final class BardingPainter {
    private BardingPainter() {}

    private static final int WIDE = 256, TONES = 6;

    /**
     * What a piece is painted with.
     *
     * @param tones six colours from dark to light
     * @param edge  the colours of its rims, likewise: its own, or those of an armour trim
     * @param beads the colours of what is sewn on, or null
     */
    public record Colours(int[] tones, int[] edge, int[] beads) {}

    /** Gives each box a place of its own on one picture. */
    static Piece lay(List<Plate> plates) {
        List<Skin> skins = new ArrayList<>();
        int x = 0, y = 0, row = 0;
        for (Plate p : plates) {
            int w = p.px(p.hx()), h = p.px(p.hy()), d = p.px(p.hz()), wide = 2 * (w + d), tall = h + d;
            if (x + wide > WIDE) {
                x = 0;
                y += row;
                row = 0;
            }
            skins.add(Skin.box(x, y, w, h, d, false));
            x += wide;
            row = Math.max(row, tall);
        }
        return new Piece(List.copyOf(plates), List.copyOf(skins), WIDE, Math.max(1, y + row));
    }

    /** Six tones of an armour's texture, from its darkest to its lightest, times a dye (0xFFFFFF for none). Null if it is empty. */
    public static int[] tones(Img texture, int dye) {
        int[] on = Arrays.stream(texture.argb()).filter(c -> Img.alpha(c) > 127).toArray();
        if (on.length == 0) return null;
        Integer[] by = Arrays.stream(on).boxed().toArray(Integer[]::new);
        Arrays.sort(by, java.util.Comparator.comparingInt(BardingPainter::light));
        int[] out = new int[TONES];
        double[] at = {0.02, 0.15, 0.35, 0.58, 0.8, 0.97};
        for (int i = 0; i < TONES; i++) out[i] = times(by[(int) (at[i] * (by.length - 1))], dye);
        // A texture with little light and shade of its own is drawn toward an even range of them, or its plates would not stand out from one another.
        int pale = Math.max(118, light(out[5]));
        double[] want = {0.22, 0.36, 0.5, 0.64, 0.8, 1};
        for (int i = 0; i < TONES; i++) out[i] = warm(shade(out[i], 0.1 + 0.9 * want[i] * pale / Math.max(8, light(out[i]))), (i - 3) * 0.022);
        return out;
    }

    private static int light(int c) { return ((c >> 16 & 255) * 30 + (c >> 8 & 255) * 59 + (c & 255) * 11) / 100; }

    private static int times(int c, int dye) {
        return (c >> 16 & 255) * (dye >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (dye >> 8 & 255) / 255 << 8 | (c & 255) * (dye & 255) / 255;
    }

    private static int shade(int c, double k) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.max(0, Math.min(255, (c >> s & 255) * k)) << s;
        return out;
    }

    /** Toward the sun's colour, or below 0 toward the sky's: shade that is only darker looks dull. */
    private static int warm(int c, double k) {
        return (int) Math.max(0, Math.min(255, (c >> 16 & 255) * (1 + k))) << 16 | c & 0xFF00 | (int) Math.max(0, Math.min(255, (c & 255) * (1 - 1.6 * k)));
    }

    private static final int[] STRAP = {0x2A1A10, 0x3A2517, 0x4A301E, 0x5B3D27, 0x6E4B31, 0x8A6241};

    public static Img paint(Piece piece, Style style, Colours colours) {
        Img img = new Img(piece.w(), piece.h());
        for (int i = 0; i < piece.plates().size(); i++) {
            Plate p = piece.plates().get(i);
            float[] uv = piece.skins().get(i).uv();
            for (int f = 0; f < 6; f++) {
                int x0 = Math.round(uv[f * 4]), y0 = Math.round(uv[f * 4 + 1]), w = Math.round(uv[f * 4 + 2]) - x0, h = Math.round(uv[f * 4 + 3]) - y0;
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int c = texel(p.role(), style, colours, f, x, y, w, h, i);
                    if (c >= 0) img.set(x0 + x, y0 + y, 0xFF000000 | c);
                }
            }
        }
        return img;
    }

    /** One pixel's colour, or -1 for a hole. */
    private static int texel(Role role, Style style, Colours c, int face, int x, int y, int w, int h, int seed) {
        int top = y, foot = h - 1 - y, near = Math.min(x, w - 1 - x), in = Math.min(near, Math.min(top, foot));
        boolean lid = face == 3, thin = w < 4 || h < 4;
        // The light first, as on the body: it comes from above and a little from one side, and the whole plate is rounded by it.
        double u = (x + 0.5) / w, v = (y + 0.5) / h, fine = Quirks.hash(seed * 31L + face, x, y, 5), worn = cloud(seed * 31L + face, x, y, 4);
        double light = face == 2 ? 0.8 : lid ? 3.5 - 1.5 * Math.abs(2 * u - 1) : 3.7 - 2.1 * v - 0.9 * Math.abs(u - 0.38);
        switch (role) {
            case STRAP -> {
                if (thin) return STRAP[clamp(light - 0.6)];
                if (top == 0 || foot == 0) return STRAP[top == 0 ? 4 : 0];
                return STRAP[clamp(top == 1 && x % 3 != 2 ? 5 : light - 1 + worn)];
            }
            case BAND, RIDGE -> {
                if (thin) return c.edge[clamp(light + (top == 0 ? 1 : 0))];
                if (top == 0) return c.edge[5];
                if (foot == 0) return c.edge[0];
                if (role == Role.BAND && style.hard && h > 5 && near > 2 && near % 8 == 3 && (top == h / 2 || top == h / 2 + 1)) return c.edge[top == h / 2 ? 5 : 0]; // studs
                if (role == Role.BAND && !style.hard && (top == 2 || foot == 2) && h > 5) return c.edge[clamp(light + (x % 3 == 2 ? -0.6 : 1.5))];
                return c.edge[clamp(light + 0.3 + (near == 0 ? -0.8 : 0) + 0.7 * worn)];
            }
            case SPIKE -> { return c.edge[clamp(4.6 - 3.8 * v - (u > 0.55 ? 1.2 : 0) + 0.5 * worn)]; }
            case GEM -> { return cut(c.edge, x, y, w, h, 0.6); }
            case PLUME -> {
                int[] on = c.beads != null ? c.beads : c.tones;
                if (near == 0 && (top < 2 || (y * 7 + seed) % 5 == 0) && w > 2) return -1;
                if (Math.abs(2 * x + 1 - w) <= 1) return c.tones[5]; // its quill
                return top < h / 4 ? c.tones[0] : on[clamp(light + 0.6 - ((x + y) & 1))];
            }
            default -> {}
        }
        if (thin) return c.edge[clamp(light + 0.5 + (top == 0 ? 0.8 : 0))];
        switch (style) {
            case CHAIN -> {
                if (role == Role.SIDE && h > 12 && foot < 2 && x % 4 > 1 - foot) return -1; // a ragged hem
                if (top < 2 && !lid) return c.edge[top == 0 ? 5 : 1];
                int link = Math.floorMod(x + (y / 2 & 1) * 2, 4); // rows of rings, each hanging from between two of the row above
                double ring = link == 3 ? -1.5 : (y & 1) == 0 ? 1.1 - 0.5 * link : link == 1 ? -1.5 : link == 0 ? 0.3 : -0.4;
                return c.tones[clamp(light - 0.1 + ring + 0.5 * worn)];
            }
            case LEATHER -> {
                if (in == 0) return c.tones[foot == 0 || x == w - 1 ? 0 : top == 0 ? 4 : 2];
                if (in == 2 && w > 7 && h > 7) return c.tones[clamp(light + ((near == 2 ? y : x) % 3 == 2 ? -0.6 : 1.5))]; // a seam
                double crease = Math.floorMod(x + 2 * y + (int) (3 * worn) + seed * 5, 17) < 2 && w > 8 && h > 8 ? -0.7 : 0;
                return c.tones[clamp(light - (in == 1 ? 0.5 : 0) + 0.6 * worn + crease)];
            }
            case HIDE -> {
                if (role == Role.SIDE && h > 9) {
                    int fringe = Math.min(5, h / 3);
                    if (foot < fringe) return x % 3 == 2 || foot == 0 && Quirks.hash(seed, x / 3, 0, 9) < 0.5 ? h > 12 ? -1 : c.tones[0] : c.tones[clamp(x % 3 == 0 ? 3 : 1.4)];
                    int row = foot - fringe;
                    if (c.beads != null && row < 4) { // a beaded band, peak after peak
                        if (row == 3) return c.tones[0];
                        return c.beads[Math.abs(x % 6 - 3) > row ? 1 : 5 - (x % 6 == 3 ? 1 : 0)];
                    }
                }
                if (in == 0) return c.tones[clamp(light - 1.4)];
                double hair = Quirks.hash(seed * 17L + face, x, (y + (int) (4 * Quirks.hash(seed, x, 1, 3))) / 4, 7);
                return c.tones[clamp(light + 1.3 * worn + (hair < 0.2 ? -1.1 : hair > 0.84 ? 1.1 : 0))];
            }
            case SHELL -> {
                if (in == 0) return c.edge[top == 0 ? 5 : foot == 0 ? 0 : 1];
                int r = (y - 1) / 6, q = Math.floorMod(x - 1 + (r & 1) * 4, 8), t = (y - 1) % 6; // scutes, each a little dome with its rings
                if (t == 5 || q == 7 || (t == 0 || t == 4) && (q == 0 || q == 6)) return c.tones[0];
                return c.tones[clamp(light + (t == 0 || q == 0 ? 1.1 : t == 4 || q == 6 ? -1 : t == 2 && q > 1 && q < 5 ? 1.2 : -0.1) + 0.6 * worn)];
            }
            default -> {}
        }
        // Metal: an edge that catches the light above and is dark below, and a smooth plate between. What is drawn on it needs room, or it is only noise.
        if (in == 0) return c.edge[clamp(top == 0 ? 5 : foot == 0 ? 0.6 : light + (x == 0 ? 0.9 : -0.9))];
        if (style == Style.GEM) return cut(c.tones, x - 1, y - 1, w - 2, h - 2, worn);
        boolean roomy = w > 8 && h > 8, flat = lid || w > h;
        if (role == Role.SLEEVE && h > 9 && y % 5 < 2) return c.tones[clamp(y % 5 == 0 ? light - 1.8 : light + 1.1)]; // lames about a limb
        int along = flat ? x : y, across = flat ? 2 * y + 1 - h : 2 * x + 1 - w, room = flat ? h : w; // along the longer way, and how far from the line down its middle
        if (foot == 1) light -= 0.8;
        switch (style) {
            case GOLD -> {
                if (roomy && in == 2) return c.tones[clamp(light - 1.3)]; // a line cut in, and lozenges within it
                int d = Math.abs(Math.floorMod(along - (flat ? w : h) / 2 + 4, 8) - 4) + Math.abs(across) / 2;
                if (roomy && in > 2 && d < 3) return c.tones[d == 2 ? clamp(light + 1.3) : clamp(light - 0.9)];
                light += 0.25;
            }
            case DARK -> {
                int d = Math.floorMod(along + Math.abs(across) / 2, 10); // chevrons, cut in
                if (roomy && in > 1 && Math.abs(across) < room - 5 && d < 2) return c.tones[clamp(light + (d == 0 ? -1.6 : 1.1))];
                if (in == 1 && worn > 0.12) light += 1; // its edges are worn bright
            }
            default -> {
                if (roomy && near == 2 && top == 2) return c.edge[5]; // a rivet and its shade
                if (roomy && near == 2 && top == 3) return c.tones[clamp(light - 1.5)];
                int streak = Math.floorMod(x + y + seed * 5, Math.max(15, w + h)); // one sheen across it
                if (streak < 3 || roomy && streak == 4) light += 0.9;
            }
        }
        return c.tones[clamp(light - 0.2 + 0.5 * worn)];
    }

    /** A cut stone: a table with a gleam across it, and four slopes about it that each take the light their own way. */
    private static int cut(int[] tones, int x, int y, int w, int h, double worn) {
        int slope = Math.max(1, Math.min(w, h) / 4), l = x, r = w - 1 - x, t = y, b = h - 1 - y, in = Math.min(Math.min(l, r), Math.min(t, b));
        if (in < slope) return tones[in == t ? 5 : in == l ? 4 : in == b ? 1 : 2];
        int g = Math.floorMod(x + y, Math.max(9, w + h - 4));
        return tones[clamp(g < 2 ? 5 : g == 3 && w > 7 ? 4 : (x - y > (w - h) / 2 ? 2.2 : 3.2) + 0.6 * worn)];
    }

    /** Soft patches about {@code size} pixels wide, from -0.5 to 0.5. */
    private static double cloud(long seed, int x, int y, int size) {
        int i = x / size, j = y / size;
        double a = (double) (x % size) / size, b = (double) (y % size) / size;
        double p = Quirks.hash(seed, i, j, 11) * (1 - a) + Quirks.hash(seed, i + 1, j, 11) * a, q = Quirks.hash(seed, i, j + 1, 11) * (1 - a) + Quirks.hash(seed, i + 1, j + 1, 11) * a;
        return p * (1 - b) + q * b - 0.5;
    }

    private static int clamp(double tone) { return Math.max(0, Math.min(TONES - 1, (int) Math.round(tone))); }
}

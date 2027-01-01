package dev.primordia.core.look;

import dev.primordia.core.look.Barding.Piece;
import dev.primordia.core.look.Barding.Plate;
import dev.primordia.core.look.Barding.Role;
import dev.primordia.core.look.Barding.Style;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Paints {@link Barding}: every face pixel by pixel, as fine as the body it lies on, in six tones taken from the armour's own texture. So
 * iron is iron's colours, leather takes its dye, and a resource pack's or another mod's armour looks like itself.
 */
public final class BardingPainter {
    private BardingPainter() {}

    private static final int WIDE = 128, TONES = 6;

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
        for (int i = 0; i < TONES; i++) out[i] = shade(out[i], 0.1 + 0.9 * want[i] * pale / Math.max(8, light(out[i])));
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
        boolean thin = w < 3 || h < 3, edge = x == 0 || y == 0 || x == w - 1 || y == h - 1;
        double noise = Quirks.hash(seed * 31L + face, x, y, 5);
        int grain = noise < 0.14 ? -1 : noise > 0.9 ? 1 : 0;
        int lit = y == 0 ? 5 : y == h - 1 ? 1 : 3;
        switch (role) {
            case STRAP -> { return STRAP[Math.max(0, Math.min(5, (thin ? 3 : lit - 1) + grain))]; }
            case RIDGE, BAND -> { return c.edge[clamp((thin ? 4 : edge ? lit : 3) + (style.hard ? 0 : grain))]; }
            case SPIKE -> { return c.edge[clamp(1 + (int) Math.round(4.0 * (h - 1 - y) / Math.max(1, h - 1)))]; }
            case GEM -> { return c.edge[clamp(x + y < (w + h) / 2 - 1 ? 5 : x + y > (w + h) / 2 ? 2 : 4)]; }
            case PLUME -> {
                int[] on = c.beads != null ? c.beads : c.tones;
                if (y == 0 && (x == 0 || x == w - 1) && w > 2) return -1;
                return y < h / 4 ? c.tones[1] : on[clamp(x == w / 2 ? 2 : 4 + grain)];
            }
            default -> {}
        }
        if (thin) return c.edge[clamp(4 + (style.hard ? 0 : grain))];
        int my = h - 1 - y, mx = Math.min(x, w - 1 - x);
        switch (style) {
            case CHAIN -> {
                if (role == Role.SIDE && my == 0 && (x & 1) == 1) return -1; // a ragged hem
                if (y == 0) return c.edge[4];
                return c.tones[((x + (y >> 1)) & 1) == 0 ? ((y & 1) == 0 ? 4 : 3) : (y & 1) == 0 ? 1 : 2];
            }
            case LEATHER, HIDE -> {
                if (style == Style.HIDE && role == Role.SIDE) {
                    if (my < 2 && (x & 1) == 1) return -1; // a fringe
                    if (my < 2) return c.tones[2];
                    if (my == 3 && c.beads != null) return c.beads[clamp((x & 1) == 0 ? 4 : 2)];
                }
                if (edge) return c.tones[clamp(y == 0 ? 4 : 1)];
                if ((mx == 1 || y == 1 || my == 1) && w > 4 && h > 4) return ((x + y) & 1) == 0 ? c.tones[5] : c.tones[2]; // stitches
                return c.tones[clamp(3 + grain)];
            }
            case SHELL -> {
                if (edge) return c.edge[y == 0 ? 4 : 1];
                int r = y / 3, q = (x + (r & 1) * 2) % 4; // scutes
                return c.tones[clamp(y % 3 == 0 || q == 0 ? 1 : q == 1 && y % 3 == 1 ? 5 : 3)];
            }
            default -> {}
        }
        // A lame is narrow: a bright rim behind, where it laps the next, and a dark line along it.
        boolean back = role == Role.PLATE && face == 3, flank = role == Role.SIDE && face < 2;
        if ((back && h <= 5 || flank && w <= 5) && w * h > 8) {
            int from = back ? y : face == 1 ? x : w - 1 - x, hang = back ? mx : my;
            if (from == 0) return c.edge[5];
            if (flank && my == 0) return c.edge[4];
            if (from == 1) return c.tones[2];
            if (flank && y == 1 && from == 2) return c.edge[5]; // a rivet
            return c.tones[clamp(3 + (back ? (Math.abs(x - w / 2) <= w / 5 ? 1 : 0) : y < h / 3 ? 1 : 0) + (noise < 0.08 ? -1 : 0))];
        }
        // Metal: a bright rim with a dark line inside it, rivets in the corners and a sheen across.
        if (edge) return c.edge[clamp(y == 0 ? 5 : my == 0 ? 2 : 4)];
        if (w > 4 && h > 4) {
            if (mx == 1 && (y == 1 || my == 1)) return c.edge[5];
            if (y == 1) return c.tones[1];
            if (style == Style.GOLD && my == 1) return c.tones[(x & 1) == 0 ? 5 : 1];
        }
        int sheen = Math.floorMod(x + y + seed * 3, Math.max(7, w));
        int tone = 3 + (sheen < 2 ? 1 : sheen == 3 && style == Style.GEM ? 2 : 0) - (my <= h / 4 ? 1 : 0);
        return c.tones[clamp(tone + (noise < 0.06 ? -1 : 0))];
    }

    private static int clamp(int tone) { return Math.max(0, Math.min(TONES - 1, tone)); }
}

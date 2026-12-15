package dev.primordia.core.look;

/**
 * Paints the fur body kit straight into the atlas, in body space, following the style guide: five greys only,
 * light tops and upper bands, shadow lower bands, accent belly (countershading is always on), sparse fur tufts
 * (a light pixel over a darker one, one per 4 px cell at most, never per-pixel noise), then the genome's
 * pattern, which only turns base pixels into another channel so the shading survives. Patterns run along the
 * whole body from the tail tip, so a stripe crosses from torso into tail without restarting.
 */
final class BodyPainter {
    private BodyPainter() {}

    private static final int BASE = 0, ACCENT = 1, DETAIL = 2;

    /**
     * Paints one piece's box-UV block (or its coat block).
     *
     * @return whether any glow pixels were painted for it
     */
    static boolean paint(Img atlas, Img glow, CreatureLook.Piece p, int[][] ramps, String pattern, long seed, int total, boolean coat) {
        int w = p.w(), h = p.h(), d = p.d();
        int u = coat ? p.coatU() : p.u(), v = coat ? p.coatV() : p.v();
        boolean lit = false;
        // face index, x0, y0, width, height (same block layout as Skin.box)
        int[][] faces = {
                {0, u + d + w, v + d, d, h}, {1, u, v + d, d, h}, {2, u + d + w, v, w, d},
                {3, u + d, v, w, d}, {4, u + 2 * d + w, v + d, w, h}, {5, u + d, v + d, w, h}};
        for (int[] f : faces) {
            int face = f[0];
            for (int y = 0; y < f[4]; y++) {
                for (int x = 0; x < f[3]; x++) {
                    Texel t = texel(p, face, x, y);
                    int px = f[1] + x, py = f[2] + y;
                    if (coat) {
                        int c = coatPixel(p, face, x, y, f[3], f[4], t, ramps, seed);
                        if (c != 0) atlas.set(px, py, c);
                        continue;
                    }
                    int grey = grey(p, face, x, y, f[3], f[4]);
                    int channel = belly(p, face, y, f[4]) ? ACCENT : BASE;
                    if (channel == BASE) channel = pattern(pattern, t, p, seed, total, channel);
                    grey = tuft(p, face, x, y, f[3], f[4], grey, seed);
                    atlas.set(px, py, 0xFF000000 | ramps[channel][grey]);
                    if (pattern.equals("glow_spots")) {
                        int a = glowSpot(t, p, face, seed, total);
                        if (a > 0) {
                            int c = Ramp.glow(rgbOf(ramps, DETAIL));
                            int r = ((c >> 16) & 255) * a / 255, g = ((c >> 8) & 255) * a / 255, b = (c & 255) * a / 255;
                            glow.set(px, py, 0xFF000000 | (r << 16) | (g << 8) | b);
                            lit = true;
                        }
                    }
                }
            }
        }
        return lit;
    }

    private static int rgbOf(int[][] ramps, int ch) { return ramps[ch][Ramp.MID]; }

    /** Where a texel sits on the body: px from the tail tip, px around from the top midline, height -1..1. */
    record Texel(double along, double around, double height) {}

    static Texel texel(CreatureLook.Piece p, int face, int x, int y) {
        int w = p.w(), h = p.h(), d = p.d();
        double cx = Math.abs(x + 0.5 - w / 2.0);
        return switch (face) {
            case 1 -> new Texel(p.along0() + x + 0.5, w / 2.0 + y + 0.5, 1 - 2 * (y + 0.5) / h);
            case 0 -> new Texel(p.along0() + d - x - 0.5, w / 2.0 + y + 0.5, 1 - 2 * (y + 0.5) / h);
            case 3 -> new Texel(p.along0() + y + 0.5, cx, 1);
            case 2 -> new Texel(p.along0() + d - y - 0.5, w / 2.0 + h + cx, -1);
            case 5 -> new Texel(p.along0() + d, cx + y, 1 - 2 * (y + 0.5) / h);
            default -> new Texel(p.along0(), cx + y, 1 - 2 * (y + 0.5) / h);
        };
    }

    static int band(int rows) { return Math.max(1, (int) Math.round(rows * 0.25)); }

    /** Light top faces and upper bands, mid sides, shadow lower bands and undersides; a brow highlight on the head. */
    static int grey(CreatureLook.Piece p, int face, int x, int y, int fw, int fh) {
        if (face == 3) {
            if (p.kind() == CreatureLook.Kind.HEAD && y == fh - 1) return Ramp.HIGHLIGHT;
            return Ramp.LIGHT;
        }
        if (face == 2) return Ramp.SHADOW;
        if (y < band(fh)) return Ramp.LIGHT;
        if (y >= fh - band(fh)) return Ramp.SHADOW;
        return Ramp.MID;
    }

    /** Countershading: the underside and the lowest band of the sides take the accent colour. */
    static boolean belly(CreatureLook.Piece p, int face, int y, int fh) {
        if (face == 2) return true;
        if (face == 3) return false;
        if (p.kind() == CreatureLook.Kind.TAIL3 && face != 5) return y >= fh / 2; // a lighter tail tip
        return y >= fh - Math.max(1, (int) Math.round(fh * 0.3));
    }

    /** A fur tuft: in some 4 px cells of the body's upper half, a 2 px stroke one step lighter (fur sheen). */
    static int tuft(CreatureLook.Piece p, int face, int x, int y, int fw, int fh, int grey, long seed) {
        if (face == 2 || fw < 4 || fh < 4 || p.kind() == CreatureLook.Kind.HEAD) return grey;
        if (face != 3 && y >= fh / 2) return grey;
        int cx = x / 4, cy = y / 4;
        long key = p.kind().ordinal() * 8L + face;
        if (Quirks.hash(seed, key, cx, cy) > 0.3) return grey;
        int tx = cx * 4 + (int) (Quirks.hash(seed, key, cx, cy * 31 + 7) * 3);
        int ty = cy * 4 + (int) (Quirks.hash(seed, key, cx * 17 + 3, cy) * 2);
        if (x == tx && (y == ty || y == ty + 1)) return Math.max(Ramp.LIGHT, grey - 1);
        return grey;
    }

    /** The coat: clear except clumps of fur and a fringe hanging along its lower edge. */
    static int coatPixel(CreatureLook.Piece p, int face, int x, int y, int fw, int fh, Texel t, int[][] ramps, long seed) {
        if (face == 2) return 0;
        int ch = belly(p, face, y, fh) ? ACCENT : BASE;
        boolean side = face != 3;
        if (side && y == fh - 1 && x % 2 == 0) return 0xFF000000 | ramps[ch][Ramp.SHADOW];  // fringe
        int cx = x / 3, cy = y / 3;
        long key = 100 + p.kind().ordinal() * 8L + face;
        if (side && y > fh * 0.6 && y < fh - 1) return 0;
        if (Quirks.hash(seed, key, cx, cy) > 0.3) return 0;
        int ox = cx * 3 + (int) (Quirks.hash(seed, key, cx, cy + 9) * 2), oy = cy * 3;
        int g = grey(p, face, x, y, fw, fh);
        if (x == ox && y == oy) return 0xFF000000 | ramps[ch][Math.max(0, g - 1)];
        if ((x == ox + 1 && y == oy) || (x == ox && y == oy + 1)) return 0xFF000000 | ramps[ch][g];
        return 0;
    }

    static int pattern(String pattern, Texel t, CreatureLook.Piece p, long seed, int total, int channel) {
        double off = Quirks.hash(seed, 1, 2, 3) * 4;
        switch (pattern) {
            case "stripes" -> {
                int n = Math.max(4, Math.min(9, (int) Math.round(total / 6.0)));
                double period = (double) total / n;
                if (t.height() > -0.35 && ((t.along() + off) % period) < 2.5) return DETAIL;
            }
            case "spots" -> {
                double cell = 6;
                int ca = (int) Math.floor(t.along() / cell), cr = (int) Math.floor(t.around() / cell);
                double size = t.around() < p.w() / 2.0 ? 3 : 2;
                double sa = ca * cell + 1 + Quirks.hash(seed, 7, ca, cr) * (cell - size - 1);
                double sr = cr * cell + 1 + Quirks.hash(seed, 8, ca, cr) * (cell - size - 1);
                if (t.along() >= sa && t.along() < sa + size && t.around() >= sr && t.around() < sr + size) return DETAIL;
            }
            case "saddle" -> {
                double mid = total * 0.55, half = total * 0.18;
                double edge = p.w() * 0.55 + (Quirks.hash(seed, 9, (long) Math.floor(t.along()), 0) < 0.5 ? 0 : 1);
                if (Math.abs(t.along() - mid) < half && t.around() < edge) return DETAIL;
            }
            case "ridge" -> {
                if (t.around() < 1) return DETAIL;
            }
            case "mottled" -> {
                int ca = (int) Math.floor(t.along() / 3), cr = (int) Math.floor(t.around() / 3);
                if (Quirks.hash(seed, 10, ca, cr) > 0.62) return ACCENT;
            }
            case "banded_tail" -> {
                boolean tail = p.kind() == CreatureLook.Kind.TAIL1 || p.kind() == CreatureLook.Kind.TAIL2 || p.kind() == CreatureLook.Kind.TAIL3;
                if (tail && ((int) Math.floor(t.along()) % 5) < 2) return DETAIL;
            }
            default -> { }
        }
        return channel;
    }

    /** Glow spots: 2x2 dots along the flanks with a faint ring, 3 to 12 per side. */
    static int glowSpot(Texel t, CreatureLook.Piece p, int face, long seed, int total) {
        if (face != 0 && face != 1) return 0;
        if (t.height() < -0.2 || t.height() > 0.5) return 0;
        int n = 3 + (int) (Quirks.hash(seed, 11, 0, 0) * 6);
        double period = (double) total / n;
        double phase = (t.along() + Quirks.hash(seed, 12, 0, 0) * period) % period;
        double row = Math.abs(t.height() - 0.15) * p.h() / 2;
        if (phase < 2 && row < 1) return 255;
        if (phase < 3 && row < 1.5) return 60;
        return 0;
    }
}

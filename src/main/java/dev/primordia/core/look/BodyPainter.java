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
    static boolean paint(Img atlas, Img glow, CreatureLook.Piece p, int[][] ramps, String pattern, long seed, int total, boolean coat,
                         java.util.List<int[]> eyes) {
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
                    int marking = faceMarking(p, face, x, y, f[3], f[4]);
                    int channel = marking >= 0 ? marking : belly(p, face, x, y, f[4]) ? ACCENT : BASE;
                    if (channel == BASE) channel = pattern(pattern, t, p, seed, total, channel);
                    grey = fur(p, face, x, y, f[3], f[4], grey, seed);
                    if (face == 5 && !eyes.isEmpty()) {
                        int[] m = eyeMarking(eyes, x, y);
                        if (m != null) { channel = m[0]; grey = m[1]; }
                    }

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

    /**
     * Light top faces and upper bands, mid sides, shadow lower bands and undersides, plus ambient occlusion
     * where masses meet: the neck sits in the head's shadow, the chest's front is under the chin, and the
     * head's underside is a cavity. The head's front face gets a 1 px brow highlight along its top.
     */
    static int grey(CreatureLook.Piece p, int face, int x, int y, int fw, int fh) {
        CreatureLook.Kind k = p.kind();
        int g;
        if (face == 3) g = Ramp.LIGHT;
        else if (face == 2) g = Ramp.SHADOW;
        else if (y < band(fh)) g = Ramp.LIGHT;
        else if (y >= fh - band(fh)) g = Ramp.SHADOW;
        else g = Ramp.MID;
        if (k == CreatureLook.Kind.HEAD && face == 5 && y == 0) g = Ramp.HIGHLIGHT;
        // Rim light: the top row of every side catches the sky, which rounds the shoulder of each mass.
        if ((face == 0 || face == 1) && y == 0 && fh >= 4) g = Ramp.HIGHLIGHT;
        if (k == CreatureLook.Kind.NECK) g = Math.min(Ramp.DEEP, g + 1);
        if (k == CreatureLook.Kind.CHEST && face == 5) g = Math.min(Ramp.DEEP, g + 1);
        if (k == CreatureLook.Kind.HEAD && face == 2) g = Ramp.DEEP;
        return g;
    }

    /** Countershading: the underside and the lowest band of the sides take the accent colour. */
    static boolean belly(CreatureLook.Piece p, int face, int y, int fh) {
        return belly(p, face, 1, y, fh);
    }

    /** The belly's top edge, in rows from the top of a side face; it zig-zags by 1 px so it reads as fur. */
    static int bellyEdge(CreatureLook.Piece p, int face, int x, int fh) {
        if (p.kind() == CreatureLook.Kind.TAIL3 && face != 5) return fh / 2; // a lighter tail tip
        int edge = fh - Math.max(1, (int) Math.round(fh * 0.3));
        return fh >= 6 && Math.floorMod(x, 4) == 1 ? edge - 1 : edge;
    }

    static boolean belly(CreatureLook.Piece p, int face, int x, int y, int fh) {
        if (face == 2) return true;
        if (face == 3) return false;
        return y >= bellyEdge(p, face, x, fh);
    }

    /**
     * The face mask on the head's front: a light muzzle patch over the lower half whose edge steps up 1 px at the
     * cheeks. Returns -1 where the face keeps its body channel.
     */
    static int faceMarking(CreatureLook.Piece p, int face, int x, int y, int fw, int fh) {
        if (p.kind() != CreatureLook.Kind.HEAD || face != 5) return -1;
        double cx = Math.abs(x + 0.5 - fw / 2.0);
        int edge = (int) Math.round(fh * 0.55) - (cx > fw * 0.3 ? 1 : 0);
        if (y >= edge) return ACCENT;
        return -1;
    }

    /**
     * Face markings around each eye on the head's front: a 1 px dark socket ring (the eye sits in a hollow and
     * pops), and a 2x1 light brow spot over the inner half of each eye that gives the face its expression.
     * Returns {channel, grey} or null.
     */
    static int[] eyeMarking(java.util.List<int[]> eyes, int x, int y) {
        for (int[] e : eyes) {
            int c0 = e[0], r0 = e[1], w = e[2], h = e[3];
            boolean inside = x >= c0 && x < c0 + w && y >= r0 && y < r0 + h;
            if (inside) return null;
            if (e.length > 5 && e[5] == 1) continue; // painted-on eyes: a socket ring would read as glasses
            boolean ring = x >= c0 - 1 && x <= c0 + w && y >= r0 - 1 && y <= r0 + h;
            boolean corner = (x == c0 - 1 || x == c0 + w) && (y == r0 - 1 || y == r0 + h);
            if (ring && !corner && y > r0 - 1) return new int[]{BASE, Ramp.SHADOW};
            if (y == r0 - 2) {
                // The brow spot sits over the half of the eye nearer the nose (column 0 is the creature's right).
                int lo = e[4] > 0 ? c0 + 2 : e[4] < 0 ? c0 : c0 + 1;
                if (x >= lo && x <= lo + 1) return new int[]{ACCENT, Ramp.LIGHT};
            }
        }
        return null;
    }

    /**
     * Directional fur: staggered clumps whose strands slant down and back toward the tail, each a 2 px stroke one
     * step lighter with a darker pixel tucked under it. On the back the strands run tailward from the midline.
     * The top row of the sides catches a rim of highlight at each clump. Regular spacing with a seeded skip,
     * never per-pixel noise.
     */
    static int fur(CreatureLook.Piece p, int face, int x, int y, int fw, int fh, int grey, long seed) {
        if (face == 2 || face == 4 || face == 5 || fw < 3 || fh < 3) return grey;
        if (face != 3 && y >= fh / 2) return grey; // strands on the back and upper flanks only; the belly stays clean
        int a, r;
        if (face == 1) { a = x; r = y; }
        else if (face == 0) { a = fw - 1 - x; r = y; }
        else { a = y; r = (int) Math.abs(x + 0.5 - fw / 2.0); } // top: along the body, out from the midline
        int row = r / 4, offset = (row % 2) * 3;
        int cell = Math.floorDiv(a + offset, 5), da = Math.floorMod(a + offset, 5), dr = r % 4;
        long key = p.kind().ordinal() * 8L + face;
        if (Quirks.hash(seed, key, cell, row) < 0.25) return grey; // a few gaps so the grid doesn't show
        boolean side = face != 3;
        if (dr == 0 && da == 3) return side && r == 0 ? Ramp.HIGHLIGHT : Math.max(Ramp.LIGHT, grey - 1);
        if (dr == 1 && da == 2) return Math.max(Ramp.LIGHT, grey - 1);
        if (dr == 2 && da == 1) return Math.max(Ramp.LIGHT, grey - 1);
        if (dr == 3 && da == 1 && grey >= Ramp.MID) return Math.min(Ramp.SHADOW, grey + 1); // the clump's tucked edge
        return grey;
    }

    /**
     * The coat: a ruff on the chest. Clear except a jagged fringe hanging along the lower edge of the sides and
     * front (tips every third pixel) and a few clumps near the front of the sides, in the belly colour.
     */
    static int coatPixel(CreatureLook.Piece p, int face, int x, int y, int fw, int fh, Texel t, int[][] ramps, long seed) {
        if (face == 2 || face == 3 || face == 4) return 0;
        int a = face == 1 ? x : face == 0 ? fw - 1 - x : x;
        int ch = belly(p, face, y, fh) ? ACCENT : BASE;
        if (y == fh - 1 && a % 3 == 0) return 0xFF000000 | ramps[ch][Ramp.SHADOW];
        if (y == fh - 2 && a % 3 != 2) return 0xFF000000 | ramps[ch][Ramp.MID];
        boolean front = face == 5 || a >= fw - 3;
        if (front && y >= 1 && y < fh - 2 && (a + y) % 4 == 0 && y % 3 == 1) return 0xFF000000 | ramps[ch][Ramp.LIGHT];
        return 0;
    }

    static int pattern(String pattern, Texel t, CreatureLook.Piece p, long seed, int total, int channel) {
        double off = Quirks.hash(seed, 1, 2, 3) * 4;
        switch (pattern) {
            case "stripes" -> {
                int n = Math.max(4, Math.min(9, (int) Math.round(total / 6.0)));
                double period = (double) total / n;
                // 3 px on the back, 2 px down the flanks, gone on the belly: clean stepped edges.
                double width = t.height() > 0.3 ? 3 : 2;
                if (t.height() > -0.35 && ((t.along() + off) % period) < width) return DETAIL;
            }
            case "spots" -> {
                double cell = 6;
                int ca = (int) Math.floor(t.along() / cell), cr = (int) Math.floor(t.around() / cell);
                double size = t.around() < p.w() / 2.0 ? 3 : 2;
                double sa = ca * cell + 1 + Quirks.hash(seed, 7, ca, cr) * (cell - size - 1);
                double sr = cr * cell + 1 + Quirks.hash(seed, 8, ca, cr) * (cell - size - 1);
                double ia = Math.floor(t.along() - sa), ir = Math.floor(t.around() - sr);
                boolean corner = size == 3 && (ia == 0 || ia == 2) && (ir == 0 || ir == 2);
                if (ia >= 0 && ia < size && ir >= 0 && ir < size && !corner) return DETAIL;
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

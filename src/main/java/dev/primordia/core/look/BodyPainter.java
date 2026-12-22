package dev.primordia.core.look;

/**
 * Paints the body boxes straight into the atlas, in body space. The game already lights each face by its
 * direction, so the paint does not add a light and dark band to every box. Instead each side runs from light to
 * shadow in even half steps, the neck and the head's underside sit in shadow, and the texture goes on the
 * material: the creature's {@link Hide} (scales, fur, smooth skin or plates), always half a step up or down so it
 * stays quiet at a distance. The belly takes the accent colour with a broken edge, a darker line runs down the
 * spine, and the genome's pattern turns base pixels into another channel so the shading and hide survive under
 * it. Patterns run along the whole body from the tail tip, so a stripe crosses from torso into tail without
 * restarting.
 */
final class BodyPainter {
    private BodyPainter() {}

    private static final int BASE = 0, ACCENT = 1, DETAIL = 2;

    /**
     * Paints one piece's box-UV block (or its coat block).
     *
     * @return whether any glow pixels were painted for it
     */
    static boolean paint(Img atlas, Img glow, CreatureLook.Piece p, int[][] ramps, String pattern, Hide hide, long seed, int total,
                         boolean coat, java.util.List<int[]> eyes) {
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
                    double tone = light(p, face, x, y, f[3], f[4]);
                    int marking = faceMarking(p, face, x, y, f[3], f[4]);
                    boolean belly = marking < 0 && softBelly(p, face, x, y, f[4], t, pattern, seed);
                    int channel = marking >= 0 ? marking : belly ? ACCENT : BASE;
                    if (channel == BASE) channel = pattern(pattern, t, p, seed, total, channel);
                    if (marking < 0) tone += texture(hide, p, face, x, y, f[3], f[4], t, belly, seed);
                    if (face == 3 && t.around() < 1 && channel == BASE) tone += 0.5; // a darker line down the spine
                    if (channel == BASE && pattern.equals("gradient")) tone += cape(face, y, f[4]);
                    int rgb = Ramp.tone(ramps[channel], tone);
                    if (face == 5 && !eyes.isEmpty()) {
                        int[] m = eyeMarking(eyes, x, y);
                        if (m != null) rgb = ramps[m[0]][m[1]];
                    }

                    atlas.set(px, py, 0xFF000000 | rgb);
                    if (pattern.equals("glow_spots") || pattern.equals("veins")) {
                        int a = pattern.equals("veins") ? vein(t, p.kind() == CreatureLook.Kind.HEAD ? 5 : face, seed) : glowSpot(t, p, face, seed, total);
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

    /**
     * Form shading, in ramp steps (0 highlight to 4 deep): tops light, undersides in shadow, and each side an even
     * run of half steps from light at the top to shadow at the bottom, with no hard bands and no highlight row on
     * every box. The neck sits in the head's shadow, the chest's front is under the chin, and the head's underside
     * is a cavity. The head's front face keeps a brow highlight along its top.
     */
    static double light(CreatureLook.Piece p, int face, int x, int y, int fw, int fh) {
        CreatureLook.Kind k = p.kind();
        double g;
        if (face == 3) g = Ramp.LIGHT;
        else if (face == 2) g = Ramp.SHADOW;
        else g = Math.round((0.75 + 2.5 * (y + 0.5) / fh) * 2) / 2.0;
        if (k == CreatureLook.Kind.HEAD && face == 5 && y == 0) g = 0.5;
        if (k == CreatureLook.Kind.NECK) g += 0.5;
        if (k == CreatureLook.Kind.CHEST && face == 5) g += 0.5;
        if (k == CreatureLook.Kind.HEAD && face == 2) g = Ramp.DEEP;
        return g;
    }

    /**
     * The belly colour with a broken edge: the lowest third of each side, a checkered row at the boundary and a few
     * flecks of belly colour above it, so it reads as a soft change of coat and not a ruled line. The "belly"
     * pattern raises it to just under half the side.
     */
    static boolean softBelly(CreatureLook.Piece p, int face, int x, int y, int fh, Texel t, String pattern, long seed) {
        if (face == 2) return true;
        if (face == 3) return false;
        if (p.kind() == CreatureLook.Kind.TAIL3 && face != 5) return y >= fh / 2; // a lighter tail tip
        double share = pattern.equals("belly") ? 0.45 : 0.3;
        int edge = fh - Math.max(1, (int) Math.round(fh * share));
        if (y >= edge) return true;
        if (fh < 6) return false;
        int a = (int) Math.floor(t.along());
        if (y == edge - 1) return Math.floorMod(a, 2) == 0;
        if (y == edge - 2 || y == edge - 3) return Quirks.hash(seed, 31, a, y) < (y == edge - 2 ? 0.3 : 0.12);
        return false;
    }

    /** The "gradient" pattern: a darker cape over the back and the top of the flanks that fades out down the side. */
    static double cape(int face, int y, int fh) {
        if (face == 3) return 1.0;
        if (face == 0 || face == 1 || face == 4) {
            double down = (y + 0.5) / fh;
            return down < 0.25 ? 1.0 : down < 0.45 ? 0.5 : 0;
        }
        return 0;
    }

    /**
     * The hide's texture as a tone offset (half steps only), in body space so it runs across boxes without
     * restarting. Front and back faces stay clean, so the face and the ends of the boxes read clearly.
     */
    static double texture(Hide hide, CreatureLook.Piece p, int face, int x, int y, int fw, int fh, Texel t, boolean belly, long seed) {
        if (face == 4 || face == 5) return 0;
        int a = (int) Math.floor(t.along()), r = (int) Math.floor(t.around());
        boolean side = face == 0 || face == 1;
        if (belly) {
            return switch (hide) {
                case FUR -> 0;
                case SCALES, PLATES, FACETS -> Math.floorMod(a, 3) == 0 ? 0.5 : 0; // cross scutes
                case SMOOTH -> Math.floorMod(a, 5) == 0 && Quirks.hash(seed, 32, a, 0) < 0.6 ? 0.5 : 0; // skin folds
            };
        }
        if (face == 2) return 0;
        switch (hide) {
            case SCALES -> {
                return scales(a, r, seed);
            }
            case FUR -> {
                if (fw < 3 || fh < 3) return 0;
                int row = r / 3, cell = Math.floorDiv(a + (row % 2) * 2, 4), da = Math.floorMod(a + (row % 2) * 2, 4), dr = r % 3;
                if (Quirks.hash(seed, 34, cell, row) < 0.2) return 0; // a few gaps so the grid doesn't show
                // A strand slants down and back toward the tail: a light stroke over a darker tucked edge.
                if (dr == 0 && da == 2) return -0.5;
                if (dr == 1 && da == 1) return -0.5;
                if (dr == 2 && (da == 0 || da == 1)) return 0.5;
                return 0;
            }
            case SMOOTH -> {
                if (side && (x == 0 || x == fw - 1) && y % 3 != 0) return 0.5; // a crease where the boxes meet
                int cell = Math.floorDiv(a, 6), row = Math.floorDiv(r, 3);
                double h = Quirks.hash(seed, 35, cell, row);
                int da = Math.floorMod(a, 6), dr = Math.floorMod(r, 3);
                if (h < 0.3 && dr == 1 && da >= 1 && da <= 3) return 0.5; // a short wrinkle
                if (h > 0.8 && dr == 0 && da == 4) return -0.5; // a pale fleck
                return 0;
            }
            case FACETS -> {
                // Leaning panes, each lit or in shade as one, with a bright edge where two meet.
                int lean = a + r, cell = Math.floorDiv(lean, 5), row = Math.floorDiv(a - r, 6);
                if (Math.floorMod(lean, 5) == 0) return -1;
                double h = Quirks.hash(seed, 36, cell, row);
                return h < 0.35 ? -0.5 : h > 0.65 ? 0.5 : 0;
            }
            default -> { // plates on the back and upper flanks, scales below
                boolean upper = face == 3 || (side && y < fh * 0.4);
                if (!upper) return scales(a, r, seed);
                int row = Math.floorDiv(r, 3), ca = Math.floorMod(a + (row % 2) * 2, 5), dr = Math.floorMod(r, 3);
                if (ca == 0 || (dr == 2 && side)) return 0.5; // the seam between scutes
                if (ca == 1 && dr == 0) return -0.5; // the lit leading edge of each scute
                return 0;
            }
        }
    }

    /** Offset rows of 4 by 2 scales: a dark notch under each and a glint on some. */
    private static double scales(int a, int r, long seed) {
        int row = Math.floorDiv(r, 2), shift = Math.floorMod(row, 2) * 2;
        int cx = Math.floorMod(a + shift, 4), dr = Math.floorMod(r, 2);
        if (dr == 1 && (cx == 2 || cx == 3)) return 0.5;
        if (dr == 0 && cx == 0 && Quirks.hash(seed, 33, Math.floorDiv(a + shift, 4), row) < 0.45) return -0.5;
        return 0;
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
     * The coat: a ruff on the chest. Clear except a jagged fringe hanging along the lower edge of the sides and
     * front (tips every third pixel) and a few clumps near the front of the sides, in the belly colour.
     */
    static int coatPixel(CreatureLook.Piece p, int face, int x, int y, int fw, int fh, Texel t, int[][] ramps, long seed) {
        if (face == 2 || face == 3 || face == 4) return 0;
        int a = face == 1 ? x : face == 0 ? fw - 1 - x : x;
        int ch = face == 2 || y >= fh - Math.max(1, (int) Math.round(fh * 0.3)) ? ACCENT : BASE;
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
                // Tapered: 3 px on the back, 2 down the flank, 1 at the end. Each stripe ends at its own height and
                // leans back toward the tail as it runs down the side.
                int idx = (int) Math.floor((t.along() + off) / period);
                double reach = -0.45 + Quirks.hash(seed, 41, idx, 0) * 0.5;
                double width = t.height() > 0.3 ? 3 : t.height() > reach + 0.25 ? 2 : 1;
                double lean = t.height() < 0.2 ? 1 : 0;
                if (t.height() > reach && ((t.along() + off + lean) % period) < width) return DETAIL;
            }
            case "spots" -> {
                double cell = 6;
                int ca = (int) Math.floor(t.along() / cell), cr = (int) Math.floor(t.around() / cell);
                double size = t.around() < p.w() / 2.0 ? 3 : 2;
                double sa = ca * cell + 1 + Quirks.hash(seed, 7, ca, cr) * (cell - size - 1);
                double sr = cr * cell + 1 + Quirks.hash(seed, 8, ca, cr) * (cell - size - 1);
                double ia = Math.floor(t.along() - sa), ir = Math.floor(t.around() - sr);
                boolean corner = size == 3 && (ia == 0 || ia == 2) && (ir == 0 || ir == 2);
                // Rosettes on the back (a ring with the hide showing through), plain dots on the flank, and gaps
                // so the grid doesn't show.
                boolean ring = size == 3 && ia == 1 && ir == 1 && Quirks.hash(seed, 42, ca, cr) < 0.6;
                if (Quirks.hash(seed, 43, ca, cr) < 0.25) return channel;
                if (ia >= 0 && ia < size && ir >= 0 && ir < size && !corner && !ring) return DETAIL;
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
            case "veins" -> {
                if (vein(t, p.kind() == CreatureLook.Kind.HEAD ? 5 : 0, seed) > 200) return DETAIL;
            }
            case "banded_tail" -> {
                boolean tail = p.kind() == CreatureLook.Kind.TAIL1 || p.kind() == CreatureLook.Kind.TAIL2 || p.kind() == CreatureLook.Kind.TAIL3;
                if (tail && ((int) Math.floor(t.along()) % 5) < 2) return DETAIL;
            }
            default -> { }
        }
        return channel;
    }

    /** Veins: two lines that wander the length of each flank, with short forks off them. Only creatures of other stars have them. */
    static int vein(Texel t, int face, long seed) {
        if (face == 2 || face == 4 || face == 5) return 0;
        double a = Math.floor(t.along()), r = Math.floor(t.around());
        for (int k = 0; k < 2; k++) {
            double line = Math.floor(4 + 7 * k + 1.6 * Math.sin(a * 0.55 + 6.28 * Quirks.hash(seed, 37, k, 0)));
            if (r == line) return 255;
            int fork = Math.floorDiv((int) a, 5), at = Math.floorMod((int) a, 5);
            double out = Quirks.hash(seed, 38, fork, k) < 0.5 ? line - r : r - line;
            if (at == 2 && out > 0 && out <= 2) return 160;
        }
        return 0;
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

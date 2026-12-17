package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;

/**
 * A ship's model (Sky's pick, 17 Dec: option B, a white hull with trim in your species colour, drawn the way a
 * Cobblemon model sits next to vanilla). Boxes in pixels, 16 to a block, each face given its own place on the hull's
 * texture ({@code textures/entity/ship/<hull>.png}, painted by {@code tools/ship-preview/paint.py} from
 * {@link #faces}). Trim faces are painted grey and tinted with the owner's species colour when drawn.
 *
 * <p>Rig space as the vehicles': +z forward, +y up, x to the right, the origin on the ground under the middle.
 */
public final class ShipMesh {
    private ShipMesh() {}

    /** What a box is made of: how it is painted, and whether it is tinted or lit. */
    public enum Mat {
        /** White plates with seams and rivets. */ HULL,
        /** Grey trim, tinted with the species colour. */ TRIM,
        /** Dark ribbed engine casing and legs. */ ENGINE,
        /** The canopy. */ GLASS,
        /** Engine ports, drawn full bright. */ GLOW,
        /** The Star Core, drawn full bright. */ CORE;

        public boolean lit() { return this == GLOW || this == CORE; }
    }

    /** A box, in pixels. */
    public record Box(float x0, float y0, float z0, float x1, float y1, float z1, Mat mat) {}

    /**
     * One face of a box: its four corners in pixels, in texture order (top-left, top-right, bottom-right,
     * bottom-left), its size in texels and where it sits on the texture.
     */
    public record Face(Box box, char side, float[][] corners, int w, int h, int u, int v) {}

    /** The texture is this wide; its height is {@link #atlasHeight}. */
    public static final int ATLAS_W = 256;

    /** Half length, half width (wing tip to wing tip) and the height of the seats, in blocks. */
    public record Frame(double hl, double hw, double deck) {}

    public static Frame frame(Hull h) {
        return switch (h) {
            case DART -> new Frame(1.4, 1.25, 0.85);
            case HAULER -> new Frame(1.8, 1.4, 0.9);
            case ARK -> new Frame(2.0, 1.55, 0.9);
        };
    }

    /** Where a seat is, in blocks of rig space: the pilot under the canopy, then pairs behind. */
    public static double[] seat(Hull h, int seat) {
        Frame f = frame(h);
        double pilotZ = switch (h) {
            case DART -> 0.35;
            case HAULER -> 0.75;
            case ARK -> 0.95;
        };
        if (seat == 0) return new double[]{0, f.deck(), pilotZ};
        int row = (seat + 1) / 2;
        return new double[]{seat % 2 == 1 ? -0.3 : 0.3, f.deck(), pilotZ - row * 0.8};
    }

    // ---- the models -----------------------------------------------------------------------------------------

    public static List<Box> boxes(Hull h) {
        List<Box> b = new ArrayList<>();
        switch (h) {
            case DART -> dart(b);
            case HAULER -> hauler(b);
            case ARK -> ark(b);
        }
        return b;
    }

    static void box(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        out.add(new Box(x0, y0 + 1, z0, x1, y1 + 1, z1, m)); // +1: the feet stand on the ground
    }

    /** Both sides: a box given for the right (+x), mirrored to the left. */
    static void pair(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        box(out, x0, y0, z0, x1, y1, z1, m);
        box(out, -x1, y0, z0, -x0, y1, z1, m);
    }

    static void dart(List<Box> b) {
        // Fuselage, stepped down to a rounded nose.
        box(b, -7, 4, -16, 7, 13, 12, Mat.HULL);
        box(b, -6, 5, 12, 6, 12, 17, Mat.HULL);
        box(b, -5, 6, 17, 5, 11, 21, Mat.HULL);
        box(b, -3, 7, 21, 3, 10, 23, Mat.TRIM);
        box(b, -5, 2, -12, 5, 4, 14, Mat.TRIM);
        pair(b, 7, 8, -14, 7.05f, 10, 11, Mat.TRIM); // side stripes
        // Canopy on a trim frame.
        box(b, -5, 13, 0, 5, 15, 12, Mat.TRIM);
        box(b, -4, 15, 1, 4, 19, 10, Mat.GLASS);
        box(b, -3, 15, 10, 3, 17, 12, Mat.GLASS);
        // The Star Core on the back deck.
        box(b, -4, 13, -12, 4, 15, -2, Mat.TRIM);
        box(b, -2, 15, -9, 2, 19, -5, Mat.CORE);
        // Swept wings with upturned tips, engines under them, three legs.
        pair(b, 7, 7, -12, 15, 9, 2, Mat.HULL);
        pair(b, 15, 7, -13, 20, 9, -4, Mat.TRIM);
        pair(b, 18, 9, -13, 20, 14, -8, Mat.TRIM);
        pair(b, 6, 4, -20, 12, 10, -6, Mat.ENGINE);
        pair(b, 7, 5, -21, 11, 9, -20, Mat.GLOW);
        pair(b, 4, 0, -10, 6, 4, -8, Mat.ENGINE);
        pair(b, 4, -1, -11, 7, 0, -7, Mat.ENGINE);
        box(b, -1, 0, 8, 1, 2, 10, Mat.ENGINE);
        box(b, -2, -1, 7, 2, 0, 11, Mat.ENGINE);
        // Tail fin.
        box(b, -1, 13, -16, 1, 21, -10, Mat.TRIM);
        box(b, -1, 21, -16, 1, 23, -13, Mat.TRIM);
    }

    static void hauler(List<Box> b) {
        // A longer, deeper body with a cargo bay behind the cab.
        box(b, -8, 4, -24, 8, 15, 10, Mat.HULL);
        box(b, -7, 5, 10, 7, 13, 16, Mat.HULL);
        box(b, -6, 6, 16, 6, 12, 21, Mat.HULL);
        box(b, -4, 7, 21, 4, 11, 23, Mat.TRIM);
        box(b, -6, 2, -20, 6, 4, 14, Mat.TRIM);
        pair(b, 8, 9, -22, 8.05f, 11, 9, Mat.TRIM);
        box(b, -6, 15, 4, 6, 17, 14, Mat.TRIM);
        box(b, -5, 17, 5, 5, 21, 12, Mat.GLASS);
        box(b, -4, 17, 12, 4, 19, 14, Mat.GLASS);
        // The bay: a raised hold with doors.
        box(b, -7, 15, -22, 7, 22, 0, Mat.HULL);
        pair(b, 7, 16, -20, 7.05f, 21, -2, Mat.TRIM);
        box(b, -5, 22, -18, 5, 23, -4, Mat.TRIM);
        box(b, -2, 23, -14, 2, 27, -10, Mat.CORE);
        // Short wings, big engines, four legs.
        pair(b, 8, 8, -16, 14, 10, -2, Mat.HULL);
        pair(b, 14, 8, -17, 18, 10, -8, Mat.TRIM);
        pair(b, 4, 4, -30, 11, 11, -24, Mat.ENGINE);
        pair(b, 5, 5, -31, 10, 10, -30, Mat.GLOW);
        pair(b, 5, 0, -18, 7, 4, -16, Mat.ENGINE);
        pair(b, 5, -1, -19, 8, 0, -15, Mat.ENGINE);
        pair(b, 5, 0, 6, 7, 4, 8, Mat.ENGINE);
        pair(b, 5, -1, 5, 8, 0, 9, Mat.ENGINE);
    }

    static void ark(List<Box> b) {
        // The widest body: a long cabin with two canopies.
        box(b, -9, 4, -26, 9, 14, 14, Mat.HULL);
        box(b, -8, 5, 14, 8, 13, 20, Mat.HULL);
        box(b, -6, 6, 20, 6, 12, 25, Mat.HULL);
        box(b, -4, 7, 25, 4, 11, 27, Mat.TRIM);
        box(b, -7, 2, -22, 7, 4, 18, Mat.TRIM);
        pair(b, 9, 8, -24, 9.05f, 10, 13, Mat.TRIM);
        box(b, -6, 14, 6, 6, 16, 18, Mat.TRIM);
        box(b, -5, 16, 7, 5, 20, 16, Mat.GLASS);
        box(b, -4, 16, 16, 4, 18, 18, Mat.GLASS);
        box(b, -7, 14, -16, 7, 16, 4, Mat.TRIM);
        box(b, -6, 16, -15, 6, 20, 3, Mat.GLASS);
        box(b, -4, 14, -24, 4, 16, -18, Mat.TRIM);
        box(b, -2, 16, -23, 2, 20, -19, Mat.CORE);
        // Long swept wings, four engines, a twin tail, four legs.
        pair(b, 9, 7, -18, 18, 9, 0, Mat.HULL);
        pair(b, 18, 7, -19, 24, 9, -8, Mat.TRIM);
        pair(b, 22, 9, -19, 24, 14, -13, Mat.TRIM);
        pair(b, 5, 4, -32, 10, 10, -26, Mat.ENGINE);
        pair(b, 6, 5, -33, 9, 9, -32, Mat.GLOW);
        pair(b, 13, 4, -24, 17, 8, -16, Mat.ENGINE);
        pair(b, 14, 5, -25, 16, 7, -24, Mat.GLOW);
        pair(b, 6, 14, -26, 8, 21, -20, Mat.TRIM);
        pair(b, 5, 0, -18, 7, 4, -16, Mat.ENGINE);
        pair(b, 5, -1, -19, 8, 0, -15, Mat.ENGINE);
        pair(b, 5, 0, 10, 7, 4, 12, Mat.ENGINE);
        pair(b, 5, -1, 9, 8, 0, 13, Mat.ENGINE);
    }

    // ---- faces and the texture layout ------------------------------------------------------------------------

    /**
     * Every face of every box, with its place on the texture. Faces are laid out in rows across {@link #ATLAS_W}
     * texels, in box order, so the painter and the renderer always agree. Faces a texel thin or less still get a
     * texel. Tiny faces (stripes' edges) take one texel each.
     */
    public static List<Face> faces(Hull h) {
        List<Face> out = new ArrayList<>();
        int u = 0, v = 0, row = 0;
        for (Box b : boxes(h)) {
            float x0 = b.x0(), y0 = b.y0(), z0 = b.z0(), x1 = b.x1(), y1 = b.y1(), z1 = b.z1();
            float W = x1 - x0, H = y1 - y0, L = z1 - z0;
            Object[][] sides = {
                    {'u', new float[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, W, L},
                    {'d', new float[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, W, L},
                    {'s', new float[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}}, W, H},
                    {'n', new float[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}}, W, H},
                    {'e', new float[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}}, L, H},
                    {'w', new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}}, L, H}};
            for (Object[] s : sides) {
                int w = Math.max(1, Math.round((Float) s[2])), hh = Math.max(1, Math.round((Float) s[3]));
                if (u + w > ATLAS_W) {
                    u = 0;
                    v += row;
                    row = 0;
                }
                out.add(new Face(b, (Character) s[0], (float[][]) s[1], w, hh, u, v));
                u += w;
                row = Math.max(row, hh);
            }
        }
        return out;
    }

    /** The texture's height: the laid-out faces, rounded up to a power of two. */
    public static int atlasHeight(Hull h) {
        int bottom = 0;
        for (Face f : faces(h)) bottom = Math.max(bottom, f.v() + f.h());
        return Integer.highestOneBit(Math.max(1, bottom - 1)) << 1;
    }
}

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
        return layout(boxes(h));
    }

    static List<Face> layout(List<Box> boxes) {
        List<Face> out = new ArrayList<>();
        int u = 0, v = 0, row = 0;
        for (Box b : boxes) {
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

    // ---- parts ------------------------------------------------------------------------------------------------

    /**
     * Where parts sit on a hull, in pixels: the nose's tip and its top, the tail, and half the body's width. Parts
     * are drawn in their own shapes around these, so one painted texture ({@code parts.png}) serves every hull.
     */
    public record Anchor(float nose, float noseTop, float tail, float half) {}

    public static Anchor anchor(Hull h) {
        return switch (h) {
            case DART -> new Anchor(21, 11, -16, 7);
            case HAULER -> new Anchor(21, 12, -24, 8);
            case ARK -> new Anchor(25, 12, -26, 9);
        };
    }

    /** What a part's boxes are measured from. */
    enum From { TAIL, NOSE, NOSE_TOP, SIDES, BELLY }

    static From from(ShipPart p) {
        return switch (p) {
            case SPRINT_DRIVE, FAR_DRIVE, DEEP_DRIVE, WORMHOLE_KEY -> From.TAIL;
            case FUEL_SCOOP, BEAM -> From.NOSE;
            case FLOODLIGHT -> From.NOSE_TOP;
            case LONG_TANK, CABIN, PLATING, AFTERBURNER, PULSE_CANNON, SEEKER -> From.SIDES;
            case WARD_SHIELD -> From.NOSE_TOP;
            default -> From.BELLY;
        };
    }

    private static void raw(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        out.add(new Box(x0, y0, z0, x1, y1, z1, m));
    }

    private static void rawPair(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        raw(out, x0, y0, z0, x1, y1, z1, m);
        raw(out, -x1, y0, z0, -x0, y1, z1, m);
    }

    /**
     * A part's own boxes, measured from its anchor ({@link #from}): the tail's end, the nose's tip, the top of the
     * nose, the body's sides (x counted out from the side, both sides drawn) or the keel. The standard parts are
     * the hull itself and draw nothing.
     */
    public static List<Box> partShape(ShipPart p) {
        List<Box> b = new ArrayList<>();
        switch (p) {
            case SPRINT_DRIVE -> {
                raw(b, -3, 6, -6, 3, 11, 0, Mat.ENGINE);
                raw(b, -2, 7, -7, 2, 10, -6, Mat.GLOW);
            }
            case FAR_DRIVE -> {
                raw(b, -4, 5, -5, 4, 12, 0, Mat.ENGINE);
                raw(b, -5, 7, -3, 5, 10, -1, Mat.TRIM);
                raw(b, -3, 6, -6, 3, 11, -5, Mat.GLOW);
            }
            case DEEP_DRIVE -> {
                raw(b, -5, 4, -8, 5, 13, 0, Mat.ENGINE);
                raw(b, -6, 6, -3, 6, 11, -1, Mat.TRIM);
                raw(b, -6, 6, -7, 6, 11, -5, Mat.TRIM);
                raw(b, -4, 5, -9, 4, 12, -8, Mat.GLOW);
                raw(b, -1, 13, -5, 1, 15, -3, Mat.CORE);
            }
            case LONG_TANK -> {
                rawPair(b, 2, 3, -6, 5, 6, 6, Mat.TRIM);
                rawPair(b, 2.5f, 3.5f, 6, 4.5f, 5.5f, 8, Mat.ENGINE);
            }
            case DEEP_HOLD -> {
                raw(b, -6, 0, -10, 6, 2, 2, Mat.HULL);
                raw(b, -6.05f, 0.5f, -9, 6.05f, 1.5f, 1, Mat.TRIM);
            }
            case CABIN -> rawPair(b, 0, 9, -5, 1.5f, 12, 7, Mat.GLASS);
            case PLATING -> {
                rawPair(b, 0, 4, -12, 1, 8, 9, Mat.ENGINE);
                rawPair(b, 1, 5, -10, 1.05f, 7, 7, Mat.TRIM);
            }
            case AFTERBURNER -> {
                rawPair(b, 1, 10, -16, 4, 13, -7, Mat.ENGINE);
                rawPair(b, 1.5f, 10.5f, -17, 3.5f, 12.5f, -16, Mat.GLOW);
            }
            case FUEL_SCOOP -> {
                raw(b, -3, 2, -10, 3, 5, -2, Mat.ENGINE);
                raw(b, -2, 2.5f, -2, 2, 4.5f, -1.5f, Mat.GLOW);
            }
            case CARGO_MAGNET -> {
                raw(b, -3, 0.5f, 2.5f, 3, 2, 6.5f, Mat.ENGINE);
                raw(b, -2, 0, 3.5f, 2, 0.5f, 5.5f, Mat.GLOW);
            }
            case FLOODLIGHT -> {
                raw(b, -1.5f, 0, -6, 1.5f, 2, -3, Mat.ENGINE);
                raw(b, -1, 0.5f, -3, 1, 1.5f, -2.5f, Mat.GLOW);
            }
            case PULSE_CANNON -> {
                rawPair(b, 0, 6, -2, 2, 8, 10, Mat.ENGINE);
                rawPair(b, 0.5f, 6.5f, 10, 1.5f, 7.5f, 11, Mat.GLOW);
                rawPair(b, 0, 5.5f, 2, 2.5f, 8.5f, 4, Mat.TRIM);
            }
            case WARD_SHIELD -> {
                raw(b, -0.5f, 0, -12, 0.5f, 4, -4, Mat.TRIM);
                raw(b, -1, 3, -10, 1, 4.5f, -6, Mat.GLOW);
            }
            case SURVEY_SCANNER -> {
                raw(b, -2.5f, 0.5f, -4, 2.5f, 1.5f, 1, Mat.ENGINE);
                raw(b, -1.5f, 0, -3, 1.5f, 0.5f, 0, Mat.GLASS);
            }
            case WORMHOLE_KEY -> {
                raw(b, -5, 4, -7, 5, 6, -4, Mat.TRIM);
                raw(b, -5, 11, -7, 5, 13, -4, Mat.TRIM);
                rawPair(b, 3, 6, -7, 5, 11, -4, Mat.TRIM);
                raw(b, -3, 6, -6, 3, 11, -5, Mat.CORE);
                raw(b, -3, 6, -4, 3, 11, 0, Mat.ENGINE);
            }
            case BEAM -> {
                raw(b, -1.5f, 5, -6, 1.5f, 8, 1, Mat.ENGINE);
                raw(b, -1, 5.5f, 1, 1, 7.5f, 3, Mat.CORE);
            }
            case SEEKER -> {
                rawPair(b, 1, 1, -7, 3, 3, 1, Mat.HULL);
                rawPair(b, 1.5f, 1.5f, 1, 2.5f, 2.5f, 2, Mat.CORE);
            }
            case GROUND_BOMB -> {
                raw(b, -2, 0, -9, 2, 2, -5, Mat.ENGINE);
                raw(b, -1, -0.5f, -8, 1, 0, -6, Mat.CORE);
            }
            case LIFT_BEAM -> {
                raw(b, -3, 0.5f, -1.5f, 3, 1.5f, 2, Mat.TRIM);
                raw(b, -2, 0, -1, 2, 0.5f, 1.5f, Mat.GLOW);
            }
            default -> { }
        }
        return b;
    }

    /** Every part's faces on the parts texture, laid out once in part order so the painter and the renderer agree. */
    private static final java.util.Map<ShipPart, List<Face>> PART_FACES = new java.util.EnumMap<>(ShipPart.class);
    private static final int PARTS_H;

    static {
        List<Box> all = new ArrayList<>();
        java.util.Map<ShipPart, int[]> span = new java.util.EnumMap<>(ShipPart.class);
        for (ShipPart p : ShipPart.values()) {
            List<Box> shape = partShape(p);
            span.put(p, new int[]{all.size() * 6, (all.size() + shape.size()) * 6});
            all.addAll(shape);
        }
        List<Face> faces = layout(all);
        int bottom = 0;
        for (Face f : faces) bottom = Math.max(bottom, f.v() + f.h());
        PARTS_H = Integer.highestOneBit(Math.max(1, bottom - 1)) << 1;
        span.forEach((p, s) -> PART_FACES.put(p, List.copyOf(faces.subList(s[0], s[1]))));
    }

    /** The parts texture's height; its width is {@link #ATLAS_W}. */
    public static int partsHeight() {
        return PARTS_H;
    }

    /** A part's faces where its shape was measured, for the painter. */
    public static List<Face> partFaces(ShipPart p) {
        return PART_FACES.get(p);
    }

    /** The faces of a design's parts in place on its hull, with their places on the parts texture. */
    public static List<Face> partFaces(ShipDesign d) {
        Anchor a = anchor(d.hull());
        List<Face> out = new ArrayList<>();
        for (ShipPart p : d.parts()) {
            for (Face f : PART_FACES.get(p)) {
                Box b = f.box();
                float dx = 0, dy = 1, dz = 0; // +1: the feet stand on the ground
                switch (from(p)) {
                    case TAIL -> dz = a.tail();
                    case NOSE -> dz = a.nose();
                    case NOSE_TOP -> { dz = a.nose(); dy += a.noseTop(); }
                    case SIDES -> dx = Math.signum(b.x0() + b.x1()) * a.half();
                    case BELLY -> { }
                }
                float[][] c = new float[4][];
                for (int k = 0; k < 4; k++) c[k] = new float[]{f.corners()[k][0] + dx, f.corners()[k][1] + dy, f.corners()[k][2] + dz};
                out.add(new Face(new Box(b.x0() + dx, b.y0() + dy, b.z0() + dz, b.x1() + dx, b.y1() + dy, b.z1() + dz, b.mat()),
                        f.side(), c, f.w(), f.h(), f.u(), f.v()));
            }
        }
        return out;
    }

    /** Where a slot's marker sits on the hull in the Ship Editor, in blocks of rig space. */
    public static double[] slotPoint(Hull h, ShipPart.Slot slot, int mount) {
        Anchor a = anchor(h);
        return switch (slot) {
            case DRIVE -> new double[]{0, 10 / 16.0, (a.tail() - 2) / 16.0};
            case TANK -> new double[]{(a.half() + 4) / 16.0, 6 / 16.0, 0};
            case BAY -> new double[]{-(a.half() + 2) / 16.0, 11 / 16.0, -2 / 16.0};
            case TOOL -> mount == 0 ? new double[]{0, (a.noseTop() + 3) / 16.0, (a.nose() - 4) / 16.0}
                    : new double[]{0, 2 / 16.0, 4 / 16.0};
            case BELT -> new double[]{0, 1 / 16.0, 0}; // the editor shows the belt as a row, not on the hull
        };
    }
}

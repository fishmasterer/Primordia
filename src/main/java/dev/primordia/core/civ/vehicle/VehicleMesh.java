package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * A vehicle as boxes, like creatures (research 5: "box-mesh entities"). Pure, so the shapes can be checked without a
 * client. Vehicle space: origin at the ground under its middle, +z forward, +y up, +x right.
 *
 * <p>Each part is built the way the real thing is: wheels are spoked discs on an axle, a wagon bed is boards between
 * stakes, a boat is a hull of strakes that narrows to a stem, a ram hangs from ropes under a pitched roof. Stat parts
 * keep fixed materials (a ram is an iron-headed log, plating is riveted iron or diamond) so they read from a distance;
 * only the body, trim, sail and banner take the paint.
 */
public final class VehicleMesh {
    private VehicleMesh() {}

    /**
     * What a box is made of, which picks its texture. {@code fit} stretches the texture once over each face instead of
     * tiling it per block; a {@code disc} shows only its two x faces (a wheel, a gear), cut out round by its texture.
     */
    public enum Role {
        /** Painted boards, the body colour. */ PAINT(false, false),
        /** Clinker hull strakes, the body colour. */ HULL(false, false),
        /** Moulded trim, the second colour. */ ACCENT(false, false),
        /** Sewn canvas for sails and covers, the second colour. */ CLOTH(false, false),
        /** A hemmed swallowtail banner, the body colour. */ BANNER(true, false),
        /** The crest shield, the body colour's opposite. */ CREST(true, false),
        WOOD(false, false), DARK_WOOD(false, false), IRON(false, false),
        /** Riveted iron plates. */ PLATE(false, false),
        DIAMOND(false, false), COPPER(false, false), REDSTONE(false, false),
        /** A lit lantern, drawn full bright. */ GLOW(true, false),
        WHEEL(true, true), GEAR(true, true),
        CRATE(true, false), ROPE(false, false), STONE(false, false), SACK(false, false);

        public final boolean fit, disc;

        Role(boolean fit, boolean disc) {
            this.fit = fit;
            this.disc = disc;
        }
    }

    /**
     * A box: centre and half sizes in blocks. It is turned about x, then rolled about z, then yawed about y (radians):
     * turn spins wheels and swings arms, roll slopes roofs and oars, yaw bends hull planks round the bow.
     */
    public record Piece(double x, double y, double z, double hx, double hy, double hz, Role role, double turn, double roll, double yaw) {
        public Piece(double x, double y, double z, double hx, double hy, double hz, Role role, double turn, double roll) {
            this(x, y, z, hx, hy, hz, role, turn, roll, 0);
        }

        public Piece(double x, double y, double z, double hx, double hy, double hz, Role role, double turn) {
            this(x, y, z, hx, hy, hz, role, turn, 0, 0);
        }

        public Piece(double x, double y, double z, double hx, double hy, double hz, Role role) {
            this(x, y, z, hx, hy, hz, role, 0, 0, 0);
        }
    }

    /** Half width, half length and deck height of each chassis. */
    public record Frame(double hw, double hl, double deck) {}

    public static Frame frame(VehiclePart chassis) {
        return switch (chassis) {
            case CART -> new Frame(0.6, 0.95, 0.78);
            case WAGON -> new Frame(0.82, 1.55, 0.92);
            case SKIFF -> new Frame(0.72, 1.45, 0.55);
            case BARGE -> new Frame(1.15, 1.9, 0.6);
            default -> new Frame(0.6, 0.95, 0.78);
        };
    }

    private static final double PI = Math.PI;

    /** Builds one design; fields are the frame and what the hull looks like where the parts go. */
    private static final class Build {
        final List<Piece> out = new ArrayList<>();
        final VehicleDesign d;
        final double t, arm, hw, hl, deck;
        final boolean moving, sea;

        Build(VehicleDesign d, double t, boolean moving, double arm) {
            this.d = d;
            this.t = t;
            this.moving = moving;
            this.arm = arm;
            Frame f = frame(d.chassis());
            hw = f.hw();
            hl = f.hl();
            deck = f.deck();
            sea = d.chassis().domain == VehiclePart.Domain.SEA;
        }

        void box(double x, double y, double z, double hx, double hy, double hz, Role r) {
            out.add(new Piece(x, y, z, hx, hy, hz, r));
        }

        void box(double x, double y, double z, double hx, double hy, double hz, Role r, double turn, double roll) {
            out.add(new Piece(x, y, z, hx, hy, hz, r, turn, roll, 0));
        }

        void yawed(double x, double y, double z, double hx, double hy, double hz, Role r, double yaw) {
            out.add(new Piece(x, y, z, hx, hy, hz, r, 0, 0, yaw));
        }

        /** A board between two points of one height, standing on edge (bent about y). */
        void plankXZ(double x0, double z0, double x1, double z1, double y, double hy, double thick, Role r, double overlap) {
            double dx = x1 - x0, dz = z1 - z0;
            yawed((x0 + x1) / 2, y, (z0 + z1) / 2, thick, hy, Math.hypot(dx, dz) / 2 + overlap, r, Math.atan2(dx, dz));
        }

        /** A rod between two points of one x (tilted about x), {@code h} its half thickness. */
        void rodYZ(double x, double y0, double z0, double y1, double z1, double h, Role r) {
            double dy = y1 - y0, dz = z1 - z0, len = Math.hypot(dy, dz);
            box(x, (y0 + y1) / 2, (z0 + z1) / 2, h, h, len / 2, r, Math.atan2(-dy, dz), 0);
        }

        /** A rod between two points of one z (tilted about z). */
        void rodXY(double z, double x0, double y0, double x1, double y1, double h, Role r) {
            double dx = x1 - x0, dy = y1 - y0, len = Math.hypot(dx, dy);
            box((x0 + x1) / 2, (y0 + y1) / 2, z, len / 2, h, h, r, 0, Math.atan2(dy, dx));
        }

        /** A rod between any two points (rolled, then yawed), {@code h} its half thickness. */
        void rod(double x0, double y0, double z0, double x1, double y1, double z1, double h, double hw2, Role r) {
            double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, flat = Math.hypot(dx, dz);
            out.add(new Piece((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2, Math.hypot(flat, dy) / 2, h, hw2, r, 0,
                    Math.atan2(dy, flat), Math.atan2(-dz, dx)));
        }

        /** An eight-sided bar along x, from two boxes a quarter turn apart. */
        void barX(double x, double y, double z, double hx, double r, Role role, double spin) {
            box(x, y, z, hx, r, r, role, spin, 0);
            box(x, y, z, hx, r, r, role, spin + PI / 4, 0);
        }

        /** An eight-sided bar along z. */
        void barZ(double x, double y, double z, double hz, double r, Role role) {
            box(x, y, z, r, r, hz, role, 0, 0);
            box(x, y, z, r, r, hz, role, 0, PI / 4);
        }

        // ---- the hull of a boat ------------------------------------------------------------------------------------

        double taper() {
            return d.chassis() == VehiclePart.BARGE ? 0.55 : 0.1;
        }

        /** Hull half width at u (-1 stern to 1 bow). */
        double width(double u) {
            double w = 1;
            double b = taper();
            if (u > b) w = 1 - 0.94 * Math.pow((u - b) / (1 - b), 1.8);
            double s = d.chassis() == VehiclePart.BARGE ? 0.85 : 0.55;
            if (u < -s) w = 1 - 0.3 * Math.pow((-u - s) / (1 - s), 2);
            return hw * w;
        }

        /** Gunwale height at u: the sheer rises to the bow. */
        double gunwale(double u) {
            return deck + 0.22 * Math.pow(Math.max(0, u), 2) + 0.06 * Math.pow(Math.max(0, -u), 2);
        }

        /** Hull bottom at u: it lifts toward the bow. */
        double bottom(double u) {
            return 0.06 + 0.3 * Math.pow(Math.max(0, u - 0.3), 2);
        }

        /** Where deck parts stand. */
        double top() {
            return sea ? bottom(0) + 0.07 : deck + 0.04;
        }

        void hull() {
            int n = d.chassis() == VehiclePart.BARGE ? 14 : 12;
            double dz = 2 * hl / n;
            // Sides: planks bent round the curve of the hull from transom to stem, capped by the gunwale.
            for (int i = 0; i < n; i++) {
                double za = -hl + dz * i, zb = za + dz, ua = za / hl, ub = zb / hl, um = (ua + ub) / 2;
                double g = (gunwale(ua) + gunwale(ub)) / 2, b = (bottom(ua) + bottom(ub)) / 2;
                for (int sx = -1; sx <= 1; sx += 2) {
                    plankXZ(sx * width(ua), za, sx * width(ub), zb, (b + g) / 2, (g - b) / 2, 0.05, Role.HULL, 0.03);
                    plankXZ(sx * (width(ua) + 0.02), za, sx * (width(ub) + 0.02), zb, g + 0.02, 0.035, 0.07, Role.ACCENT, 0.035);
                    if (i % 2 == 1 && um < 0.75)
                        box(sx * (width(um) - 0.075), (b + g) / 2 + 0.02, (za + zb) / 2, 0.025, (g - b) / 2 - 0.03, 0.03, Role.DARK_WOOD); // rib
                }
                double wm = width(um);
                box(0, b, (za + zb) / 2, Math.max(0.02, wm - 0.04), 0.04, dz / 2 + 0.01, Role.WOOD); // floor boards
                box(0, b - 0.07, (za + zb) / 2, 0.05, 0.04, dz / 2 + 0.01, Role.DARK_WOOD); // keel
            }
            // Stem post, raked forward and standing proud of the gunwale.
            double gb = gunwale(1), bb = bottom(1);
            rodYZ(0, bb - 0.05, hl - 0.05, gb + 0.22, hl + 0.14, 0.055, Role.DARK_WOOD);
            box(0, gb + 0.26, hl + 0.15, 0.07, 0.03, 0.07, Role.COPPER);
            // Transom with its cap, and a rudder and tiller behind it.
            double ws = width(-1), gs = gunwale(-1), bs = bottom(-1);
            box(0, (bs + gs) / 2, -hl - 0.01, ws, (gs - bs) / 2, 0.04, Role.HULL);
            box(0, gs + 0.02, -hl - 0.01, ws + 0.04, 0.035, 0.06, Role.ACCENT);
            box(0, (bs + gs) / 2 - 0.08, -hl - 0.1, 0.03, (gs - bs) / 2 + 0.1, 0.09, Role.DARK_WOOD);
            box(0, gs + 0.1, -hl - 0.1, 0.035, 0.07, 0.035, Role.IRON);
            rodYZ(0, gs + 0.12, -hl - 0.08, gs + 0.18, -hl + 0.45, 0.025, Role.WOOD);
            // Thwarts: a helm seat aft, and on a barge a second forward.
            box(0, deck * 0.72, -hl * 0.62, width(-0.62) - 0.06, 0.035, 0.12, Role.WOOD);
            if (d.chassis() == VehiclePart.BARGE) box(0, deck * 0.72, hl * 0.62, width(0.62) - 0.06, 0.035, 0.12, Role.WOOD);
        }

        // ---- the bed of a cart or wagon ----------------------------------------------------------------------------

        void bed() {
            double rail = deck + 0.5;
            for (int sx = -1; sx <= 1; sx += 2) box(sx * (hw - 0.16), deck - 0.1, 0, 0.06, 0.06, hl, Role.DARK_WOOD); // sills
            box(0, deck, 0, hw, 0.04, hl, Role.WOOD); // floor
            for (int sx = -1; sx <= 1; sx += 2) {
                box(sx * (hw - 0.03), deck + 0.15, 0, 0.03, 0.1, hl, Role.PAINT);
                box(sx * (hw - 0.03), deck + 0.38, 0, 0.03, 0.1, hl, Role.PAINT);
                box(sx * (hw - 0.02), rail, 0, 0.05, 0.025, hl + 0.03, Role.ACCENT);
            }
            // Tailgate on two iron hinges; a low dashboard in front.
            box(0, deck + 0.15, -hl + 0.03, hw - 0.04, 0.1, 0.03, Role.PAINT);
            box(0, deck + 0.38, -hl + 0.03, hw - 0.04, 0.1, 0.03, Role.PAINT);
            box(0, rail, -hl + 0.02, hw, 0.025, 0.05, Role.ACCENT);
            for (int sx = -1; sx <= 1; sx += 2) box(sx * hw * 0.5, deck + 0.26, -hl - 0.005, 0.05, 0.22, 0.012, Role.IRON);
            box(0, deck + 0.15, hl - 0.03, hw - 0.04, 0.1, 0.03, Role.PAINT);
            box(0, deck + 0.27, hl - 0.02, hw, 0.025, 0.05, Role.ACCENT);
            // Stakes holding the boards, iron-capped at the corners.
            int stakes = d.chassis().heavy() ? 4 : 3;
            for (int i = 0; i < stakes; i++) {
                double z = -hl + 0.04 + i * (2 * hl - 0.08) / (stakes - 1);
                for (int sx = -1; sx <= 1; sx += 2) {
                    box(sx * (hw + 0.015), deck + 0.2, z, 0.04, 0.34, 0.04, Role.DARK_WOOD);
                    if (i == 0 || i == stakes - 1) box(sx * (hw + 0.015), deck + 0.42, z, 0.05, 0.1, 0.05, Role.IRON);
                }
            }
            // Driver's bench on two posts, and a sloped footboard.
            double bz = hl - 0.28;
            box(0, deck + 0.46, bz, hw * 0.84, 0.035, 0.15, Role.WOOD);
            box(0, deck + 0.6, bz - 0.14, hw * 0.84, 0.1, 0.02, Role.WOOD);
            for (int sx = -1; sx <= 1; sx += 2) box(sx * hw * 0.62, deck + 0.24, bz, 0.035, 0.2, 0.1, Role.DARK_WOOD);
            box(0, deck + 0.12, hl + 0.1, hw * 0.75, 0.13, 0.02, Role.WOOD, 0.5, 0);
        }

        // ---- motion ------------------------------------------------------------------------------------------------

        void wheel(double sx, double z, double r) {
            double x = sx * (hw + 0.12);
            double spin = moving ? -t * 0.14 / r : 0;
            box(x - 0.035, r, z, 0.004, r, r, Role.WHEEL, spin, 0);
            box(x + 0.035, r, z, 0.004, r, r, Role.WHEEL, spin, 0);
            barX(x, r, z, 0.09, r * 0.17, Role.DARK_WOOD, spin);
            barX(x + sx * 0.1, r, z, 0.02, r * 0.1, Role.IRON, spin);
        }

        void wheels() {
            if (d.chassis().heavy()) {
                double rf = 0.42, rb = 0.56;
                for (int sx = -1; sx <= 1; sx += 2) {
                    wheel(sx, hl * 0.62, rf);
                    wheel(sx, -hl * 0.6, rb);
                }
                barX(0, rf, hl * 0.62, hw + 0.06, 0.05, Role.DARK_WOOD, 0);
                barX(0, rb, -hl * 0.6, hw + 0.06, 0.05, Role.DARK_WOOD, 0);
                // Leaf springs between axles and sills.
                for (int sx = -1; sx <= 1; sx += 2) {
                    box(sx * (hw - 0.16), (rf + deck - 0.16) / 2, hl * 0.62, 0.05, (deck - 0.16 - rf) / 2 + 0.02, 0.18, Role.IRON);
                    box(sx * (hw - 0.16), (rb + deck - 0.16) / 2, -hl * 0.6, 0.05, (deck - 0.16 - rb) / 2 + 0.02, 0.18, Role.IRON);
                }
            } else {
                double r = 0.62;
                for (int sx = -1; sx <= 1; sx += 2) wheel(sx, -0.05, r);
                barX(0, r, -0.05, hw + 0.06, 0.05, Role.DARK_WOOD, 0);
                // A prop leg at the tail, for standing level when unhitched.
                box(0, (deck - 0.1) / 2, -hl + 0.15, 0.04, (deck - 0.1) / 2, 0.04, Role.DARK_WOOD);
            }
        }

        /** Shafts (cart) or a pole (wagon) to hitch something to, when nothing aboard drives it. */
        void hitch() {
            double y0 = deck - 0.12, y1 = deck - 0.32;
            if (d.chassis().heavy()) {
                rodYZ(0, y0, hl * 0.62, y1, hl + 1.25, 0.05, Role.WOOD);
                box(0, y1, hl + 1.05, 0.5, 0.035, 0.035, Role.WOOD);
                for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.5, y1, hl + 1.05, 0.04, 0.05, 0.04, Role.IRON);
            } else {
                for (int sx = -1; sx <= 1; sx += 2) {
                    rodYZ(sx * (hw - 0.12), y0, hl - 0.2, y1, hl + 1.2, 0.04, Role.WOOD);
                    box(sx * (hw - 0.12), y1 + 0.02, hl + 1.2, 0.045, 0.045, 0.03, Role.IRON);
                }
                box(0, y1 + 0.04, hl + 0.95, hw - 0.12, 0.03, 0.03, Role.WOOD);
            }
        }

        void legs() {
            int pairs = d.chassis().heavy() ? 3 : 2;
            for (int i = 0; i < pairs; i++) {
                double z = hl * 0.72 - i * (hl * 1.44 / (pairs - 1));
                for (int sx = -1; sx <= 1; sx += 2) {
                    double phase = (i + (sx > 0 ? 1 : 0)) % 2 == 0 ? 0 : PI;
                    double swing = moving ? Math.sin(t * 0.35 + phase) * 0.4 : 0;
                    double lift = moving ? Math.max(0, Math.cos(t * 0.35 + phase)) * 0.12 : 0;
                    double hx = sx * (hw + 0.02), hy = deck - 0.05;
                    double kx = sx * (hw + 0.5), ky = deck + 0.3 + lift;
                    box(hx, hy, z, 0.09, 0.1, 0.12, Role.IRON); // hip mount
                    rodXY(z, hx, hy, kx, ky, 0.075, Role.PLATE); // thigh
                    rodXY(z + 0.09, hx + sx * 0.05, hy + 0.12, kx - sx * 0.08, ky + 0.06, 0.025, Role.COPPER); // piston
                    barZ(kx, ky, z, 0.1, 0.085, Role.COPPER); // knee
                    double len = ky - 0.05;
                    double c = Math.cos(swing), s = Math.sin(swing);
                    box(kx, ky - c * len / 2, z - s * len / 2, 0.055, len / 2, 0.055, Role.IRON, swing, 0); // shin
                    box(kx, Math.max(0.04, ky - c * len) , z - s * len, 0.13, 0.04, 0.16, Role.PLATE); // foot
                }
            }
        }

        void sail() {
            double mastH = d.chassis().heavy() ? 3.4 : 2.8;
            double mz = hl * 0.3, base = bottom(0.3), head = deck + mastH;
            box(0, (base + head) / 2, mz, 0.07, (head - base) / 2, 0.07, Role.DARK_WOOD);
            box(0, head + 0.05, mz, 0.09, 0.06, 0.09, Role.COPPER);
            double yard = deck + mastH * 0.9, boom = deck + 0.85, span = hw * (d.chassis().heavy() ? 0.85 : 1.05);
            barX(0, yard, mz + 0.1, span, 0.045, Role.DARK_WOOD, 0);
            barX(0, boom, mz + 0.1, span * 0.95, 0.04, Role.DARK_WOOD, 0);
            // The sail, filled with wind: three panels bellying forward.
            double h = (yard - boom) / 3;
            double[] belly = {0.12, 0.22, 0.14};
            for (int k = 0; k < 3; k++)
                box(0, boom + h * (k + 0.5), mz + 0.1 + belly[k], span * (0.97 - 0.02 * k), h / 2 + 0.01, 0.015, Role.CLOTH);
            if (d.looks().crest()) {
                double cy = boom + h * 1.5;
                box(0, cy, mz + 0.1 + belly[1] + 0.02, 0.34, 0.38, 0.004, Role.CREST);
                box(0, cy, mz + 0.1 + belly[1] - 0.02, 0.34, 0.38, 0.004, Role.CREST);
            }
            // Rigging: fore and back stays, and shrouds to the gunwales.
            rodYZ(0, head, mz, gunwale(1) + 0.2, hl + 0.12, 0.012, Role.ROPE);
            rodYZ(0, head, mz, gunwale(-1) + 0.05, -hl + 0.05, 0.012, Role.ROPE);
            double ws = width(mz / hl);
            for (int sx = -1; sx <= 1; sx += 2) rodXY(mz - 0.05, 0, head - 0.1, sx * ws, gunwale(mz / hl), 0.012, Role.ROPE);
            // A pennant streaming aft from the masthead.
            double flap = Math.sin(t * 0.2) * 0.08;
            box(0, head + 0.2, mz - 0.32, 0.004, 0.1, 0.3, Role.BANNER, flap, 0);
        }

        void oars() {
            int pairs = d.chassis().heavy() ? 3 : 1;
            double stroke = moving ? t * 0.3 : 0;
            for (int i = 0; i < pairs; i++) {
                double z0 = pairs == 1 ? -hl * 0.2 : -hl * 0.45 + i * hl * 0.45;
                double u = z0 / hl, w = width(u), g = gunwale(u);
                double sweep = Math.sin(stroke) * 0.3, dip = Math.cos(stroke) * 0.08;
                for (int sx = -1; sx <= 1; sx += 2) {
                    double px = sx * w, py = g + 0.12;
                    box(px, g + 0.07, z0, 0.04, 0.06, 0.05, Role.COPPER); // oarlock
                    // The oar pivots on its lock: the blade sweeps aft through the water, the grip forward.
                    double ox = sx * 1.25, oy = 0.12 + dip - py, oz = -sweep * 1.25 / 0.45 * 0.45;
                    double ix = -sx * 0.45, iy = 0.16 + dip, iz = sweep * 0.45;
                    double x1 = px + ox, y1 = py + oy, z1 = z0 + oz;
                    rod(px + ix, py + iy, z0 + iz, x1, y1, z1, 0.03, 0.03, Role.WOOD);
                    double k = 0.18 / Math.hypot(ox, Math.hypot(oy, oz));
                    rod(x1 - ox * k * 2, y1 - oy * k * 2, z1 - oz * k * 2, x1, y1, z1, 0.015, 0.1, Role.WOOD); // blade
                }
            }
        }

        // ---- deck parts --------------------------------------------------------------------------------------------

        void crate(double z, int k) {
            double top = top(), hx = Math.min(hw * 0.62, 0.42);
            box(0, top + 0.3, z, hx, 0.3, 0.3, Role.CRATE);
            box(0, top + 0.3, z - 0.15, hx + 0.012, 0.312, 0.025, Role.ROPE);
            box(0, top + 0.3, z + 0.15, hx + 0.012, 0.312, 0.025, Role.ROPE);
            if (k % 2 == 0) box(hx * 0.3, top + 0.78, z + 0.04, 0.2, 0.18, 0.2, Role.CRATE);
            else {
                box(-hx * 0.35, top + 0.74, z, 0.2, 0.14, 0.22, Role.SACK);
                box(-hx * 0.35, top + 0.89, z, 0.05, 0.03, 0.05, Role.ROPE);
                box(hx * 0.4, top + 0.72, z + 0.05, 0.15, 0.12, 0.16, Role.SACK);
            }
        }

        void bannerMast(double z) {
            double top = top(), x = -hw * 0.55, h = 2.8;
            box(x, top + 0.08, z, 0.1, 0.08, 0.1, Role.IRON);
            box(x, top + h / 2, z, 0.05, h / 2, 0.05, Role.DARK_WOOD);
            box(x, top + h + 0.06, z, 0.07, 0.06, 0.07, Role.COPPER);
            box(x, top + h + 0.18, z, 0.03, 0.08, 0.03, Role.COPPER);
            double cy = top + h - 0.15;
            box(x, cy, z - 0.02, 0.03, 0.03, 0.44, Role.DARK_WOOD); // crossbar
            double sway = Math.sin(t * 0.08) * 0.05;
            double by = cy - 0.8;
            box(x + 0.01, by, z, 0.006, 0.78, 0.4, Role.BANNER, sway, 0);
            if (d.looks().crest())
                for (int sx = -1; sx <= 1; sx += 2) box(x + 0.01 + sx * 0.012, by + 0.22, z, 0.003, 0.24, 0.22, Role.CREST, sway, 0);
        }

        void catapult(double z) {
            double top = top(), ay = top + 0.95;
            for (int sx = -1; sx <= 1; sx += 2) {
                double x = sx * 0.32;
                box(x, top + 0.06, z, 0.06, 0.06, 0.5, Role.DARK_WOOD);
                rodYZ(x, top + 0.08, z - 0.45, ay, z, 0.055, Role.DARK_WOOD);
                rodYZ(x, top + 0.08, z + 0.45, ay, z, 0.055, Role.DARK_WOOD);
            }
            barX(0, ay, z, 0.4, 0.05, Role.IRON, 0);
            barX(0, ay, z, 0.13, 0.1, Role.ROPE, 0); // the twisted skein that throws
            // Arm: cocked back and down, thrown up and forward.
            double phi = PI + 0.55 + (1.25 - PI - 0.55) * arm;
            double cy = Math.sin(phi), cz = Math.cos(phi), len = 1.0;
            rodYZ(0, ay - cy * 0.15, z - cz * 0.15, ay + cy * len, z + cz * len, 0.05, Role.DARK_WOOD);
            double ex = ay + cy * len, ez = z + cz * len;
            box(0, ex, ez, 0.17, 0.07, 0.17, Role.DARK_WOOD, 0, 0); // the cup
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.17, ex + 0.08, ez, 0.02, 0.08, 0.17, Role.WOOD);
            if (arm < 0.3) box(0, ex + 0.16, ez, 0.11, 0.11, 0.11, Role.STONE);
            // Padded stop beam where the arm strikes.
            double sy = ay + Math.sin(1.25) * 0.55, sz = z + Math.cos(1.25) * 0.55 + 0.09;
            for (int sx = -1; sx <= 1; sx += 2) rodYZ(sx * 0.32, ay, z + 0.08, sy, sz, 0.035, Role.WOOD);
            box(0, sy, sz, 0.34, 0.045, 0.045, Role.WOOD);
            box(0, sy, sz - 0.04, 0.16, 0.06, 0.035, Role.SACK);
            // Windlass to winch it down, with its latch and a few stones ready.
            barX(0, top + 0.26, z - 0.5, 0.34, 0.06, Role.WOOD, moving ? 0 : arm * 2);
            barX(0, top + 0.26, z - 0.5, 0.16, 0.09, Role.ROPE, 0);
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.38, top + 0.36, z - 0.5, 0.02, 0.1, 0.02, Role.IRON);
            box(0.24, top + 0.42, z - 0.4, 0.05, 0.05, 0.05, Role.REDSTONE);
            for (double[] s : new double[][]{{0.43, -0.2}, {0.45, 0.02}, {-0.44, -0.12}})
                box(s[0] * hw / 0.6, top + 0.1, z + s[1], 0.1, 0.1, 0.1, Role.STONE);
        }

        void engine(double z) {
            double top = top(), spin = moving ? t * 0.3 : 0;
            box(0, top + 0.26, z, 0.3, 0.26, 0.28, Role.IRON);
            box(0, top + 0.54, z, 0.32, 0.03, 0.3, Role.COPPER);
            box(0, top + 0.03, z, 0.32, 0.03, 0.3, Role.COPPER);
            box(0, top + 0.26, z + 0.285, 0.12, 0.1, 0.01, Role.REDSTONE); // the wound spring glows through
            for (int sx = -1; sx <= 1; sx += 2) {
                box(sx * 0.31, top + 0.28, z, 0.004, 0.24, 0.24, Role.GEAR, sx * spin, 0);
                box(sx * 0.32, top + 0.28, z, 0.004, 0.24, 0.24, Role.GEAR, sx * spin, 0);
                box(sx * 0.34, top + 0.28, z, 0.02, 0.04, 0.04, Role.IRON);
            }
            // Winding key on top.
            box(0, top + 0.7, z, 0.035, 0.14, 0.035, Role.COPPER);
            box(0, top + 0.84, z, 0.16, 0.035, 0.035, Role.IRON, 0, 0);
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.16, top + 0.84, z, 0.04, 0.06, 0.04, Role.IRON);
        }

        void ram() {
            double eave = deck + 1.2, ridge = deck + 1.62, w = hw + 0.12;
            for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
                box(sx * (hw - 0.06), deck + 0.6, sz * (hl - 0.18), 0.05, 0.6, 0.05, Role.DARK_WOOD);
            for (int sz = -1; sz <= 1; sz += 2) box(0, eave, sz * hl * 0.4, hw, 0.04, 0.04, Role.DARK_WOOD);
            Role roof = plates() > 0 ? plateRole() : d.looks().trim() == VehicleLooks.Trim.AWNING ? Role.CLOTH : Role.PAINT;
            for (int sx = -1; sx <= 1; sx += 2) {
                double a = Math.atan2(ridge - eave, -sx * w);
                double cx = sx * w / 2, cy = (eave + ridge) / 2, half = Math.hypot(w, ridge - eave) / 2;
                box(cx, cy, 0, half, 0.035, hl + 0.12, roof, 0, a);
            }
            box(0, ridge + 0.03, 0, 0.06, 0.05, hl + 0.16, Role.DARK_WOOD);
            // The log, slung on ropes, banded and iron-headed.
            double swing = moving ? Math.sin(t * 0.2) * 0.06 : 0;
            double ly = deck + 0.62, back = -hl + 0.2, front = hl + 0.85;
            double lz = (back + front) / 2 + swing;
            barZ(0, ly, lz, (front - back) / 2, 0.15, Role.DARK_WOOD);
            for (double f : new double[]{0.25, 0.55, 0.85}) barZ(0, ly, back + swing + (front - back) * f, 0.04, 0.165, Role.IRON);
            barZ(0, ly, front + swing + 0.1, 0.14, 0.21, Role.IRON);
            barZ(0, ly, front + swing + 0.3, 0.08, 0.13, Role.IRON);
            for (int sz = -1; sz <= 1; sz += 2) {
                double rz = sz * hl * 0.4;
                box(0, (eave + ly) / 2, rz, 0.02, (eave - ly) / 2 - 0.05, 0.02, Role.ROPE);
                barZ(0, ly, rz + swing, 0.03, 0.17, Role.ROPE);
            }
        }

        int plates() {
            return d.count(VehiclePart.IRON_PLATING) + d.count(VehiclePart.DIAMOND_PLATING);
        }

        Role plateRole() {
            return d.has(VehiclePart.DIAMOND_PLATING) ? Role.DIAMOND : Role.PLATE;
        }

        void plating() {
            int n = plates();
            if (n == 0) return;
            Role r = plateRole();
            double out = 0.03 + 0.012 * n;
            if (sea) {
                int slices = 8;
                for (int i = 0; i < slices; i++) {
                    double z = -hl * 0.6 + (i + 0.5) * (hl * 1.2 / slices), u = z / hl;
                    double g = gunwale(u) - 0.05, b = bottom(u) + 0.12;
                    for (int sx = -1; sx <= 1; sx += 2)
                        box(sx * (width(u) + out), (g + b) / 2, z, 0.015, (g - b) / 2, hl * 0.6 / slices - 0.02, r);
                }
            } else {
                int count = d.chassis().heavy() ? 5 : 3;
                double len = 2 * hl / count;
                for (int i = 0; i < count; i++)
                    for (int sx = -1; sx <= 1; sx += 2)
                        box(sx * (hw + out + 0.03), deck + 0.22 + (n > 1 ? -0.05 : 0), -hl + len * (i + 0.5), 0.015,
                                0.25 + (n > 1 ? 0.07 : 0), len / 2 - 0.02, r);
                box(0, deck + 0.26, hl + out + 0.02, hw - 0.1, 0.16, 0.015, r);
            }
        }

        // ---- trim --------------------------------------------------------------------------------------------------

        void figurehead() {
            double bx = 0, by, bz;
            if (sea) {
                by = gunwale(1) + 0.2;
                bz = hl + 0.18;
            } else {
                by = deck + 0.3;
                bz = hl + 0.05;
            }
            double hy = by + 0.42, hz = bz + 0.24;
            rodYZ(bx, by, bz, hy, hz, 0.07, Role.ACCENT); // neck
            box(bx, hy, hz + 0.02, 0.11, 0.11, 0.14, Role.PAINT); // head
            box(bx, hy - 0.03, hz + 0.2, 0.07, 0.06, 0.08, Role.ACCENT); // snout
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.11, hy + 0.03, hz + 0.07, 0.012, 0.025, 0.025, Role.COPPER); // eyes
            box(bx, hy + 0.14, hz - 0.04, 0.02, 0.06, 0.12, Role.ACCENT); // comb
        }

        void lantern() {
            double x = hw * 0.78, z = sea ? -hl + 0.1 : hl - 0.06;
            double base = sea ? gunwale(-1) : deck + 0.4, top = base + 1.0;
            box(x, (base + top) / 2, z, 0.03, (top - base) / 2, 0.03, Role.DARK_WOOD);
            double hz = z + (sea ? -0.22 : 0.22);
            box(x, top, (z + hz) / 2, 0.025, 0.025, 0.13, Role.IRON);
            box(x, top - 0.08, hz, 0.012, 0.08, 0.012, Role.IRON);
            box(x, top - 0.3, hz, 0.09, 0.12, 0.09, Role.GLOW);
            box(x, top - 0.16, hz, 0.1, 0.025, 0.1, Role.IRON);
            box(x, top - 0.44, hz, 0.1, 0.02, 0.1, Role.IRON);
        }

        void awning() {
            if (d.has(VehiclePart.RAM)) return; // the roof already shades the crew
            if (sea || d.has(VehiclePart.CATAPULT) || d.has(VehiclePart.BANNER_MAST) && !d.chassis().heavy()) {
                // A flat canopy over the helm on four poles.
                double z = sea ? -hl * 0.62 : hl - 0.3, w = sea ? width(-0.62) : hw, base = sea ? gunwale(-0.62) : deck + 0.5, y = base + 1.0;
                for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
                    box(sx * (w - 0.05), (base + y) / 2, z + sz * 0.3, 0.025, (y - base) / 2, 0.025, Role.DARK_WOOD);
                for (int sx = -1; sx <= 1; sx += 2) box(sx * w * 0.5, y + 0.08 - 0.0, z, w * 0.52, 0.02, 0.38, Role.CLOTH, 0, sx * -0.22);
                return;
            }
            // A covered wagon: canvas stretched over bent hoops across the rear of the bed.
            double cz = -hl * 0.28, half = hl * 0.72, cy = deck + 0.5, r = hw + 0.02;
            int panels = 7;
            for (int k = 0; k < panels; k++) {
                double a0 = -1.35 + 2.7 * k / panels, a1 = -1.35 + 2.7 * (k + 1) / panels, a = (a0 + a1) / 2;
                double chord = r * Math.sin((a1 - a0) / 2) + 0.012;
                box(r * Math.sin(a), cy + r * Math.cos(a) * 0.95, cz, chord, 0.02, half, Role.CLOTH, 0, -a);
                for (double z : new double[]{cz - half - 0.01, cz, cz + half + 0.01})
                    box((r + 0.02) * Math.sin(a), cy + (r + 0.02) * Math.cos(a) * 0.95, z, chord, 0.025, 0.03, Role.DARK_WOOD, 0, -a);
            }
            // Puckered opening at the back.
            box(0, cy + 0.15, cz - half - 0.02, r * 0.45, 0.32, 0.015, Role.CLOTH);
        }

        List<Piece> build() {
            if (sea) hull();
            else bed();
            if (d.has(VehiclePart.WHEELS)) wheels();
            if (d.has(VehiclePart.LEGS)) legs();
            if (!sea && !d.has(VehiclePart.SPRING_ENGINE) && !d.has(VehiclePart.LEGS) && !d.has(VehiclePart.RAM)) hitch();
            if (d.has(VehiclePart.SAIL)) sail();
            if (d.has(VehiclePart.OARS)) oars();

            // Deck parts, back to front: crates, banner mast, catapult, engine. The ram fills the bed.
            List<VehiclePart> deckParts = new ArrayList<>();
            for (VehiclePart p : d.parts())
                if (p == VehiclePart.CARGO_CRATE || p == VehiclePart.BANNER_MAST || p == VehiclePart.CATAPULT || p == VehiclePart.SPRING_ENGINE)
                    deckParts.add(p);
            double z0 = sea ? -hl * 0.38 : -hl + 0.38, z1 = sea ? hl * 0.05 : hl - 0.62;
            if (sea && !d.has(VehiclePart.SAIL)) z1 = hl * 0.4;
            int crates = 0;
            for (int i = 0; i < deckParts.size(); i++) {
                double z = deckParts.size() == 1 ? (z0 + z1) / 2 : z0 + i * (z1 - z0) / (deckParts.size() - 1);
                switch (deckParts.get(i)) {
                    case CARGO_CRATE -> crate(z, crates++);
                    case BANNER_MAST -> bannerMast(z);
                    case CATAPULT -> catapult(z);
                    case SPRING_ENGINE -> engine(z);
                    default -> {}
                }
            }
            if (d.has(VehiclePart.RAM)) ram();
            plating();
            switch (d.looks().trim()) {
                case FIGUREHEAD -> figurehead();
                case LANTERN -> lantern();
                case AWNING -> awning();
                default -> {}
            }
            return out;
        }
    }

    /**
     * The boxes for a design. {@code t} is the animation clock in ticks (legs step, oars and wheels turn while
     * {@code moving}); {@code arm} is the catapult arm's swing, 0 cocked to 1 thrown.
     */
    public static List<Piece> pieces(VehicleDesign d, double t, boolean moving, double arm) {
        return new Build(d, t, moving, arm).build();
    }
}

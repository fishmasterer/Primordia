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
        CRATE(true, false), ROPE(false, false), STONE(false, false), SACK(false, false),
        /** A round shield, the body colour round an iron rim. */ SHIELD(true, true),
        /** Polished gold, for the bell. */ GOLD(false, false);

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
            // The wind works the cloth: each panel breathes in and out a little, a ripple running down the sail.
            double[] belly = {0.12, 0.22, 0.14};
            for (int k = 0; k < 3; k++) belly[k] += Math.sin(t * 0.16 - k * 0.9) * (moving ? 0.05 : 0.025);
            for (int k = 0; k < 3; k++)
                box(0, boom + h * (k + 0.5), mz + 0.1 + belly[k], span * (0.97 - 0.02 * k), h / 2 + 0.01, 0.015, Role.CLOTH,
                        Math.sin(t * 0.16 - k * 0.9 + 0.8) * 0.04, 0);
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
            crate(top(), z, k, 1.0);
        }

        void crate(double top, double z, int k, double size) {
            double hx = Math.min(hw * 0.62, 0.42) * size;
            double h = 0.3 * size;
            box(0, top + h, z, hx, h, h, Role.CRATE);
            box(0, top + h, z - h / 2, hx + 0.012, h + 0.012, 0.025, Role.ROPE);
            box(0, top + h, z + h / 2, hx + 0.012, h + 0.012, 0.025, Role.ROPE);
            if (size < 1) return;
            if (k % 2 == 0) box(hx * 0.3, top + 0.78, z + 0.04, 0.2, 0.18, 0.2, Role.CRATE);
            else {
                box(-hx * 0.35, top + 0.74, z, 0.2, 0.14, 0.22, Role.SACK);
                box(-hx * 0.35, top + 0.89, z, 0.05, 0.03, 0.05, Role.ROPE);
                box(hx * 0.4, top + 0.72, z + 0.05, 0.15, 0.12, 0.16, Role.SACK);
            }
        }

        void bannerMast(double x, double z) {
            double top = top(), h = 2.8;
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

        /** A bolt thrower on its post: the stock, two sprung arms drawn back, and a bolt in the groove until it shoots. */
        void boltThrower(double z) {
            double top = top(), y = top + 0.72, draw = 0.26 * (1 - arm);
            box(0, top + 0.05, z, 0.3, 0.05, 0.3, Role.DARK_WOOD);
            box(0, top + 0.36, z, 0.08, 0.3, 0.08, Role.DARK_WOOD);
            for (int s = -1; s <= 1; s += 2) rodYZ(0, top + 0.08, z + s * 0.28, top + 0.5, z, 0.045, Role.WOOD);
            box(0, y, z, 0.07, 0.06, 0.6, Role.WOOD);
            box(0, y, z + 0.36, 0.24, 0.1, 0.06, Role.DARK_WOOD);
            for (int s = -1; s <= 1; s += 2) {
                box(s * 0.2, y, z + 0.36, 0.06, 0.14, 0.08, Role.ROPE);
                double x0 = s * 0.2, x1 = s * 0.62, z0 = z + 0.36, z1 = z0 - draw - 0.05;
                yawed((x0 + x1) / 2, y, (z0 + z1) / 2, 0.035, 0.035, Math.hypot(x1 - x0, z1 - z0) / 2, Role.DARK_WOOD, Math.atan2(x1 - x0, z1 - z0));
                double back = z1 - 0.35 * (1 - arm);
                yawed(x1 / 2, y + 0.03, (z1 + back) / 2, 0.012, 0.012, Math.hypot(x1, z1 - back) / 2, Role.ROPE, Math.atan2(x1, z1 - back));
            }
            if (arm < 0.3) {
                box(0, y + 0.09, z + 0.15, 0.025, 0.025, 0.5, Role.WOOD);
                box(0, y + 0.09, z + 0.68, 0.045, 0.045, 0.06, Role.IRON);
            }
            barX(0, y - 0.02, z - 0.52, 0.2, 0.04, Role.IRON, arm * 2);
            for (int s = -1; s <= 1; s += 2) box(s * 0.16, top + 0.12, z - 0.42, 0.02, 0.02, 0.3, Role.WOOD); // spare bolts
        }

        /** How tall a siege tower stands over the ground: up to a town's wall walk. */
        static final double TOWER = 5.6;

        /** A siege tower over the front of the wagon: four posts, floors joined by a ladder, hides on three sides, and a bridge that drops on the wall. */
        void siegeTower() {
            double z0 = -hl * 0.1, z1 = hl + 0.25, w = hw + 0.04, mid = (z0 + z1) / 2, half = (z1 - z0) / 2, base = 0.35;
            for (int sx = -1; sx <= 1; sx += 2) for (double z : new double[]{z0, z1}) box(sx * w, (base + TOWER) / 2, z, 0.07, (TOWER - base) / 2, 0.07, Role.DARK_WOOD);
            for (double y : new double[]{2.6, 4.2}) {
                box(0, y, mid, w, 0.05, half, Role.WOOD);
                for (int sx = -1; sx <= 1; sx += 2) box(sx * w, y - 0.1, mid, 0.05, 0.07, half, Role.DARK_WOOD);
            }
            // Boards with hides over them; the crew's level below stays open.
            for (int sx = -1; sx <= 1; sx += 2) {
                box(sx * (w + 0.03), 3.4, mid, 0.03, 0.78, half - 0.04, Role.WOOD);
                box(sx * (w + 0.07), 3.55, mid, 0.015, 0.5, half * 0.7, Role.PAINT);
                rodYZ(sx * (w + 0.02), 1.1, z0, 2.5, z1, 0.045, Role.DARK_WOOD);
                rodYZ(sx * (w + 0.02), 1.1, z1, 2.5, z0, 0.045, Role.DARK_WOOD);
                box(sx * w, 4.75, mid, 0.03, 0.5, half, Role.WOOD); // the top's side walls
            }
            box(0, 3.4, z1 + 0.03, w, 0.78, 0.03, Role.WOOD);
            box(0, 3.5, z1 + 0.07, w * 0.6, 0.45, 0.015, Role.ACCENT);
            // The ladder up the back.
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.2, 2.6, z0 - 0.1, 0.03, 1.7, 0.03, Role.DARK_WOOD);
            for (double y = 1.1; y < 4.2; y += 0.3) box(0, y, z0 - 0.1, 0.2, 0.02, 0.02, Role.WOOD);
            // The bridge, hinged at the top floor: up against the front until it drops.
            double turn = arm * PI / 2, len = 0.65, cy = 4.25 + Math.cos(turn) * len, cz = z1 + 0.06 + Math.sin(turn) * len;
            box(0, cy, cz, w - 0.1, len, 0.04, Role.WOOD, turn, 0);
            for (int sx = -1; sx <= 1; sx += 2) rodYZ(sx * (w - 0.08), TOWER - 0.1, z1, 4.25 + 2 * Math.cos(turn) * len, z1 + 0.06 + 2 * Math.sin(turn) * len, 0.015, Role.ROPE);
            box(0, TOWER - 0.05, z0, w, 0.05, 0.05, Role.DARK_WOOD);
            box(0, TOWER - 0.05, z1, w, 0.05, 0.05, Role.DARK_WOOD);
        }

        void engine(double z) {
            engine(top(), z);
        }

        void engine(double top, double z) {
            double spin = moving ? t * 0.3 : 0;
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
            // A boat narrows to its ends: its roof is shorter, on posts that stand on the hull.
            double post = sea ? hl * 0.55 : hl - 0.18, px = sea ? width(0.55) - 0.04 : hw - 0.06, len = sea ? hl * 0.65 : hl;
            for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
                box(sx * px, deck + 0.6, sz * post, 0.05, 0.6, 0.05, Role.DARK_WOOD);
            for (int sz = -1; sz <= 1; sz += 2) box(0, eave, sz * hl * 0.4, hw, 0.04, 0.04, Role.DARK_WOOD);
            Role roof = !d.on(Mount.SIDES).isEmpty() && d.on(Mount.SIDES).get(0).plating() ? plateRole(Mount.SIDES)
                    : d.looks().at(VehicleLooks.Anchor.TOP) == VehicleLooks.Trim.AWNING ? Role.CLOTH : Role.PAINT;
            for (int sx = -1; sx <= 1; sx += 2) {
                double a = Math.atan2(ridge - eave, -sx * w);
                double cx = sx * w / 2, cy = (eave + ridge) / 2, half = Math.hypot(w, ridge - eave) / 2;
                box(cx, cy, 0, half, 0.035, len + 0.12, roof, 0, a);
            }
            box(0, ridge + 0.03, 0, 0.06, 0.05, len + 0.16, Role.DARK_WOOD);
            // The log, slung on ropes, banded and iron-headed. Each strike draws it back and drives it forward.
            double swing = moving ? Math.sin(t * 0.2) * 0.06 : 0;
            if (arm > 0) swing = arm < 0.7 ? -0.4 * arm / 0.7 : -0.4 + 0.65 * (arm - 0.7) / 0.3;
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

        Role plateRole(Mount m) {
            return d.hasOn(VehiclePart.DIAMOND_PLATING, m) ? Role.DIAMOND : Role.PLATE;
        }

        boolean plated(Mount m) {
            return d.hasOn(VehiclePart.IRON_PLATING, m) || d.hasOn(VehiclePart.DIAMOND_PLATING, m);
        }

        /** Riveted plates along both sides. */
        void sidePlating() {
            Role r = plateRole(Mount.SIDES);
            double out = 0.045;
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
                        box(sx * (hw + out + 0.03), deck + 0.22, -hl + len * (i + 0.5), 0.015, 0.25, len / 2 - 0.02, r);
            }
        }

        /** A plated breastwork across the front: a shield wall for the crew at a gate, or plates round the bow. */
        void frontPlating() {
            Role r = plateRole(Mount.FRONT);
            if (sea) {
                for (int sx = -1; sx <= 1; sx += 2)
                    for (double u0 : new double[]{0.45, 0.65, 0.82}) {
                        double u1 = Math.min(0.98, u0 + 0.18);
                        double g = gunwale((u0 + u1) / 2) - 0.04, b = bottom((u0 + u1) / 2) + 0.1;
                        plankXZ(sx * (width(u0) + 0.045), u0 * hl, sx * (width(u1) + 0.045), u1 * hl, (g + b) / 2, (g - b) / 2, 0.015, r, -0.01);
                    }
            } else {
                double z = hl + 0.09;
                box(0, deck + 0.42, z, hw - 0.02, 0.38, 0.015, r);
                for (int sx = -1; sx <= 1; sx += 2) {
                    box(sx * (hw - 0.02), deck + 0.42, z - 0.12, 0.015, 0.38, 0.12, r);
                    box(sx * hw * 0.5, deck + 0.9, z, 0.08, 0.1, 0.02, r); // crenels to look over
                }
                box(0, deck + 0.9, z, 0.08, 0.1, 0.02, r);
            }
        }

        /** A rack hung off the tail for a crate or the engine. */
        void rear(VehiclePart p) {
            if (sea) {
                double z = -hl * 0.62, base = bottom(-0.62) + 0.07;
                if (p == VehiclePart.CARGO_CRATE) crate(base, z, 1, 0.75);
                else engine(base, z);
                return;
            }
            double z = -hl - 0.36, base = deck - 0.12;
            for (int sx = -1; sx <= 1; sx += 2) {
                box(sx * (hw - 0.16), base - 0.02, -hl - 0.22, 0.05, 0.05, 0.3, Role.DARK_WOOD);
                rodYZ(sx * (hw - 0.16), deck + 0.35, -hl - 0.02, base, -hl - 0.48, 0.025, Role.IRON);
            }
            box(0, base + 0.02, z, hw * 0.7, 0.03, 0.26, Role.WOOD);
            if (p == VehiclePart.CARGO_CRATE) crate(base + 0.05, z, 0, 0.8);
            else engine(base + 0.05, z);
        }

        // ---- trim --------------------------------------------------------------------------------------------------

        /** Where an anchor sits: x, base y and z, and which way is out (+1 or -1 along its axis). */
        double[] anchorAt(VehicleLooks.Anchor a) {
            return switch (a) {
                case FRONT -> sea ? new double[]{0, gunwale(1) + 0.2, hl + 0.18, 1} : new double[]{0, deck + 0.3, hl + 0.05, 1};
                case BACK -> sea ? new double[]{0, gunwale(-1) + 0.05, -hl - 0.05, -1} : new double[]{0, deck + 0.5, -hl - 0.04, -1};
                case LEFT -> new double[]{-1, sea ? gunwale(0) : deck + 0.5, 0, -1};
                case RIGHT -> new double[]{1, sea ? gunwale(0) : deck + 0.5, 0, 1};
                case TOP -> new double[]{0, sea ? gunwale(0) : deck + 0.5, 0, 1};
            };
        }

        void figurehead(VehicleLooks.Anchor a) {
            double[] at = anchorAt(a);
            double dir = at[3], by = at[1], bz = at[2];
            double hy = by + 0.42, hz = bz + 0.24 * dir;
            rodYZ(0, by, bz, hy, hz, 0.07, Role.ACCENT); // neck
            box(0, hy, hz + 0.02 * dir, 0.11, 0.11, 0.14, Role.PAINT); // head
            box(0, hy - 0.03, hz + 0.2 * dir, 0.07, 0.06, 0.08, Role.ACCENT); // snout
            for (int sx = -1; sx <= 1; sx += 2) box(sx * 0.11, hy + 0.03, hz + 0.07 * dir, 0.012, 0.025, 0.025, Role.COPPER); // eyes
            box(0, hy + 0.14, hz - 0.04 * dir, 0.02, 0.06, 0.12, Role.ACCENT); // comb
        }

        /** A lantern on a hooked post, at a corner of the front or back, or midway along a side. */
        void lantern(VehicleLooks.Anchor a) {
            double x, z, hx, hz, base;
            switch (a) {
                case FRONT, BACK -> {
                    double dir = a == VehicleLooks.Anchor.FRONT ? 1 : -1;
                    x = (sea ? width(dir * 0.8) : hw) * 0.78;
                    z = dir * (sea ? hl * 0.8 : hl - 0.06);
                    hx = x;
                    hz = z + 0.22 * dir;
                    base = sea ? gunwale(dir * 0.8) : deck + 0.4;
                }
                default -> {
                    double sx = a == VehicleLooks.Anchor.LEFT ? -1 : 1;
                    x = sx * ((sea ? width(0) : hw) + 0.04);
                    z = sea ? -hl * 0.25 : hl * 0.15;
                    hx = x + sx * 0.22;
                    hz = z;
                    base = sea ? gunwale(-0.25) : deck + 0.4;
                }
            }
            double top = base + 1.0;
            box(x, (base + top) / 2, z, 0.03, (top - base) / 2, 0.03, Role.DARK_WOOD);
            box((x + hx) / 2, top, (z + hz) / 2, Math.max(0.025, Math.abs(hx - x) / 2), 0.025, Math.max(0.025, Math.abs(hz - z) / 2), Role.IRON);
            box(hx, top - 0.08, hz, 0.012, 0.08, 0.012, Role.IRON);
            box(hx, top - 0.3, hz, 0.09, 0.12, 0.09, Role.GLOW);
            box(hx, top - 0.16, hz, 0.1, 0.025, 0.1, Role.IRON);
            box(hx, top - 0.44, hz, 0.1, 0.02, 0.1, Role.IRON);
        }

        void awning() {
            if (d.has(VehiclePart.RAM) || d.has(VehiclePart.SIEGE_TOWER)) return; // the roof already shades the crew
            if (sea || d.has(VehiclePart.CATAPULT) || d.has(VehiclePart.BOLT_THROWER) || !d.on(Mount.MAST).isEmpty() && !d.chassis().heavy()) {
                // A flat canopy over the helm on four poles.
                double z = sea ? -hl * 0.62 : hl - 0.3, w = sea ? width(-0.62) : hw, base = sea ? gunwale(-0.62) : deck + 0.5, y = base + 1.0;
                for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
                    box(sx * (w - 0.05), (base + y) / 2, z + sz * 0.3, 0.025, (y - base) / 2, 0.025, Role.DARK_WOOD);
                for (int sx = -1; sx <= 1; sx += 2) box(sx * w * 0.5, y + 0.08, z, w * 0.52, 0.02, 0.38, Role.CLOTH, 0, sx * -0.22);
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

        /** A string of little swallowtail flags: stem to stern overhead, or along one side's rail. */
        void bunting(VehicleLooks.Anchor a) {
            double x0, x1, z0, z1, y0;
            if (a == VehicleLooks.Anchor.TOP) {
                x0 = x1 = 0;
                z0 = hl + 0.1;
                z1 = -hl - 0.05;
                y0 = (sea ? gunwale(0) : deck + 0.5) + (d.has(VehiclePart.SAIL) || !d.on(Mount.MAST).isEmpty() ? 1.6 : 1.1);
            } else {
                double sx = a == VehicleLooks.Anchor.LEFT ? -1 : 1;
                x0 = x1 = sx * ((sea ? width(0) : hw) + 0.06);
                z0 = hl * 0.85;
                z1 = -hl * 0.85;
                y0 = (sea ? gunwale(0) : deck + 0.5) + 0.35;
            }
            int n = (int) Math.round(Math.abs(z0 - z1) / 0.3);
            for (int i = 0; i <= n; i++) {
                double f = (double) i / n, z = z0 + (z1 - z0) * f;
                double sag = 0.18 * 4 * f * (1 - f), y = y0 - sag;
                if (i < n) {
                    double zn = z0 + (z1 - z0) * (i + 1.0) / n, fn = (i + 1.0) / n, yn = y0 - 0.18 * 4 * fn * (1 - fn);
                    rodYZ(x0, y, z, yn, zn, 0.008, Role.ROPE);
                }
                if (i > 0 && i < n) box(x0, y - 0.09, z, 0.004, 0.08, 0.06, i % 2 == 0 ? Role.BANNER : Role.CLOTH);
            }
            if (a == VehicleLooks.Anchor.TOP)
                for (double z : new double[]{z0, z1}) {
                    double base = sea ? gunwale(Math.signum(z)) : deck + 0.4;
                    if (Math.abs(z) > hl - 0.2 && !(z > 0 && sea)) box(0, (base + y0) / 2, z, 0.025, (y0 - base) / 2, 0.025, Role.DARK_WOOD);
                }
        }

        /** Round shields hung along one side's rail. */
        void shields(VehicleLooks.Anchor a) {
            double sx = a == VehicleLooks.Anchor.LEFT ? -1 : 1;
            int n = d.chassis().heavy() ? 5 : 3;
            double off = plated(Mount.SIDES) ? 0.13 : 0.07;
            for (int i = 0; i < n; i++) {
                double z = -hl * 0.7 + i * (hl * 1.4 / (n - 1)), u = z / hl;
                double x = sx * ((sea ? width(u) : hw) + off), y = sea ? gunwale(u) - 0.02 : deck + 0.38;
                box(x, y, z, 0.004, 0.2, 0.2, Role.SHIELD, Math.PI / 8 * i, 0);
                box(x + sx * 0.01, y, z, 0.004, 0.2, 0.2, Role.SHIELD, Math.PI / 8 * i, 0);
                box(x + sx * 0.03, y, z, 0.02, 0.05, 0.05, Role.IRON); // boss
            }
        }

        /** A ship's bell under a little yoke. */
        void bell(VehicleLooks.Anchor a) {
            double[] at = anchorAt(a);
            double dir = at[3], z = at[2] - dir * (sea ? 0.35 : 0.1), x = sea ? 0 : -hw * 0.6, base = sea ? gunwale(dir * 0.85) : deck + 0.5;
            if (!sea && a == VehicleLooks.Anchor.FRONT) z = hl - 0.06;
            double top = base + 0.75;
            for (int sx = -1; sx <= 1; sx += 2) box(x + sx * 0.16, (base + top) / 2, z, 0.025, (top - base) / 2, 0.025, Role.DARK_WOOD);
            box(x, top, z, 0.2, 0.03, 0.03, Role.DARK_WOOD);
            double swing = moving ? Math.sin(t * 0.25) * 0.25 : 0;
            box(x, top - 0.16, z, 0.1, 0.12, 0.1, Role.GOLD, swing, 0);
            box(x, top - 0.3, z, 0.13, 0.03, 0.13, Role.GOLD, swing, 0);
        }

        /** The spot to mark a mount in the Workshop: place {@code index} of {@code m}. */
        double[] mountAt(Mount m, int index) {
            return switch (m) {
                case UNDER -> new double[]{hw + 0.15, 0.45, d.chassis().heavy() ? -hl * 0.6 : -0.05};
                case FRONT -> sea ? new double[]{0, gunwale(1), hl} : new double[]{0, deck + 0.4, hl + 0.15};
                case DECK -> {
                    int n = m.room(d.chassis());
                    double z0 = sea ? -hl * 0.38 : -hl + 0.38, z1 = sea ? hl * 0.05 : hl - 0.62;
                    double z = n == 1 ? (z0 + z1) / 2 : z0 + index * (z1 - z0) / (n - 1);
                    yield new double[]{0, top() + 0.5, z};
                }
                case SIDES -> new double[]{(sea ? width(0) : hw) + 0.1, sea ? deck * 0.7 : deck + 0.3, 0};
                case MAST -> sea ? new double[]{0, deck + 1.6, hl * 0.3} : new double[]{-hw * 0.55, deck + 1.6, hl * 0.05};
                case REAR -> sea ? new double[]{0, top() + 0.4, -hl * 0.62} : new double[]{0, deck + 0.15, -hl - 0.36};
            };
        }

        List<Piece> build() {
            if (sea) hull();
            else bed();
            if (d.has(VehiclePart.WHEELS)) wheels();
            if (d.has(VehiclePart.LEGS)) legs();
            if (!sea && !d.has(VehiclePart.SPRING_ENGINE) && !d.has(VehiclePart.LEGS) && !d.has(VehiclePart.RAM)) hitch();

            // Mast: a sail on a boat, or a banner (a boat's at the mast step, a land vehicle's beside the bench).
            for (VehiclePart p : d.on(Mount.MAST)) {
                if (p == VehiclePart.SAIL) sail();
                else if (p == VehiclePart.BANNER_MAST) bannerMast(sea ? 0 : -hw * 0.55, sea ? hl * 0.3 : hl * 0.05);
            }
            // Sides: oars or plating.
            for (VehiclePart p : d.on(Mount.SIDES)) {
                if (p == VehiclePart.OARS) oars();
                else if (p.plating()) sidePlating();
            }
            // Deck, back to front: crates, catapult, engine.
            List<VehiclePart> deckParts = d.on(Mount.DECK);
            double z0 = sea ? -hl * 0.38 : -hl + 0.38, z1 = sea ? hl * 0.05 : hl - 0.62;
            if (sea && d.on(Mount.MAST).isEmpty()) z1 = hl * 0.4;
            int crates = 0;
            for (int i = 0; i < deckParts.size(); i++) {
                double z = deckParts.size() == 1 ? (z0 + z1) / 2 : z0 + i * (z1 - z0) / (deckParts.size() - 1);
                switch (deckParts.get(i)) {
                    case CARGO_CRATE -> crate(z, crates++);
                    case CATAPULT -> catapult(z);
                    case BOLT_THROWER -> boltThrower(z);
                    case SPRING_ENGINE -> engine(z);
                    default -> {}
                }
            }
            for (VehiclePart p : d.on(Mount.REAR)) rear(p);
            for (VehiclePart p : d.on(Mount.FRONT)) {
                if (p == VehiclePart.RAM) ram();
                else if (p == VehiclePart.SIEGE_TOWER) siegeTower();
                else if (p.plating()) frontPlating();
            }
            for (VehicleLooks.Placed t : d.looks().trims()) {
                switch (t.trim()) {
                    case FIGUREHEAD -> figurehead(t.anchor());
                    case LANTERN -> lantern(t.anchor());
                    case AWNING -> awning();
                    case BUNTING -> bunting(t.anchor());
                    case SHIELDS -> shields(t.anchor());
                    case BELL -> bell(t.anchor());
                    default -> {}
                }
            }
            return out;
        }
    }

    /** Where to mark place {@code index} of a mount on this design, in vehicle space: x, y, z. */
    public static double[] mountPoint(VehicleDesign d, Mount m, int index) {
        return new Build(d, 0, false, 0).mountAt(m, index);
    }

    /** Where to mark a trim anchor on this design, in vehicle space: x, y, z. */
    public static double[] anchorPoint(VehicleDesign d, VehicleLooks.Anchor a) {
        Build b = new Build(d, 0, false, 0);
        double[] at = b.anchorAt(a);
        return switch (a) {
            case LEFT, RIGHT -> new double[]{at[0] * ((b.sea ? b.width(0) : b.hw) + 0.1), at[1] + 0.2, 0};
            case TOP -> new double[]{0, at[1] + 1.1, 0};
            default -> new double[]{at[0], at[1] + 0.2, at[2]};
        };
    }

    /**
     * The boxes for a design. {@code t} is the animation clock in ticks (legs step, oars and wheels turn while
     * {@code moving}); {@code arm} is the catapult arm's swing, 0 cocked to 1 thrown, or the ram's strike, 0 at rest
     * through drawn back to driven home at 1.
     */
    public static List<Piece> pieces(VehicleDesign d, double t, boolean moving, double arm) {
        return new Build(d, t, moving, arm).build();
    }
}

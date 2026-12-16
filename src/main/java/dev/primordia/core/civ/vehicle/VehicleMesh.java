package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * A vehicle as boxes, like creatures (research 5: "box-mesh entities"). Pure, so the shapes can be checked without a
 * client. Vehicle space: origin at the ground under its middle, +z forward, +y up, +x right.
 *
 * <p>Stat parts are drawn in fixed materials (a ram is always an iron-capped log, plating always iron or diamond), so
 * they read from a distance; only the body, sail and banner take the paint.
 */
public final class VehicleMesh {
    private VehicleMesh() {}

    /** What colours a box: the two paints, or a fixed material. */
    public enum Role {
        /** Painted wood in the body colour. */ PAINT,
        /** Painted wood in the second colour. */ ACCENT,
        /** Sail and awning cloth in the second colour. */ CLOTH,
        /** Banner cloth in the body colour. */ BANNER,
        WOOD, DARK_WOOD, IRON, DIAMOND, COPPER, REDSTONE,
        /** The crest, on cloth. */ CREST,
        /** A lit lantern. */ GLOW
    }

    /** An axis-aligned box: centre and half sizes in blocks. {@code turn} tilts it about x (radians), for arms and oars. */
    public record Piece(double x, double y, double z, double hx, double hy, double hz, Role role, double turn) {
        public Piece(double x, double y, double z, double hx, double hy, double hz, Role role) {
            this(x, y, z, hx, hy, hz, role, 0);
        }
    }

    /** Half width, half length and deck height of each chassis. */
    public record Frame(double hw, double hl, double deck) {}

    public static Frame frame(VehiclePart chassis) {
        return switch (chassis) {
            case CART -> new Frame(0.7, 1.0, 0.75);
            case WAGON -> new Frame(1.0, 1.6, 0.9);
            case SKIFF -> new Frame(0.7, 1.3, 0.45);
            case BARGE -> new Frame(1.2, 1.8, 0.55);
            default -> new Frame(0.7, 1.0, 0.75);
        };
    }

    /**
     * The boxes for a design. {@code t} is the animation clock in ticks (legs step, oars and wheels turn while
     * {@code moving}); {@code arm} is the catapult arm's swing, 0 cocked to 1 thrown.
     */
    public static List<Piece> pieces(VehicleDesign d, double t, boolean moving, double arm) {
        List<Piece> out = new ArrayList<>();
        Frame f = frame(d.chassis());
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        double hw = f.hw(), hl = f.hl(), deck = f.deck();

        if (sea) {
            // Hull: a floor, two sides and a stepped bow.
            out.add(new Piece(0, deck * 0.25, -0.1, hw - 0.1, deck * 0.25, hl - 0.1, Role.PAINT));
            out.add(new Piece(-hw + 0.08, deck * 0.6, -0.1, 0.08, deck * 0.4, hl - 0.1, Role.PAINT));
            out.add(new Piece(hw - 0.08, deck * 0.6, -0.1, 0.08, deck * 0.4, hl - 0.1, Role.PAINT));
            out.add(new Piece(0, deck * 0.6, -hl + 0.02, hw - 0.1, deck * 0.4, 0.08, Role.PAINT));
            out.add(new Piece(0, deck * 0.55, hl - 0.05, hw * 0.6, deck * 0.45, 0.15, Role.PAINT));
            out.add(new Piece(0, deck * 0.65, hl + 0.15, hw * 0.25, deck * 0.35, 0.12, Role.ACCENT));
            out.add(new Piece(0, deck * 0.95, -0.1, hw - 0.02, 0.03, hl - 0.05, Role.DARK_WOOD)); // gunwale line
        } else {
            // Bed and rails.
            out.add(new Piece(0, deck, 0, hw, 0.08, hl, Role.PAINT));
            out.add(new Piece(-hw + 0.05, deck + 0.22, 0, 0.05, 0.16, hl, Role.ACCENT));
            out.add(new Piece(hw - 0.05, deck + 0.22, 0, 0.05, 0.16, hl, Role.ACCENT));
            out.add(new Piece(0, deck + 0.22, -hl + 0.05, hw, 0.16, 0.05, Role.ACCENT));
            out.add(new Piece(0, deck - 0.16, 0, 0.08, 0.08, hl * 0.9, Role.DARK_WOOD)); // spine beam
            // Driver's bench at the front.
            out.add(new Piece(0, deck + 0.2, hl - 0.25, hw * 0.8, 0.12, 0.2, Role.DARK_WOOD));
        }

        // Motion.
        if (d.has(VehiclePart.WHEELS)) {
            double r = deck * 0.55, spin = moving ? t * 0.25 : 0;
            for (double sx : new double[]{-1, 1}) for (double z : new double[]{hl * 0.6, -hl * 0.6}) {
                out.add(new Piece(sx * (hw + 0.08), r, z, 0.07, r, r, Role.DARK_WOOD, spin));
                out.add(new Piece(sx * (hw + 0.12), r, z, 0.04, 0.08, 0.08, Role.IRON));
            }
            out.add(new Piece(0, r, hl * 0.6, hw + 0.05, 0.04, 0.04, Role.IRON));
            out.add(new Piece(0, r, -hl * 0.6, hw + 0.05, 0.04, 0.04, Role.IRON));
        }
        if (d.has(VehiclePart.LEGS)) {
            int pairs = d.chassis().heavy() ? 3 : 2;
            for (int i = 0; i < pairs; i++) {
                double z = pairs == 1 ? 0 : hl * 0.75 - i * (hl * 1.5 / (pairs - 1));
                for (double sx : new double[]{-1, 1}) {
                    double phase = (i + (sx > 0 ? 1 : 0)) % 2 == 0 ? 0 : Math.PI;
                    double swing = moving ? Math.sin(t * 0.35 + phase) * 0.45 : 0;
                    out.add(new Piece(sx * (hw + 0.1), deck * 0.5, z, 0.08, deck * 0.5, 0.08, Role.IRON, swing));
                    out.add(new Piece(sx * (hw + 0.1), 0.05, z + Math.sin(swing) * deck * 0.5, 0.14, 0.05, 0.16, Role.IRON));
                }
            }
        }
        if (d.has(VehiclePart.SAIL)) {
            double mastH = d.chassis().heavy() ? 3.2 : 2.6;
            out.add(new Piece(0, deck + mastH / 2, 0.2, 0.07, mastH / 2, 0.07, Role.DARK_WOOD));
            out.add(new Piece(0, deck + mastH * 0.55, 0.12, hw * 0.95, mastH * 0.35, 0.03, Role.CLOTH));
            out.add(new Piece(0, deck + mastH * 0.92, 0.2, hw, 0.05, 0.05, Role.DARK_WOOD));
            if (d.looks().crest()) {
                out.add(new Piece(0, deck + mastH * 0.55, 0.08, 0.3, 0.3, 0.02, Role.CREST));
                out.add(new Piece(0, deck + mastH * 0.55, 0.16, 0.3, 0.3, 0.02, Role.CREST));
            }
        }
        if (d.has(VehiclePart.OARS)) {
            double sweep = moving ? Math.sin(t * 0.3) * 0.5 : 0;
            for (double sx : new double[]{-1, 1})
                out.add(new Piece(sx * (hw + 0.5), deck * 0.6, sweep * 0.4, 0.6, 0.04, 0.06, Role.WOOD, sweep));
        }

        // Deck parts, back to front: crates, mast, catapult, engine. The ram sits at the bow.
        List<VehiclePart> deckParts = new ArrayList<>();
        for (VehiclePart p : d.parts())
            if (p == VehiclePart.CARGO_CRATE || p == VehiclePart.BANNER_MAST || p == VehiclePart.CATAPULT || p == VehiclePart.SPRING_ENGINE)
                deckParts.add(p);
        double top = sea ? deck * 0.5 : deck + 0.08;
        double span = hl * 1.4;
        for (int i = 0; i < deckParts.size(); i++) {
            double z = deckParts.size() == 1 ? -hl * 0.2 : -hl * 0.7 + i * (span / Math.max(1, deckParts.size() - 1)) * 0.8;
            VehiclePart p = deckParts.get(i);
            switch (p) {
                case CARGO_CRATE -> {
                    out.add(new Piece(0, top + 0.3, z, hw * 0.7, 0.3, 0.3, Role.WOOD));
                    out.add(new Piece(0, top + 0.3, z, hw * 0.72, 0.05, 0.32, Role.DARK_WOOD));
                }
                case BANNER_MAST -> {
                    out.add(new Piece(-hw * 0.5, top + 1.6, z, 0.06, 1.6, 0.06, Role.COPPER));
                    out.add(new Piece(-hw * 0.5, top + 2.3, z - 0.45, 0.02, 0.8, 0.4, Role.BANNER));
                    if (d.looks().crest()) out.add(new Piece(-hw * 0.5 - 0.02, top + 2.4, z - 0.45, 0.01, 0.25, 0.25, Role.CREST));
                }
                case CATAPULT -> {
                    out.add(new Piece(-0.35, top + 0.35, z, 0.06, 0.35, 0.25, Role.WOOD));
                    out.add(new Piece(0.35, top + 0.35, z, 0.06, 0.35, 0.25, Role.WOOD));
                    out.add(new Piece(0, top + 0.6, z, 0.4, 0.05, 0.05, Role.IRON));
                    double swing = -1.1 + 2.0 * arm;
                    out.add(new Piece(0, top + 0.6, z - 0.4 * Math.cos(swing), 0.06, 0.06, 0.7, Role.DARK_WOOD, swing));
                    out.add(new Piece(0, top + 0.2, z, 0.3, 0.15, 0.3, Role.REDSTONE));
                }
                case SPRING_ENGINE -> {
                    out.add(new Piece(0, top + 0.25, z, 0.35, 0.25, 0.3, Role.IRON));
                    out.add(new Piece(0, top + 0.55, z, 0.12, 0.08, 0.12, Role.REDSTONE));
                }
                default -> {}
            }
        }
        if (d.has(VehiclePart.RAM)) {
            out.add(new Piece(0, top + 0.35, hl * 0.4, 0.2, 0.2, hl * 0.9, Role.DARK_WOOD));
            out.add(new Piece(0, top + 0.35, hl * 1.3 + 0.1, 0.28, 0.28, 0.2, Role.IRON));
            out.add(new Piece(0, top + 1.0, -hl * 0.45, hw * 0.8, 0.05, hl * 0.4, Role.DARK_WOOD)); // roof over the crew
        }
        int plates = d.count(VehiclePart.IRON_PLATING) + d.count(VehiclePart.DIAMOND_PLATING);
        if (plates > 0) {
            Role r = d.has(VehiclePart.DIAMOND_PLATING) ? Role.DIAMOND : Role.IRON;
            double y = sea ? deck * 0.55 : deck + 0.05;
            for (double sx : new double[]{-1, 1})
                out.add(new Piece(sx * (hw + 0.03), y, 0, 0.03, 0.2 + 0.05 * plates, hl * 0.85, r));
        }

        // Trim.
        switch (d.looks().trim()) {
            case FIGUREHEAD -> out.add(sea ? new Piece(0, deck * 0.95, hl + 0.3, 0.12, 0.2, 0.12, Role.ACCENT)
                    : new Piece(0, deck + 0.4, hl + 0.15, 0.14, 0.22, 0.14, Role.ACCENT));
            case LANTERN -> {
                out.add(new Piece(hw * 0.7, deck + 0.6, hl - 0.1, 0.03, 0.5, 0.03, Role.DARK_WOOD));
                out.add(new Piece(hw * 0.7, deck + 1.05, hl - 0.1, 0.1, 0.12, 0.1, Role.GLOW));
            }
            case AWNING -> {
                out.add(new Piece(0, deck + 1.4, -hl * 0.3, hw + 0.05, 0.03, hl * 0.55, Role.CLOTH));
                for (double sx : new double[]{-1, 1})
                    out.add(new Piece(sx * hw, deck + 0.75, -hl * 0.3 + hl * 0.5, 0.03, 0.65, 0.03, Role.DARK_WOOD));
            }
            default -> {}
        }
        return out;
    }
}

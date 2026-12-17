package dev.primordia.core.voyage;

import dev.primordia.core.civ.vehicle.VehicleMesh.Piece;
import dev.primordia.core.civ.vehicle.VehicleMesh.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * A ship's boxes, in the vehicle textures (Sky's call, 17 Dec: ships look like they belong in Minecraft, the way
 * Cobblemon's models sit next to vanilla). Chunky painted plates, a glass canopy, iron engines with a lit exhaust and
 * the Star Core set in gold behind the pilot. No organic shapes.
 *
 * <p>Rig space as {@code VehicleMesh}: +z forward, +y up, x to the right, the origin on the ground under the middle.
 */
public final class ShipMesh {
    private ShipMesh() {}

    /** Half length, half width and the height of the deck the seats sit on. */
    public record Frame(double hl, double hw, double deck) {}

    public static Frame frame(Hull h) {
        return switch (h) {
            case DART -> new Frame(1.3, 0.55, 0.6);
            case HAULER -> new Frame(1.7, 0.75, 0.7);
            case ARK -> new Frame(2.0, 0.85, 0.7);
        };
    }

    /**
     * Where a seat is, in rig space: the pilot at the front, then pairs behind.
     *
     * @param seat 0 for the pilot
     */
    public static double[] seat(Hull h, int seat) {
        Frame f = frame(h);
        double z = seat == 0 ? f.hl() * 0.35 : f.hl() * 0.35 - ((seat + 1) / 2) * 0.9;
        double x = seat == 0 ? 0 : (seat % 2 == 1 ? -0.35 : 0.35);
        return new double[]{x, f.deck(), z};
    }

    /**
     * The boxes. {@code t} is ticks (the exhaust pulses), {@code thrust} 0 to 1 (how bright the engines burn).
     */
    public static List<Piece> pieces(Hull h, double t, double thrust) {
        Frame f = frame(h);
        double hl = f.hl(), hw = f.hw();
        List<Piece> out = new ArrayList<>();
        // The body: a painted box on a darker keel, the nose in the second colour.
        out.add(new Piece(0, 0.45, 0, hw, 0.28, hl, Role.PAINT, 0));
        out.add(new Piece(0, 0.14, 0, hw * 0.8, 0.06, hl * 0.9, Role.PLATE, 0));
        out.add(new Piece(0, 0.42, hl + 0.2, hw * 0.72, 0.2, 0.2, Role.ACCENT, 0));
        out.add(new Piece(0, 0.38, hl + 0.46, hw * 0.4, 0.12, 0.08, Role.ACCENT, 0));
        // A stripe down each side.
        for (int s = -1; s <= 1; s += 2) out.add(new Piece(s * (hw + 0.01), 0.5, 0, 0.01, 0.06, hl * 0.9, Role.ACCENT, 0));
        // The canopy over the pilot; the Ark has a second one over the cabin.
        out.add(new Piece(0, 0.82, hl * 0.35, hw * 0.62, 0.13, 0.42, Role.DIAMOND, 0));
        if (h == Hull.ARK) out.add(new Piece(0, 0.82, -hl * 0.25, hw * 0.75, 0.13, 0.55, Role.DIAMOND, 0));
        // The Star Core, set in gold behind the pilot.
        out.add(new Piece(0, 0.8, -hl * 0.05 - (h == Hull.ARK ? 0.85 : 0.2), 0.16, 0.12, 0.16, Role.GOLD, 0));
        // Stub wings.
        double wing = h == Hull.DART ? 0.5 : 0.4;
        for (int s = -1; s <= 1; s += 2) {
            out.add(new Piece(s * (hw + wing), 0.42, -hl * 0.1, wing, 0.05, hl * 0.35, Role.PLATE, 0));
            out.add(new Piece(s * (hw + wing * 2 - 0.05), 0.52, -hl * 0.1 - 0.1, 0.05, 0.12, hl * 0.25, Role.ACCENT, 0));
        }
        // The tail fin.
        out.add(new Piece(0, 0.9, -hl + 0.3, 0.05, 0.22, 0.3, Role.ACCENT, 0));
        // Two engines, their exhaust lit by the thrust.
        double pulse = 0.85 + 0.15 * Math.sin(t * 0.9);
        double glow = 0.03 + 0.05 * Math.max(0, Math.min(1, thrust)) * pulse;
        for (int s = -1; s <= 1; s += 2) {
            out.add(new Piece(s * hw * 0.55, 0.45, -hl - 0.12, 0.2, 0.18, 0.2, Role.IRON, 0));
            out.add(new Piece(s * hw * 0.55, 0.45, -hl - 0.32 - glow, 0.13, 0.11, glow, Role.GLOW, 0));
        }
        // Skids to stand on.
        for (int s = -1; s <= 1; s += 2) {
            out.add(new Piece(s * hw * 0.8, 0.05, 0, 0.06, 0.05, hl * 0.75, Role.IRON, 0));
            out.add(new Piece(s * hw * 0.8, 0.12, hl * 0.5, 0.05, 0.06, 0.05, Role.IRON, 0));
            out.add(new Piece(s * hw * 0.8, 0.12, -hl * 0.5, 0.05, 0.06, 0.05, Role.IRON, 0));
        }
        // The Hauler's bay: crates lashed on the back.
        if (h == Hull.HAULER) {
            out.add(new Piece(-0.32, 0.95, -hl * 0.45, 0.3, 0.25, 0.3, Role.CRATE, 0));
            out.add(new Piece(0.32, 0.95, -hl * 0.45, 0.3, 0.25, 0.3, Role.CRATE, 0));
            out.add(new Piece(0, 1.22, -hl * 0.45, 0.62, 0.02, 0.04, Role.ROPE, 0));
        }
        return out;
    }
}

package dev.primordia.core.civ.war;

import dev.primordia.core.civ.vehicle.VehicleMesh.Piece;
import dev.primordia.core.civ.vehicle.VehicleMesh.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * The boxes of a city's siege engines, in the vehicles' materials ({@link dev.primordia.core.civ.vehicle.VehicleMesh}).
 * Local +z is the way the engine faces. {@code shot} runs from 0 (loaded) to 1 (just thrown); an engine that is
 * knocked out sags and has lost its string.
 */
public final class EngineMesh {
    private EngineMesh() {}

    public static List<Piece> pieces(EngineRules.Kind kind, double shot, boolean out) {
        List<Piece> p = new ArrayList<>();
        switch (kind) {
            case BALLISTA -> ballista(p, shot, out);
            case WALL_CATAPULT -> catapult(p, out ? 1 : shot, out);
            case FIRE_POTS -> pots(p, shot, out);
        }
        return p;
    }

    /** A rod between two points of one x, {@code h} its half thickness. */
    private static void rodYZ(List<Piece> p, double x, double y0, double z0, double y1, double z1, double h, Role r) {
        double dy = y1 - y0, dz = z1 - z0;
        p.add(new Piece(x, (y0 + y1) / 2, (z0 + z1) / 2, h, h, Math.hypot(dy, dz) / 2, r, Math.atan2(-dy, dz)));
    }

    /** A rod between two points of one height. */
    private static void rodXZ(List<Piece> p, double x0, double z0, double x1, double z1, double y, double h, Role r) {
        double dx = x1 - x0, dz = z1 - z0;
        p.add(new Piece((x0 + x1) / 2, y, (z0 + z1) / 2, h, h, Math.hypot(dx, dz) / 2, r, 0, 0, Math.atan2(dx, dz)));
    }

    private static void ballista(List<Piece> p, double shot, boolean out) {
        p.add(new Piece(0, 0.06, 0, 0.42, 0.06, 0.42, Role.DARK_WOOD));
        p.add(new Piece(0, 0.42, 0, 0.09, 0.36, 0.09, Role.DARK_WOOD));
        for (int s = -1; s <= 1; s += 2) rodYZ(p, 0, 0.1, s * 0.38, 0.6, 0, 0.05, Role.WOOD);
        double y = 0.86, dip = out ? 0.3 : 0;
        // The stock, its groove, and the two arms sprung from rope skeins.
        rodYZ(p, 0, y + dip * 0.4, -0.75, y - dip, 0.75, 0.08, Role.WOOD);
        double front = 0.45, fy = y - dip * 0.6;
        p.add(new Piece(0, fy, front, 0.3, 0.13, 0.07, Role.DARK_WOOD));
        double back = 0.1 + 0.3 * (1 - shot); // the arms are drawn back until it shoots
        for (int s = -1; s <= 1; s += 2) {
            p.add(new Piece(s * 0.24, fy, front, 0.07, 0.17, 0.09, Role.ROPE));
            rodXZ(p, s * 0.24, front, s * 0.85, front - (out ? 0.05 : back), fy, 0.045, Role.DARK_WOOD);
            if (!out) rodXZ(p, s * 0.85, front - back, 0, front - back - 0.45 * (1 - shot), fy + 0.03, 0.015, Role.ROPE);
        }
        if (!out && shot < 0.1) {
            rodYZ(p, 0, y + 0.11, -0.4, y + 0.11, 0.8, 0.03, Role.WOOD);
            p.add(new Piece(0, y + 0.11, 0.86, 0.05, 0.05, 0.08, Role.IRON));
        }
        p.add(new Piece(0, y + dip * 0.4, -0.7, 0.2, 0.06, 0.06, Role.IRON));
    }

    private static void catapult(List<Piece> p, double shot, boolean out) {
        for (int s = -1; s <= 1; s += 2) {
            p.add(new Piece(s * 0.5, 0.12, 0, 0.09, 0.12, 0.95, Role.DARK_WOOD));
            rodYZ(p, s * 0.5, 0.2, -0.6, 1.3, 0.1, 0.07, Role.WOOD);
            rodYZ(p, s * 0.5, 0.2, 0.75, 1.3, 0.1, 0.07, Role.WOOD);
        }
        for (double z : new double[]{-0.85, 0.85}) p.add(new Piece(0, 0.12, z, 0.45, 0.08, 0.08, Role.DARK_WOOD));
        p.add(new Piece(0, 1.3, 0.1, 0.6, 0.07, 0.07, Role.IRON));
        p.add(new Piece(0, 1.3, 0.1, 0.18, 0.13, 0.13, Role.ROPE));
        // The arm lies back loaded and stands up thrown; knocked out, it lies forward over the bar.
        double a = out ? -0.5 : Math.PI + 0.45 - shot * (Math.PI + 0.45 - 1.3), len = 1.35;
        double ty = 1.3 + Math.sin(a) * len, tz = 0.1 + Math.cos(a) * len;
        rodYZ(p, 0, 1.3 - Math.sin(a) * 0.25, 0.1 - Math.cos(a) * 0.25, ty, tz, 0.07, Role.DARK_WOOD);
        p.add(new Piece(0, ty, tz, 0.22, 0.09, 0.22, Role.WOOD));
        if (!out && shot < 0.1) p.add(new Piece(0, ty + 0.2, tz, 0.15, 0.15, 0.15, Role.STONE));
        for (double[] s : new double[][]{{0.85, -0.5}, {0.9, -0.15}, {0.82, 0.2}}) p.add(new Piece(s[0], 0.15, s[1], 0.15, 0.15, 0.15, Role.STONE));
    }

    private static void pots(List<Piece> p, double shot, boolean out) {
        // A rack leaning out over the gate, with a cauldron that tips forward as it pours.
        for (int s = -1; s <= 1; s += 2) {
            rodYZ(p, s * 0.42, 0, -0.35, 0.95, 0.1, 0.05, Role.DARK_WOOD);
            rodYZ(p, s * 0.42, 0, 0.4, 0.95, 0.1, 0.05, Role.DARK_WOOD);
        }
        p.add(new Piece(0, 0.95, 0.1, 0.5, 0.045, 0.045, Role.IRON));
        double tip = out ? 1.4 : shot * 1.2;
        double cy = 0.62, cz = 0.1 + Math.sin(tip) * 0.12;
        p.add(new Piece(0, cy, cz, 0.28, 0.24, 0.28, Role.IRON, tip));
        p.add(new Piece(0, cy + Math.cos(tip) * 0.24, cz + Math.sin(tip) * 0.24, 0.31, 0.04, 0.31, Role.COPPER, tip));
        if (!out) p.add(new Piece(0, cy + Math.cos(tip) * 0.27, cz + Math.sin(tip) * 0.27, 0.22, 0.03, 0.22, Role.GLOW, tip));
    }
}

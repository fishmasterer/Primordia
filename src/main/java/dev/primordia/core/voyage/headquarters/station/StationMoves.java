package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * What moves on a station. None of it is a block or an entity: the client draws it from the clock, so it costs the server and the
 * network nothing, and everyone sees the same. Boxes in blocks round a hinge of their own.
 */
public final class StationMoves {
    private StationMoves() {}

    /** A box round its part's hinge, in one colour, lit or not. */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1, int rgb, boolean lit) {}

    /**
     * Something that turns.
     *
     * @param x    its hinge, from the station's middle
     * @param axis 'x', 'y' or 'z': what it turns about
     * @param turn degrees a second for what goes round and round, or how far it swings each way
     * @param swing seconds for one swing there and back, or 0 for what goes round and round
     */
    public record Part(String id, double x, double y, double z, char axis, double turn, double swing, List<Box> boxes) {
        /** How far round it is, in degrees. */
        public double at(double seconds) {
            return swing > 0 ? turn * Math.sin(seconds * 2 * Math.PI / swing) : turn * seconds % 360;
        }
    }

    private static final int BRASS = 0xCE9050, PALE = 0xE8E2D6, DARK = 0x4C4E58, AMBER = 0xFFE4A8, GOLD = 0xF0C64A, GUN = 0x2E3038, EMBER = 0xFF5A36;

    /** What moves on a plan's station. */
    public static List<Part> of(HqKind kind, HqPlan plan) {
        List<Spot> guns = new ArrayList<>();
        plan.all(HqPlan.Use.GUN).forEach(g -> guns.add(new Spot("gun/" + (guns.size() + 1), g.x(), g.y(), g.z(), g.yaw())));
        return kind == HqKind.TRADER ? port(guns) : List.of();
    }

    /** The Port's: the ring of weights round the pillar, the needle on the pivot, two dishes and the four guns. */
    public static List<Part> port(List<Spot> spots) {
        List<Part> out = new ArrayList<>();
        List<Box> ring = new ArrayList<>();
        int n = 40;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, x = Math.cos(a) * 12, z = Math.sin(a) * 12;
            ring.add(new Box(x - 1, -0.6, z - 1, x + 1, 0.6, z + 1, i % 2 == 0 ? PALE : BRASS, false));
            if (i % 5 == 0) {
                ring.add(new Box(x - 1.3, -2.6, z - 1.3, x + 1.3, -0.6, z + 1.3, GOLD, false));
                ring.add(new Box(x - 0.8, -3.2, z - 0.8, x + 0.8, -2.6, z + 0.8, AMBER, true));
                ring.add(new Box(x - 0.5, 0.6, z - 0.5, x + 0.5, 1.3, z + 0.5, AMBER, true));
            }
        }
        for (int i = 0; i < 4; i++) for (int k = 5; k < 12; k++) {
            double x = i == 0 ? k : i == 1 ? -k : 0, z = i == 2 ? k : i == 3 ? -k : 0;
            ring.add(new Box(x - (i < 2 ? 0.5 : 0.35), -0.3, z - (i < 2 ? 0.35 : 0.5), x + (i < 2 ? 0.5 : 0.35), 0.3, z + (i < 2 ? 0.35 : 0.5), DARK, false));
        }
        out.add(new Part("ring", 0.5, 45.5, 0.5, 'y', 6, 0, ring));
        for (int s = -1; s <= 1; s += 2) out.add(new Part("needle", 0.5, 60.5, 0.5 + 7.3 * s, 'z', 14, 24, List.of(
                new Box(-0.6, -2, -0.3, 0.6, 13, 0.3, GOLD, false), new Box(-0.3, 13, -0.3, 0.3, 15, 0.3, AMBER, true), new Box(-1.6, -1.6, -0.4, 1.6, 1.6, 0.4, BRASS, false))));
        for (int s = -1; s <= 1; s += 2) {
            List<Box> dish = new ArrayList<>();
            for (int i = -4; i <= 4; i++) for (int k = -4; k <= 4; k++) if (i * i + k * k <= 18) {
                double d = (i * i + k * k) * 0.09;
                dish.add(new Box(i - 0.5, 2 + k - 0.5, d - 0.25, i + 0.5, 2 + k + 0.5, d + 0.25, i * i + k * k > 12 ? BRASS : PALE, false));
            }
            dish.add(new Box(-0.25, 1.75, 0, 0.25, 2.25, 3.4, DARK, false));
            dish.add(new Box(-0.5, 1.5, 3.4, 0.5, 2.5, 4, AMBER, true));
            dish.add(new Box(-0.5, -3, -0.8, 0.5, 2, -0.2, DARK, false));
            out.add(new Part("dish", 0.5 + 6 * s, 74, 0.5, 'y', 40, 60, dish));
        }
        for (Spot g : spots) if (g.kind().equals("gun")) {
            List<Box> barrel = new ArrayList<>();
            for (int s = -1; s <= 1; s += 2) {
                double m = 1.8 * s;
                barrel.add(new Box(m - 0.9, 1.5, 3, m + 0.9, 3.3, 9, GUN, false));
                barrel.add(new Box(m - 0.65, 1.75, 9, m + 0.65, 3.05, 16, GUN, false));
                barrel.add(new Box(m - 1, 1.4, 15, m + 1, 3.4, 17, GUN, false));
                barrel.add(new Box(m - 0.45, 1.95, 17, m + 0.45, 2.85, 17.2, EMBER, true));
                for (int i = 0; i < 3; i++) barrel.add(new Box(m - 1, 1.4, 4.5 + i * 1.6, m + 1, 3.4, 5 + i * 1.6, EMBER, true));
            }
            barrel.add(new Box(-3.6, 0, -4, 3.6, 4, 3, GUN, false));
            barrel.add(new Box(-2.6, 4, -3, 2.6, 5.2, 1.6, GUN, false));
            barrel.add(new Box(-3.7, 0.8, -4.1, 3.7, 1.3, 3.1, EMBER, true));
            barrel.add(new Box(-0.6, 5.2, -1.2, 0.6, 6, 0, EMBER, true));
            out.add(new Part(g.id(), g.x(), g.y() + 1, g.z(), 'y', 35, 90, turned(barrel, g.yaw())));
        }
        return out;
    }

    /** Boxes built facing south, turned to face a yaw of 0, 90, 180 or 270. */
    private static List<Box> turned(List<Box> in, float yaw) {
        List<Box> out = in;
        for (int i = 0; i < Math.round(yaw / 90); i++) out = out.stream().map(b -> new Box(-b.z1, b.y0, b.x0, -b.z0, b.y1, b.x1, b.rgb, b.lit)).toList();
        return out;
    }
}

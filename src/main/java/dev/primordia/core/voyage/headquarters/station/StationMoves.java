package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqState;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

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

    private static final int BRASS = 0xCE9050, PALE = 0xE8E2D6, DARK = 0x4C4E58, AMBER = 0xFFE4A8, GOLD = 0xF0C64A, GUN = 0x2E3038, EMBER = 0xFF5A36, COLD = 0xBFE4FF, YELLOW = 0xE8B020, BLACK = 0x26282E, COPPER = 0xBD6B4C, WHITE = 0xF2EEE6, SILVER = 0xC9CCD2;

    /** What moves on a plan's station. */
    public static List<Part> of(HqKind kind, HqPlan plan) {
        return of(kind, plan, HqState.BUSY, Set.of());
    }

    /** What moves as things stand: cranes stop for an attack, guns that are out hang dark, and what turned in a taken empire's own place is still. */
    public static List<Part> of(HqKind kind, HqPlan plan, HqState state, Set<Integer> gunsOut) {
        boolean war = state == HqState.ATTACKED;
        List<Part> all = new ArrayList<>();
        for (Part p : busy(kind, plan, war)) {
            if (p.id.startsWith("gun/")) {
                if (!war) all.add(p);
                else if (!gunsOut.contains(Integer.parseInt(p.id.substring(4)) - 1)) all.add(new Part(p.id, p.x, p.y, p.z, p.axis, 60, 24, p.boxes));
                else all.add(new Part(p.id, p.x, p.y - 1.5, p.z, p.axis, 0, 0, p.boxes.stream().filter(b -> !b.lit && b.y1 - b.y0 < 3).map(b -> new Box(b.x0, b.y0, b.z0, b.x1, b.y1, b.z1, BLACK, false)).toList()));
            } else if (war && p.id.equals("crane")) all.add(new Part(p.id, p.x, p.y, p.z, p.axis, 0, 0, p.boxes));
            else if (state == HqState.CONQUERED && OWN.contains(p.id)) all.add(new Part(p.id, p.x, p.y, p.z, p.axis, 0, 0, p.boxes.stream().map(b -> b.lit ? new Box(b.x0, b.y0, b.z0, b.x1, b.y1, b.z1, DARK, false) : b).toList()));
            else all.add(p);
        }
        return all;
    }

    /** What moves in an empire's own place. */
    private static final Set<String> OWN = Set.of("globe", "world", "heart", "lamps");

    private static List<Part> busy(HqKind kind, HqPlan plan, boolean war) {
        List<Spot> guns = new ArrayList<>();
        plan.all(HqPlan.Use.GUN).forEach(g -> guns.add(new Spot("gun/" + (guns.size() + 1), g.x(), g.y(), g.z(), g.yaw())));
        return switch (kind) {
            case TRADER -> port(guns);
            case SCHOLAR -> lens(guns);
            case BUILDER -> works(guns);
            case ENVOY -> round(guns, war);
            default -> List.of();
        };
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
        guns(out, spots);
        return out;
    }

    private static void guns(List<Part> out, List<Spot> spots) {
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
    }

    /** A ball of boxes, near enough round at any distance. */
    private static void ball(List<Box> out, double x, double y, double z, double r, int rgb, boolean lit) {
        out.add(new Box(x - r, y - r * 0.55, z - r * 0.55, x + r, y + r * 0.55, z + r * 0.55, rgb, lit));
        out.add(new Box(x - r * 0.55, y - r, z - r * 0.55, x + r * 0.55, y + r, z + r * 0.55, rgb, lit));
        out.add(new Box(x - r * 0.55, y - r * 0.55, z - r, x + r * 0.55, y + r * 0.55, z + r, rgb, lit));
        out.add(new Box(x - r * 0.8, y - r * 0.8, z - r * 0.8, x + r * 0.8, y + r * 0.8, z + r * 0.8, rgb, lit));
    }

    /** The Lens's: a globe over the way through the books with five worlds that go round it, each at its own pace, and the lights round the eye. */
    public static List<Part> lens(List<Spot> spots) {
        List<Part> out = new ArrayList<>();
        double y = 16.5;
        List<Box> sun = new ArrayList<>();
        ball(sun, 0, 0, 0, 1.5, AMBER, true);
        for (int i = 0; i < 24; i++) {
            double a = 2 * Math.PI * i / 24;
            sun.add(new Box(Math.cos(a) * 3 - 0.4, -0.15, Math.sin(a) * 3 - 0.4, Math.cos(a) * 3 + 0.4, 0.15, Math.sin(a) * 3 + 0.4, BRASS, false));
            sun.add(new Box(Math.cos(a) * 2.3 - 0.35, Math.sin(a) * 2.3 - 0.35, -0.15, Math.cos(a) * 2.3 + 0.35, Math.sin(a) * 2.3 + 0.35, 0.15, GOLD, false));
        }
        out.add(new Part("globe", 46.5, y, 0.5, 'y', 5, 0, sun));
        int[] rgb = {0xC97B4A, 0x5E9FD0, 0x7FB069, 0xD8C07A, 0x9C86C8};
        double[] far = {3.7, 4.6, 5.4, 6.1, 6.9}, big = {0.35, 0.5, 0.45, 0.6, 0.5};
        for (int i = 0; i < 5; i++) {
            List<Box> world = new ArrayList<>();
            ball(world, far[i], 0, 0, big[i], rgb[i], false);
            world.add(new Box(2, -0.08 - 0.12 * i, -0.08, far[i], 0.08 - 0.12 * i, 0.08, BRASS, false));
            if (i == 3) world.add(new Box(far[i] - 1, -0.06, -1, far[i] + 1, 0.06, 1, PALE, false));
            out.add(new Part("world", 46.5, y, 0.5, 'y', 24.0 / (i + 1), 0, world));
        }
        List<Box> lights = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            double a = 2 * Math.PI * i / 36, u = Math.cos(a) * 45, w = Math.sin(a) * 45;
            boolean lit = i % 3 == 0;
            lights.add(new Box(-0.6, u - 1.2, w - 1.2, 0.6, u + 1.2, w + 1.2, lit ? COLD : DARK, lit));
        }
        out.add(new Part("lights", EYE_X, 8.5, 0.5, 'x', 1.5, 0, lights));
        guns(out, spots);
        return out;
    }

    /** Where the lights go round the eye, just in front of its rim. */
    private static final double EYE_X = -35.5;

    /** The Works': three cranes that swing with a plate on the hook, and the furnace they'll fly by one day. */
    public static List<Part> works(List<Spot> spots) {
        List<Part> out = new ArrayList<>();
        double[] turn = {30, 40, 35}, swing = {70, 95, 55};
        float[] yaw = {0, 270, 0};
        int[] line = {13, 10, 18};
        for (int i = 0; i < WorksStation.CRANES.length; i++) {
            int[] at = WorksStation.CRANES[i];
            List<Box> jib = new ArrayList<>();
            int far = 26;
            for (int s = -1; s <= 1; s += 2) jib.add(new Box(s - 0.25, 0, -10, s + 0.25, 0.5, far, YELLOW, false));
            jib.add(new Box(-0.25, 2.2, -8, 0.25, 2.7, far - 2, YELLOW, false));
            for (int k = -9; k < far; k += 3) {
                jib.add(new Box(-1, 0.1, k - 0.15, 1, 0.4, k + 0.15, BLACK, false));
                jib.add(new Box(-0.15, 0.4, k - 0.15, 0.15, 2.3, k + 0.15, YELLOW, false));
            }
            jib.add(new Box(-1.8, -1.5, -11, 1.8, 1.8, -7, BLACK, false));
            jib.add(new Box(-0.4, 0, -0.4, 0.4, 6, 0.4, YELLOW, false));
            jib.add(new Box(-0.5, 6, -0.5, 0.5, 6.8, 0.5, EMBER, true));
            jib.add(new Box(-0.4, 0.5, far - 0.6, 0.4, 1.2, far + 0.2, EMBER, true));
            double hook = far - 5;
            jib.add(new Box(-1.3, -0.5, hook - 1, 1.3, 0, hook + 1, BLACK, false));
            jib.add(new Box(-0.1, -line[i], hook - 0.1, 0.1, -0.5, hook + 0.1, BLACK, false));
            jib.add(new Box(-3, -line[i] - 0.6, hook - 2, 3, -line[i], hook + 2, i == 1 ? COPPER : PALE, false));
            out.add(new Part("crane", at[0] + 0.5, at[1] + 6, at[2] + 0.5, 'y', turn[i], swing[i], turned(jib, yaw[i])));
        }
        List<Box> heart = new ArrayList<>();
        ball(heart, 0, 0, 0, 1.6, EMBER, true);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            heart.add(new Box(Math.cos(a) * 2.6 - 0.3, -1.4, Math.sin(a) * 2.6 - 0.3, Math.cos(a) * 2.6 + 0.3, 1.4, Math.sin(a) * 2.6 + 0.3, i % 2 == 0 ? AMBER : COPPER, i % 2 == 0));
        }
        out.add(new Part("heart", -3.5, 10.5, 0.5, 'y', 45, 0, heart));
        guns(out, spots);
        return out;
    }

    /** The Round's: eight small lamps of eight colours that go round one light over the table, and a hoop round the light on each side. */
    public static List<Part> round(List<Spot> spots, boolean war) {
        List<Part> out = new ArrayList<>();
        List<Box> ring = new ArrayList<>();
        int[] rgb = {0xF07613, 0xA12722, 0x158991, 0x70B919, 0xBD44B3, 0x3AAFD9, 0xF8C627, 0x792AAC};
        ball(ring, 0, 0, 0, 1.4, AMBER, true);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4 + Math.PI / 8;
            ball(ring, Math.cos(a) * 5, 0, Math.sin(a) * 5, 0.7, rgb[i], true);
        }
        out.add(new Part("lamps", 0.5, 13, 0.5, 'y', 9, 0, ring));
        for (int s = -1; s <= 1; s += 2) {
            List<Box> hoop = new ArrayList<>();
            for (int i = 0; i < 48; i++) {
                double a = 2 * Math.PI * i / 48, u = Math.cos(a) * 10, w = Math.sin(a) * 10;
                hoop.add(new Box(u - 0.75, w - 0.75, -0.5, u + 0.75, w + 0.75, 0.5, i % 6 == 0 ? AMBER : PALE, i % 6 == 0));
            }
            out.add(new Part("hoop", 0.5, s > 0 ? 33 : -26, 0.5, 'y', 12 * s, 0, hoop));
        }
        if (war) { // up out of their housings, and no longer polite
            guns(out, spots);
            for (Spot g : spots) for (int s = -1; s <= 1; s += 2) out.add(new Part("lid", g.x() + 5.2 * s, g.y() - 0.4, g.z(), 'y', 0, 0,
                    List.of(new Box(-0.4, 0, -3.4, 0.4, 3.2, 3.4, WHITE, false), new Box(-0.5, 3.2, -2.4, 0.5, 4, 2.4, SILVER, false))));
            return out;
        }
        // The guns, asleep: a white cap with a silver knob.
        for (Spot g : spots) if (g.kind().equals("gun")) {
            List<Box> cap = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                double r = 3.6 * Math.sqrt(1 - Math.pow(i / 4.2, 2));
                cap.add(new Box(-r, i * 0.9, -r * 0.5, r, i * 0.9 + 0.9, r * 0.5, WHITE, false));
                cap.add(new Box(-r * 0.5, i * 0.9, -r, r * 0.5, i * 0.9 + 0.9, r, WHITE, false));
                cap.add(new Box(-r * 0.8, i * 0.9, -r * 0.8, r * 0.8, i * 0.9 + 0.9, r * 0.8, WHITE, false));
            }
            cap.add(new Box(-0.5, 3.6, -0.5, 0.5, 4.4, 0.5, SILVER, false));
            out.add(new Part(g.id(), g.x(), g.y() + 1, g.z(), 'y', 0, 0, cap));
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

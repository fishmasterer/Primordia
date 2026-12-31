package dev.primordia.core.galaxy;

import dev.primordia.core.voyage.ship.FlightRules;
import dev.primordia.core.voyage.ship.SteerRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The way an autopilot flies through a system (docs/autopilot.md): round the sun's heat, other planets' air and an empire's
 * station, over a belt of asteroids, and to a stop beside what it was sent to, never into it. Pure, worked out afresh each
 * tick from where the ship is.
 */
public final class AutoRoute {
    private AutoRoute() {}

    /** Room left beside the edge of a planet's air, the sun's heat or a station, in blocks, on the way past. */
    public static final double ROOM = 14;
    /** How much further out than that it stops. */
    public static final double STAND = 12;
    /** How far ahead it looks for a belt to rise over, and the room it leaves over the highest rock. */
    static final double AHEAD = 260, OVER = 14;
    /** A rock reaches at most this far over the height its middle may lie at. */
    private static final double ROCK = 6;
    /** The steepest it climbs or sinks, as a share of its way. */
    private static final double STEEP = 0.5;
    /** Its share of full speed out of a place with things close on both sides. */
    private static final double SQUEEZED = 0.3;
    /** The course that means an empire's station, among bodies' ids. */
    public static final String STATION = "station";
    /** Without a course it stops this far short of the system's edge. */
    private static final double MARGIN = 150;

    /**
     * Where to stop: within {@code stop} blocks of a place.
     *
     * @param body the id of the planet it is, {@link #STATION}, or "" for a place in open space
     */
    public record Goal(double x, double y, double z, double stop, String body) {
        public double left(double px, double py, double pz) {
            return Math.max(0, Math.sqrt((px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z)) - stop);
        }
    }

    /** A station to keep clear of: its middle and how far from it its room reaches. */
    public record Station(double x, double y, double z, double reach) {}

    /** Something to go round, seen from above. */
    private record Block(double x, double z, double r) {
        double from(double px, double pz) { return Math.hypot(x - px, z - pz) - r; }

        double bearing(double px, double pz) { return Math.atan2(z - pz, x - px); }

        /** Half of how wide it looks from a place; from too close, everything that doesn't lead away from it. */
        double wide(double px, double pz) {
            double d = Math.hypot(x - px, z - pz);
            return d <= r ? Math.PI / 2 + Math.min(0.9, (r - d) / 20) : Math.asin(r / d);
        }

        /** Whether it is in the way for so many blocks from a place. */
        boolean blocks(double px, double pz, double dx, double dz, double far) {
            double ox = x - px, oz = z - pz, along = ox * dx + oz * dz, d = ox * ox + oz * oz, off = d - along * along;
            return along > 0 && off < r * r && (d < r * r || along - Math.sqrt(r * r - off) < far);
        }
    }

    /** To a body of this system: a planet, or nothing for a sun, a black hole, a giant or a body that isn't there. */
    public static Optional<Goal> to(SystemLayout s, String body, double gap) {
        return s.body(body).filter(SystemLayout.Body::planet).map(b -> new Goal(b.x(), b.y(), b.z(), b.air() + gap + ROOM + STAND, body));
    }

    public static Goal to(Station s, double gap) {
        return new Goal(s.x(), s.y(), s.z(), s.reach() + gap + ROOM + STAND, STATION);
    }

    /** Straight on, as far as there is nothing in the way and the system goes. Empty with something right ahead. */
    public static Optional<Goal> ahead(SystemLayout s, Optional<Station> station, double x, double y, double z, double yaw, double gap) {
        double a = Math.toRadians(yaw), dx = -Math.sin(a), dz = Math.cos(a), far = 0, most = SystemLayout.EDGE - MARGIN;
        double mx = SystemLayout.middleX(s.star()), mz = SystemLayout.middleZ(s.star());
        for (double go = 16; go < SystemLayout.CELL * 1.5; go += 16) {
            double px = x + dx * go, pz = z + dz * go;
            if (Math.abs(px - mx) > most || Math.abs(pz - mz) > most || blocks(s, station, "", gap + STAND).anyMatch(b -> Math.hypot(px - b.x, pz - b.z) < b.r)) break;
            far = go;
        }
        return far < 64 ? Optional.empty() : Optional.of(new Goal(x + dx * far, y, z + dz * far, 4, ""));
    }

    private static java.util.stream.Stream<Block> blocks(SystemLayout s, Optional<Station> station, String but, double gap) {
        return java.util.stream.Stream.concat(
                s.bodies().stream().filter(b -> !b.planet() || !b.id().equals(but))
                        .map(b -> new Block(b.x(), b.z(), (b.kind() == SystemLayout.Kind.SUN ? b.radius() * DeepRules.HOT + 10 : b.air()) + gap + ROOM)),
                station.filter(t -> !but.equals(STATION)).stream().map(t -> new Block(t.x(), t.z(), t.reach() + gap + ROOM)));
    }

    /**
     * Which way to fly now, 1 long, or shorter where it is to go slower. Balls are gone round and never over, as the sun is taller than the Deep; a belt is
     * gone over, as it goes all the way round.
     *
     * @param gap  how far off things the middle of the ship stays ({@link DeepRules#gap})
     * @param high how high the ship is
     */
    public static double[] way(SystemLayout s, Optional<Station> station, Goal to, double x, double y, double z, double gap, double high) {
        double gx = to.x - x, gz = to.z - z, far = Math.hypot(gx, gz);
        double dx = far < 1e-6 ? 0 : gx / far, dz = far < 1e-6 ? 0 : gz / far;
        double pace = 1;
        List<Block> all = blocks(s, station, to.body, gap).toList(), round = new ArrayList<>();
        for (Block b : all) if (b.blocks(x, z, dx, dz, Math.max(0, far - to.stop)) && (round.isEmpty() || b.from(x, z) < round.getFirst().from(x, z))) {
            round.clear();
            round.add(b);
        }
        if (!round.isEmpty()) {
            // Those that leave no room between them are gone round as one, as a planet close to its sun.
            for (int i = 0; i < round.size(); i++) for (Block b : all)
                if (!round.contains(b) && Math.hypot(b.x - round.get(i).x, b.z - round.get(i).z) < b.r + round.get(i).r) round.add(b);
            double[] turn = round(round, x, z, Math.atan2(dz, dx));
            dx = turn[0];
            dz = turn[1];
            pace = turn[2];
        }
        double level = over(s, x, z, dx, dz, Math.max(0, far - to.stop), high).stream().mapToObj(t -> y >= 0 ? t : -t).findFirst().orElse(to.y);
        // Balls are widest level with their middle: from between two of them it is up or down and out, and beside one it stays as high as it is.
        if (pace < 1) level = Math.copySign(Math.min(SystemLayout.HEIGHT - 20, Math.abs(y) + 70), y);
        else if (all.stream().anyMatch(b -> b.from(x, z) < 0)) level = y;
        double up = Math.max(-STEEP, Math.min(STEEP, (level - y) / 70)), len = Math.sqrt(dx * dx + dz * dz + up * up);
        return len < 1e-6 ? new double[]{0, 0, 0} : new double[]{dx / len * pace, up / len * pace, dz / len * pace};
    }

    /** The way past some things nearest to the way to the goal: along the edge of one of them, and into none of the others. */
    private static double[] round(List<Block> all, double x, double z, double goal) {
        double best = goal, least = Double.MAX_VALUE, pace = 1;
        for (Block b : all) for (int side = -1; side <= 1; side += 2) {
            double way = b.bearing(x, z) + side * b.wide(x, z), into = 0;
            for (Block o : all) if (o != b) into = Math.max(into, o.wide(x, z) - Math.abs(Math.IEEEremainder(way - o.bearing(x, z), Math.PI * 2)));
            double worth = (into > 1e-6 ? 10 + into * 10 : 0) + Math.abs(Math.IEEEremainder(way - goal, Math.PI * 2));
            if (worth < least) {
                least = worth;
                best = way;
                pace = into > 1e-6 ? SQUEEZED : 1;
            }
        }
        return new double[]{Math.cos(best), Math.sin(best), pace};
    }

    /** How far over the plane to be for the belt, if it is in or near one on the way. */
    private static java.util.OptionalDouble over(SystemLayout s, double x, double z, double dx, double dz, double left, double high) {
        if (s.belt().isEmpty()) return java.util.OptionalDouble.empty();
        SystemLayout.Belt b = s.belt().get();
        for (double go = 0; go <= Math.min(AHEAD, left + 16); go += 16)
            if (Math.abs(Math.hypot(x + dx * go - s.sun().x(), z + dz * go - s.sun().z()) - b.radius()) < b.half() + 24)
                return java.util.OptionalDouble.of(b.tall() + ROCK + OVER + high);
        return java.util.OptionalDouble.empty();
    }

    /** How a ship's nose lies and turns while it flies by itself. */
    public record Nose(double yaw, double pitch, double turning, double tipping) {}

    /** What the autopilot does in a tick: the nose after it, and the velocity. */
    public record Step(Nose nose, double[] velocity) {}

    /**
     * One tick of flying by itself, by the rules a pilot's ship flies by ({@link FlightRules}): it turns no faster, and
     * never boosts.
     *
     * @param cap  the most it turns in a tick, in degrees
     * @param left blocks still to go
     */
    public static Step fly(Nose n, double[] v, double[] way, FlightRules.Craft c, double cap, double left) {
        double pace = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), most = cap * FlightRules.turning(pace / Math.max(1e-6, c.top()));
        double slow = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
        double off = SteerRules.wrap(Math.toDegrees(Math.atan2(-way[0], way[2])) - n.yaw), down = -Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, way[1] / Math.max(1e-6, slow)))));
        double turning = SteerRules.turn(n.turning, off, most, c.swing()), tipping = SteerRules.turn(n.tipping, down - n.pitch, most, c.swing());
        Nose next = new Nose(n.yaw + turning, n.pitch + tipping, turning, tipping);
        // Slow until the nose has come round, and in good time before the end.
        double throttle = slow * Math.max(0.05, Math.pow(Math.max(0, Math.cos(Math.toRadians(off))), 3));
        throttle = Math.min(throttle, Math.max(0.08, left * 0.05 / Math.max(1e-6, c.top())));
        return new Step(next, FlightRules.fly(v, new FlightRules.Stick(throttle, 0, 0, next.yaw, next.pitch), c, false));
    }
}

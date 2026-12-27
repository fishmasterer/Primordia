package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How a vehicle of the air flies, and where it may not. A pilot's own game moves it by these rules, and the server holds each
 * move against them. All numbers are ours: speeds in blocks a second, heights over the ground under it.
 */
public final class AirRules {
    private AirRules() {}

    /** A balloon hovers and goes anywhere it likes, slowly. A plane needs a run to take off, and speed to stay up. */
    public enum Kind {
        BALLOON(40, 1.5, 1.5, 1), PLANE(64, 2, 3, 2);

        /** How high over the ground it goes, and how fast it climbs and sinks when told to, and sinks with nobody at the helm. */
        public final double ceiling, up, down, alone;

        Kind(double ceiling, double up, double down, double alone) {
            this.ceiling = ceiling;
            this.up = up;
            this.down = down;
            this.alone = alone;
        }
    }

    /** What sinks under a pilot who can't help it: a plane too slow to stay up, one that is knocked out, a balloon in a storm. */
    public static final double DROP = 2;
    /** A plane with nobody at the helm glides no faster than this, so it lands whole. */
    public static final double GLIDE = 4;
    /** Landing faster than this away from a road or water costs this share of a whole hull, and never the last of it. */
    public static final double SOFT = 4.5, BUMP = 0.1;
    /** Outside the wall of a city that isn't its town's, so far is only for its own town's siege. Nearer than a vehicle preaches from, so that a balloon can. */
    public static final int BY_WALL = 20;
    /** How far off a shut sky is told to the pilot's game: over 5 seconds of flight at full speed. */
    public static final int LOOK = 72;
    /** A pilot's messages may take it this much further than it flies, and save up this many ticks of it. */
    public static final double SPARE = 1.2;
    public static final int SAVED = 40;

    /** How a vehicle flies, if it does. */
    public static Optional<Kind> kind(ShipLayout l) {
        if (FrameStats.domain(l) != VehiclePart.Domain.AIR) return Optional.empty();
        return Optional.of(l.modules().stream().anyMatch(p -> VehicleParts.spec(p).map(s -> s.wing() > 0).orElse(false)) ? Kind.PLANE : Kind.BALLOON);
    }

    /** Whether it leaves the ground now, told to: never in a storm or under a shut sky, and a plane only with a run. */
    public static boolean lifts(Kind k, double speed, boolean storm, boolean shut) {
        return !storm && !shut && (k == Kind.BALLOON || speed >= VehicleTuning.TAKE_OFF - 1e-6);
    }

    /**
     * How fast it rises, or sinks, in the air.
     *
     * @param speed how fast it goes ahead
     * @param high  how far over the ground it is
     * @param lift  1 to climb, -1 to sink, 0 for neither
     * @param helm  whether someone can steer it
     * @param storm whether it thunders
     * @param shut  whether this sky is shut to it
     */
    public static double climb(Kind k, double speed, double high, int lift, boolean helm, boolean storm, boolean shut) {
        if (!helm) return -k.alone;
        if (k == Kind.PLANE && speed < VehicleTuning.TAKE_OFF - 0.2 || k == Kind.BALLOON && storm) return -DROP;
        if (lift < 0) return -k.down;
        return lift > 0 && high < k.ceiling && !shut ? k.up : 0;
    }

    /** What its speed ahead tends to in the air; a plane that isn't told to go on only slows down. */
    public static double ahead(Kind k, double top, double keys, boolean helm, double speed) {
        if (!helm) return k == Kind.PLANE ? Math.min(speed, GLIDE) : 0;
        return keys > 0 ? top : k == Kind.BALLOON ? keys < 0 ? -top * 0.35 : 0 : keys < 0 ? 0 : speed * 0.99;
    }

    /** What is left of a hull after a landing. */
    public static double landed(double hull, double most, double speed, boolean smooth) {
        if (smooth || speed <= SOFT || hull <= most * BUMP) return hull;
        return Math.max(most * BUMP, hull - most * BUMP);
    }

    /** How far a pilot's messages may take it one way, after another tick, where it goes {@code top} that way. */
    public static double refill(double saved, double top) {
        double tick = top / 20 * SPARE;
        return Math.min(saved + tick, tick * SAVED);
    }

    /** What a pilot's messages may still take it: level, up and down. Each is its own, so none is spent on another. */
    public static final class Purse {
        /** A step up on the ground is no climb; so high it may go by steps in a tick. */
        public static final double STEPS = 2;
        private double flat, up, down, steps = STEPS;

        /** Another tick of it. A slow vehicle may still be nudged about. */
        public void tick(Kind k, double top) {
            flat = refill(flat, Math.max(top, 1));
            up = refill(up, k.up);
            down = refill(down, Math.max(k.down, DROP));
            steps = STEPS;
        }

        /** Whether a move is within it, and if so takes it out. {@code aloft} is whether it is in the air as it starts. */
        public boolean spend(double level, double rise, boolean aloft) {
            double climbs = Math.max(0, rise), sinks = aloft ? Math.max(0, -rise) : 0;
            if (level > flat + 0.05 || climbs > (aloft ? up : steps) + 0.05 || sinks > down + 0.05) return false;
            flat -= level;
            down -= sinks;
            if (aloft) up -= climbs;
            else steps -= climbs;
            return true;
        }
    }

    // ---- shut skies -------------------------------------------------------------------------------------------

    /** A box of sky it may not fly in, at any height: {@code reach} blocks each way of its middle along x, {@code reachZ} along z. */
    public record Shut(double x, double z, double reach, double reachZ) {
        public Shut(double x, double z, double reach) {
            this(x, z, reach, reach);
        }

        /** How far outside it a spot is, along the nearer axis; negative inside. */
        double off(double px, double pz) {
            return Math.max(Math.abs(px - x) - reach, Math.abs(pz - z) - reachZ);
        }

        public Shut grown(double by) {
            return new Shut(x, z, reach + by, reachZ + by);
        }
    }

    /** The sky over a city's own ground, a box for each part of it, and {@code margin} blocks round it. */
    public static List<Shut> over(double x, double z, List<CityShape.Rect> ground, double margin) {
        return ground.stream().map(r -> new Shut(x + (r.x0() + r.x1()) / 2.0, z + (r.z0() + r.z1()) / 2.0, (r.x1() - r.x0()) / 2.0 + margin, (r.z1() - r.z0()) / 2.0 + margin)).toList();
    }

    /** The sky of a city: inside its wall for anyone it isn't, and as far as {@link #BY_WALL} outside but for who besieges it. */
    public static Shut over(double x, double z, int wall, boolean besieging) {
        return new Shut(x, z, wall + (besieging ? 0 : BY_WALL));
    }

    public static boolean shut(List<Shut> all, double x, double z) {
        return all.stream().anyMatch(s -> s.off(x, z) < 0);
    }

    /** Whether a move goes into a shut sky, or further into one it is in already. It may always go out. */
    public static boolean trespasses(List<Shut> all, double x, double z, double toX, double toZ, double slack) {
        for (Shut s : all) {
            double was = s.off(x, z), is = s.off(toX, toZ);
            if (is < -slack && is < was - 1e-3) return true;
        }
        return false;
    }

    /** A move without the part of it that goes into a shut sky: along the edge it goes on. */
    public static double[] slide(List<Shut> all, double x, double z, double byX, double byZ) {
        double[] by = {byX, byZ};
        for (Shut s : all) {
            if (!trespasses(List.of(s), x, z, x + by[0], z + by[1], 0)) continue;
            double dx = x - s.x(), dz = z - s.z(), in = Math.min(0, s.off(x, z));
            // The side it is on keeps it out: that way it goes no nearer.
            if (Math.abs(dx) - s.reach() >= Math.abs(dz) - s.reachZ()) by[0] = Math.copySign(Math.max(Math.abs(dx + by[0]), s.reach() + in), dx) - dx;
            else by[1] = Math.copySign(Math.max(Math.abs(dz + by[1]), s.reachZ() + in), dz) - dz;
        }
        return trespasses(all, x, z, x + by[0], z + by[1], 0) ? new double[2] : by;
    }

    /** A line for the pilot's game; empty for none. */
    public static String encode(List<Shut> all) {
        StringBuilder out = new StringBuilder();
        for (Shut s : all) {
            out.append(out.isEmpty() ? "" : ";").append(s.x()).append(',').append(s.z()).append(',').append(s.reach());
            if (s.reachZ() != s.reach()) out.append(',').append(s.reachZ());
        }
        return out.toString();
    }

    public static List<Shut> decode(String line) {
        List<Shut> out = new ArrayList<>();
        if (!line.isEmpty()) for (String one : line.split(";")) {
            String[] n = one.split(",");
            try {
                double reach = Double.parseDouble(n[2]);
                out.add(new Shut(Double.parseDouble(n[0]), Double.parseDouble(n[1]), reach, n.length > 3 ? Double.parseDouble(n[3]) : reach));
            } catch (RuntimeException bad) {
                // One that can't be read is left to the server.
            }
        }
        return List.copyOf(out);
    }
}

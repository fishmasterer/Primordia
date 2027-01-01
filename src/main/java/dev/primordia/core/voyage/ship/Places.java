package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The places a ship's consoles point to: which are near enough to show, and which way they lie from the nose. Pure. */
public final class Places {
    private Places() {}

    /** At most this many are shown, and none further off than this but the way home. */
    public static final int SHOWN = 8;
    public static final double NEAR = 4096;
    /** How far a Survey scanner finds places, in blocks, at its common power. */
    public static final double SCAN = 1024;

    /** @param mine whether it belongs to the player's own side, {@code home} that it is shown however far off */
    public enum Kind {
        PAD(true, true), TOWN(true, false), OUTPOST(true, false), NEST(true, false), POST(false, false), WAYMARK(false, false), CITY(false, false), CAMP(false, false), SPACE(false, true);

        public final boolean mine, home;

        Kind(boolean mine, boolean home) {
            this.mine = mine;
            this.home = home;
        }
    }

    /** @param name what it is called, or nothing for what its kind is called */
    public record Poi(Kind kind, String name, double x, double y, double z) {
        /** How far off it is: over the ground, but as the crow flies in space. */
        public double from(double px, double py, double pz) {
            double up = kind == Kind.SPACE ? y - py : 0;
            return Math.sqrt((x - px) * (x - px) + up * up + (z - pz) * (z - pz));
        }
    }

    /** What is shown at a place: the nearest first. */
    public static List<Poi> near(List<Poi> all, double x, double y, double z) {
        return near(all, x, y, z, 1);
    }

    /** The same for someone who sees this much further than most. */
    public static List<Poi> near(List<Poi> all, double x, double y, double z, double sight) {
        List<Poi> out = new ArrayList<>(all);
        out.removeIf(p -> !p.kind().home && p.from(x, y, z) > NEAR * sight);
        out.sort(Comparator.comparingDouble(p -> p.from(x, y, z)));
        return List.copyOf(out.size() > SHOWN ? out.subList(0, SHOWN) : out);
    }

    /** How far to the right of a heading a place lies, in degrees from -180 to 180. */
    public static double off(double x, double z, double yaw, Poi p) {
        return SteerRules.wrap(Math.toDegrees(Math.atan2(-(p.x() - x), p.z() - z)) - yaw);
    }

    /** A distance, short enough for a small screen. */
    public static String far(double blocks) {
        return blocks < 1000 ? String.valueOf(Math.round(blocks)) : String.format(java.util.Locale.ROOT, "%.1fk", blocks / 1000);
    }
}

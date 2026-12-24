package dev.primordia.core.civ.rival;

/**
 * Where rival cities' traders, preachers and raiders are on their way (docs/rivals-act.md, "On the road"). It comes from the time
 * alone, so a party nobody sees goes on all the same. The numbers are ours: Spore's vehicles simply drive.
 */
public final class RoadParties {
    private RoadParties() {}

    /** Blocks a second, seen or not. */
    public static final double SPEED = 4;
    /** Ticks a trader waits at each end. */
    public static final int WAIT = 600;
    /** A party sets out within this many ticks of dawn. */
    public static final int SETS_OUT = 4800;
    /** What a city thinks of a town that beat one of its parties, and what a trader's partner does: Spore's 4 steps for an attack and 2 for one on a trade partner. */
    public static final int ATTACKED = -40, PARTNER_ATTACKED = -20;

    /** A place on the way, and which way it faces. */
    public record Spot(double x, double z, double dx, double dz) {}

    /** The straight way between two cities, from the edge of one to the edge of the other. */
    public record Way(double x, double z, double dx, double dz, double length) {
        /** @param out how far from its middle each city's edge is */
        public static Way of(double ax, double az, double outA, double bx, double bz, double outB) {
            double dx = bx - ax, dz = bz - az, far = Math.hypot(dx, dz);
            if (far < 1e-6) return new Way(ax, az, 1, 0, 0);
            return new Way(ax + dx / far * outA, az + dz / far * outA, dx / far, dz / far, Math.max(0, far - outA - outB));
        }

        /** Where one that has gone this many blocks is. */
        public Spot at(double gone) {
            double d = Math.clamp(gone, 0, length);
            return new Spot(x + dx * d, z + dz * d, dx, dz);
        }

        /** Ticks it takes. */
        public long ticks() {
            return (long) Math.ceil(length / SPEED * 20);
        }

        /** Where a trader that goes back and forth all day is, or null while it is in a city. */
        public Spot shuttle(long now) {
            long leg = ticks() + WAIT, t = Math.floorMod(now, 2 * leg);
            boolean back = t >= leg;
            double gone = (t % leg) / 20.0 * SPEED;
            if (t % leg >= ticks()) return null;
            Spot s = at(back ? length - gone : gone);
            return back ? new Spot(s.x(), s.z(), -dx, -dz) : s;
        }
    }

    /** When a party sent at dawn sets out, the same however often it is asked. */
    public static long leaves(java.util.UUID city, long day, long dawn) {
        return dawn + new java.util.Random(city.getLeastSignificantBits() ^ day * 0x9E3779B97F4A7C15L).nextInt(SETS_OUT);
    }
}

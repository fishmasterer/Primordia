package dev.primordia.core.voyage.fight;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.social.Reputation;

/**
 * An empire's own ships, as Spore flies them: interceptors that meet a ship at a hostile empire's star, the ships that
 * circle each of its planets and defend it, and the merchants between its planets. Pure.
 *
 * <p>Three numbers are the fallbacks Spore's own code holds: {@link #INTERCEPTORS}, {@link #HELP_SECONDS} and
 * {@link #REBUILD_SECONDS}. The rest are ours. What grows with the players' rank is in {@link RankScale}.
 */
public final class FleetRules {
    private FleetRules() {}

    /** How many interceptors rise at a star, and again when a planet is attacked. */
    public static final int INTERCEPTORS = 3;
    /** How many ships a raid of one empire on another's world has, for whoever is there to see. */
    public static final int RAIDERS = 3;
    /** Seconds from the first shot at a planet's ships until interceptors come to help. */
    public static final int HELP_SECONDS = 30;
    /** Seconds until a planet builds one lost ship again. */
    public static final int REBUILD_SECONDS = 30;
    /** The most ships that aren't players' in one level round one place, so a crowded server never fills the sky. */
    public static final int MOST_SHIPS = 8;
    /** How far from its planet's middle a planet's own ship circles, and how high over it, in blocks. */
    public static final double CIRCLE = 40, HEIGHT = 30;
    /** Seconds for a planet's own ship to go round once. */
    public static final int ROUND_SECONDS = 60;

    /** Whether an empire's ships go for a town's ships on sight: at war, or its standing is in the lowest band. */
    public static boolean hostile(Stance stance, Reputation.Band band) {
        return stance == Stance.WAR || stance != Stance.ALLIED && band == Reputation.Band.HOSTILE;
    }

    /** How many of the ships wanted there is room for, with this many about. */
    public static int room(int wanted, int about) {
        return Math.max(0, Math.min(wanted, MOST_SHIPS - about));
    }

    /** How many lost ships a planet has built again, this many seconds after it lost the first of them. */
    public static int rebuilt(long seconds, int lost) {
        return (int) Math.max(0, Math.min(lost, seconds / REBUILD_SECONDS));
    }

    // ---- allies' ships ----------------------------------------------------------------------------------------

    /** The most allied ships about one place, shared by the pilots there: Spore has one pilot. */
    public static final int MOST_FRIENDS = 8;

    /** How many of a pilot's allied ships may fly where this many pilots have some: an even share, and one at least. */
    public static int friends(int pilots) {
        return Math.max(1, MOST_FRIENDS / Math.max(1, pilots));
    }

    /** How far from its pilot an allied ship may be and still take on an interceptor, in blocks. */
    public static final double TAKES_WITHIN = 96;

    /** How strong an ally's ship is, in hull and in guns, by the size of its empire ({@code Deals.tier}, 1 to 4). As in Spore, the larger the better; the numbers are ours. */
    public static double allyStrength(int tier) {
        return 0.5 + 0.25 * Math.max(1, Math.min(4, tier));
    }

    // ---- merchants --------------------------------------------------------------------------------------------

    /** Ticks a merchant takes from one planet to the next, and waits before it leaves again. */
    public static final long LEG_TICKS = 6000, WAIT_TICKS = 1200;

    /** How far a ship on its way climbs over the planets it passes, and the highest it may be: well inside where pilots are turned back. */
    private static final double CLIMB = 200, HIGHEST = dev.primordia.core.galaxy.SystemLayout.HEIGHT - 20;

    /**
     * Where a ship is on its way through a system: round the sun, the shorter side, from one place to another, {@code along} the way (0 to 1).
     * It is never nearer the sun than the nearer of the two, and never above or below where a pilot can follow.
     */
    public static double[] way(double sunX, double sunZ, double[] from, double[] to, double along) {
        double ax = from[0] - sunX, az = from[2] - sunZ, bx = to[0] - sunX, bz = to[2] - sunZ;
        double a = Math.atan2(az, ax), turn = Math.IEEEremainder(Math.atan2(bz, bx) - a, 2 * Math.PI);
        double r = Math.hypot(ax, az) * (1 - along) + Math.hypot(bx, bz) * along, y = from[1] * (1 - along) + to[1] * along + CLIMB * Math.sin(Math.PI * along);
        return new double[]{sunX + Math.cos(a + turn * along) * r, Math.max(-HIGHEST, Math.min(HIGHEST, y)), sunZ + Math.sin(a + turn * along) * r};
    }

    /** Where a merchant is on its rounds: from the planet at place {@code from} to the one at {@code to}, {@code along} the way (0 to 1). */
    public record Leg(int from, int to, double along) {}

    /**
     * Where a star's merchant is at this tick: it goes round its planets in order and starts at a place set by the seed,
     * so everyone sees the same ship in the same place. Empty while it waits on a planet, or with fewer than two planets.
     */
    public static java.util.Optional<Leg> merchant(long seed, int planets, long tick) {
        if (planets < 2) return java.util.Optional.empty();
        long round = (LEG_TICKS + WAIT_TICKS) * planets;
        long at = Math.floorMod(tick + Math.floorMod(seed * 0x9E3779B97F4A7C15L >>> 20, round), round);
        long in = at % (LEG_TICKS + WAIT_TICKS);
        if (in >= LEG_TICKS) return java.util.Optional.empty();
        int from = (int) (at / (LEG_TICKS + WAIT_TICKS));
        return java.util.Optional.of(new Leg(from, (from + 1) % planets, in / (double) LEG_TICKS));
    }
}

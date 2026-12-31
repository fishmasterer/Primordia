package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.SystemLayout;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Where a station may stand round an empire's home star: beside its home world, near enough that the planet fills the
 * windows, and clear of everything ships fly by. Pure; the game takes the first of these that nobody has built on.
 */
public final class HqSites {
    private HqSites() {}

    /** From a station's middle to the furthest a ship at one of its berths reaches, in blocks. */
    static final double CLEAR = Math.hypot(HqPlan.STATION.x1(), HqPlan.STATION.z1()) + 60;
    /** Out from a planet's air: past where ships come out above it ({@link SystemLayout#above}). */
    private static final double OUT = 45;
    private static final int ROUND = 16, RINGS = 4;

    /** The middle of a station, in the Deep. */
    public record Site(int x, int y, int z) {}

    /**
     * The places for a station, the best first: the nearest ring round the home world, and in it the one most to its
     * east, so that the world hangs to the west of the station. Models are made for that: the leader's window looks west.
     *
     * @param home the home world's id, or anything else where the star has no world: then it is round the sun
     */
    public static List<Site> of(SystemLayout s, String home) {
        SystemLayout.Body sun = s.sun();
        Optional<SystemLayout.Body> world = s.body(home);
        SystemLayout.Body round = world.orElse(sun);
        double from = world.isPresent() ? round.air() + OUT : sun.radius() * DeepRules.HOT + OUT;
        List<Site> out = new ArrayList<>();
        for (int ring = 0; ring < RINGS; ring++) {
            List<double[]> of = new ArrayList<>();
            for (int i = 0; i < ROUND; i++) {
                double turn = Math.PI * 2 * ((i + 1) / 2) / ROUND * (i % 2 == 0 ? 1 : -1), r = from + CLEAR + ring * 90;
                double x = round.x() + Math.cos(turn) * r, z = round.z() + Math.sin(turn) * r;
                if (clear(s, x, round.y(), z)) of.add(new double[]{Math.abs(turn), x, z});
            }
            of.sort(Comparator.comparingDouble(a -> a[0]));
            for (double[] a : of) out.add(new Site((int) Math.round(a[1]), (int) Math.round(round.y()), (int) Math.round(a[2])));
        }
        return out;
    }

    /** Whether a station here meets no body's air, no heat, no belt and not the edge ships turn back at. */
    static boolean clear(SystemLayout s, double x, double y, double z) {
        SystemLayout.Body sun = s.sun();
        double out = Math.hypot(x - sun.x(), z - sun.z());
        if (Math.max(Math.abs(x - sun.x()), Math.abs(z - sun.z())) + CLEAR > SystemLayout.EDGE) return false;
        if (s.belt().isPresent() && Math.abs(out - s.belt().get().radius()) < s.belt().get().half() + 16 + CLEAR) return false;
        // Ships from other stars come out on a ring round the sun, on the side they came from.
        double[] arrives = s.arrival(x - sun.x(), z - sun.z());
        if (Math.hypot(arrives[0] - x, arrives[2] - z) < CLEAR) return false;
        for (SystemLayout.Body b : s.bodies())
            if (b.distance(x, y, z) < CLEAR + (b == sun ? b.radius() * DeepRules.HOT : b.air())) return false;
        return true;
    }
}

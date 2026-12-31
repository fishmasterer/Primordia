package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The Gloam's raids on a town's colonies near their border (docs/colonies.md, "Gloam raids"). Each is called a day ahead. Turrets alone don't
 * stop one: some of the defence must be soldiers or a governing hero. It takes spice, never a building or a star. Pure.
 */
public final class GloamRules {
    private GloamRules() {}

    /** One dawn in this many brings one to a colony a hop from their border, and to one two hops away. */
    public static final int ONE_IN_NEAR = 4, ONE_IN_FAR = 8;
    /** Defence that stops one, and how much of it must be soldiers or a governing hero. */
    public static final int HOLDS = 3, MANNED = 1;
    /** Raids and patrols a town beats before every stop on the way to the Kiln has a ship less. */
    public static final int WINS = 3;
    /** Interceptors that come with the ships of an ordinary raid. */
    public static final int INTERCEPTORS = 1;

    /** How many hops a star is from the Gloam's space: 1, 2, or 0 for further than they raid. One inside it counts as 1. */
    public static int hops(Galaxy g, Star s) {
        if (g.gloam(s) || EmpireLand.bordersGloam(g, s)) return 1;
        return g.near(s, EmpireLand.REACH).stream().anyMatch(n -> EmpireLand.bordersGloam(g, n)) ? 2 : 0;
    }

    /**
     * The colony they come for on a day, the same however often it is asked: one of those in reach is looked at, and its distance says how likely it is.
     *
     * @param hops {@link #hops} of each colony, by its key
     */
    public static Optional<String> comes(long seed, String town, long day, Map<String, Integer> hops) {
        List<String> near = hops.entrySet().stream().filter(e -> e.getValue() > 0).map(Map.Entry::getKey).sorted().toList();
        if (near.isEmpty()) return Optional.empty();
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(town.hashCode() * 37L + day * 1_000_003L));
        String at = near.get((int) Math.floorMod(h >> 8, (long) near.size()));
        return Math.floorMod(SpiceRules.mix(h), (long) (hops.get(at) == 1 ? ONE_IN_NEAR : ONE_IN_FAR)) == 0 ? Optional.of(at) : Optional.empty();
    }

    /** Whether a colony settles one by itself. */
    public static boolean holds(int defence, int manned) {
        return defence >= HOLDS && manned >= MANNED;
    }

    /** Spice lost to one nobody beat: as much as in an ordinary raid ({@link Threats#loss}), but any defence short of {@link #holds} only halves it. */
    public static int loss(int stored, int defence, int manned, boolean full, int rank) {
        return holds(defence, manned) ? 0 : Threats.loss(stored, Math.min(1, defence), full, rank);
    }

    /** The ships that rise at each stop in their space, for a town that has won this often. */
    public static int thinned(int ships, int wins) {
        return wins >= WINS ? Math.max(1, ships - 1) : ships;
    }
}

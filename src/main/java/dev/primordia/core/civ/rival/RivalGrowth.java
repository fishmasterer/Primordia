package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.TownLevel;

import java.util.List;
import java.util.Optional;

/**
 * How big a rival nation may grow, by how many cities the player's side has and never by days ({@code docs/rivals-act.md}, "How big they grow"). A
 * side's own first town counts as one, as in Spore. Ours, not Spore's. Pure; the numbers are {@link AimTuning}.
 */
public final class RivalGrowth {
    private RivalGrowth() {}

    /** The most cities a rival nation takes for itself while the player's side has {@code yours}. */
    public static int ceiling(int yours) {
        AimTuning t = AimTuning.now();
        return Math.max(t.growLeast(), yours + t.growAhead());
    }

    /** Whether rivals take cities from each other at all: not while the player has only a town, and not once they choose how it ends. */
    public static boolean open(int yours) {
        AimTuning t = AimTuning.now();
        return yours >= t.growFrom() && yours < t.growUntil();
    }

    /** Whether a nation of {@code size} cities may take one more. */
    public static boolean may(int yours, int size) {
        return open(yours) && size < ceiling(yours);
    }

    /**
     * The highest level a rival city may reach now: so many above its ring's, for an army the player can feed opens one level more at each step. Before
     * the last step only one city on the player's Atlas is ever at the top.
     *
     * @param topTaken whether another free city there is at the top already
     */
    public static int level(int yours, int ringLevel, boolean topTaken) {
        AimTuning t = AimTuning.now();
        int most = Math.min(TownLevel.MAX, ringLevel + (yours < t.growFrom() ? t.riseFirst() : yours < t.growUntil() ? t.rise() : t.riseLast()));
        return topTaken && yours < t.growUntil() ? Math.min(most, TownLevel.MAX - 1) : most;
    }

    /** Whether a nation may take one more from a side of {@code theirs} cities: at first only cities that stand alone, later larger nations' too. */
    public static boolean from(int yours, int size, int theirs) {
        return may(yours, size) && (theirs <= 1 || yours >= AimTuning.now().growOthers());
    }

    /** Whether the player's side has outgrown everybody, so that the largest nation takes in a neighbour to be its match. */
    public static boolean wantsPeer(int yours, int largest) {
        return open(yours) && yours >= AimTuning.now().peerFrom() && largest > 0 && largest < AimTuning.now().growLeast();
    }

    /** A city the largest nation could take in. */
    public record Neighbour<T>(T city, int strength, double distance) {}

    /** The weakest of them, the nearest on a tie. */
    public static <T> Optional<T> weakest(List<Neighbour<T>> near) {
        Neighbour<T> best = null;
        for (Neighbour<T> n : near)
            if (best == null || n.strength() < best.strength() || n.strength() == best.strength() && n.distance() < best.distance()) best = n;
        return Optional.ofNullable(best).map(Neighbour::city);
    }
}

package dev.primordia.core.galaxy;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** What a team knows of the galaxy, and whether a pilot may hop. Pure. */
public final class Charting {
    private Charting() {}

    public enum State {
        /** Not on the map at all. */
        UNKNOWN,
        /** In range of a charted star: a dim light with no name. */
        SEEN,
        /** Someone of the team has been there. */
        CHARTED
    }

    /** Why a hop can't happen. */
    public enum Refusal { NOT_PILOT, TOO_LOW, UNKNOWN, OUT_OF_RANGE, NO_FUEL, ALREADY_THERE }

    /** DNA for charting a star, and how many stars pay it to one player: firsts pay, travelling doesn't. */
    public static final int DNA = 50, PAID_STARS = 10;

    /** Every pilot sees at least this far round a charted star, so the map always shows the next step. */
    public static double sight(int drive) {
        return Math.max(DriveRange.of(2), DriveRange.of(drive));
    }

    /**
     * The stars a team knows, by address; the rest are {@link State#UNKNOWN}. The home star is always charted. The
     * other Home Cluster stars and the centre are always at least seen: the old chart showed them to everyone.
     *
     * @param charted the addresses the team has charted
     * @param sight   how far they see round each ({@link #sight})
     */
    public static Map<Integer, State> known(Galaxy g, Set<Integer> charted, double sight) {
        Map<Integer, State> out = new HashMap<>();
        for (Star s : g.stars()) if (s.role() != Star.Role.NONE) out.put(s.address(), State.SEEN);
        for (int a : charted) if (g.star(a).isPresent()) out.put(a, State.CHARTED);
        out.put(g.home().address(), State.CHARTED);
        for (Star s : g.stars()) {
            if (out.containsKey(s.address())) continue;
            for (Star o : g.stars())
                if (out.get(o.address()) == State.CHARTED && o.distance(s) <= sight) {
                    out.put(s.address(), State.SEEN);
                    break;
                }
        }
        return out;
    }

    /**
     * Whether a pilot may hop.
     *
     * @param high  the ship is up where the map opens
     * @param to    the star, or null for one that isn't there
     * @param state what the pilot's team knows of it
     */
    public static Optional<Refusal> refusal(boolean pilot, boolean high, Star from, Star to, State state, int drive, int fuel) {
        if (!pilot) return Optional.of(Refusal.NOT_PILOT);
        if (!high) return Optional.of(Refusal.TOO_LOW);
        if (to == null || state == State.UNKNOWN) return Optional.of(Refusal.UNKNOWN);
        if (from.address() == to.address()) return Optional.of(Refusal.ALREADY_THERE);
        double d = from.distance(to);
        if (!DriveRange.reaches(drive, d)) return Optional.of(Refusal.OUT_OF_RANGE);
        if (fuel < DriveRange.cost(d)) return Optional.of(Refusal.NO_FUEL);
        return Optional.empty();
    }

    /** Whether charting a star pays this player: a star they were never paid for, within their first ten. */
    public static boolean pays(Set<Integer> paid, int star) {
        return paid.size() < PAID_STARS && !paid.contains(star);
    }
}

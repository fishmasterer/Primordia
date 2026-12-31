package dev.primordia.core.voyage.errand;

import dev.primordia.core.species.GivenNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The captains who fly an empire's errands: three to an empire, named in its people's own sounds from the galaxy's seed, so
 * a pilot meets the same ones again. Each remembers the last thing a town did to them, and says so. Pure.
 */
public final class Captains {
    private Captains() {}

    /** How many an empire has. */
    public static final int EACH = 3;

    /** The last thing a town did to a captain. */
    public enum Deed {
        /** Beat raiders off them, or saw them in. */
        HELPED,
        /** Bought out of their hold. */
        TRADED,
        /** Made them give up what they carried. */
        ROBBED,
        /** Shot their ship from under them. They got away in its pod. */
        DOWNED;

        public final String id = name().toLowerCase(Locale.ROOT);

        public static Optional<Deed> byId(String id) {
            for (Deed d : values()) if (d.id.equals(id)) return Optional.of(d);
            return Optional.empty();
        }
    }

    /** Which of its empire's captains flies a trip. */
    public static int of(Errand e) {
        return of(e.id());
    }

    static int of(long id) {
        return Math.floorMod(id, EACH);
    }

    /** A captain's name. No two of an empire share one. */
    public static String name(long seed, String empire, int captain) {
        List<String> taken = new ArrayList<>();
        for (int i = 0; ; i++) {
            String n = GivenNames.pick(empire, seed * 31 + empire.hashCode() * 1_000_003L + i, taken);
            if (i == captain) return n;
            taken.add(n);
        }
    }
}

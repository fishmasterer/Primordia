package dev.primordia.core.voyage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Sickness on a planet with life (Spore parity B3): one of its species falls ill. It never costs anyone anything: left
 * alone it passes in a few days with that species thinned. Curing it means finding and treating (or lifting away) the
 * sick creatures. At most one sick planet at a time within a team's reach, and never more than one new one for that team
 * in {@link #GAP} days. Your own colonies keep their blight rules ({@link Threats}) and never fall sick this way. Pure.
 */
public final class Sickness {
    private Sickness() {}

    /** Sick creatures to treat. */
    public static final int SICK = 5;
    /** The most sick creatures one sickness brings out in all, however many are killed or wander off. */
    public static final int MOST = 15;
    /** Days a sickness lasts if nobody treats it. */
    public static final int LASTS = 4;
    /** Days at least between the start of one sickness in a team's reach and the next. */
    public static final int GAP = 3;
    /** One dawn in this many, once the gap is over, a planet in reach falls sick. */
    public static final int ONE_IN = 3;
    /** What curing one pays: DNA and money to whoever treats the last creature, standing with whoever holds the star. */
    public static final int DNA = 40, PAY = 24, STANDING = 6;

    /**
     * A sick planet.
     *
     * @param planet  the planet's id
     * @param species the species that is ill
     * @param start   the day it began
     * @param treated  how many sick creatures were treated or lifted away so far
     * @param mustered how many sick creatures it has brought out so far, up to {@link #MOST}
     */
    public record Case(String planet, String species, long start, int treated, int mustered) {
        public Case(String planet, String species, long start, int treated) {
            this(planet, species, start, treated, 0);
        }

        public Case treat() {
            return new Case(planet, species, start, Math.min(SICK, treated + 1), mustered);
        }

        /** The same, with more brought out. */
        public Case mustering(int more) {
            return new Case(planet, species, start, treated, Math.min(MOST, mustered + more));
        }

        /** How many more it may bring out now, with this many out and loaded. */
        public int toMuster(int out) {
            return Math.max(0, Math.min(left() - out, MOST - mustered));
        }

        public boolean cured() {
            return treated >= SICK;
        }

        /** Whether it has run its course by this day. */
        public boolean passed(long day) {
            return day >= start + LASTS;
        }

        /** Sick creatures still to treat. */
        public int left() {
            return SICK - treated;
        }
    }

    /**
     * Whether a new sickness may start in a team's reach today: none there now, and the last one there began at least
     * {@link #GAP} days ago.
     *
     * @param reach     the planets in the team's reach
     * @param lastStart the day the last sickness began for this team, or a very small number if never
     */
    public static boolean mayStart(Collection<Case> now, Set<String> reach, long lastStart, long day) {
        if (day - lastStart < GAP) return false;
        for (Case c : now) if (reach.contains(c.planet())) return false;
        return true;
    }

    /** Whether today is the dawn a team's reach falls sick, the same however often it is asked. */
    public static boolean today(long seed, String team, long day) {
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(team.hashCode() * 131L + day * 7919L));
        return Math.floorMod(h, (long) ONE_IN) == 0;
    }

    /** One from a list, picked the same each time for this team and day. */
    public static <T> Optional<T> pick(long seed, String team, long day, List<T> from) {
        if (from.isEmpty()) return Optional.empty();
        long h = SpiceRules.mix(seed * 31 ^ SpiceRules.mix(team.hashCode() + day * 104729L));
        return Optional.of(from.get((int) Math.floorMod(h, (long) from.size())));
    }
}

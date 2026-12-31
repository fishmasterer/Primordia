package dev.primordia.core.voyage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Sickness on a planet with life (Spore parity B3, after Spore's eco-disaster mission). One of a planet's species falls
 * ill, and its sick creatures roam in several herds. A team has a few days to destroy {@link #KILLS} of them with the
 * ship's weapons; one taken up in the Lift beam counts too, but it dies in the beam. Killing more than {@link #HEALTHY}
 * healthy creatures there fails it, and so does running out of days: the species is then gone from that planet. Pure.
 *
 * <p>Fair in multiplayer: one starts only for a town with someone online, at most one at a time in a town's reach and
 * never within {@link #GAP} days of the last, and a day counts toward {@link #LASTS} only if a member of that town was
 * online that day.
 */
public final class Sickness {
    private Sickness() {}

    /** Sick creatures to destroy. */
    public static final int KILLS = 6;
    /** How many come out together, as one herd. */
    public static final int HERD_MIN = 2, HERD_MAX = 4;
    /** The most sick creatures one sickness brings out in all, however many wander off or die some other way. */
    public static final int MOST = 15;
    /** Healthy creatures of the planet the town may kill while it lasts; one more fails it. */
    public static final int HEALTHY = 4;
    /** Days it lasts, counting only days a member of the town was online. */
    public static final int LASTS = 4;
    /** Days at least between the start of one sickness in a town's reach and the next. */
    public static final int GAP = 3;
    /** Planets one of a town with no colony must have landed on before any falls sick for it. */
    public static final int LANDINGS = 3;
    /** One dawn in this many, once the gap is over, a planet in reach falls sick. */
    public static final int ONE_IN = 3;
    /** What curing it pays: DNA and money to whoever destroys the last one, and the size of the job done that whoever holds the star hears of. */
    public static final int DNA = 40, PAY = 1_200, STANDING = 6;

    /** Why a sickness failed. */
    public enum Failure { TIME, HARM }

    /**
     * A sick planet.
     *
     * @param planet    the planet's id
     * @param species   the species that is ill
     * @param town      the town in whose reach it began: its days online and its healthy kills are the ones that count
     * @param start     the day it began
     * @param destroyed sick creatures destroyed so far
     * @param mustered  sick creatures brought out so far, up to {@link #MOST}
     * @param healthy   healthy creatures of the planet the town has killed while it lasts
     * @param daysLeft  days left, counting only days the town was online
     * @param seen      whether a member of the town has been online since the last dawn
     */
    public record Case(String planet, String species, String town, long start, int destroyed, int mustered, int healthy, int daysLeft, boolean seen) {
        public static Case begin(String planet, String species, String town, long day) {
            return new Case(planet, species, town, day, 0, 0, 0, LASTS, true);
        }

        public Case destroy() {
            return new Case(planet, species, town, start, Math.min(KILLS, destroyed + 1), mustered, healthy, daysLeft, seen);
        }

        public Case mustering(int more) {
            return new Case(planet, species, town, start, destroyed, Math.min(MOST, mustered + more), healthy, daysLeft, seen);
        }

        public Case harmed() {
            return new Case(planet, species, town, start, destroyed, mustered, healthy + 1, daysLeft, seen);
        }

        public Case seenToday() {
            return seen ? this : new Case(planet, species, town, start, destroyed, mustered, healthy, daysLeft, true);
        }

        /** A dawn: a day is gone if the town was online for it. */
        public Case dawn() {
            return new Case(planet, species, town, start, destroyed, mustered, healthy, seen ? daysLeft - 1 : daysLeft, false);
        }

        public boolean cured() {
            return destroyed >= KILLS;
        }

        /** Why it has failed, if it has: too many healthy creatures killed, or out of days. */
        public Optional<Failure> failed() {
            if (cured()) return Optional.empty();
            if (healthy > HEALTHY) return Optional.of(Failure.HARM);
            return daysLeft <= 0 ? Optional.of(Failure.TIME) : Optional.empty();
        }

        /** Sick creatures still to destroy. */
        public int left() {
            return KILLS - destroyed;
        }

        /** How many more may come out now, with this many out and loaded: never more than are left to destroy, nor past {@link #MOST}. */
        public int toMuster(int out) {
            return Math.max(0, Math.min(left() - out, MOST - mustered));
        }
    }

    /** How many come out in the next herd: {@link #HERD_MIN} to {@link #HERD_MAX}, never more than may. */
    public static int herd(long seed, int may) {
        if (may <= 0) return 0;
        int n = HERD_MIN + (int) Math.floorMod(SpiceRules.mix(seed), (long) (HERD_MAX - HERD_MIN + 1));
        return Math.min(n, may);
    }

    /**
     * Whether a new sickness may start in a town's reach today: none there now, and the last one there began at least
     * {@link #GAP} days ago.
     *
     * @param reach     the planets in the town's reach
     * @param lastStart the day the last one began for this town, or a very small number if never
     */
    public static boolean mayStart(Collection<Case> now, Set<String> reach, long lastStart, long day) {
        if (day - lastStart < GAP) return false;
        for (Case c : now) if (reach.contains(c.planet())) return false;
        return true;
    }

    /** Whether today is the dawn a town's reach falls sick, the same however often it is asked. */
    public static boolean today(long seed, String team, long day) {
        return today(seed, team, day, 1);
    }

    /** As above, that many times more rarely (Green Keeper's 3). */
    public static boolean today(long seed, String team, long day, int rarer) {
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(team.hashCode() * 131L + day * 7919L));
        return Math.floorMod(h, (long) ONE_IN * Math.max(1, rarer)) == 0;
    }

    /**
     * Whether a planet with this many full rows of plants and animals ({@link FoodWeb}) keeps well on a dawn that would have
     * made it sick: never with one row or none, every second time with two, always with three.
     */
    public static boolean keepsWell(long seed, String planet, long day, int rows) {
        return rows >= FoodWeb.ROWS || rows == FoodWeb.ROWS - 1 && (SpiceRules.mix(seed ^ SpiceRules.mix(planet.hashCode() * 31L + day)) & 1) == 0;
    }

    /** One from a list, picked the same each time for this team and day. */
    public static <T> Optional<T> pick(long seed, String team, long day, List<T> from) {
        if (from.isEmpty()) return Optional.empty();
        long h = SpiceRules.mix(seed * 31 ^ SpiceRules.mix(team.hashCode() + day * 104729L));
        return Optional.of(from.get((int) Math.floorMod(h, (long) from.size())));
    }
}

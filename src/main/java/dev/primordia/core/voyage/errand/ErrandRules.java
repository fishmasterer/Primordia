package dev.primordia.core.voyage.errand;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * The rules of the empires' ships on their errands: when one leaves, where it is, and what a freighter's landing or its loss
 * does to a post's price. Every number is a first value for playtests. Pure.
 */
public final class ErrandRules {
    private ErrandRules() {}

    /** Ticks a freighter flies in the space of a star, out from its planet or in to it, and ticks it is between stars. */
    public static final long LEG = 6000, BETWEEN = 2400, TRIP = 2 * LEG + BETWEEN;
    /** The lots of spice one carries. */
    public static final int LOTS = 4;
    /** The most freighters an empire has under way, and the most trips a server has that aren't acts of a turn. */
    public static final int EACH = 3, MOST = 24;
    /** Ticks between two looks at whether another trip should start, and the longest one waits before it leaves. */
    public static final long LOOK = 1200, WAIT = 2400;
    /** Ticks after a landing during which no other load is sent to the same star: a day. */
    public static final long REST = 24000;
    /** How long a shortage lasts if nothing ends it, which is also how long until the same post can run short again: three days. */
    public static final long SHORT_LASTS = 3 * 24000;
    /** What a post pays for the spice it is short of, against the day's price. */
    public static final double SHORT_PAYS = 1.25;
    /** How much a full load brings the price at its post down for the day. */
    public static final double LANDING = 0.2;
    /** One trip in this many is found by raiders, while a pilot is at the same star. */
    public static final int TROUBLE = 4;
    /** How far along its way in a star's space a ship is found by raiders. */
    public static final double TROUBLE_FROM = 0.2, TROUBLE_TO = 0.7;
    /** Seconds a ship in trouble holds out with no pilot near it. */
    public static final int HOLDS_OUT = 180;
    /** How near a pilot must be to hail a ship, in blocks. */
    public static final double HAIL = 96;

    /** Ticks a freighter waits for an escort it was promised, before it goes alone: a day. */
    public static final long WAITS = 24000;
    /** What seeing one in safely, and answering a call for help from another star, pay, and what they add to the meter. */
    public static final int ESCORT_PAY = 900, RESCUE_PAY = 900, JOB_STANDING = 6;
    /** Seconds a ship that called a pilot from another star holds out for them. */
    public static final int CALLED_HOLDS_OUT = 600;
    /** One look in this many ({@link #LOOK}) may bring a pilot a call from another star, if they have had none that day. */
    public static final int CALLS = 4;

    /** The most of its turns' acts an empire has under way at a time, and a server. */
    public static final int ACTS = 2, MOST_ACTS = 12;
    /** Once an empire lost this many ships of a kind in a row, the next brings this many that fight. */
    public static final int LOST_BEFORE_GUARDS = 2, GUARDS = 2;
    /**
     * Once it lost this many, it does the thing with no ship to stop, and begins again: one in four always gets done, so no town
     * keeps an empire small for ever by lying in wait.
     */
    public static final int LOST_BEFORE_SURE = 3;
    /** One look in this many brings a patrol out where a pilot is in an empire's space. */
    public static final int PATROLS = 6;
    /** How many more of those six looks send one where a pilot has spice aboard that was stolen from them. */
    public static final int SEEKS = 2;
    /** What stopping an enemy's settlers or its war fleet pays. */
    public static final int HINDER_PAY = 1100;
    /** How far in at its star a ship that somebody was sent to stop is when it is held there for them. */
    public static final double MEETS = 0.35;

    /** Ticks a captain whose ship was lost is missed for, before another takes their place: three days somebody is on. */
    public static final long MISSED = 3 * 24000;
    /** What finding a missing captain pays, and adds to the meter. */
    public static final int FIND_PAY = 1500, FIND_STANDING = 8;

    /** Ticks an empire's patrols look for spice a town took from its ships: two days somebody is on. */
    public static final long WANTED = 2 * 24000;
    /** Ticks somebody has, near a patrol that asked for its spice back, to answer or fly off. */
    public static final int ANSWERS = 600;

    /** What a patrol takes in place of spice that was stolen: twice its worth. */
    public static int fine(int base, int count) {
        return Math.max(1, 2 * base * count / dev.primordia.core.voyage.SpiceRules.LOT);
    }

    /** Whether a trip that is in goes back where it came from: any that set out from its empire's headquarters for another star. */
    public static boolean returns(Errand e, boolean headquarters) {
        return headquarters && e.kind() != Errand.Kind.HOME && e.from() != e.to();
    }

    /** Whether an empire has a ship to spare for an act of its turn. */
    public static boolean room(ErrandBook b, String empire) {
        return b.out().stream().filter(e -> e.kind().act).count() < MOST_ACTS && b.out().stream().filter(e -> e.kind().act && e.empire().equals(empire)).count() < ACTS;
    }

    /** Whether a server has as many freighters and patrols out as it may. */
    public static boolean full(ErrandBook b) {
        return b.out().stream().filter(e -> !e.kind().act && e.kind() != Errand.Kind.HOME).count() >= MOST;
    }

    /** Whether a ship may be found by raiders, or call for help: never one with others that fight beside it. */
    public static boolean alone(ErrandBook b, Errand e) {
        return !e.kind().armed() && b.ships(e) == 1;
    }

    /** Whether an empire's ships are on their way to do this very thing. */
    public static boolean under(ErrandBook b, Errand.Kind kind, String empire, int to) {
        return b.out().stream().anyMatch(e -> e.kind() == kind && e.to() == to && e.empire().equals(empire));
    }

    /** Whether an act of an empire's meets raiders on its way, as one freighter in {@link #TROUBLE} does: not those who fight. */
    public static boolean troubled(ErrandBook b, Errand e, Random r) {
        return alone(b, e) && r.nextInt(TROUBLE) == 0;
    }

    /** Whether a patrol is at a star now, so Corsairs find nobody there. */
    public static boolean patrolled(ErrandBook b, int star) {
        return b.out().stream().anyMatch(e -> e.kind() == Errand.Kind.PATROL && leg(e, b.clock()).filter(l -> l.star() == star).isPresent());
    }

    /** Whether a trip can still be stopped by someone sent for it: it isn't in yet. */
    public static boolean stoppable(Errand e, long clock) {
        return clock < e.lands() && (e.kind() == Errand.Kind.SETTLERS || e.kind() == Errand.Kind.FLEET);
    }

    /** Whether a trip somebody was sent to stop is where they meet it. */
    public static boolean met(Errand e, long clock) {
        return leg(e, clock).filter(l -> !l.leaving() && l.along() >= MEETS).isPresent();
    }

    /** Which ships may call a pilot, as the pilot set it. */
    public enum Radio {
        /** Any ship that passes. */
        ALL,
        /** Ships in trouble, and allies. */
        HELP,
        /** Only those of a job the pilot's town has open. */
        MINE;

        public boolean hears(boolean trouble, boolean ally, boolean mine) {
            return mine || this == ALL || this == HELP && (trouble || ally);
        }
    }

    /** Whether a trip can still be flown with somebody: it hasn't left, or is on its way out from the star it loaded at. */
    public static boolean joinable(Errand e, long clock) {
        return clock < e.leaves() || leg(e, clock).filter(Leg::leaving).isPresent();
    }

    /** What a job about a trip names: the star it is about, then the trip. */
    public static String target(int star, long errand) {
        return star + "#" + errand;
    }

    /** The trip a job's target names, if it names one. */
    public static Optional<Long> trip(String target) {
        int cut = target.indexOf('#');
        try {
            return cut < 0 ? Optional.empty() : Optional.of(Long.parseLong(target.substring(cut + 1)));
        } catch (NumberFormatException no) {
            return Optional.empty();
        }
    }

    /** Where a trip is: at which star, whether it is leaving it, and how far along ({@code along}, 0 to 1). */
    public record Leg(int star, boolean leaving, double along) {}

    /** Where a trip is at this tick of the errands' clock, or empty before it leaves, between stars, and once it is in. */
    public static Optional<Leg> leg(Errand e, long clock) {
        long t = clock - e.leaves();
        if (t < 0 || t >= TRIP) return Optional.empty();
        if (t < LEG) return Optional.of(new Leg(e.from(), true, t / (double) LEG));
        if (t < LEG + BETWEEN) return Optional.empty();
        return Optional.of(new Leg(e.to(), false, (t - LEG - BETWEEN) / (double) LEG));
    }

    /** Whether raiders may find it now. */
    public static boolean found(Errand e, long clock) {
        return e.trouble() && leg(e, clock).filter(l -> l.along() >= TROUBLE_FROM && l.along() <= TROUBLE_TO).isPresent();
    }

    /** Whether a ship in trouble that nobody came to gets away by itself: half of them do. */
    public static boolean getsAway(Errand e) {
        return Math.floorMod(e.id() * 0x9E3779B97F4A7C15L >>> 40, 2) == 0;
    }

    /** The lots a post counts as sold lately when a load of {@code lots} lands, by how much each lot sold takes off the price. */
    public static int counts(int lots, double step) {
        return lots <= 0 ? 0 : Math.max(1, (int) Math.round(LANDING / step * lots / LOTS));
    }

    /**
     * What a post pays for a lot of a spice it is short of: it buys it whatever it buys today, for no less than its worth,
     * and a quarter more than that.
     *
     * @param today what it pays today, 0 if it doesn't buy that spice today
     * @param worth what the spice is worth, less what lots sold there lately take off
     */
    public static int shortPrice(int today, double worth) {
        return Math.max(1, (int) Math.round(Math.max(today, worth) * SHORT_PAYS));
    }

    // ---- where the next one goes ------------------------------------------------------------------------------

    /** A star an empire trades at: what is loaded there, and what it buys. */
    public record Stop(int star, String empire, double x, double y, String sells, Set<String> buys) {
        double distance(Stop o) {
            return Math.hypot(x - o.x, y - o.y);
        }
    }

    /**
     * The next trip to start, if there is one to make: from an empire with a ship to spare to a star in reach that buys
     * what it carries, that nobody else is bound for and where nothing has landed today. A star with a pilot and no
     * freighter about comes first: one leaves it, or else one is sent there. Elsewhere an empire keeps a ship in hand.
     *
     * @param here  the stars pilots are at
     * @param homes the stars with a headquarters: one freighter in two leaves from there, where there is the choice
     * @param trade whether two empires trade with each other
     */
    public static Optional<Errand> next(ErrandBook book, Collection<Stop> stops, Set<Integer> here, Set<Integer> homes, double reach, BiPredicate<String, String> trade, Random r) {
        if (full(book)) return Optional.empty();
        List<Stop> from = new ArrayList<>(), to = new ArrayList<>();
        for (Stop s : stops) {
            if (!s.sells().isEmpty() && book.out().stream().filter(e -> e.freight() && e.empire().equals(s.empire())).count() < EACH) from.add(s);
            if (book.out().stream().noneMatch(e -> e.freight() && e.to() == s.star()) && book.landed().stream().noneMatch(l -> l.star() == s.star() && book.clock() - l.at() < REST)) to.add(s);
        }
        Set<Integer> empty = new java.util.HashSet<>(here);
        for (Errand e : book.out()) if (e.freight()) for (long ahead = 0; ahead <= LOOK; ahead += LOOK) leg(e, book.clock() + ahead).ifPresent(l -> empty.remove(l.star()));
        List<Stop[]> leaving = new ArrayList<>(), coming = new ArrayList<>(), far = new ArrayList<>();
        for (Stop a : from)
            for (Stop b : to)
                if (a.star() != b.star() && b.buys().contains(a.sells()) && a.distance(b) <= reach && (a.empire().equals(b.empire()) || trade.test(a.empire(), b.empire()))) {
                    if (empty.contains(a.star())) leaving.add(new Stop[]{a, b});
                    else if (empty.contains(b.star())) coming.add(new Stop[]{a, b});
                    else if (book.out().stream().filter(e -> e.freight() && e.empire().equals(a.empire())).count() < EACH - 1) far.add(new Stop[]{a, b});
                }
        List<Stop[]> pick = !leaving.isEmpty() ? leaving : !coming.isEmpty() ? coming : far;
        if (pick.isEmpty()) return Optional.empty();
        Collections.shuffle(pick, r);
        Stop[] way = pick.get(0);
        if (r.nextBoolean()) way = pick.stream().filter(w -> homes.contains(w[0].star())).findFirst().orElse(way);
        return Optional.of(new Errand(book.next(), way[0].empire(), way[0].star(), way[1].star(), way[0].sells(), LOTS,
                book.clock() + (long) (r.nextDouble() * (pick == far ? WAIT : LOOK)), r.nextInt(TROUBLE) == 0));
    }
}

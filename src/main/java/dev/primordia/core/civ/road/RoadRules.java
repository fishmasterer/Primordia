package dev.primordia.core.civ.road;

import dev.primordia.core.civ.TownStreets;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Earthworks crews and the road they pave (roads design, build steps 2 and 3). A town's Earthworks citizens pave its
 * route line outward from its land a stretch each dawn, paid from the stockpile; small water gets a plank deck, but a
 * wide river or ravine and a rise too steep to follow stop the crew and become a named project. Pure: the plan is
 * worked out from the ground the line was surveyed over, so it is known whether or not anyone is near.
 */
public final class RoadRules {
    private RoadRules() {}

    /** Columns of road one Earthworks citizen paves a day. */
    public static final int PACE = 24;
    /** Citizens who can hold the Earthworks job. */
    public static final int MAX_CREW = 4;
    /** A road is this wide: the centre line and one either side. */
    public static final int HALF_WIDTH = 1;
    /** A road column costs a quarter of a material; a deck column over water costs 2 materials. */
    public static final int GROUND_QUARTERS = 1, DECK_QUARTERS = 8;
    /** Water (or a ravine) up to this wide the crew decks over by itself. */
    public static final int SHORT_BRIDGE = 24;
    /** A bridge runs level to the far side of a dip up to this wide. Over wider low land it comes down to the ground. */
    public static final int LONGEST_LEVEL = 64;
    /** A deck stands on a pier every this many columns. */
    public static final int PIER_EVERY = 8;
    /** A lantern post stands beside a town's or city's road every this many columns. */
    public static final int LANTERN_EVERY = 32;
    /** The most the road cuts into a rise or builds up over a dip at one column (the streets' rule). */
    public static final int MAX_CUT = TownStreets.MAX_CUT;
    /** A rise up to this high over the road can be cut through for a price; higher is a tunnel. */
    public static final int CUTTING_MAX = 10;
    /** Headroom kept clear over the road. */
    public static final int HEADROOM = 3;

    /** What the ground under a column is: its top's height and whether that top is water. */
    public record Ground(int y, boolean water) {}

    /** How a column is built. */
    public enum Kind {
        /** Paved on the ground, cutting or filling up to {@link #MAX_CUT}. */
        GROUND,
        /** A plank deck the crew lays over small water or a narrow ravine. */
        DECK,
        /** A paid long bridge's deck. */
        LONG_DECK,
        /** A paid cutting: the road runs level through the rise. */
        CUT,
        /** A tunnel (the Shaper's Hall). */
        TUNNEL
    }

    public record Cell(int y, Kind kind) {
        public boolean deck() {
            return kind == Kind.DECK || kind == Kind.LONG_DECK;
        }
    }

    /** Why the crew stops. */
    public enum StopKind {
        /** The ground ahead hasn't been surveyed yet: it is looked at when that land is next loaded. */
        UNKNOWN,
        /** Water or a ravine wider than {@link #SHORT_BRIDGE}. */
        BRIDGE_SITE,
        /** A rise of more than {@link #MAX_CUT}, up to {@link #CUTTING_MAX}. */
        CUTTING,
        /** A hill too big to cut. */
        TUNNEL
    }

    /** A stop: where, what, how long the obstacle runs and (for a rise) how high it stands over the road. */
    public record Stop(int index, StopKind kind, int length, int height) {
        public boolean project() {
            return kind != StopKind.UNKNOWN;
        }
    }

    /** The road as far as the crew can take it: a cell for each column up to the first stop. */
    public record Plan(List<Cell> cells, Optional<Stop> stop) {
        public int reach() {
            return cells.size();
        }
    }

    /**
     * Plans the road over {@code n} columns. {@code survey} gives each column's ground, or null if it hasn't been seen.
     * {@code paid} holds the indices of stops the town has paid for (a long bridge, a cutting or a tunnel), which the
     * plan then builds through.
     */
    public static Plan plan(int n, IntFunction<Ground> survey, Set<Integer> paid) {
        return plan(n, survey, paid, 0);
    }

    /**
     * As above. {@code asBuilt} is how many columns were laid when every bridge ran level to its end (before 0.39.1):
     * they are planned as they stand.
     */
    public static Plan plan(int n, IntFunction<Ground> survey, Set<Integer> paid, int asBuilt) {
        List<Cell> cells = new ArrayList<>();
        Integer prev = null;
        int i = 0;
        while (i < n) {
            Ground g = survey.apply(i);
            if (g == null) return new Plan(cells, Optional.of(new Stop(i, StopKind.UNKNOWN, 0, 0)));
            int y = prev == null ? g.y() : Math.max(prev - 1, Math.min(prev + 1, g.y()));
            if (g.water() && (i < asBuilt || y - g.y() <= MAX_CUT + 1)) {
                int w = run(i, n, survey, k -> k.water());
                boolean known = i + w >= n || survey.apply(i + w) != null;
                if (w > SHORT_BRIDGE && !paid.contains(i)) return new Plan(cells, Optional.of(new Stop(i, StopKind.BRIDGE_SITE, w, 0)));
                if (!known && w <= SHORT_BRIDGE) return new Plan(cells, Optional.of(new Stop(i, StopKind.UNKNOWN, 0, 0)));
                Kind k = w > SHORT_BRIDGE ? Kind.LONG_DECK : Kind.DECK;
                int deck = Math.max(g.y() + (k == Kind.LONG_DECK ? 1 : 0), prev == null ? g.y() : prev - 1);
                for (int j = 0; j < w; j++) cells.add(new Cell(deck, k));
                prev = deck;
                i += w;
                continue;
            }
            if (!g.water() && Math.abs(y - g.y()) <= MAX_CUT) {
                cells.add(new Cell(y, Kind.GROUND));
                prev = y;
                i++;
                continue;
            }
            final int level = y;
            if (g.y() < y) { // a dip too deep to fill: a ravine, bridged like water of its width
                int w = run(i, n, survey, k -> k.water() || k.y() < level - MAX_CUT);
                boolean lands = i + w < n && survey.apply(i + w) != null;
                if (i >= asBuilt && !(lands && w <= LONGEST_LEVEL)) { // nothing to land on at this height: down to the ground
                    boolean more = i + w < n && w <= LONGEST_LEVEL; // the far side may be just past what has been seen
                    List<Integer> down = more ? null : descent(i, n, survey, level);
                    if (down == null) {
                        if (w > SHORT_BRIDGE && !paid.contains(i)) return new Plan(cells, Optional.of(new Stop(i, StopKind.BRIDGE_SITE, w, 0)));
                        return new Plan(cells, Optional.of(new Stop(i, StopKind.UNKNOWN, 0, 0)));
                    }
                    int far = down.size();
                    if (far > SHORT_BRIDGE && !paid.contains(i)) return new Plan(cells, Optional.of(new Stop(i, StopKind.BRIDGE_SITE, far, 0)));
                    for (int d : down) cells.add(new Cell(d, far > SHORT_BRIDGE ? Kind.LONG_DECK : Kind.DECK));
                    prev = down.get(far - 1);
                    i += far;
                    continue;
                }
                if (w > SHORT_BRIDGE && !paid.contains(i)) return new Plan(cells, Optional.of(new Stop(i, StopKind.BRIDGE_SITE, w, 0)));
                Kind k = w > SHORT_BRIDGE ? Kind.LONG_DECK : Kind.DECK;
                for (int j = 0; j < w; j++) cells.add(new Cell(level, k));
                i += w;
                continue;
            }
            // A rise too steep to follow.
            int w = run(i, n, survey, k -> !k.water() && k.y() > level + MAX_CUT);
            int h = 0;
            for (int j = 0; j < w; j++) h = Math.max(h, survey.apply(i + j).y() - level);
            StopKind kind = h <= CUTTING_MAX ? StopKind.CUTTING : StopKind.TUNNEL;
            if (!paid.contains(i)) return new Plan(cells, Optional.of(new Stop(i, kind, w, h)));
            for (int j = 0; j < w; j++) cells.add(new Cell(level, kind == StopKind.CUTTING ? Kind.CUT : Kind.TUNNEL));
            i += w;
        }
        return new Plan(cells, Optional.empty());
    }

    /**
     * A bridge that comes down from {@code level}, a block every second column (a block a column where the road ends
     * before that gets it down), until it meets dry ground. Null while the ground it would meet hasn't been seen.
     */
    private static List<Integer> descent(int i, int n, IntFunction<Ground> survey, int level) {
        List<Integer> down = null;
        for (int run = 2; run >= 1; run--) {
            down = new ArrayList<>();
            int y = level;
            for (int j = i; j < n; j++) {
                Ground g = survey.apply(j);
                if (g == null) return null;
                int next = (j - i) % run == run - 1 ? y - 1 : y;
                if (g.water()) next = Math.max(next, Math.min(y + 1, g.y() + 1)); // over water, never in it
                else if (g.y() >= next - 1 && !down.isEmpty()) return down; // down to a step above it
                y = next;
                down.add(y);
            }
        }
        return down;
    }

    /**
     * Where a level bridge that never met the ground begins among the first {@code laid} columns of a road planned
     * the way they were before 0.39.1, or {@code laid} if there is none.
     */
    public static int hanging(int n, IntFunction<Ground> survey, Set<Integer> paid, int laid) {
        List<Cell> cells = plan(n, survey, paid, n).cells();
        int end = Math.min(laid, cells.size());
        if (end == 0 || !cells.get(end - 1).deck()) return laid;
        int from = end - 1, level = cells.get(from).y();
        while (from > 0 && cells.get(from - 1).deck() && cells.get(from - 1).y() == level) from--;
        int to = end;
        while (to < cells.size() && cells.get(to).deck() && cells.get(to).y() == level) to++;
        Ground last = survey.apply(to - 1);
        boolean met = to < n && survey.apply(to) != null || last != null && last.y() >= level - MAX_CUT;
        return met ? laid : from;
    }

    /** How many columns from {@code i} on are known and match. */
    static int run(int i, int n, IntFunction<Ground> survey, java.util.function.Predicate<Ground> match) {
        int w = 0;
        while (i + w < n) {
            Ground g = survey.apply(i + w);
            if (g == null || !match.test(g)) break;
            w++;
        }
        return w;
    }

    /** Whether a ride of {@code length} went straight enough to be a road between ends {@code apart} blocks apart. */
    public static boolean direct(double length, double apart) {
        return length <= 2 * apart;
    }

    // ---- the day's work -----------------------------------------------------------------------------------------

    /** Quarter-materials a column costs to pave. */
    public static int quarters(Cell c) {
        return switch (c.kind()) {
            case DECK -> DECK_QUARTERS;
            case LONG_DECK -> 0; // paid for as a project
            default -> GROUND_QUARTERS;
        };
    }

    /** Materials to pave columns {@code from} (inclusive) to {@code to} (exclusive): a material per 4 road columns, rounded up. */
    public static int cost(Plan plan, int from, int to) {
        int q = 0;
        for (int i = Math.max(0, from); i < Math.min(to, plan.reach()); i++) q += quarters(plan.cells().get(i));
        return (q + 3) / 4;
    }

    /** One dawn's work: how far the road now reaches, and the materials it took. */
    public record Day(int progress, int spent) {}

    /**
     * The crew's dawn: {@link #PACE} columns per citizen (up to {@link #MAX_CREW}), never past the plan's first stop,
     * and no more than the stockpile pays for.
     */
    public static Day day(int progress, int crew, long materials, Plan plan) {
        int target = Math.min(plan.reach(), progress + PACE * Math.min(Math.max(0, crew), MAX_CREW));
        while (target > progress && cost(plan, progress, target) > materials) target--;
        if (target <= progress) return new Day(progress, 0);
        return new Day(target, cost(plan, progress, target));
    }

    /** Whole days four citizens take to pave a road of {@code columns}, for the ledger. */
    public static int days(int columns, int crew) {
        int perDay = PACE * Math.max(1, Math.min(crew, MAX_CREW));
        return (columns + perDay - 1) / perDay;
    }

    // ---- projects -----------------------------------------------------------------------------------------------

    /** Materials a long bridge costs per column: a timber trestle for a village or town, stone arches for a city. */
    public static int bridgePerColumn(int tier) {
        return tier >= 2 ? 5 : 3;
    }

    /** What the town pays to answer a stop: a long bridge, or a cutting. A tunnel is the Shaper's Hall's. */
    public static Optional<Integer> price(Stop s, int tier) {
        return switch (s.kind()) {
            case BRIDGE_SITE -> Optional.of(s.length() * bridgePerColumn(tier));
            case CUTTING -> Optional.of(10 + s.length() * (s.height() - MAX_CUT));
            default -> Optional.empty();
        };
    }

    /** Whether column {@code i} of a laid road carries a lantern post (town size and above). */
    public static boolean lantern(int i, int tier, Cell c) {
        return tier >= 1 && i > 0 && i % LANTERN_EVERY == 0 && c.kind() == Kind.GROUND;
    }

    /** Whether column {@code i} of a deck stands on a pier. */
    public static boolean pier(int i) {
        return i % PIER_EVERY == 0;
    }

    /** The ledger's name for a stop, as "the river near 412, -880". */
    public static String obstacle(Stop s) {
        return switch (s.kind()) {
            case BRIDGE_SITE -> "a crossing " + s.length() + " blocks wide";
            case CUTTING -> "a rise " + s.height() + " blocks high";
            case TUNNEL -> "a hill too big to cut";
            case UNKNOWN -> "unsurveyed land";
        };
    }

    // ---- caravans on the road -----------------------------------------------------------------------------------

    /** A caravan's timetable, in ticks of the day (0 is dawn): it leaves, rests at midday, and arrives before dusk. */
    public static final int LEAVE = 1000, REST_FROM = 5500, REST_TO = 6500, ARRIVE = 11000;
    /** A member this near where the timetable puts a caravan sees it there. */
    public static final int SEE_CARAVAN = 96;

    /**
     * How far along a road of {@code length} a caravan is at {@code dayTime} (0 to 23999), resting at {@code rest}
     * blocks along it over midday; empty while it isn't on the road.
     */
    public static java.util.OptionalDouble caravanAt(long dayTime, double length, double rest) {
        long t = Math.floorMod(dayTime, 24000L);
        if (t < LEAVE || t >= ARRIVE || length <= 0) return java.util.OptionalDouble.empty();
        rest = Math.max(0, Math.min(length, rest));
        if (t < REST_FROM) return java.util.OptionalDouble.of(rest * (t - LEAVE) / (double) (REST_FROM - LEAVE));
        if (t < REST_TO) return java.util.OptionalDouble.of(rest);
        return java.util.OptionalDouble.of(rest + (length - rest) * (t - REST_TO) / (double) (ARRIVE - REST_TO));
    }
}

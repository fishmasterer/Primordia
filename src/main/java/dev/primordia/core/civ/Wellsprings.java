package dev.primordia.core.civ;

import dev.primordia.core.sim.Resource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wellsprings: a few rich resource sites in the land between the rival cities, shown on every Atlas. They are worth
 * more than an ordinary Claim Post's node and there are only a handful, so they are raced for: a rival city without
 * one sends its people to the nearest free wellspring and holds it a few days later unless a town's Claim Post gets
 * there first. A city's wellspring is guarded; beat the guards and it is free again, or win the city and it pays
 * your town. A town holds one with an ordinary Claim Post, so the post's own rules (the cap, upkeep, fading after
 * days unvisited, and other teams breaking it only in a war) all apply. What it gives has to be fetched from its store
 * ({@link WellspringRules}). Pure rules; the world side is {@code WellspringWorld}.
 */
public final class Wellsprings {
    private Wellsprings() {}

    /** What a wellspring gives, and the Claim Post node it counts as for a town's post. */
    public enum Kind {
        STONE("stone", "Stone wellspring", Resource.MATERIALS, ClaimNodes.Kind.ORE_CAVE),
        GREEN("green", "Green wellspring", Resource.FOOD, ClaimNodes.Kind.FARMLAND),
        GOLD("gold", "Spice wellspring", Resource.WEALTH, ClaimNodes.Kind.CROSSING);

        public final String id, displayName;
        public final Resource good;
        public final ClaimNodes.Kind node;

        Kind(String id, String displayName, Resource good, ClaimNodes.Kind node) {
            this.id = id;
            this.displayName = displayName;
            this.good = good;
            this.node = node;
        }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return STONE;
        }
    }

    /** Who has a wellspring: nobody, a city on its way, a city, or a town's Claim Post. */
    public enum State {
        FREE, EYED, CITY, TOWN;

        public static State byId(String id) {
            for (State s : values()) if (s.name().equalsIgnoreCase(id)) return s;
            return FREE;
        }
    }

    /** A town's post on a wellspring pays this much of its good a day, however far from the Hall, on a server where nobody has to fetch it. */
    public static final int RICH = 8;
    /** On such a server, a city's wellspring adds this to its stock a day, or pays it to the town the city answers to. */
    public static final int CITY_YIELD = 4;
    /** On such a server, a town's spice wellspring pays this much more once its cave is reached, and nothing before. */
    public static final int CAVE_YIELD = 4;
    /** A Claim Post this close to a wellspring's centre claims it. */
    public static final int RADIUS = 12;
    /** Days between a city setting out for a wellspring and holding it. */
    public static final int MOVE_DAYS = 3;
    /** A city reaches for a wellspring at most this far from it. */
    public static final int REACH = 900;
    /** Guards a city keeps at its wellspring; they stand when someone from a town comes within {@link #SPRING}. */
    public static final int GUARDS = 3, SPRING = 32;
    /** After its guards are beaten, the city leaves that wellspring alone this many days. */
    public static final int GRACE_DAYS = 4;
    /** Relation with the city for beating its guards, and for claiming the wellspring it was on its way to. */
    public static final int FORCE_RELATION = -20, BEATEN_RELATION = -5;
    /** Wellsprings stand at least this far from each other and from a city or the Hall. */
    public static final int SPACING = 160;

    /**
     * One wellspring. {@code who} is the city for EYED and CITY, the town for TOWN, and for FREE the city that was
     * just driven off (or null). {@code day} is the day an EYED city arrives, the day a CITY or TOWN took it, or the
     * last day of a FREE one's grace. {@code post} is a TOWN's Claim Post. {@code store} is what there is to fetch
     * above ground, and {@code root} the cave under a spice one.
     */
    public record Site(UUID id, String dim, int x, int z, Kind kind, State state, UUID who, long day, UUID post, int store, SpiceRoot root, int ridden, boolean surface) {
        /** A new one, full. */
        public Site(UUID id, String dim, int x, int z, Kind kind) {
            this(id, dim, x, z, kind, State.FREE, null, 0, null, kind == Kind.GOLD ? 0 : WellspringTuning.now().store(), SpiceRoot.fresh(kind), 0, false);
        }

        public Site withStore(int n) {
            return new Site(id, dim, x, z, kind, state, who, day, post, Math.max(0, n), root, ridden, surface);
        }

        public Site withRoot(SpiceRoot r) {
            return new Site(id, dim, x, z, kind, state, who, day, post, store, r, ridden, surface);
        }

        /** Ridden home by rail with a load: one more than the town's online day, or 0 for never. Another holder starts over. */
        public Site withRidden(int n) {
            return new Site(id, dim, x, z, kind, state, who, day, post, store, root, n, surface);
        }

        public Site free() {
            return new Site(id, dim, x, z, kind, State.FREE, null, 0, null, left(), root, 0, false);
        }

        public Site drivenOff(long today) {
            return new Site(id, dim, x, z, kind, State.FREE, who, today + GRACE_DAYS, null, left(), root, 0, false);
        }

        public Site eyedBy(UUID city, long today) {
            return new Site(id, dim, x, z, kind, State.EYED, city, today + MOVE_DAYS, null, left(), root, 0, false);
        }

        public Site heldByCity(long today) {
            return new Site(id, dim, x, z, kind, State.CITY, who, today, null, left(), root, 0, false);
        }

        public Site heldByTown(UUID town, UUID post, long today) {
            return new Site(id, dim, x, z, kind, State.TOWN, town, today, post, left(), root, 0, false);
        }

        /** Whether there is a cave under it, or will be once its land is loaded. */
        public boolean cave() {
            return kind == Kind.GOLD && root.state() != SpiceRoot.State.NONE;
        }

        /** How the Atlas marks its cave: "closed" until somebody has got in, then "open", or nothing without one. */
        public String caveMark() {
            return !cave() ? "" : root.reached() ? "open" : "closed";
        }

        /**
         * Whether all it gives lies in its cave. A spice wellspring with no room for one gives it above, as every other sort does. So does
         * a town's while its cave can't be made, and one it held before spice moved underground, until that cave is reached.
         */
        public boolean fromCave() {
            return cave() && (state != State.TOWN || root.open() && !(surface && !root.reached()));
        }

        /** What is above when somebody else takes it over: nothing over a cave. */
        private int left() {
            return cave() ? 0 : store;
        }

        /** What it holds where its goods are, and the most of that. */
        public int holds() {
            return fromCave() ? root.store() : store;
        }

        public int most() {
            return fromCave() ? WellspringTuning.now().caveStore() : WellspringTuning.now().store();
        }

        /** How full it is, as goods above ground would be: what a price or a plume goes by. */
        public int asStore() {
            return fromCave() ? (int) Math.round(Math.min(1, root.store() / (double) Math.max(1, most())) * WellspringTuning.now().store()) : store;
        }

        /** After a dawn. */
        public Site refilled() {
            return withStore(fromCave() ? store : WellspringRules.refilled(store)).withRoot(root.refilled());
        }

        /** Whether the city that holds it gets anything from it: not before it has dug down to the spice. */
        public boolean cityThrough() {
            return !cave() || root.reached() || root.dug() >= WellspringTuning.now().digDays();
        }

        /** What such a city takes from it today, and what is left. */
        public int cityTakes() {
            return cityThrough() ? WellspringRules.cityTakes(cave() ? root.store() : store) : 0;
        }

        public Site taken(int n) {
            return cave() ? withRoot(root.withStore(root.store() - n)) : withStore(store - n);
        }

        public double distanceTo(int px, int pz) {
            return Math.hypot(x - px, z - pz);
        }

        /** Whether {@code city} may set out for this wellspring today. */
        public boolean openTo(UUID city, long today) {
            return state == State.FREE && !(city.equals(who) && today <= day);
        }

        /** Days until an EYED city holds it. */
        public long daysLeft(long today) {
            return Math.max(0, day - today);
        }
    }

    /** How many wellsprings a town's Atlas of {@code cities} rival cities has: one for every two, at least one. */
    public static int count(int cities) {
        return cities <= 0 ? 0 : Math.max(1, (cities + 1) / 2);
    }

    /**
     * Where the wellsprings of an Atlas go: between angular neighbours among the cities, pulled a little toward the
     * Hall, so each lies between two rivals and neither it nor the town starts on top of one. With one city, halfway
     * to it. Returns {x, z, kind ordinal}, the same for the same seed.
     */
    public static List<int[]> layout(long seed, int hallX, int hallZ, List<int[]> cities) {
        List<int[]> out = new ArrayList<>();
        if (cities.isEmpty()) return out;
        List<int[]> ring = new ArrayList<>(cities);
        ring.sort(Comparator.comparingDouble(c -> Math.atan2(c[1] - hallZ, c[0] - hallX)));
        java.util.Random rng = new java.util.Random(seed ^ 0x57E115L);
        int n = count(ring.size()), first = Math.floorMod((int) (seed >>> 7), Kind.values().length);
        for (int i = 0; i < n; i++) {
            int[] a = ring.get((2 * i) % ring.size()), b = ring.get((2 * i + 1) % ring.size());
            double mx = (a[0] + b[0]) / 2.0, mz = (a[1] + b[1]) / 2.0;
            if (ring.size() == 1) { mx = (a[0] + hallX) / 2.0; mz = (a[1] + hallZ) / 2.0; }
            else { mx += (hallX - mx) * 0.15; mz += (hallZ - mz) * 0.15; }
            out.add(new int[]{(int) Math.round(mx) + rng.nextInt(49) - 24, (int) Math.round(mz) + rng.nextInt(49) - 24,
                    (first + i) % Kind.values().length});
        }
        return out;
    }

    /** The k-th other spot to try when a wellspring's first spot is in water or too close to something: a widening ring. */
    public static int[] resite(int[] first, int k) {
        double angle = k * 2.399963, r = 48.0 * Math.ceil(k / 3.0);
        return new int[]{first[0] + (int) Math.round(Math.cos(angle) * r), first[1] + (int) Math.round(Math.sin(angle) * r), first[2]};
    }

    /** The nearest wellspring a city at (x, z) may set out for today, within reach. */
    public static Optional<Site> nearestOpen(UUID city, String dim, int x, int z, List<Site> sites, long today) {
        Site best = null;
        for (Site s : sites) {
            if (!s.dim().equals(dim) || !s.openTo(city, today) || s.distanceTo(x, z) > REACH) continue;
            if (best == null || s.distanceTo(x, z) < best.distanceTo(x, z)) best = s;
        }
        return Optional.ofNullable(best);
    }

    /** Whether the city already has, or is on its way to, a wellspring. */
    public static boolean busy(UUID city, List<Site> sites) {
        for (Site s : sites) if ((s.state() == State.CITY || s.state() == State.EYED) && city.equals(s.who())) return true;
        return false;
    }

    /** What a town's post on a wellspring gets on top of the post's own yield, so the two come to {@link #RICH}. */
    public static int bonus(int postYield) {
        return Math.max(0, RICH - postYield);
    }

    /** The wellspring a block at (x, z) is on, if any. */
    public static Optional<Site> at(List<Site> sites, String dim, int x, int z) {
        for (Site s : sites) if (s.dim().equals(dim) && s.distanceTo(x, z) <= RADIUS) return Optional.of(s);
        return Optional.empty();
    }

    /** One line on a wellspring for the Atlas and the action bar. {@code whoName} names the city or town in {@code who}. */
    public static String describe(Site s, String whoName, boolean yours, long today) {
        String good = s.kind().good == Resource.WEALTH ? "treasure" : s.kind().good.name().toLowerCase();
        String left = deeper(s, good);
        return switch (s.state()) {
            case FREE -> "Free. " + left + "A Claim Post within " + RADIUS + " blocks takes it.";
            case EYED -> whoName + " is on its way and holds it in " + s.daysLeft(today) + " day" + (s.daysLeft(today) == 1 ? "" : "s")
                    + ". A Claim Post here first keeps it from them.";
            case CITY -> yours && !s.cityThrough() ? whoName + " answers to you, and is still digging down to its " + good + "."
                    : yours ? whoName + " answers to you, and brings your town " + good + " from it each day."
                    : whoName + " holds it. Buy it, bribe its " + GUARDS + " guards, preach here, beat the guards, or win the city.";
            case TOWN -> yours ? "Yours. " + left + (s.fromCave() && !s.root().reached() ? "" : "A harvester takes it home, or drive a vehicle here.")
                    : whoName + " holds it with a Claim Post. It is theirs to sell, and only a war lets you break the post.";
        };
    }

    /** What a line says of what it holds and where that is. */
    private static String deeper(Site s, String good) {
        if (!s.fromCave()) return "It holds " + s.store() + " " + good + ". " + (s.surface() && s.root().open() ? "More lies in a cave deep below. " : "");
        return s.root().reached() ? "Its cave holds " + s.root().store() + " " + good + ". " : "Its " + good + " lies in a cave deep below. Dig a tunnel down to it. ";
    }

    /** The same on a server where nobody has to fetch it ({@code wellspringStores} off). */
    public static String describeSimple(Site s, String whoName, boolean yours, long today) {
        String good = s.kind().good == Resource.WEALTH ? "treasure" : s.kind().good.name().toLowerCase();
        return switch (s.state()) {
            case FREE -> "Free. A Claim Post within " + RADIUS + " blocks takes it: " + RICH + " " + good + " a day.";
            case EYED -> describe(s, whoName, yours, today);
            case CITY -> yours ? whoName + " answers to you: it pays your town " + CITY_YIELD + " " + good + " a day."
                    : whoName + " holds it. Beat its " + GUARDS + " guards to free it, or win the city.";
            case TOWN -> yours ? "Yours: " + (s.fromCave() && !s.root().reached() ? 0 : RICH + (s.root().reached() ? CAVE_YIELD : 0)) + " " + good + " a day while its Claim Post is visited."
                    : whoName + " holds it with a Claim Post. Only a war lets you break it.";
        };
    }
}

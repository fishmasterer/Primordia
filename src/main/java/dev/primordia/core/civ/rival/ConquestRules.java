package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The conquest of the world (docs/conquest.md): once a town has finished its Civilization stage, its leader may open Bannerlord's full map
 * of 53 cities and 67 castles round it, under eight empires. What is known of it, where its places are looked for and how they are shared
 * out. Pure.
 */
public final class ConquestRules {
    private ConquestRules() {}

    /** The full map, with what the town that opens it already has on its own Atlas. */
    public static final int CITIES = 53, CASTLES = 67, EMPIRES = 8;
    /** With fewer new cities than this there is no map worth opening. */
    public static final int LEAST = 30;
    /** How far out from the hall of the town that opens it the new places lie, in blocks. */
    public static final int FROM = 1200, TO = 4500;

    // ---- what is known of it ----------------------------------------------------------------------------------------

    /**
     * NONE: nobody asked. PLANNING: its places are being chosen. READY: the leader may see how many there are, and open it. OPENING: they are
     * being written down, and a server that stopped meanwhile goes on with it. OPEN and WON: they stand.
     */
    public enum Stage { NONE, PLANNING, READY, OPENING, OPEN, WON }

    public enum Status { PLANNED, STANDS, DROPPED }

    /**
     * One of its places. All that is needed to make it again, exactly as it was, is here.
     *
     * @param seed what its id, name and people come from, and {@code lord} the seed of the city whose lord has it, for a castle
     * @param empire which of the empires it is founded in, and {@code why} it was dropped
     */
    public record Place(boolean castle, long seed, int x, int z, int level, long lord, int empire, Status status, String why) {
        public Place in(int empire) {
            return new Place(castle, seed, x, z, level, lord, empire, status, why);
        }

        public Place stands() {
            return new Place(castle, seed, x, z, level, lord, empire, Status.STANDS, "");
        }

        public Place dropped(String why) {
            return new Place(castle, seed, x, z, level, lord, empire, Status.DROPPED, why);
        }
    }

    /**
     * A town in it.
     *
     * @param entered the cities and castles it came with, which are safe for good
     * @param left    the day it left, or -1, and {@code again} the first day it may come back
     * @param lastOn  the latest real time somebody of it was on, in milliseconds. It only ever grows, whatever the server's clock does
     */
    public record Member(UUID town, long joined, List<UUID> entered, long left, long again, long lastOn) {
        public Member {
            entered = List.copyOf(entered);
        }

        public Member on(long time) {
            return time <= lastOn ? this : new Member(town, joined, entered, left, again, time);
        }

        /** Whether it is in the conquest now. */
        public boolean in() {
            return left < 0;
        }

        /** Whether what it conquered may be attacked with nobody of it on: once nobody has been for {@link #AWAY_DAYS} real days. */
        public boolean gone(long time) {
            return time - lastOn > AWAY_DAYS * 86_400_000L;
        }

        public Member leaves(long day) {
            return new Member(town, joined, entered, day, day + AGAIN_DAYS, lastOn);
        }
    }

    /**
     * What the King of the world has: the leader of the town that won.
     *
     * @param monument whether they were given the monument for their capital
     * @param bare     whether they took the crown off
     */
    public record Honours(boolean monument, boolean bare) {
        public static final Honours NONE = new Honours(false, false);
    }

    /**
     * All of it.
     *
     * @param x      where the hall of the town that began it stood, with {@code z}
     * @param cursor how many spots have been looked at
     * @param empires the civilizations of the eight empires, in the order of {@link Place#empire}
     * @param honours what the winners' leader has of it
     */
    public record Conquest(Stage stage, long seed, Optional<UUID> by, int x, int z, long began, int cities, int castles, int cursor, List<Place> places, List<UUID> empires,
                           List<Member> towns, Optional<UUID> winner, long won, Honours honours) {
        public static final Conquest NONE = new Conquest(Stage.NONE, 0, Optional.empty(), 0, 0, -1, 0, 0, 0, List.of(), List.of(), List.of(), Optional.empty(), -1, Honours.NONE);

        public Conquest {
            places = List.copyOf(places);
            empires = List.copyOf(empires);
            towns = List.copyOf(towns);
        }

        /** Asked for by a town. */
        public static Conquest plan(long seed, UUID by, int x, int z, long day, int cities, int castles) {
            return new Conquest(Stage.PLANNING, seed, Optional.of(by), x, z, day, cities, castles, 0, List.of(), List.of(), List.of(), Optional.empty(), -1, Honours.NONE);
        }

        public Conquest at(Stage next) {
            return new Conquest(next, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        public Conquest looked(int cursor) {
            return new Conquest(stage, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        public Conquest with(List<Place> places) {
            return new Conquest(stage, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        public Conquest with(Place p) {
            List<Place> all = new ArrayList<>(places);
            all.add(p);
            return with(all);
        }

        /** With the place of this seed changed. */
        public Conquest change(long seed, UnaryOperator<Place> to) {
            return with(places.stream().map(p -> p.seed() == seed ? to.apply(p) : p).toList());
        }

        public Conquest under(List<UUID> empires) {
            return new Conquest(stage, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        public Conquest joinedBy(List<Member> towns) {
            return new Conquest(stage, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        public Conquest wonBy(UUID town, long day) {
            return new Conquest(Stage.WON, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, Optional.of(town), day, Honours.NONE);
        }

        public Conquest with(Honours honours) {
            return new Conquest(stage, seed, by, x, z, began, cities, castles, cursor, places, empires, towns, winner, won, honours);
        }

        /** Whether its places stand in the world, or are about to. */
        public boolean open() {
            return stage == Stage.OPENING || stage == Stage.OPEN || stage == Stage.WON;
        }

        /** How many cities or castles of it there are, without the dropped. */
        public int count(boolean castles) {
            return (int) places.stream().filter(p -> p.castle() == castles && p.status() != Status.DROPPED).count();
        }

        /** Whether there is enough room in the world to open it. */
        public boolean enough() {
            return count(false) >= LEAST;
        }
    }

    // ---- where its places are looked for ----------------------------------------------------------------------------

    /** Spots looked at for its cities, and for each castle, before there is no more room. */
    public static final int CITY_LOOKS = 4000, CASTLE_LOOKS = 60;
    /** How far from its lord's city a castle may lie: further than in a small stage, as the cities themselves lie further apart. */
    public static final int CASTLE_REACH = 900;
    /** The most castles one city's lord is founded with. */
    public static final int EACH = 4;

    /** The k-th spot for a city, evenly spread over the whole ring from the first one on. */
    public static int[] spot(long seed, int k, int x, int z) {
        double u = frac(Math.floorMod(seed, 9973) / 9973.0 + (k + 1) * 0.7548776662466927), v = frac(Math.floorMod(seed >> 16, 9973) / 9973.0 + (k + 1) * 0.5698402909980532);
        return ring(u, v, FROM, TO, x, z);
    }

    /** The k-th spot for a castle of a lord's, evenly spread round their city from {@code apart} blocks on. */
    public static int[] castleSpot(long seed, int k, int x, int z, int apart) {
        double u = frac(Math.floorMod(seed, 9973) / 9973.0 + (k + 1) * 0.7548776662466927), v = frac(Math.floorMod(seed >> 16, 9973) / 9973.0 + (k + 1) * 0.5698402909980532);
        return ring(u, v, apart + 1, CASTLE_REACH, x, z);
    }

    private static int[] ring(double u, double v, int from, int to, int x, int z) {
        double r = Math.sqrt((double) from * from + u * ((double) to * to - (double) from * from)), a = 2 * Math.PI * v;
        return new int[]{(int) Math.round(x + Math.cos(a) * r), (int) Math.round(z + Math.sin(a) * r)};
    }

    private static double frac(double d) {
        return d - Math.floor(d);
    }

    /** What the place found at the n-th look is made from: no two in a world have the same. */
    public static long seed(long seed, int look) {
        return seed * 31 + 0xC0009E57L + look * 0x9E3779B97F4A7C15L;
    }

    /** The level a city starts at, by its number: one in nine is great, and two in nine are large. */
    public static int level(int n) {
        return n % 9 == 0 ? 4 : n % 3 == 0 ? 3 : 2;
    }

    /** The level of every castle's ring. */
    public static final int CASTLE_LEVEL = 3;

    // ---- the towns in it --------------------------------------------------------------------------------------------

    /** Days a town stays at least, and days after leaving before it may come back. */
    public static final int STAY_DAYS = 5, AGAIN_DAYS = 10;
    /** Real days with nobody of a town on after which its conquests are no longer safe. What it entered with always is. */
    public static final int AWAY_DAYS = 7;

    /** Why a town may not attack or win over a place, or OK. */
    public enum Touch { OK, NOT_IN, STAGE, HOME, AWAY }

    /**
     * Whether a town may lay hands on a place.
     *
     * @param conquest whether the place came with the conquest, and {@code in} whether the town is in it
     * @param own      whether the place is one of the town's own Civilization stage
     * @param stage    whether it belongs to the stage of a town that is not in the conquest
     * @param home     whether another town entered the conquest with it
     * @param away     whether another town in the conquest holds it with nobody on, and hasn't been away for long
     */
    public static Touch touch(boolean conquest, boolean in, boolean own, boolean stage, boolean home, boolean away) {
        if (conquest && !in) return Touch.NOT_IN;
        if (home) return Touch.HOME;
        if (!conquest && in && stage && !own) return Touch.STAGE;
        return conquest && away ? Touch.AWAY : Touch.OK;
    }

    /** Whether a side holds too much of the map to begin a war: more than half of its cities. */
    public static boolean tooMuch(int cities, int all) {
        return cities * 2 > all;
    }

    // ---- whose they are ---------------------------------------------------------------------------------------------

    /**
     * Shares its cities out between the empires, each a slice of the ring, so that it lies in one piece and borders two others. The
     * slices begin where the ring is widest open. A castle goes with its lord.
     */
    public static List<Place> share(List<Place> places, int x, int z, int empires) {
        List<Place> cities = new ArrayList<>(places.stream().filter(p -> !p.castle() && p.status() != Status.DROPPED).toList());
        cities.sort(Comparator.comparingDouble((Place p) -> Math.atan2(p.z() - z, p.x() - x)).thenComparingLong(Place::seed));
        int n = cities.size(), first = 0;
        double widest = -1;
        for (int i = 0; i < n; i++) {
            Place a = cities.get(Math.floorMod(i - 1, n)), b = cities.get(i);
            double gap = Math.floorMod((long) Math.toDegrees(Math.atan2(b.z() - z, b.x() - x) - Math.atan2(a.z() - z, a.x() - x)), 360L);
            if (gap > widest) {
                widest = gap;
                first = i;
            }
        }
        java.util.Map<Long, Integer> of = new java.util.HashMap<>();
        for (int i = 0; i < n; i++) of.put(cities.get((first + i) % n).seed(), (int) ((long) i * empires / n));
        return places.stream().map(p -> p.in(of.getOrDefault(p.castle() ? p.lord() : p.seed(), 0))).toList();
    }
}

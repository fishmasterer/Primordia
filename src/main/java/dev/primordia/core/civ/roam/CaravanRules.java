package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.rival.CityPrices;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * How a caravan trades and where it goes next (docs/roaming-parties.md). As in Bannerlord: on leaving a city it weighs every other by
 * what it can sell and buy there, over the days to get there, and its home pulls harder the longer it has been away. Then it goes, and
 * changes its mind only if it can't get in. Prices are shares of a good's usual price (1 is usual). Money is before the world's scale.
 * Their sums of money are kept as shares of what a caravan sets out with, so that they fit a small one.
 */
public final class CaravanRules {
    private CaravanRules() {}

    /** The most caravans in a world, what one sets out with, and the crates it can carry. */
    public static final int MOST = 6, START = 2_000, ROOM = 12;
    /** The guards of a caravan from a city of this level: a full band beats those of a village. */
    public static int guards(int cityLevel) {
        return 4 + Math.max(1, cityLevel);
    }

    /** What its owner takes each day: a fifth of what it has over what it set out with. */
    public static double pays(double money) {
        return Math.max(0, money - START) / 5;
    }

    // A player's own, as in Bannerlord too: what it costs is what it sets out with.
    private static final int SMALL = 3_000, LARGE = 4_500, LARGE_ROOM = 20;
    /** A player's caravan never has less than this in the morning, while its owner can add what is missing. */
    public static final int FLOOR = START / 2;

    public static int price(boolean large) {
        return large ? LARGE : SMALL;
    }

    public static int room(boolean large) {
        return large ? LARGE_ROOM : ROOM;
    }

    /** The guards of a player's caravan from a city of this level: half as many again as the city's own, or two and a half times as many. */
    public static int guards(int cityLevel, boolean large) {
        return (int) Math.round(guards(cityLevel) * (large ? 2.5 : 1.5));
    }

    /**
     * A morning of a player's caravan.
     *
     * @param pays  what its owner gets: a tenth of what it has over {@link #START}
     * @param asks  what its owner is to add, for it to have {@link #FLOOR} again
     * @param money what it has left without that
     */
    public record Morning(double pays, double asks, double money) {}

    /**
     * @param wages what its guards are paid a day
     * @param there whether its owner is on: nobody's purse is drawn on while they are away
     */
    public static Morning morning(double money, double wages, boolean there) {
        double pays = Math.max(0, money - START) / 10, left = Math.max(0, money - pays - Math.max(0, wages));
        return new Morning(pays, there ? Math.max(0, FLOOR - left) : 0, left);
    }

    /** How much of what it pays is earned by trade. The rest is its owner's own money coming back, of which {@code own} is still in it. */
    public static double earned(double money, double own, double pays) {
        return Math.min(pays, Math.max(0, money - own));
    }

    /** Ticks it stays in a city: every hour, a thousand ticks, it has a chance of one in three to go. {@code roll} is from 0 to 1. */
    public static long stay(double roll) {
        return 1000L * Math.max(1, Math.min(12, (long) Math.ceil(Math.log(Math.max(1e-9, 1 - roll)) / Math.log(2 / 3.0))));
    }

    /** The usual way between neighbouring cities takes this many days, and a way of {@link #VERY_FAR} days is only gone if there is no other. */
    public static final double GAP = 0.6, VERY_FAR = 5 * GAP;
    /** A trip takes a third as long here as in Bannerlord, so each day away from home counts as this many. */
    public static final double AWAY = 3;
    /** A caravan that is lost is made up for with this chance each day. */
    public static final double AGAIN = 0.75;
    /** A caravan leaves a keeper this share of their purse, for the players who come after it. Ours: theirs may take all of it. */
    public static final double LEAVES = 0.5;
    /** Goods bought on one visit, the share of the room they may fill, and the least that a good must appeal. */
    private static final int KINDS = 5;
    private static final double FILLS = 0.9, LEAST = 7;

    /**
     * A good in a city.
     *
     * @param price  as a share of its usual price
     * @param usual  its usual price a crate
     * @param stock  crates there
     * @param demand what the city uses of it in a day, in money at the usual price
     */
    public record Shelf(double price, double usual, double stock, double demand) {}

    /** The average price of a good over all cities, and the lowest. */
    public record Norm(double average, double lowest) {}

    /** What a caravan has with it. {@code start} is what it set out with and {@code room} the crates it can carry. */
    public record Cargo(Map<String, Integer> crates, double money, double start, int room) {
        public int count() {
            return crates.values().stream().mapToInt(Integer::intValue).sum();
        }

        /** How full it is: 0.9 with no room left. */
        public double full() {
            return 0.9 * count() / Math.max(1, room);
        }

        /** How much it holds of one good, 0 to 1. */
        double holds(String item, double usual) {
            return Math.min(1, crates.getOrDefault(item, 0) * (usual + start / 1000) / (start / 2));
        }
    }

    /**
     * A city it could go to.
     *
     * @param days     how long the way there takes
     * @param home     whether its owner lives there
     * @param security 0 to 100
     * @param pact     whether the two sides have a trade agreement
     */
    public record Stop(UUID id, double days, boolean home, double security, boolean pact, Map<String, Shelf> shelves) {}

    /** The averages over these cities, worked out once a day. */
    public static Map<String, Norm> norms(Collection<Map<String, Shelf>> cities) {
        Map<String, double[]> sums = new TreeMap<>();
        for (Map<String, Shelf> c : cities) c.forEach((item, s) -> {
            double[] a = sums.computeIfAbsent(item, k -> new double[]{0, 0, Double.MAX_VALUE});
            a[0] += s.price();
            a[1]++;
            a[2] = Math.min(a[2], s.price());
        });
        Map<String, Norm> out = new TreeMap<>();
        sums.forEach((item, a) -> out.put(item, new Norm(a[0] / a[1], a[2])));
        return out;
    }

    /** Food counts for a tenth more. */
    private static double food(String item) {
        return CityPrices.kind(item, false) == CityPrices.Kind.FOOD ? 1.1 : 1;
    }

    // ---- where to go ------------------------------------------------------------------------------------------------

    /** What its goods are worth in a city: each by how far its price is over the average, which counts for more the more it has of it. */
    public static double sale(Cargo cargo, Map<String, Shelf> there, Map<String, Norm> norms) {
        double sum = 0;
        for (Map.Entry<String, Integer> e : cargo.crates().entrySet()) {
            Shelf s = there.get(e.getKey());
            Norm n = norms.get(e.getKey());
            if (s == null || n == null) continue;
            double t = 1.1 - 0.2 * Math.sqrt(cargo.holds(e.getKey(), s.usual()));
            sum += Math.max(0, s.price() - n.average() * t) * Math.min(0.4 * cargo.start(), s.usual() * e.getValue()) * food(e.getKey());
        }
        return sum * (0.3 + cargo.full());
    }

    /** What a city's bargains are worth to it: little to a full caravan, unless it sells much there first. */
    public static double purchase(Cargo cargo, Map<String, Shelf> there, Map<String, Norm> norms, double sale) {
        double sum = 0, tenth = 0.1 * cargo.start();
        for (Map.Entry<String, Shelf> e : there.entrySet()) {
            Shelf s = e.getValue();
            Norm n = norms.get(e.getKey());
            if (n == null || s.price() <= 0) continue;
            double cheap = Math.pow(n.average() / s.price(), 2) - 1.1;
            if (cheap > 0) sum += Math.min(3 * Math.sqrt(s.usual()) * cheap, 0.3 * s.stock() * s.usual());
        }
        return Math.min(cargo.money() / 2, sum * Math.max(0.1, 1 - 2 * (cargo.full() - 0.3 * Math.min(sale, tenth) / tenth)));
    }

    /** The days a way counts as: more than it takes once it is long, and more again for a caravan long away from home. */
    public static double counts(double days, double away) {
        double past = 0;
        for (int q = 1; q <= 4; q++) past += q * Math.max(0, days - VERY_FAR * q / 4);
        return days + 0.15 * past + (away > VERY_FAR ? 0.008 * (Math.pow(away - 1, 1.5) - 1) * past : 0);
    }

    /** What going to a city is worth. {@code away} is the days since the caravan was last at home. */
    public static double worth(Cargo cargo, Stop to, Map<String, Norm> norms, double away) {
        double sale = sale(cargo, to.shelves(), norms), near = 1 / Math.max(0.05, counts(to.days(), away));
        if (to.home()) near = Math.max(0.5, near) * (1 + Math.pow(away / 10, 2));
        double safe = 1 + 0.05 * Math.max(0, Math.min(1, (to.security() - 75) / 25));
        return (sale + purchase(cargo, to.shelves(), norms, sale)) * near * safe * (to.pact() ? 2 : 1);
    }

    /**
     * Where a caravan goes from here, of the cities that would let it in. Those very far off are weighed only if no other is worth
     * anything, and if none is at all it goes home.
     */
    public static Optional<Stop> next(Cargo cargo, List<Stop> stops, Map<String, Norm> norms, double away) {
        Optional<Stop> near = best(cargo, stops.stream().filter(s -> s.home() || counts(s.days(), away) <= VERY_FAR).toList(), norms, away);
        return near.or(() -> best(cargo, stops, norms, away)).or(() -> stops.stream().filter(Stop::home).findFirst());
    }

    private static Optional<Stop> best(Cargo cargo, List<Stop> stops, Map<String, Norm> norms, double away) {
        return stops.stream().filter(s -> worth(cargo, s, norms, away) > 0)
                .max(Comparator.comparingDouble((Stop s) -> worth(cargo, s, norms, away)).thenComparing(Stop::id));
    }

    // ---- selling and buying -----------------------------------------------------------------------------------------

    /**
     * What it would take in all for one good in this city, at most. Nothing where the price is no better than elsewhere; one with a lot
     * of a good is content with less.
     */
    public static double sells(Cargo cargo, String item, Shelf s, Norm n) {
        double least = 1.1 - 0.4 * Math.sqrt(cargo.holds(item, s.usual())), over = s.price() - (0.8 * n.average() + 0.2 * n.lowest()) * least;
        if (s.price() / n.average() < least || over <= 0) return 0;
        return 3 * over * (s.price() / n.average()) * (s.demand() * Math.pow(s.price(), 0.3) + 2 * s.usual());
    }

    /** How much it would like a good that is sold here: less of what it already has, and nothing that is dear. */
    public static double wish(Cargo cargo, String item, Shelf s, Norm n) {
        double gap = n.average() * (1 - 0.4 * Math.sqrt(cargo.holds(item, s.usual()))) - s.price();
        if (gap <= 0 || s.price() <= 0) return 0;
        double cash = Math.min(1.1, 0.1 + cargo.money() / (cargo.start() / 2)), room = 1.1 - cargo.full();
        return n.average() / s.price() * 0.1 * Math.sqrt(Math.max(0, s.demand())) * gap * (s.usual() * cash + 200 * room) * food(item);
    }

    /** The goods it buys here, best first. */
    public static List<String> picks(Cargo cargo, Map<String, Shelf> here, Map<String, Norm> norms) {
        return here.entrySet().stream().filter(e -> norms.containsKey(e.getKey()) && wish(cargo, e.getKey(), e.getValue(), norms.get(e.getKey())) >= LEAST)
                .sorted(Comparator.comparingDouble((Map.Entry<String, Shelf> e) -> -wish(cargo, e.getKey(), e.getValue(), norms.get(e.getKey()))).thenComparing(Map.Entry::getKey))
                .limit(KINDS).map(Map.Entry::getKey).toList();
    }

    /** What it spends at most on one good it has picked. Nothing once it is nine tenths full. */
    public static double spends(Cargo cargo, String item, Shelf s, Norm n) {
        if (cargo.count() >= FILLS * cargo.room()) return 0;
        double wish = wish(cargo, item, s, n);
        return wish < LEAST ? 0 : Math.min(cargo.money() / 2, Math.min(1.5 * wish, 0.15 * cargo.start()));
    }
}

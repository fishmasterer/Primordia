package dev.primordia.core.tribe;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.MarketTuning;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCityRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Swapping goods with a rival tribe (docs/tribe-market.md): a city's market ({@link CityGoods}) with no money in it, so that whoever has traded
 * in Tribe knows how to in Civilization. Goods go by the crate of 16, a tribe asks little for what it has plenty of and gives a lot for what it is
 * short of, each crate moves the price, and what it gets has to be worth what it gives. It is only a way to get goods: nothing here
 * warms a rival.
 */
public final class TribeMarket {
    private TribeMarket() {}

    /** Items in a crate, as in a city. */
    public static final int CRATE = 16;
    /** Crates of each good a tribe likes to hold: a city of 12 likes 6. */
    public static final double NEED = 2;
    /** What the goods of a tribe's own land it lays out, at most, beside what its people make. */
    public static final int LAND_GOODS = 2;

    /** Crates a Trader carries on its back. A companion with saddlebags carries what they hold. */
    public static final int CARRIES = 4;

    /** What tribes deal in: a city's goods, without those that take a sea, a deep cave or redstone to get. */
    public static final List<String> GOODS = RivalCityRules.GOODS.stream().filter(g -> !List.of("minecraft:prismarine_shard", "minecraft:amethyst_shard",
            "minecraft:ink_sac", "minecraft:redstone", "minecraft:copper_ingot").contains(g)).toList();

    /** What each kind of tribe makes, wherever it lives, so that five neighbours in one land still sell five different things. */
    public static String craft(RivalKind kind) {
        return switch (kind) {
            case HUNGRY -> "minecraft:string";
            case PROUD -> "minecraft:leather";
            case MUSICAL -> "minecraft:honeycomb";
            case FRIGHTENED -> "minecraft:coal";
            case WARLIKE -> "minecraft:iron_ingot";
        };
    }

    /** What a tribe has to swap: its craft, then goods of its land ({@code local}, as a city there would have). */
    public static List<String> has(RivalKind kind, long seed, List<String> local) {
        List<String> out = new ArrayList<>(List.of(craft(kind)));
        for (int i = 0; i < local.size() && out.size() <= LAND_GOODS; i++) {
            String g = local.get((int) Math.floorMod(seed + i, (long) local.size()));
            if (GOODS.contains(g) && !out.contains(g)) out.add(g);
        }
        return List.copyOf(out);
    }

    /** The three goods it is short of on {@code day}. They change as a city's do, and are never what it has or what its land gives. */
    public static List<String> wants(RivalKind kind, long seed, List<String> local, long day) {
        List<String> not = new ArrayList<>(local);
        not.add(craft(kind));
        for (String g : RivalCityRules.GOODS) if (!GOODS.contains(g)) not.add(g);
        return RivalCityRules.board(seed, Math.floorDiv(day, (long) RivalCityRules.WANTS_ROTATE), not).wants();
    }

    /** Crates of each good a tribe holds and is used to holding, on a day. */
    public record Stock(Map<String, CityGoods.Held> goods, long day) {
        public Stock { goods = java.util.Collections.unmodifiableMap(new TreeMap<>(goods)); }
    }

    private static double share(String g, List<String> has, List<String> wants) {
        MarketTuning t = MarketTuning.now();
        return has.contains(g) ? t.land() : wants.contains(g) ? t.want() : t.other();
    }

    /** What a tribe holds that nobody has traded with. */
    public static Stock fresh(List<String> has, List<String> wants, long day) {
        MarketTuning t = MarketTuning.now();
        Map<String, CityGoods.Held> out = new TreeMap<>();
        for (String g : GOODS) {
            double rest = NEED * Math.pow(share(g, has, wants), 1 / (t.power() * (1 - t.spends())));
            out.put(g, new CityGoods.Held(rest, rest));
        }
        return new Stock(out, day);
    }

    /** The same stock on a later day: what was taken is made again and what was brought is used up, slowly, as in a city. */
    public static Stock on(Stock s, List<String> has, List<String> wants, long day) {
        if (day <= s.day()) return s;
        double uses = NEED * MarketTuning.now().uses();
        Map<String, CityGoods.Held> out = new TreeMap<>(s.goods());
        out.replaceAll((g, h) -> CityGoods.after(h.stock(), h.supply(), NEED, share(g, has, wants) * uses, day - s.day()));
        return new Stock(out, day);
    }

    /** A good as a city's market has it, so that the sums are the same. */
    public static CityGoods.Good good(Stock s, String item) {
        CityGoods.Held h = s.goods().getOrDefault(item, new CityGoods.Held(0, 0));
        return new CityGoods.Good(item, h.stock(), h.supply(), NEED, (int) Math.round(CityGoods.worth(item)), MARK_UP);
    }

    /** The tribe's cut each way, so a crate swapped straight back never gains. */
    public static final double MARK_UP = 0.06;

    /** The tribe's word for a good, a city keeper's own. */
    public static PriceBand word(Stock s, String item) { return good(s, item).band(); }

    /** How the chief takes what lies on the mat. The first two won't trade; the words are the bargaining table's. */
    public enum Face {
        /** Nothing is on the mat, or nothing of the player's. */
        WAITING,
        /** Not near enough: it turns its head away. */
        FAR,
        /** A little short: it looks from one side to the other. */
        NEAR,
        /** It nods. */
        FAIR,
        /** Far more than it gives: it hops. */
        GENEROUS;

        public boolean trades() { return this == FAIR || this == GENEROUS; }
    }

    /** Under this share of what it gives an offer is no offer, and from this one on it is generous. */
    public static final double FAR_BELOW = 0.65, GENEROUS_FROM = 1.5;

    /** What a side of the mat is worth to the tribe: {@code yours} what it would get, else what it would hand over. */
    public static long worth(Stock s, Map<String, Integer> crates, boolean yours) {
        long sum = 0;
        for (var e : crates.entrySet()) sum += yours ? good(s, e.getKey()).paysFor(e.getValue()) : good(s, e.getKey()).asksFor(e.getValue());
        return sum;
    }

    /** The chief's face for so many crates of the player's against so many of the tribe's. Nothing asked for is no trade. */
    public static Face face(Stock s, Map<String, Integer> yours, Map<String, Integer> theirs) {
        long gets = worth(s, yours, true), gives = worth(s, theirs, false);
        if (gets <= 0 || gives <= 0) return Face.WAITING;
        double r = gets / (double) gives;
        return r < FAR_BELOW ? Face.FAR : r < 1 ? Face.NEAR : r < GENEROUS_FROM ? Face.FAIR : Face.GENEROUS;
    }

    /** Whether the swap can be made: the chief is content, the tribe has the crates and no good goes both ways. */
    public static boolean may(Stock s, List<String> has, Map<String, Integer> yours, Map<String, Integer> theirs) {
        for (var e : theirs.entrySet()) if (e.getValue() < 1 || !has.contains(e.getKey()) || yours.containsKey(e.getKey()) || good(s, e.getKey()).whole() < e.getValue()) return false;
        for (var e : yours.entrySet()) if (e.getValue() < 1 || !GOODS.contains(e.getKey())) return false;
        return face(s, yours, theirs).trades();
    }

    /** The stock after a swap. What the tribe is used to having follows over the next days. */
    public static Stock swapped(Stock s, Map<String, Integer> yours, Map<String, Integer> theirs) {
        Map<String, CityGoods.Held> out = new TreeMap<>(s.goods());
        yours.forEach((g, n) -> out.computeIfPresent(g, (k, h) -> new CityGoods.Held(h.stock() + n, h.supply())));
        theirs.forEach((g, n) -> out.computeIfPresent(g, (k, h) -> new CityGoods.Held(Math.max(0, h.stock() - n), h.supply())));
        return new Stock(out, s.day());
    }
}

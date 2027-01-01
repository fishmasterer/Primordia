package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.people.BodyNeeds;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * What a city has of each good, and the price that makes ({@code docs/city-prices.md}). A city uses some of every good each
 * day and makes some of what its land gives; passing traders bring a little of the rest. The price is Bannerlord's: the usual one times
 * what it needs over what it has, to a power, and mostly by what it is used to having ({@code supply}), which follows its stock day by day. All in crates. Pure: the world side is {@code neoforge/civ/rival/CityMarket}, and the
 * Market screen works out the same sums from the same {@link Good}.
 */
public final class CityGoods {
    private CityGoods() {}

    /** What a crate of each good is usually worth, out of 100. */
    private static final Map<String, Integer> WORTH = Map.ofEntries(Map.entry("minecraft:oak_log", 100), Map.entry("minecraft:spruce_log", 100),
            Map.entry("minecraft:sand", 70), Map.entry("minecraft:cobblestone", 60), Map.entry("minecraft:wheat", 90), Map.entry("minecraft:iron_ingot", 200),
            Map.entry("minecraft:copper_ingot", 140), Map.entry("minecraft:leather", 150), Map.entry("minecraft:white_wool", 110), Map.entry("minecraft:glass", 110),
            Map.entry("minecraft:clay_ball", 80), Map.entry("minecraft:cod", 100), Map.entry("minecraft:sugar_cane", 80), Map.entry("minecraft:pumpkin", 90),
            Map.entry("minecraft:honeycomb", 160), Map.entry("minecraft:redstone", 140), Map.entry("minecraft:coal", 120), Map.entry("minecraft:string", 90),
            Map.entry("minecraft:prismarine_shard", 170), Map.entry("minecraft:beef", 110), Map.entry("minecraft:porkchop", 110), Map.entry("minecraft:ink_sac", 110), Map.entry("minecraft:amethyst_shard", 160));
    /** What a crate of anything a market doesn't deal in is worth. */
    private static final int ODD = 50;

    /** The usual price of a crate, before the money scale. */
    public static double worth(String item) {
        return IncomeTuning.now().crate() * WORTH.getOrDefault(item, ODD) / 100;
    }

    /** Crates of each good a city of so many people likes to hold: with this many the price is the usual one. */
    public static double need(int citizens) {
        MarketTuning t = MarketTuning.now();
        return t.keep() + Math.max(0, citizens) / t.citizens();
    }

    /** The same of one good, by what its people's bodies ask for. */
    public static double need(int citizens, String item, BodyNeeds who) {
        return need(citizens) * who.uses(item);
    }

    /** Crates of a good it uses a day while it holds what it needs. It uses less of what is scarce and more of what is plentiful. */
    public static double uses(int citizens) {
        return need(citizens) * MarketTuning.now().uses();
    }

    /** What reaches a city of a good, as a share of what it uses. {@code land} is what its land gives. It is always short of what nobody of its home can make. */
    public static double share(RivalCity c, String item, Collection<String> land) {
        MarketTuning t = MarketTuning.now();
        return item.equals(c.speciality()) ? t.speciality() : c.wants().contains(item) || LayerGoods.lacks(c.dwelling()).contains(item) ? t.want() : land.contains(item) ? t.land() : t.other();
    }

    /** How many times what reaches a city its people use of a good at most: past that the price brings more traders. So no good rests at over about 3 times its usual price. */
    static final double CALLS = 2.2;

    /** The same with whose bodies live there: traders bring little of what they have no use for, and more of what they can't do without. */
    public static double share(RivalCity c, String item, Collection<String> land, BodyNeeds who) {
        double share = share(c, item, land), uses = who.uses(item);
        if (uses < 1 && !land.contains(item) && !item.equals(c.speciality())) share = Math.min(share, MarketTuning.now().want());
        return uses > 1 ? Math.max(share, uses / CALLS) : share;
    }

    public static double makes(RivalCity c, String item, Collection<String> land, BodyNeeds who) {
        return share(c, item, land, who) * uses(c.citizens());
    }

    /** What it settles at, with whose bodies live there. */
    public static double rest(RivalCity c, String item, Collection<String> land, BodyNeeds who) {
        MarketTuning t = MarketTuning.now();
        return need(c.citizens(), item, who) * Math.pow(share(c, item, land, who) / who.uses(item), 1 / (t.power() * (1 - t.spends())));
    }

    /** Crates of a good that reach it a day: made there, or brought by passing traders. */
    public static double makes(RivalCity c, String item, Collection<String> land) {
        return share(c, item, land) * uses(c.citizens());
    }

    /** Crates of a good it settles at when nobody trades there: with so many its people use up just what reaches it. */
    public static double rest(RivalCity c, String item, Collection<String> land) {
        MarketTuning t = MarketTuning.now();
        return need(c.citizens()) * Math.pow(share(c, item, land), 1 / (t.power() * (1 - t.spends())));
    }

    /** What a city has of a good, and what it is used to having. */
    public record Held(double stock, double supply) {}

    /**
     * A good after some days. Each day brings what the city {@code makes}, and its people buy for a little more money the dearer it is, so
     * they use less of it. Nothing pulls a stock back, so a glut lasts for weeks unless somebody carries it off. A shut city makes 0.
     */
    public static Held after(double stock, double supply, double need, double makes, long days) {
        MarketTuning t = MarketTuning.now();
        for (long d = Math.min(days, 400); d > 0; d--) {
            stock = Math.max(0, stock + makes - need * t.uses() * Math.pow(ratio(need, stock, supply), t.spends() - 1));
            supply += (stock - supply) * t.follows();
        }
        return new Held(stock, supply);
    }

    /** The share of the food its market settles at that is enough: with this much on the shelves its people buy all they want. */
    public static final double ENOUGH = 0.5;

    /**
     * Crates of all food together that a city's market needs for its people to buy what they eat there. A good counts for no more than
     * the city needs of it, however much of it its land gives, so that a new board of wants never leaves the shelves short by itself.
     */
    public static double enoughFood(RivalCity c, Collection<String> foods, Collection<String> land) {
        return enoughFood(c, foods, land, BodyNeeds.ANYBODY);
    }

    /** The same of the foods these people eat. */
    public static double enoughFood(RivalCity c, Collection<String> foods, Collection<String> land, BodyNeeds who) {
        return ENOUGH * foods.stream().filter(who::wants).mapToDouble(f -> Math.min(need(c.citizens(), f, who), rest(c, f, land, who))).sum();
    }

    /** How much of what its people would buy to eat they find, 0 to 1, with so many crates of food on the shelves. */
    public static double shelved(double crates, double enough) {
        return enough <= 0 ? 1 : Math.max(0, Math.min(1, crates / enough));
    }

    /** How much more of a good a city needs for what it is going through. */
    public static double urge(CityPrices.Kind kind, Set<CityPrices.Event> events) {
        MarketTuning t = MarketTuning.now();
        if (events.contains(CityPrices.Event.SIEGE)) return t.dire();
        return switch (kind) {
            case FOOD -> events.contains(CityPrices.Event.STARVING) ? t.dire() : events.contains(CityPrices.Event.HUNGRY) || events.contains(CityPrices.Event.RAIDED)
                    || events.contains(CityPrices.Event.FESTIVAL) ? t.trouble() : 1;
            case MATERIALS -> events.contains(CityPrices.Event.WAR) ? t.trouble() : 1;
            case OTHER -> 1;
        };
    }

    /** The same of one good: nothing that happens to a city makes its people need what their bodies have no use for. */
    public static double urge(CityPrices.Kind kind, Set<CityPrices.Event> events, String item, BodyNeeds who) {
        return who.wants(item) ? urge(kind, events) : 1;
    }

    /** The price as a share of the usual one, where what a city has now is what it is used to. */
    public static double ratio(double need, double stock) {
        return ratio(need, stock, stock);
    }

    /** The price as a share of the usual one. {@code supply} is what the city is used to having, which a day's trade doesn't change. */
    public static double ratio(double need, double stock, double supply) {
        MarketTuning t = MarketTuning.now();
        double has = t.slow() * Math.max(0, supply) + (1 - t.slow()) * Math.max(0, stock);
        return Math.max(t.least(), Math.min(t.most(), has <= 0 ? t.most() : Math.pow(need / has, t.power())));
    }

    /** The keeper's word for a price, which is also what a crate adds to the Trade bar. */
    public static PriceBand band(double ratio) {
        return ratio < 0.5 ? PriceBand.GLUT : ratio < 0.85 ? PriceBand.PLENTY : ratio < 1.25 ? PriceBand.FAIR : ratio < 2.2 ? PriceBand.SHORT : PriceBand.SCARCE;
    }

    /** The stock that gives a price in a band, for worlds from before cities had stock. */
    public static double stockAt(PriceBand band, double need) {
        double price = switch (band) {
            case GLUT -> 0.4;
            case PLENTY -> 0.7;
            case FAIR -> 1;
            case SHORT -> 1.6;
            case SCARCE -> 2.5;
        };
        return need * Math.pow(price, -1 / MarketTuning.now().power());
    }

    /** What is in a keeper's purse after so many mornings: each closes a part of the gap to a full one, whichever side it is on. */
    public static int refill(int purse, int full, long days) {
        return days <= 0 ? purse : (int) Math.round(full + (purse - (double) full) * Math.pow(1 - MarketTuning.now().refills(), days));
    }

    /** What a full market keeper's purse holds, before the money scale. */
    public static double purse(int level) {
        return MarketTuning.now().purse() * Math.max(1, level);
    }

    /**
     * Crates a caravan takes of a good: as many as it carries while each still pays more where it goes than where it is from, and never the last.
     *
     * @param worth what a crate is usually worth
     * @param gain  where to put what the load makes, or null
     */
    public static int load(double worth, Good from, Good to, double[] gain) {
        int n = 0;
        double sum = 0;
        while (n < MarketTuning.now().caravan() && from.stock() - n >= 2) {
            double by = worth * (to.ratioAt(n + 0.5) - from.ratioAt(-n - 0.5));
            if (by <= 0) break;
            sum += by;
            n++;
        }
        if (gain != null) gain[0] = sum;
        return n;
    }

    /**
     * One good at a market, with all that its price takes. A crate changes hands at the price halfway between what it was before and
     * is after, so a crate bought and sold straight back never makes money.
     *
     * @param stock  crates the city has
     * @param supply crates it is used to having
     * @param need   crates it needs, with what it is going through
     * @param usual  the usual price of a crate, in money
     * @param markUp the keeper's cut, as a share: added when it sells, and taken off when it buys
     */
    public record Good(String item, double stock, double supply, double need, int usual, double markUp) {
        /** Whole crates it can sell. */
        public int whole() {
            return (int) Math.floor(stock + 1e-6);
        }

        /** What it pays for the next crate, after {@code sold} were sold to it (or bought, below 0). */
        public int pays(int sold) {
            return (int) Math.max(1, Math.floor(usual * ratioAt(sold + 0.5) / (1 + markUp) + 1e-9));
        }

        /** What its keeper asks for the next crate, after {@code bought} were bought. */
        public int asks(int bought) {
            return (int) Math.max(1, Math.ceil(usual * ratioAt(-bought - 0.5) * (1 + markUp) - 1e-9));
        }

        /** What it pays for so many crates, one after the other. */
        public int paysFor(int n) {
            long sum = 0;
            for (int i = 0; i < n; i++) sum += pays(i);
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        /** What its keeper asks for so many. */
        public int asksFor(int n) {
            long sum = 0;
            for (int i = 0; i < n; i++) sum += asks(i);
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        /** The price as a share of the usual one, once its stock has moved by {@code crates}. */
        public double ratioAt(double crates) {
            return ratio(need, stock + crates, supply);
        }

        public PriceBand band() {
            return CityGoods.band(ratioAt(0));
        }
    }
}

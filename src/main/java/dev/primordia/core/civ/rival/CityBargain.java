package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

/**
 * The bargaining table ({@code docs/city-dealings.md}, "The bargaining table"): what a town lays down and what it asks for, seen by the city's
 * chief. Everything on the table has one worth, and the chief says yes when what it gets counts for as much as what it gives. Pure; the
 * numbers are {@link BargainTuning}.
 */
public final class CityBargain {
    private CityBargain() {}

    /** Progress under {@link CityDealings#ROUTE}: the online day the town last closed a deal at the table, plus one. */
    public static final String DAY = "bargained";

    /**
     * What lies on the table. Money and worths are in credits.
     *
     * @param pays     credits the town lays down
     * @param goods    what the goods it lays down are worth
     * @param asks     credits it asks for
     * @param wants    what the goods it asks for are worth
     * @param promises what the city's promises, a war or an end to trade, cost the town: below 0 for one the city would pay for
     * @param demands  what the city asked for by itself, as tribute
     * @param cities   what the ruler counts the cities as that the town lays down ({@link CityWorth})
     */
    public record Deal(int pays, double goods, int asks, double wants, int promises, int demands, int cities) {
        public Deal(int pays, double goods, int asks, double wants, int promises, int demands) {
            this(pays, goods, asks, wants, promises, demands, 0);
        }

        public Deal credits(int pays, int asks) {
            return new Deal(pays, goods, asks, wants, promises, demands, cities);
        }

        /** Whether the town asks for nothing and was asked for nothing. */
        public boolean gift() {
            return asks == 0 && wants == 0 && promises == 0 && demands == 0 && cities == 0;
        }
    }

    private static BargainTuning t() {
        return BargainTuning.now();
    }

    /** What the deal comes to for the chief: 0 is fair, and below 0 it refuses. */
    public static double sum(Deal d) {
        double n = d.pays + d.goods * t().gets() + d.cities - d.asks - d.wants * t().gives() - d.promises - d.demands;
        return Math.round(n * 1000) / 1000.0; // so that a fair deal is 0, and not a hair under it
    }

    public static boolean accepts(Deal d) {
        return sum(d) >= 0;
    }

    /** Where the mark stands between far too little, -1, and generous, 1: what the deal comes to beside the larger of its two sides. */
    public static double balance(Deal d) {
        double in = d.pays + d.goods * t().gets() + d.cities + Math.max(0, -(double) d.promises), out = d.asks + d.wants * t().gives() + Math.max(0, d.promises) + d.demands;
        double most = Math.max(in, out);
        return most <= 0 ? 0 : sum(d) / most;
    }

    /** The most credits a city gives in one deal: a share of its purse, and what it pays of its own for a promise it is glad to make. */
    public static int most(int purse, int promises) {
        return (int) Math.min(Integer.MAX_VALUE, Math.floor(Math.max(0, purse) * t().purse()) + Math.max(0L, -(long) promises));
    }

    /**
     * The same deal with the credits changed so that it comes out fair: the town pays less or more, and asks for credits only when it would
     * pay less than nothing.
     *
     * @param fund what the town can pay
     * @param most what the city can, from {@link #most}
     */
    public static Deal fair(Deal d, int fund, int most) {
        double rest = -sum(d.credits(0, 0));
        if (rest >= 0) return d.credits((int) Math.min(Math.max(0, fund), Math.ceil(rest)), 0);
        return d.credits(0, (int) Math.min(Math.max(0, most), Math.floor(-rest)));
    }

    /** What paying too much adds to the relation. A plain gift goes by {@link CityDealings#giftRelation} instead. */
    public static int thanks(Deal d) {
        double point = CivTuning.now().dealings().giftPerPoint() * CivTuning.now().moneyScale();
        return point <= 0 ? 0 : (int) Math.max(0, Math.min(t().thanks(), Math.floor(sum(d) / point)));
    }

    /** Whether a town that closed a deal on the day kept can bargain again. */
    public static boolean rested(int kept, long onlineDay) {
        return kept <= 0 || onlineDay >= kept - 1 + t().restDays();
    }

    // ---- what promises are worth ----------------------------------------------------------------------------------

    /**
     * What a city wants for going to war beside the town, by how likely it would be to agree unpaid: 4,000 from one that barely would, and
     * one that surely would pays its usual 2,000 itself.
     */
    public static int war(double chance) {
        CivTuning.Dealings d = CivTuning.now().dealings();
        double more = OfferTuning.now().pactMore(), sure = d.pactMost() <= 0 ? 0 : Math.max(0, Math.min(1, chance / d.pactMost()));
        return (int) Math.round((more - (more + d.pactPays()) * sure) * CivTuning.now().moneyScale());
    }

    /** What a city wants for ending its trade with the town's enemy: 2,000 from a relation of 0 down to nothing where a pact is sure. */
    public static int embargo(int relation) {
        double share = Math.max(0, Math.min(1, relation / (double) Math.max(1, CivTuning.now().dealings().pactSure())));
        return (int) Math.round(DemandTuning.now().embargoPays() * (1 - share) * CivTuning.now().moneyScale());
    }
}

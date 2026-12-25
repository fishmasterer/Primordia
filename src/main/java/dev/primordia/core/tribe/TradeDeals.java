package dev.primordia.core.tribe;

import dev.primordia.core.progress.Diet;

import java.util.List;

/**
 * The deals a rival posts on the trade route (Dec 2026, "make winning tribes by trade more active"; after the Wares
 * mod's sealed delivery agreements and Millénaire's village needs). A rival wants one thing at a time: some loads of
 * one of its goods by a deadline. Filling it moves the route on by the deal's worth and the next deal is posted at
 * once; letting it lapse costs a point and posts the next one. Traders' standing runs only carry a route to
 * {@link RivalRules#TRADER_CAP}; the rest is deals, and the last step is the pact with the chief ({@link PactRules}).
 *
 * <p>Nothing about a deal is saved but its number and the day it was posted: the goods, size and deadline are worked
 * out from the rival's seed, so every world's rivals ask differently and a save holds two numbers.
 */
public final class TradeDeals {
    private TradeDeals() {}

    /** The three kinds of deal: a plain load, a big order that pays a bonus, and a rush wanted by tonight. */
    public enum Kind {
        LOAD(1, 2, 2), BIG(2, 5, 3), RUSH(1, 3, 1);

        /** Loads of {@link RivalRules#handLoad} items it wants. */
        public final int loads;
        /** Route points it is worth. */
        public final int worth;
        /**
         * Days it stays open after the day it is posted: it lapses at the last one's dusk. A deal posted late in a day
         * never lapses that same dusk.
         */
        public final int days;

        Kind(int loads, int worth, int days) {
            this.loads = loads;
            this.worth = worth;
            this.days = days;
        }
    }

    /** One posted deal: what, how many items, what it is worth and the last day it can be filled. */
    public record Deal(RivalRules.Ask ask, Kind kind, int items, int worth, long lastDay) {
        public boolean open(long day) { return day <= lastDay; }

        /** Days left including today: 1 means "by tonight". */
        public long daysLeft(long day) { return Math.max(0, lastDay - day + 1); }
    }

    /**
     * Deal number {@code n} of a rival, posted on {@code postedDay}. Of every four deals two are plain loads, one a big
     * order and one a rush, in an order set by the seed; the goods never repeat the previous deal's.
     */
    public static Deal deal(Diet diet, boolean nether, long seed, int n, long postedDay) {
        List<RivalRules.Ask> asks = nether ? NetherCampRules.asksFor(diet) : RivalRules.asksFor(diet);
        RivalRules.Ask ask = asks.get(goodIndex(asks.size(), seed, n));
        Kind kind = kindOf(seed, n);
        return new Deal(ask, kind, RivalRules.handLoad(ask) * kind.loads, kind.worth, postedDay + kind.days);
    }

    /** Which of the {@code size} goods deal {@code n} wants: a step of 1 to size-1 from the last, so never the same twice running. */
    static int goodIndex(int size, long seed, int n) {
        if (size <= 1) return 0;
        int i = (int) Math.floorMod(seed, (long) size);
        for (int k = 1; k <= n; k++) i = (i + 1 + (int) Math.floorMod(mix(seed, k), (long) (size - 1))) % size;
        return i;
    }

    private static final Kind[] CYCLE = {Kind.LOAD, Kind.BIG, Kind.LOAD, Kind.RUSH};

    /** The first deal is always a plain load, so the route opens gently; after that the cycle of four, turned by the seed. */
    static Kind kindOf(long seed, int n) {
        if (n == 0) return Kind.LOAD;
        return CYCLE[(int) Math.floorMod(n + Math.floorMod(seed, 4L), 4L)];
    }

    private static long mix(long seed, int k) {
        long z = seed + 0x9E3779B97F4A7C15L * (k + 1);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}

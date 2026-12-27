package dev.primordia.core.civ.rival;

/**
 * What a player learns by trading in cities' markets ({@code docs/city-prices.md}, "Trade rank"): their profit adds up, and each rank
 * shows them more or pays them more. Profit is before the world's money scale. Pure. The figures come from {@code TradePriceSim}: about 3, 15,
 * 35 and 70 days for somebody who sells eight crates from home and carries others between towns of level 2 every day.
 */
public final class TradeRank {
    private TradeRank() {}

    /** The profit each rank from 1 on takes. */
    private static final int[] AT = {500, 2_500, 6_000, 12_000};
    /** Ranks: the first that sees tomorrow's prices, the first that knows today's prices everywhere, and those that are paid more. */
    public static final int TREND = 1, NEWS = 2, BETTER = 3, BEST = AT.length;
    /** How much of what goods from home bring counts as profit: carrying goods from where they are cheap is what a rank is for. */
    public static final double HOME = 1 / 6.0;
    /** The most that rank and a hero's talent together add to what goods bring. */
    public static final double MOST = 0.12;

    public static int rank(double profit) {
        int r = 0;
        while (r < AT.length && profit >= AT[r]) r++;
        return r;
    }

    /** The profit the next rank takes, or 0 at the top. */
    public static int next(int rank) {
        return rank >= AT.length ? 0 : AT[Math.max(0, rank)];
    }

    /** What a rank adds to what goods bring. */
    public static double better(int rank) {
        return rank >= BEST ? 0.05 : rank >= BETTER ? 0.03 : 0;
    }

    /** The same with a hero's talent for selling. */
    public static double better(int rank, double talent) {
        return Math.min(MOST, better(rank) + Math.max(0, talent));
    }

    /** Crates of one good somebody bought and hasn't sold again, and what they paid for them in all. */
    public record Lot(int crates, double paid) {
        public static final Lot NONE = new Lot(0, 0);

        public Lot {
            crates = Math.max(0, crates);
            paid = crates == 0 || !Double.isFinite(paid) ? 0 : Math.max(0, paid);
        }

        public Lot with(int more, double cost) {
            return new Lot((int) Math.min(Integer.MAX_VALUE, (long) crates + Math.max(0, more)), paid + cost);
        }
    }

    /** What a sale made, which may be a loss, and what is left of the lot. */
    public record Sale(double profit, Lot left) {}

    /** So many crates sold for {@code gets} in all: first those that were bought, and the rest are from home. */
    public static Sale sell(Lot had, int crates, double gets) {
        if (crates <= 0) return new Sale(0, had);
        int again = Math.min(had.crates(), crates);
        double cost = again == 0 ? 0 : had.paid() * again / had.crates();
        double profit = gets * again / crates - cost + HOME * gets * (crates - again) / crates;
        return new Sale(profit, new Lot(had.crates() - again, had.paid() - cost));
    }
}

package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

import java.util.List;

/**
 * What a whole city is worth to a ruler at the bargaining table ({@code docs/city-dealings.md}, "Buying a city from its ruler"): Bannerlord's sum
 * for a town, with its money at a fifth. Pure.
 */
public final class CityWorth {
    private CityWorth() {}

    /** The trade rank it takes to put cities on the table: the last one, for the last step of Bannerlord's Trade skill. */
    public static final int RANK = TradeRank.BEST;
    private static final double CITY = 750_000, CASTLE = 250_000, PROSPERITY = 1_000, TRIBE = 100_000, HEARTH = 250, RAIDED = 0.8;
    /** The part of its value that counts, and what a city already of that realm, and one of its ruler's own species, count on top; a castle counts for more than its bare sum. */
    private static final double COUNTS = 0.33, OWN = 1.1, KIND = 1.1, STRONG = 1.25;
    /** The most that a good place makes of it. */
    private static final double PLACE = 4;
    /** Hearths to a member: a full tribe of 12 is one of Bannerlord's large villages. */
    private static final int HEARTHS = 50;
    private static final double MONEY = 5;

    /** A tribe that goes with its city. */
    public record Tribe(int members, boolean raided) {}

    /** What a city and its tribes are worth before anybody looks at it. */
    public static double base(int level, List<Tribe> tribes) {
        return base(false, level, tribes);
    }

    public static double base(boolean castle, int level, List<Tribe> tribes) {
        return (castle ? CASTLE : CITY) + PROSPERITY * WorkshopRules.prosperity(level)
                + tribes.stream().mapToDouble(t -> (TRIBE + HEARTH * HEARTHS * Math.max(0, t.members())) * (t.raided() ? RAIDED : 1)).sum();
    }

    /**
     * What its place makes of it for a realm.
     *
     * @param own    whether it is the realm's already
     * @param middle how far it is from the realm's middle city
     * @param border how far that middle is from the nearest city or town of anybody else
     * @param gap    how far cities usually are from their nearest neighbour
     */
    public static double place(boolean own, double middle, double border, double gap) {
        if (own && middle < border) return Math.max(1, Math.min(PLACE, gap / (border - middle)));
        double far = 1 + (middle - border) / Math.max(1, gap);
        return far <= 0 ? PLACE : Math.min(PLACE, 1 / far);
    }

    /** What a ruler counts it as, in credits. */
    public static int worth(double base, boolean castle, boolean own, boolean kind, double place) {
        return (int) Math.min(Integer.MAX_VALUE / 8, Math.round(base * COUNTS * (castle ? STRONG : 1) * (own ? OWN : 1) * (kind ? KIND : 1) * place / MONEY * CivTuning.now().moneyScale()));
    }
}

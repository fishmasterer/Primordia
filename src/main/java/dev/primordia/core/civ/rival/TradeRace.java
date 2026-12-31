package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

/**
 * What trade is worth in the race for a city ({@link CityRace}): Spore's sum, by which a delivery counts for less the more cities
 * its nation has. The numbers are {@link CivTuning.Trade}. Pure.
 */
public final class TradeRace {
    private TradeRace() {}

    /** What a delivery of a good is worth, in crates of a cart: more of one the city is short of, less of one it has far too much of. */
    public static double value(PriceBand band) {
        CivTuning.Trade t = CivTuning.now().bars().trade();
        return Math.min(t.most(), t.delivery() * (band.wanted() ? t.wanted() : band == PriceBand.GLUT ? t.glut() : 1));
    }

    /** What a Fair is worth: each sale is a crate. */
    public static double fair(int sold) {
        return Math.max(0, Math.min(CivTuning.now().bars().trade().fairMost(), sold));
    }

    /**
     * Hundredths of a point trade worth {@code value} moves a city's Trade bar by.
     *
     * @param cities   how many the nation has, its first town counted
     * @param standing what the city thinks of it: the more it likes a nation the more its trade counts, and under a point none does
     */
    public static int hundredths(double value, int cities, int standing) {
        CivTuning.Trade t = CivTuning.now().bars().trade();
        if (standing < t.from() || value <= 0) return 0;
        return (int) Math.round(CityRace.POINT * t.mult() * value * (1 + t.liked() * Math.max(0, standing)) / (Math.max(1, cities) + t.base()));
    }

    /** What winning one of a city's {@code tribes} is worth on a bar, in hundredths: the same for each, and all of them together about a third. */
    public static int tribe(int tribes) {
        return CivTuning.now().bars().tribes() * CityRace.POINT / Math.max(1, tribes);
    }
}

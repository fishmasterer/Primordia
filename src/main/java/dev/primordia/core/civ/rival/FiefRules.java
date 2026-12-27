package dev.primordia.core.civ.rival;

import java.util.List;

/**
 * Who holds a castle, and what a member of a town gets from a place given to them (docs/castles.md, "Whose it is"). Among rival lords it is
 * Bannerlord's sum for the clan with the best claim, without the vote: every lord of ours has a city, so "has none" means no castle. Pure.
 */
public final class FiefRules {
    private FiefRules() {}

    private static final double TIER = 30, STRENGTH = 0.1, FIRST = 30, TOOK = 30, RULES = 60;
    /** How far a lord rides in a day, in gaps between neighbouring cities; near and far stop counting at so many days, and how much either says. */
    private static final double RIDE = 2.3, NEAR = 0.25, FAR = 2.5, SAYS = 0.4;

    /**
     * A lord who may have it.
     *
     * @param level    of their city, for Bannerlord's clan tier
     * @param strength of the troops they lead
     * @param castles  how many they hold already
     * @param took     whether they led those who took it
     * @param rules    whether they are the ruler
     * @param holds    what all they hold is worth ({@link CityWorth#base})
     * @param away     how far it is from the nearest places they hold, the middle of the nearest two
     */
    public record Claim(int level, double strength, int castles, boolean took, boolean rules, double holds, double away) {}

    /** How good a claim is to a place worth {@code worth}, where cities are {@code gap} apart. Holding much counts strongly against a lord. */
    public static double merit(Claim c, double worth, double gap) {
        double days = Math.max(NEAR, Math.min(FAR, c.away / (RIDE * Math.max(1, gap))));
        return (c.level * TIER + c.strength * STRENGTH + (c.castles == 0 ? FIRST : 0) + (c.took ? TOOK : 0) + (c.rules ? RULES : 0))
                / Math.max(1, c.holds + worth) * Math.pow(1 / days, SAYS) * 200_000;
    }

    /** The middle of the nearest two of these ways, or the only one; 0 for none. */
    public static double away(List<Double> ways) {
        return ways.stream().sorted().limit(2).mapToDouble(Double::doubleValue).average().orElse(0);
    }

    // ---- a member of a town -----------------------------------------------------------------------------------------

    /** The share of what a place pays that goes to the member who holds it, and the days it is theirs before it may be taken back. */
    public static final double SHARE = 0.25;
    public static final int KEEPS = 5;

    public static int share(int pays) {
        return (int) Math.floor(Math.max(0, pays) * SHARE);
    }

    /** Days until a place given on day {@code since} may be taken back. */
    public static int left(long since, long today) {
        return (int) Math.max(0, Math.min(KEEPS, KEEPS - (today - since)));
    }
}

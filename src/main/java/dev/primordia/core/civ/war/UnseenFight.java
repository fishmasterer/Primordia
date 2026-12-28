package dev.primordia.core.civ.war;

/**
 * How two parties fight where no player sees it, whoever leads them: whether one begins, who wins and how many fall. Pure. None of the
 * numbers is playtested.
 *
 * @param won  whether the one who began it won
 * @param own  how many of theirs fell, and {@code foes} of the others
 */
public record UnseenFight(boolean won, int own, int foes) {
    /** Nobody begins a fight unless they are this much stronger. */
    public static final double DARES = 1.1;
    /** How far luck moves the strength of whoever begins it either way. */
    public static final double LUCK = 0.15;
    /** The share of the winner's who fall in a fight between equals, and of the loser's in any. */
    public static final double WINNERS_FALL = 0.6, LOSERS_FALL = 0.6;
    /** How fast fewer of the winner's fall the weaker the others were, as Bannerlord's rounds come out: a close win is dear, an easy one cheap. */
    private static final double EASIER = 1.7;

    public static boolean dares(double own, double foes) {
        return own >= foes * DARES;
    }

    /** How likely whoever begins it is to win, 0 to 1. */
    public static double chance(double own, double foes) {
        if (own <= 0) return foes <= 0 ? 1 : 0;
        return Math.max(0, Math.min(1, (1 + LUCK - foes / own) / (2 * LUCK)));
    }

    /** A party's strength with its morale: a tenth either way at the ends. */
    public static double strength(double own, int morale) {
        return own * (1 + (morale - RosterRules.MORALE) * 0.002);
    }

    /** The same fight as the others tell it. */
    public UnseenFight turned() {
        return new UnseenFight(!won, foes, own);
    }

    /**
     * Settles one.
     *
     * @param own  the strength of whoever begins it, and {@code foes} of the others
     * @param many how many of theirs can fight, and {@code foesMany} of the others
     * @param luck 0 to 1
     */
    public static UnseenFight of(double own, double foes, int many, int foesMany, double luck) {
        double a = own * (1 - LUCK + 2 * LUCK * luck);
        boolean won = a >= foes;
        double odds = Math.max(a, foes) <= 0 ? 1 : Math.min(a, foes) / Math.max(a, foes);
        int winners = (int) Math.floor((won ? many : foesMany) * WINNERS_FALL * Math.pow(odds, EASIER)), losers = (int) Math.ceil((won ? foesMany : many) * LOSERS_FALL);
        return new UnseenFight(won, won ? winners : losers, won ? losers : winners);
    }
}

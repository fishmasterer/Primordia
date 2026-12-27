package dev.primordia.core.civ.war;

/**
 * A town of players held by a rival ruler ({@code docs/held-towns.md}). Ours: in Bannerlord a fief that falls is simply the taker's.
 * Here nothing built is touched, the town comes back at any peace, and nobody holds it longer than {@link #DAYS} days played.
 */
public final class HeldTownRules {
    private HeldTownRules() {}

    /** Days played a town is held at most. Then its holder's troops march home. */
    public static final int DAYS = 20;
    /** Days before that at which both sides are told. */
    public static final int WARNS = 5;
    /** Days of the town's income its holder sells it back for. */
    public static final int BUY_BACK = 10;
    /** Dawns a ruler camps before the town before the first assault. */
    public static final int CAMPS = 1;

    public static long left(long played, long fell) {
        return Math.max(0, fell + DAYS - played);
    }

    public static boolean over(long played, long fell) {
        return left(played, fell) <= 0;
    }

    public static boolean warns(long played, long fell) {
        return left(played, fell) == WARNS;
    }

    /** What the holder asks to give it back, on the money scale already. */
    public static int price(int dailyIncome) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, dailyIncome) * BUY_BACK);
    }

    /** How many of the ruler's troops stay in a town that fell: whoever is left, up to what the town can post itself, and at least one. */
    public static int garrison(int left, int townMost) {
        return Math.max(1, Math.min(left, Math.max(1, townMost)));
    }
}

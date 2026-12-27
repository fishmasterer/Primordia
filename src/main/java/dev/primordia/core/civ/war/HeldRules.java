package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CivTuning;

/** The garrison of a city a town holds (docs/city-sheet.md, "A city you hold"): what it may cost, how large it has to be, and what a town does with a city it has just taken. Pure. */
public final class HeldRules {
    private HeldRules() {}

    /** What a held city's garrison may cost a day until its town says otherwise, for each level of the city: about half of what the city brings in. */
    static final int WAGES_A_LEVEL = 200;
    /** How much one click changes the limit by, and the highest it goes. Before the money scale. */
    public static final int STEP = 50, MOST = 5000;

    /** The daily wages a held city's governor may hire up to; {@code set} is what its town chose, or below 0. */
    public static int limit(int level, int set) {
        return set >= 0 ? set : CivTuning.money(WAGES_A_LEVEL * Math.max(1, level));
    }

    /** That limit a step higher or lower. */
    public static int stepped(int limit, boolean up) {
        int step = Math.max(1, CivTuning.money(STEP));
        return Math.max(0, Math.min(CivTuning.money(MOST), (up ? limit / step + 1 : (limit + step - 1) / step - 1) * step));
    }

    /** The lowest limit in steps that pays these wages. */
    public static int covering(int wages) {
        int step = Math.max(1, CivTuning.money(STEP));
        return (wages + step - 1) / step * step;
    }

    /** How many recruits, at most {@code room}, can still be paid. */
    public static int hires(int room, int wages, int limit) {
        double each = SquadTuning.now().hire() * SquadTuning.now().wage() * Squad.Rank.at(1).wage();
        return (int) Math.max(0, Math.min(room, Math.floor((limit - wages) / Math.max(0.01, CivTuning.now().moneyScale() * each))));
    }

    /** A held city can only rebel while fewer troops than one for so many citizens are there. */
    public static final int CITIZENS_A_TROOP = 6;

    /** The troops that keep a city of so many citizens from rebelling. */
    public static int needs(int citizens) {
        return (Math.max(0, citizens) + CITIZENS_A_TROOP - 1) / CITIZENS_A_TROOP;
    }

    /**
     * What a town does with a city it has just taken.
     *
     * @param share    how much of the city's stockpile it takes
     * @param purse    whether it takes what the city's market keeper has too
     * @param loyalty  what that does to the city's loyalty, and {@code relation} to what it thinks of the town
     * @param levels   how many levels the city drops
     */
    public enum Spoils {
        MERCY(0, false, 0, 0, 0), PILLAGE(0.2, true, -15, -15, 0), DEVASTATE(0.4, true, -30, -30, 1);

        public final double share;
        public final boolean purse;
        public final int loyalty, relation, levels;

        Spoils(double share, boolean purse, int loyalty, int relation, int levels) {
            this.share = share;
            this.purse = purse;
            this.loyalty = loyalty;
            this.relation = relation;
            this.levels = levels;
        }

        public long of(long stock) {
            return (long) Math.floor(stock * share);
        }

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}

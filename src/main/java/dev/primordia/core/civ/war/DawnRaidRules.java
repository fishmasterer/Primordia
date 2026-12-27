package dev.primordia.core.civ.war;

/** A raid a town sends out at dawn (docs/dawn-raids.md): its garrison against that of a village or free city, for captives and loot. Pure. */
public final class DawnRaidRules {
    private DawnRaidRules() {}

    /** What a raided city thinks less of the town, and each city that stands by it. */
    public static final int CITY = 30, FRIENDS = 10;
    /** How many times its guards' strength makes a raid easy. */
    public static final double EASY = 2;
    /** The share of the city's stockpile and of its market keeper's purse a win brings, twice that for an easy one. */
    public static final double STOCK = 0.1, PURSE = 0.25;
    /** The share of its guards who are knocked out in a raid it loses, and the most in one it beats off. */
    static final double BEATEN = 0.5, HELD = 0.25;

    /** How a raid would go. */
    public enum Odds {
        BEATEN(0), WINS(1), EASILY(2);

        /** How many times the usual loot it brings. */
        public final int loot;

        Odds(int loot) {
            this.loot = loot;
        }
    }

    /** What troops of this strength do against guards of that; chance has no part in it. */
    public static Odds odds(double ours, double theirs) {
        return ours <= 0 || ours < theirs ? Odds.BEATEN : ours < theirs * EASY ? Odds.WINS : Odds.EASILY;
    }

    /** How many of a city's guards who can fight are knocked out. */
    public static int falls(double ours, double theirs, int guards) {
        if (guards <= 0 || ours <= 0) return 0;
        return odds(ours, theirs) == Odds.BEATEN ? (int) Math.floor(guards * HELD * ours / theirs) : (int) Math.ceil(guards * BEATEN);
    }
}

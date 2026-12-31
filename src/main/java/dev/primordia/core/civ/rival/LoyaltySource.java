package dev.primordia.core.civ.rival;

/**
 * Where a change of loyalty, or of a bar at a city not yet held, came from. The routes tag every change, so a trait's likes and resists (win-routes 6) look
 * at the source, and only gains are scaled: pushback, decay and the Partner's cut-route loss never are.
 */
public enum LoyaltySource {
    TRADE("a delivery", true, Bar.TRADE),
    TRADE_BULK("a bulk delivery", true, Bar.TRADE),
    FEAST("a Feast", true, Bar.SWAY),
    SONG("a Song festival", true, Bar.SWAY),
    /** Winning the championship of its colosseum. */
    CHAMPIONSHIP("a championship won there", true, Bar.SWAY),
    FAIR("a Fair", true, Bar.TRADE),
    MONUMENT("your landmark", true, Bar.SWAY),
    VISITOR("an impressed visitor", true, Bar.SWAY),
    SIEGE("the siege", true, Bar.FORCE),
    UPKEEP("your care for the city", true, Bar.SWAY),
    REQUEST("a citizen's request filled", true, Bar.TRADE),
    BANNER_MAST("your banner mast", true, Bar.SWAY),
    /** Enough of its people live in a town that holds it ({@code core.civ.folk.Newcomers#KIN}). */
    KIN("its people in your town", true, Bar.SWAY),
    /** Vehicles that preach ({@code vehicle.PreachRules}): the trait counts toward how fast, not in each change. */
    PREACHING("your preachers", true, Bar.SWAY),
    /** The Golden Week ({@code core.civ.act.GrandAct}). */
    GRAND_ACT("your Golden Week", true, Bar.TRADE),
    PUSHBACK("a rival's pull", false, Bar.SWAY),
    DECAY("no route for days", false, Bar.TRADE),
    ROUTE_CUT("the route was cut", false, Bar.TRADE),
    REBELLION("unrest", false, Bar.FORCE),
    /** One of the city's own tribes is the town's now, by its goods, its songs or its spears. */
    TRIBE_GOODS("a tribe of theirs you traded with", true, Bar.TRADE),
    TRIBE_SONGS("a tribe of theirs you sang with", true, Bar.SWAY),
    TRIBE_FIGHT("a tribe of theirs you beat", true, Bar.FORCE);

    /** What winning one of a city's tribes this way is. */
    public static LoyaltySource tribe(Bar bar) {
        return switch (bar) {
            case TRADE -> TRIBE_GOODS;
            case SWAY -> TRIBE_SONGS;
            case FORCE -> TRIBE_FIGHT;
        };
    }


    /** A crate brought there: what it does to a bar goes by its worth, whoever brings it. */
    public boolean delivery() { return this == TRADE || this == TRADE_BULK; }

    public final String words;
    /** A gain the trait multiplier applies to; losses are never scaled. */
    public final boolean gain;

    /** The one bar it moves at a city the town doesn't hold. At one it holds, every source moves its loyalty. */
    public final Bar bar;

    LoyaltySource(String words, boolean gain, Bar bar) {
        this.words = words;
        this.gain = gain;
        this.bar = bar;
    }
}

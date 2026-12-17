package dev.primordia.core.civ.rival;

/**
 * Where a loyalty change came from. The routes tag every change, so a trait's likes and resists (win-routes 6) look
 * at the source, and only gains are scaled: pushback, decay and the Partner's cut-route loss never are.
 */
public enum LoyaltySource {
    TRADE("a delivery", true),
    TRADE_BULK("a bulk delivery", true),
    FEAST("a Feast", true),
    SONG("a Song festival", true),
    GAMES("the Games", true),
    FAIR("a Fair", true),
    MONUMENT("your landmark", true),
    VISITOR("an impressed visitor", true),
    SIEGE("the siege", true),
    UPKEEP("your care for the city", true),
    REQUEST("a citizen's request filled", true),
    BANNER_MAST("your banner mast", true),
    PUSHBACK("a rival's pull", false),
    DECAY("no route for days", false),
    ROUTE_CUT("the route was cut", false),
    REBELLION("unrest", false);

    public final String words;
    /** A gain the trait multiplier applies to; losses are never scaled. */
    public final boolean gain;

    LoyaltySource(String words, boolean gain) {
        this.words = words;
        this.gain = gain;
    }
}

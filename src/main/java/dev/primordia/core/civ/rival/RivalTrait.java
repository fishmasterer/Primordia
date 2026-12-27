package dev.primordia.core.civ.rival;

/**
 * A rival city's one visible trait (civilization-stage-research.md 9.5), and how it takes each kind of loyalty gain
 * (civilization-win-routes.md section 6): liked sources count 1.5 times, resisted ones half. Shown on the Atlas card.
 */
public enum RivalTrait {
    MARTIAL("Martial", "Respects strength. Likes sieges and Games festivals; resists trade.", -10),
    MERCHANT("Merchant", "Lives by trade. Likes routes and Fairs; buys its way out of sieges.", 5),
    DEVOUT("Devout", "Follows its temple. Likes Song festivals and preachers; resists trade.", 0),
    BUILDER("Builder", "Proud of its city. Likes bulk materials and Feasts; resists a less renowned city's influence.", 0),
    HERMIT("Hermit", "Keeps to itself. Likes Feasts; everything else counts half.", -5);

    public final String displayName, description;
    /** The standing relation modifier this trait gives every town (9.5: a Martial rival starts wary). */
    public final int relation;

    RivalTrait(String displayName, String description, int relation) {
        this.displayName = displayName;
        this.description = description;
        this.relation = relation;
    }

    /**
     * The multiplier on a loyalty gain from {@code source}. {@code lessRenowned} is true when the giving town has less
     * Renown than this city (only Builders care).
     */
    public double multiplier(LoyaltySource source, boolean lessRenowned) {
        if (!source.gain) return 1;
        return switch (this) {
            case MARTIAL -> switch (source) {
                case SIEGE, GAMES, CHAMPIONSHIP -> 1.5;
                case TRADE, TRADE_BULK -> 0.5;
                default -> 1;
            };
            case MERCHANT -> switch (source) {
                case TRADE, TRADE_BULK, FAIR -> 1.5;
                case SIEGE -> 0.5;
                default -> 1;
            };
            case DEVOUT -> switch (source) {
                case SONG, PREACHING -> 1.5;
                case TRADE, TRADE_BULK -> 0.5;
                default -> 1;
            };
            case BUILDER -> switch (source) {
                case TRADE_BULK, FEAST -> 1.5;
                case SONG, GAMES, CHAMPIONSHIP, FAIR, MONUMENT, VISITOR, PREACHING -> lessRenowned ? 0.5 : 1;
                default -> 1;
            };
            case HERMIT -> source == LoyaltySource.FEAST ? 1.5 : source == LoyaltySource.UPKEEP || source == LoyaltySource.REQUEST ? 1 : 0.5;
        };
    }

    /**
     * The lowest relation at which a route opens: Hermits from 25 (win-routes 6), everyone else from 0, never while
     * the city thinks ill of you (playtest 19 Dec: a route opened at -10).
     */
    public int routeOpensAt() {
        return this == HERMIT ? 25 : 0;
    }
}

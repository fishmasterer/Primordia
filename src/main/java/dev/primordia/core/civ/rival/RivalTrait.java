package dev.primordia.core.civ.rival;

/**
 * A rival city's one visible trait. It decides what its card shows and never multiplies a way in secret: how many defend it
 * ({@link dev.primordia.core.civ.war.CityDefence}), what it adds to its Mood ({@link dev.primordia.core.civ.vehicle.CrowdTuning}) and to its Standing with
 * everybody ({@link #relation}).
 */
public enum RivalTrait {
    MARTIAL("Martial", "Respects strength. Well defended and seldom happy: win its people over.", -15),
    MERCHANT("Merchant", "Lives by trade. Friendly to everybody, and buys its way out of sieges.", 30),
    DEVOUT("Devout", "Follows its temple. Happy people who hear no preachers, and few guards.", 5),
    BUILDER("Builder", "Proud of its city. Well defended and content: trade with it.", 5),
    HERMIT("Hermit", "Keeps to itself. Trusts nobody, and has few guards.", -30);

    public final String displayName, description;
    /** The standing relation modifier this trait gives every town (ours: the middle of what the balance of 31 December 2026 gives each). */
    public final int relation;

    RivalTrait(String displayName, String description, int relation) {
        this.displayName = displayName;
        this.description = description;
        this.relation = relation;
    }
}

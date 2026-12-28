package dev.primordia.core.civ.hero;

/** Something a hero's skills and perks add to, and the most they ever add together. */
public enum HeroGift {
    /** Troops more in the party. */
    TROOPS(100),
    /** How much more troops learn. */
    LEARN(1),
    /** Points of the party's morale. */
    MORALE(50),
    /** The hero's own blows. A crafted weapon comes on top, so this is held down. */
    DAMAGE(0.60),
    /** The hero's own health. */
    HEALTH(1),
    /** Off the price of recruits: never so much that hiring is cheaper than training. */
    HIRE(0.25),
    /** More for goods sold. */
    SELL(0.25),
    /** Loyalty a day, only for the place this hero governs. */
    LOYALTY(5),
    /** Income, only from the place this hero governs. */
    INCOME(1),
    /** The share of the hurt who mend each dawn on the road, on top of what always does. */
    MEND(4),
    /** How much faster heroes with the party recover from a knock-out: 1 is twice as fast. */
    RECOVER(2.5),
    /** Troops who live though they would have died, only in fights this hero is in. */
    SPARE(0.25),
    /** The party's pace: held under what a rival's party could still catch. */
    PACE(0.15),
    /** Blocks further off that foes are seen, on top of what points of Scouting give. */
    SIGHT(64);

    public final double most;

    HeroGift(double most) {
        this.most = most;
    }

    /** Whether what a player's own points give of it counts for all who are with them. Only the hero has their own blows and health. */
    public boolean shared() {
        return this != DAMAGE && this != HEALTH;
    }

    /** Whether it counts for the place a hero governs, and never for a party. */
    public boolean governs() {
        return this == LOYALTY || this == INCOME;
    }
}

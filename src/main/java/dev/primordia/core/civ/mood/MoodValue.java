package dev.primordia.core.civ.mood;

import java.util.Optional;

/**
 * Every number of a town's mood, by the name it has in the {@code mood} section of {@code data/primordia/civ_tuning.json}.
 * The number here is what is used when the file leaves one out. Read them through {@link MoodTuning}. Spore's own are
 * {@link #NEUTRAL}, {@link #PARTY_PAY}, {@link #RIOT_PAY}, {@link #PARTY_MOOD}, {@link #LEISURE_CITIZENS},
 * {@link #CIVIC_CITIZENS}, {@link #WORKS_WORKERS}, {@link #PROTEST_SHARE}, and the 20 that each of the six sources may give
 * at most, so that none of them outweighs the others. The rest are our starting values.
 */
public enum MoodValue {
    /** Where a town's mood starts, and what every source adds to. */
    NEUTRAL(50),
    /** The share of the way to its target the mood moves at each dawn of an online day. */
    APPROACH(0.2),

    // The mood each word starts at; Angry is everything below Weary.
    JOYFUL_FROM(80), CONTENT_FROM(50), RESTLESS_FROM(35), WEARY_FROM(20),
    // How fast citizens work, by word (ours). What they earn goes by parties and riots alone, as in Spore.
    JOYFUL_WORK(1.1), CONTENT_WORK(1), RESTLESS_WORK(0.95), WEARY_WORK(0.85), ANGRY_WORK(0.75),
    /** The day's money is multiplied by this on a party's day while the mood is over {@link #NEUTRAL}. */
    PARTY_PAY(2),
    /** And by this in a riot while the mood is under {@link #NEUTRAL}. */
    RIOT_PAY(0.5),

    /** Mood for each happy or unhappy building link. */
    FACE(3), LINKS_MOST(20),
    // Money a day and mood from buildings side by side, on top of the older links.
    LINK_MARKET_HOUSE_MONEY(50), LINK_WORKSHOP_MARKET_MONEY(50), LINK_TEMPLE_WORKSHOP_MOOD(-1),
    // Spore's own links, between a factory, a house and an entertainment building.
    LINK_PLAYHOUSE_HOUSE_MOOD(1), LINK_WORKS_PLAYHOUSE_MOOD(-1),
    /** What a Works does to the mood by itself, as Spore's factory does. */
    WORKS_MOOD(-1),

    // Days of food in the store. Each day past the good ones adds a little more in a town (ours), up to its equal 20.
    FOOD_NONE(-20), FOOD_LOW(-8), FOOD_GOOD(8), FOOD_LOW_DAYS(1), FOOD_GOOD_DAYS(3), FOOD_DAY_MORE(4), FOOD_MOST(20),
    /** Citizens who sleep round the Totem without minding, as in the camp the town grew from. */
    HOMES_CAMP(6), HOMES_SHORT(-3), HOMES_SPARE(2), HOMES_LEAST(-20), HOMES_MOST(20),
    /** For each citizen past {@link #HOMES_HOUSED_FROM} while everyone in a town has a bed. */
    HOMES_HOUSED(0.25), HOMES_HOUSED_FROM(14),
    /** Citizens a Works needs to earn all it can. */
    WORKS_WORKERS(5),
    LEISURE_EACH(5), LEISURE_CITIZENS(10), LEISURE_LEAST(-20), LEISURE_MOST(20),
    CIVIC_EACH(1), CIVIC_CITIZENS(5), CIVIC_OF_A_KIND(5), CIVIC_MOST(20),
    // How safe a rival city is, which its own people still go by. A town's walls and raids don't move its mood.
    RAID_LOST(-10), SAFETY_LEAST(-10), SAFETY_MOST(8),
    FESTIVAL_STAR(2), FESTIVAL_DAYS(3), FESTIVAL_MOST(10),
    /** For a town with a tune of its own. */
    ANTHEM(2),

    /** The most a street party, a festival and the builders' feast give together. */
    PARTY_MOST(20),

    // The street party.
    PARTY_MOOD(5), PARTY_DAYS(2), PARTY_FOOD(20), PARTY_CREDITS(1500), PARTY_GAP(3),
    PARTY_RADIUS(24), PARTY_CHANCE(0.8), PARTY_CAPACITY(24), PARTY_TICKS(2400),

    // Protests and riots. Days are online days.
    ANGRY_DAYS(1), WEARY_DAYS(3), PROTEST_SHARE(0.2), PROTEST_LEAST(2), PROTEST_RANGE(96), PROTEST_DAYS(3), RIOT_DAYS(2),
    PROMISE_DAYS(2), PROMISE_BROKEN(-10),

    JOYFUL_RENOWN(2), RIOT_RENOWN(-5),
    // How much of a pull on a city's people takes hold: at mood 0 and at mood 100.
    SWAY_ANGRY(1.5), SWAY_HAPPY(0.5);

    public final double usual;

    MoodValue(double usual) {
        this.usual = usual;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<MoodValue> byId(String id) {
        for (MoodValue v : values()) if (v.id().equals(id)) return Optional.of(v);
        return Optional.empty();
    }

    /** The number in use. */
    public double get() {
        return MoodTuning.now().of(this);
    }

    public int whole() {
        return (int) Math.round(get());
    }
}

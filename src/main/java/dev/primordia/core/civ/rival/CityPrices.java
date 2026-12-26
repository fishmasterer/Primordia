package dev.primordia.core.civ.rival;

import java.util.Set;

/**
 * How dear each good is in a city (Bannerlord plan, step 3; {@code docs/city-prices.md}). A good rests at a band set by what
 * the city wants, sells and is going through. Crates sold there push it down from there, lots bought push it up, and the
 * city evens it out again day by day. Pure: the world side is {@code neoforge/civ/rival/CityMarket}.
 */
public final class CityPrices {
    private CityPrices() {}

    /** What a good is to a city in trouble. */
    public enum Kind { FOOD, MATERIALS, OTHER }

    /** What a city is going through that moves its prices, in the order a chief tells of it. */
    public enum Event {
        /** Besieged: anything that gets in is worth the most. */
        SIEGE,
        /** Nothing left to eat. */
        STARVING,
        /** Less than two days of food. */
        HUNGRY,
        /** It lost a fight in the last few days. */
        RAIDED,
        /** At war with another city through a pact. */
        WAR,
        /** Its temple holds a festival. */
        FESTIVAL
    }

    /** Crates past what the city usually has that move a price by one band: 2, and 3 in a stone city (level 4 on). */
    public static final int WIDTH = 2, WIDTH_CITY = 3;
    /** Bands a good can be pushed from where it rests, so a flooded market is itself again within about a week. */
    public static final int MOST_BANDS = 3;
    /** Crates a day a city evens out by itself, and lots a day it makes of its speciality. */
    public static final int EVENS_OUT = 1, MAKES = 2;
    /** Crates a day a rival city's caravan brings of its partner's first want. */
    public static final int RIVAL_CARAVAN = 2;
    /** Food a crate of something to eat adds to the city's store: 3 an item. */
    public static final int CRATE_FOOD = 48;
    /** Days of food under which a city counts as hungry, as {@link RivalCityRules#day} has it. */
    public static final double HUNGRY_DAYS = 2;
    /** Days a festival's prices last. */
    public static final int FESTIVAL_DAYS = 2;

    private static final Set<String> FOODS = Set.of("minecraft:wheat", "minecraft:cod", "minecraft:sugar_cane", "minecraft:pumpkin");
    private static final Set<String> METALS = Set.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:coal");

    /** What {@code item} is to a city; {@code eaten} is whether it can be eaten as it is. */
    public static Kind kind(String item, boolean eaten) {
        if (eaten || FOODS.contains(item)) return Kind.FOOD;
        return TradeRoute.BULK.contains(item) || METALS.contains(item) ? Kind.MATERIALS : Kind.OTHER;
    }

    /** Where a good rests: plenty of what the city sells, short of what it wants, and dearer for what it is going through. */
    public static PriceBand rest(RivalCity c, String item, Kind kind, Set<Event> events) {
        if (events.contains(Event.SIEGE)) return PriceBand.SCARCE;
        PriceBand b = item.equals(c.speciality()) ? PriceBand.PLENTY : c.wants().contains(item) ? PriceBand.SHORT : PriceBand.FAIR;
        return b.dearer(switch (kind) {
            case FOOD -> events.contains(Event.STARVING) ? 2
                    : events.contains(Event.HUNGRY) || events.contains(Event.RAIDED) || events.contains(Event.FESTIVAL) ? 1 : 0;
            case MATERIALS -> events.contains(Event.WAR) ? 1 : 0;
            case OTHER -> 0;
        });
    }

    public static int width(int level) {
        return level >= 4 ? WIDTH_CITY : WIDTH;
    }

    /** The band with {@code over} crates more of it than usual, or fewer below 0. A siege's price doesn't fall. */
    public static PriceBand band(RivalCity c, String item, Kind kind, Set<Event> events, int over) {
        PriceBand rest = rest(c, item, kind, events);
        return events.contains(Event.SIEGE) ? rest : rest.dearer(-(over / width(c.level())));
    }

    /** {@code over} held to what a market can be pushed to. */
    public static int hold(int over, int level) {
        int most = MOST_BANDS * width(level);
        return Math.max(-most, Math.min(most, over));
    }

    /** {@code over} after some days: a surplus is used up, and what was bought is made or brought in again. */
    public static int after(int over, long days, boolean speciality) {
        if (days <= 0 || over == 0) return over;
        long by = Math.min(days, 1000) * (over < 0 && speciality ? MAKES : EVENS_OUT);
        return (int) (over > 0 ? Math.max(0, over - by) : Math.min(0, over + by));
    }

    /** Whether the city is hungry or starving, by the days its food lasts. */
    public static java.util.Optional<Event> hunger(double foodDays) {
        return foodDays <= 0 ? java.util.Optional.of(Event.STARVING) : foodDays < HUNGRY_DAYS ? java.util.Optional.of(Event.HUNGRY) : java.util.Optional.empty();
    }

    // ---- what a chief tells of it -----------------------------------------------------------------------------------

    /** A chief's line of price news about a city that something is happening to. */
    public static String news(Event e, String city) {
        return switch (e) {
            case SIEGE -> city + " is besieged. It pays its best price for anything that gets in.";
            case STARVING -> city + " has nothing left to eat. It will pay a great deal for food.";
            case HUNGRY -> city + " is going hungry. It pays well for food.";
            case RAIDED -> city + " lost a fight. It will pay well for food.";
            case WAR -> city + " is at war. It pays well for timber, stone and metal.";
            case FESTIVAL -> city + " holds a festival. It pays well for food.";
        };
    }

    /** The same with nothing happening: a good to carry from one city to another. */
    public static String deal(String from, String good, String to) {
        return from + " has " + good + " to spare, and " + to + " is short of it.";
    }
}

package dev.primordia.core.civ.rival;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The market keeper sells its city's speciality (living-won-cities-design.md, part 1; after Mount & Blade's town
 * markets): a few lots a day for emeralds, cheapest in the cities you hold and cheapest of all in a Partner city.
 */
public final class MarketRules {
    private MarketRules() {}

    /** Lots the keeper sells a town each day, refilled on the town's next online day. */
    public static final int LOTS_PER_DAY = 4;
    /** Emeralds a lot costs: a free city, a city you hold, a Partner city. */
    public static final int FREE_PRICE = 4, HELD_PRICE = 3, PARTNER_PRICE = 2;

    private static final Set<String> PRECIOUS = Set.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone",
            "minecraft:leather", "minecraft:honeycomb", "minecraft:glass", "minecraft:coal", "minecraft:string",
            "minecraft:white_wool", "minecraft:pumpkin");

    /** Items in one lot: 8 of a worked good, 16 of a bulk one. */
    public static int lotSize(String item) {
        return PRECIOUS.contains(item) ? 8 : 16;
    }

    /** A lot's price in emeralds, or empty if the city won't sell to you (relation at or below hostile). */
    public static OptionalInt price(int relation, Optional<HeldKind> held) {
        if (relation <= RivalCityRules.HOSTILE) return OptionalInt.empty();
        if (held.isEmpty()) return OptionalInt.of(FREE_PRICE);
        return OptionalInt.of(held.get() == HeldKind.PARTNER ? PARTNER_PRICE : HELD_PRICE);
    }

    /** Lots left today, from the day and count last sold. */
    public static int left(long lastDay, int soldThatDay, long today) {
        return lastDay == today ? Math.max(0, LOTS_PER_DAY - soldThatDay) : LOTS_PER_DAY;
    }
}

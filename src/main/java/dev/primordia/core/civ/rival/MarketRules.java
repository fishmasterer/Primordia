package dev.primordia.core.civ.rival;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The market keeper sells its city's speciality (living-won-cities-design.md, part 1; after Mount & Blade's town
 * markets): a few lots a day, each a crate, at what the city would pay for the same and a mark-up. A city you hold
 * takes half the mark-up and a Partner none, so a keeper never sells for less than its own city pays.
 */
public final class MarketRules {
    private MarketRules() {}

    /** Lots the keeper sells a town each day, refilled on the town's next online day: fewer of a worked good. */
    public static final int LOTS_PER_DAY = 4, WORKED_PER_DAY = 2;
    /** Items in a lot at the keeper: a crate, to sell on as it is. */
    public static final int LOT = TradeRoute.CRATE;

    private static final Set<String> PRECIOUS = Set.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone",
            "minecraft:leather", "minecraft:honeycomb", "minecraft:glass", "minecraft:coal", "minecraft:string",
            "minecraft:white_wool", "minecraft:pumpkin");

    /** Items in a gift of a good, or two lots at a Fair: 8 of a worked good, 16 of a bulk one. */
    public static int lotSize(String item) {
        return PRECIOUS.contains(item) ? 8 : 16;
    }

    /**
     * A lot's price in money, or empty if the city won't sell to you (relation at or below hostile). {@code pays} is what the
     * city pays for a crate of the same good, and {@code markUp} what the keeper adds to it, as a share.
     */
    public static OptionalInt price(int pays, double markUp, int relation, Optional<HeldKind> held) {
        if (relation <= RivalCityRules.HOSTILE) return OptionalInt.empty();
        double share = held.isEmpty() ? 1 : held.get() == HeldKind.PARTNER ? 0 : 0.5;
        return OptionalInt.of(Math.max(1, (int) Math.ceil(pays * (1 + Math.max(0, markUp) * share) - 1e-9)));
    }

    /** Lots of a good a keeper sells a town in a day. */
    public static int lots(String item) {
        return PRECIOUS.contains(item) ? WORKED_PER_DAY : LOTS_PER_DAY;
    }

    /** Lots left today, from the day and count last sold. */
    public static int left(String item, long lastDay, int soldThatDay, long today) {
        return lastDay == today ? Math.max(0, lots(item) - soldThatDay) : lots(item);
    }
}

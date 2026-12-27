package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;

import java.util.Optional;
import java.util.Set;

/**
 * What the market keeper asks on top of what its city pays (living-won-cities-design.md, part 1). A city you hold
 * takes half the mark-up and a Partner none, so a keeper never sells for less than its own city pays.
 */
public final class MarketRules {
    private MarketRules() {}

    /** Items in a lot at the keeper: a crate, to sell on as it is. */
    public static final int LOT = TradeRoute.CRATE;

    private static final Set<String> PRECIOUS = Set.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone",
            "minecraft:leather", "minecraft:honeycomb", "minecraft:glass", "minecraft:coal", "minecraft:string",
            "minecraft:white_wool", "minecraft:pumpkin");

    /** The share of a weapon's worth that a market pays. None of them is ever on sale again, so its price is the same everywhere and doesn't move. */
    public static final double WEAPON = 0.25;

    /** What a market pays for a weapon. */
    public static int weapon(Design d, Quality q) {
        return Math.max(1, CivTuning.money(Weapon.worth(d, q) * WEAPON));
    }

    /** Items in a gift of a good, or two lots at a Fair: 8 of a worked good, 16 of a bulk one. */
    public static int lotSize(String item) {
        return PRECIOUS.contains(item) ? 8 : 16;
    }

    /** Whether a city trades with a town at all: not one it is hostile to. */
    public static boolean trades(int relation) {
        return relation > RivalCityRules.HOSTILE;
    }

    /** The keeper's cut for a town, as a share. The same in a city it holds, but a Partner takes none. */
    public static double markUp(double usual, Optional<HeldKind> held) {
        return Math.max(0, usual) * (held.filter(h -> h == HeldKind.PARTNER).isPresent() ? 0 : 1);
    }
}

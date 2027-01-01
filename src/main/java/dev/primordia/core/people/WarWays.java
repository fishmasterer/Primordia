package dev.primordia.core.people;

import dev.primordia.core.people.Chain.Link;
import dev.primordia.core.people.ChainTuning.Key;

/** How a people's way of life goes to war and makes peace, on top of what {@code WarRules} weighs for everybody (docs/wars.md). Pure. */
public final class WarWays {
    private WarWays() {}

    /**
     * Whether a people would begin a war with a neighbour at all.
     *
     * @param dislike how far under 0 what it thinks of them is, the chain and all, 0 to 100
     * @param struck  whether they raided or besieged a place of its own in the last {@link #remembers} dawns
     */
    public static boolean begins(WayOfLife way, Link link, double dislike, boolean struck) {
        return switch (way) {
            case TANK, SCAVENGER -> false;
            case HERD, SCHOOL -> struck || link == Link.HUNTED && dislike > ChainTuning.now(Key.HERD_DISLIKE)
                    || way == WayOfLife.HERD && link == Link.RIVALS && dislike > ChainTuning.now(Key.HERD_RIVAL);
            case PACK, STALKER, WING, BURROWER -> true;
        };
    }

    /** How many dawns a raid or a siege is held against whoever did it. */
    public static int remembers() {
        return (int) Math.round(ChainTuning.now(Key.REMEMBERS));
    }

    /** What a war has to be worth, of what it has to be worth to others. */
    public static double enough(WayOfLife way, Link link) {
        return way == WayOfLife.PACK && link == Link.HUNTS ? ChainTuning.now(Key.PACK_ENOUGH) : 1;
    }

    /** How often a war it wants goes ahead, of as often as others'. */
    public static double chance(WayOfLife way) {
        return way == WayOfLife.STALKER ? ChainTuning.now(Key.STALKER_CHANCE) : 1;
    }

    /** How likely it weighs war with this neighbour, beside one that counts 1. A pack goes for who is fighting somebody already. */
    public static double eyes(WayOfLife way, boolean fighting) {
        return way == WayOfLife.PACK && fighting ? ChainTuning.now(Key.PACK_EYES) : 1;
    }

    /** Whether it would hear of peace on this day of a war. A tank sits it out first. */
    public static boolean hearsOfPeace(WayOfLife way, long days) {
        return way != WayOfLife.TANK || days >= ChainTuning.now(Key.TANK_SITS);
    }

    /** What is left to win in a war, 1 to 0: a herd that lost a city of its own in it tires less. */
    public static double tired(WayOfLife way, double tired, boolean robbed) {
        return way == WayOfLife.HERD && robbed ? 1 - ChainTuning.now(Key.HERD_TIRES) * (1 - tired) : tired;
    }
}

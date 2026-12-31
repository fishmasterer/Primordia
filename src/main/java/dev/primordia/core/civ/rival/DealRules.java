package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * How a town's first cities are dealt: the three nearest are each most open to a different way, so that whichever way a player likes there is a city to
 * begin with ({@code docs/rivals-act.md}, "How a new ring is dealt"). Only cities that are made now; none that stands is dealt again. Ours. Pure.
 */
public final class DealRules {
    private DealRules() {}

    /** How many of the nearest cities differ: one for each way. */
    public static final int NEAREST = Bar.values().length;

    /** The way a city of this trait is most open to, by what the trait makes of its Defenders, its Mood and its Standing. */
    public static Bar open(RivalTrait trait) {
        return switch (trait) {
            case MARTIAL -> Bar.SWAY;
            case MERCHANT, BUILDER -> Bar.TRADE;
            case DEVOUT, HERMIT -> Bar.FORCE;
        };
    }

    /** The trait that is open to a way from the first day. */
    private static RivalTrait plainest(Bar way) {
        return switch (way) {
            case SWAY -> RivalTrait.MARTIAL;
            case TRADE -> RivalTrait.MERCHANT;
            case FORCE -> RivalTrait.DEVOUT;
        };
    }

    /**
     * The trait of a city made now.
     *
     * @param near the traits of the nearest cities the town has already
     */
    public static RivalTrait trait(long seed, List<RivalTrait> near) {
        if (near.size() >= NEAREST) return RivalCityRules.trait(seed);
        Set<Bar> left = EnumSet.allOf(Bar.class);
        near.forEach(t -> left.remove(open(t)));
        if (left.isEmpty()) return RivalCityRules.trait(seed);
        List<Bar> ways = new ArrayList<>(left);
        return plainest(ways.get((int) Math.floorMod(seed >>> 7, (long) ways.size())));
    }
}

package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Yards;

import java.util.List;

/**
 * What the place only one kind of headquarters has does for a town, and what it asks: the strong version of something the
 * town already does elsewhere. Most do it once in {@link #REST} days; a Council and a Shrine do it once and for good. Pure.
 */
public final class OwnRules {
    private OwnRules() {}

    /** Days until most of them do it again for the same town. */
    public static final int REST = 3;
    /** An Archive's charts of the way to the Kiln, a War Hall's ship, a Stage's lessons, a Garden's plants. */
    public static final int CHARTS = 1_600, WING = 1_600, LESSONS = 1_600, PLANTS = 800;
    /** Days a hired ship flies with whoever hired it. */
    public static final int WING_DAYS = 3;
    /** Of each plant in a set from the Garden: as many as a food row asks for. */
    public static final int EACH = dev.primordia.core.voyage.FoodWeb.GROWING;

    /** The Garden's sets, by block: a small plant, a bush and a tree each, and none in two of them, so three of them grow three food rows' plants. */
    public static final List<List<String>> SETS = List.of(
            List.of("minecraft:cornflower", "minecraft:rose_bush", "minecraft:oak_sapling"),
            List.of("minecraft:allium", "minecraft:lilac", "minecraft:birch_sapling"),
            List.of("minecraft:oxeye_daisy", "minecraft:sunflower", "minecraft:spruce_sapling"),
            List.of("minecraft:poppy", "minecraft:peony", "minecraft:cherry_sapling"));

    /** Whether this kind does it once for a town and never again. */
    public static boolean once(HqKind kind) {
        return kind == HqKind.ENVOY || kind == HqKind.DEVOUT;
    }

    /** Days until a town may use the place again: 0 for now, -1 for never. {@code last} is the day it last did, or -1. */
    public static long rest(HqKind kind, long last, long day) {
        return last < 0 ? 0 : once(kind) ? -1 : Math.max(0, REST - (day - last));
    }

    /** A Council's price for a peace: half of what the enemy itself would take. */
    public static int peace(int price) {
        return Math.max(1, price / 2);
    }

    /** A Foundry's price for the licence of a module no yard sells: twice what a yard asks for one of its class. */
    public static int foundry(ModuleVariant v) {
        return 2 * Yards.licencePrice(v);
    }
}

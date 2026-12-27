package dev.primordia.core.tribe;

import dev.primordia.core.dwell.Dwelling;

import java.util.List;

/**
 * What the tribes of the sea and the caves trade at their Meeting Stones (docs/low-tribes.md): they ask for what their own
 * place can't give them, and sell what the land has none of.
 */
public final class StoneTrade {
    private StoneTrade() {}

    /** One swap: so many of {@code cost} for so many of {@code good}, up to {@code times} a day for everyone together. */
    public record Offer(String cost, int asks, String good, int gives, int times) {}

    /** How long an Air Sac's breath and a Kelp Wrap's wet last, seconds. */
    public static final int AIR_SAC_SECONDS = 180, KELP_WRAP_SECONDS = 180;

    /** Nothing burns in the sea: it wants what fire makes. */
    private static final List<Offer> SEA = List.of(
            new Offer("minecraft:glass", 6, "primordia:air_sac", 1, 6),
            new Offer("minecraft:charcoal", 4, "primordia:kelp_wrap", 1, 6),
            new Offer("minecraft:iron_ingot", 2, "minecraft:nautilus_shell", 1, 2),
            new Offer("minecraft:brick", 8, "minecraft:prismarine_shard", 6, 4),
            new Offer("minecraft:cooked_beef", 3, "minecraft:sea_pickle", 4, 4));

    /** Nothing with leaves or fur lives in the caves: they want wood, hide and fibre. */
    private static final List<Offer> CAVE = List.of(
            new Offer("minecraft:string", 4, "primordia:glow_jar", 1, 6),
            new Offer("minecraft:leather", 3, "minecraft:amethyst_shard", 4, 4),
            new Offer("minecraft:stick", 24, "minecraft:raw_copper", 6, 4),
            new Offer("minecraft:wheat", 8, "minecraft:glow_berries", 8, 4),
            new Offer("minecraft:ladder", 6, "minecraft:raw_iron", 3, 3));

    public static List<Offer> of(Dwelling home) {
        return switch (home) {
            case WATER -> SEA;
            case UNDERGROUND -> CAVE;
            case LAND, AIR -> List.of();
        };
    }
}

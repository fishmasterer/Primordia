package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;

import java.util.List;

/**
 * What grows in a planet's caves (docs/planet-depth.md): one garden to each of the eight kinds of world, as with its
 * mineral. Where nothing lives there is only stone: its ground, its crystals and its light. Pure.
 */
public final class CaveLife {
    private CaveLife() {}

    /** What hangs from a roof. */
    public enum Hang {
        DRIPSTONE, CRYSTAL,
        /** These are alive. */
        BERRIES, VINES, BLOSSOM, ROOTS;

        public boolean alive() {
            return this != DRIPSTONE && this != CRYSTAL;
        }
    }

    /**
     * @param floor  the ground of a patch, which its plants can live on
     * @param light  a few blocks of the patch glow
     * @param plants what grows on it, where anything lives
     * @param stands whether crystals ({@code true}) or dripstone stand on it where nothing does, and here and there where something does
     */
    public record Garden(String floor, String light, List<String> plants, boolean stands, List<Hang> hangs) {}

    /** Patches tried in a chunk where something lives, and where nothing does; the furthest one reaches; and the share of it with something on it. */
    public static final int PATCHES = 7, DEAD_PATCHES = 4, REACH = 4;
    public static final double GROWN = 0.4, DEAD_GROWN = 0.14, GLOW = 0.06;
    /** Plants of a patch under water, whatever the kind of world. */
    public static final List<String> WET = List.of("minecraft:seagrass", "minecraft:seagrass", "minecraft:sea_pickle");

    public static Garden of(Mineral mineral) {
        return switch (mineral) {
            case MOONPEARL -> new Garden("minecraft:calcite", "minecraft:pearlescent_froglight", List.of("minecraft:moss_carpet"), true, List.of(Hang.CRYSTAL, Hang.DRIPSTONE));
            case CINDERITE -> new Garden("minecraft:crimson_nylium", "minecraft:shroomlight", List.of("minecraft:crimson_roots", "minecraft:crimson_roots", "minecraft:crimson_fungus"), false, List.of(Hang.VINES, Hang.DRIPSTONE));
            case SUNSTONE -> new Garden("minecraft:rooted_dirt", "minecraft:ochre_froglight", List.of("minecraft:dead_bush", "minecraft:brown_mushroom", "minecraft:short_grass"), false, List.of(Hang.ROOTS, Hang.DRIPSTONE));
            case TIDESTONE -> new Garden("minecraft:prismarine", "minecraft:sea_lantern", List.of("minecraft:moss_carpet"), false, List.of(Hang.BERRIES, Hang.DRIPSTONE));
            case CARNELITE -> new Garden("minecraft:podzol", "minecraft:ochre_froglight", List.of("minecraft:red_mushroom", "minecraft:brown_mushroom", "minecraft:fern"), false, List.of(Hang.ROOTS, Hang.DRIPSTONE));
            case MOSSJADE -> new Garden("minecraft:moss_block", "minecraft:verdant_froglight", List.of("minecraft:moss_carpet", "minecraft:short_grass", "minecraft:azalea", "minecraft:flowering_azalea"), false, List.of(Hang.BERRIES, Hang.BLOSSOM));
            case RIMEGLASS -> new Garden("minecraft:packed_ice", "minecraft:pearlescent_froglight", List.of("minecraft:moss_carpet"), true, List.of(Hang.CRYSTAL, Hang.CRYSTAL, Hang.BERRIES));
            case VIOLITE -> new Garden("minecraft:warped_nylium", "minecraft:shroomlight", List.of("minecraft:warped_roots", "minecraft:nether_sprouts", "minecraft:warped_fungus"), true, List.of(Hang.CRYSTAL, Hang.BERRIES));
        };
    }

    /** What hangs in a garden where nothing lives. */
    public static List<Hang> dead(Garden g) {
        List<Hang> out = g.hangs().stream().filter(h -> !h.alive()).toList();
        return out.isEmpty() ? List.of(Hang.DRIPSTONE) : out;
    }

    /** The floor of a garden where nothing lives: never one that is itself alive. */
    public static String deadFloor(Mineral m) {
        return switch (m) {
            case CINDERITE -> "minecraft:magma_block";
            case SUNSTONE -> "minecraft:smooth_sandstone";
            case CARNELITE -> "minecraft:dripstone_block";
            case MOSSJADE -> "minecraft:tuff";
            case VIOLITE -> "minecraft:amethyst_block";
            default -> of(m).floor();
        };
    }
}

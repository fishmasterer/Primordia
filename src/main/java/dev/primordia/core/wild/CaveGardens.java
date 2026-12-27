package dev.primordia.core.wild;

import dev.primordia.core.galaxy.CaveLife.Garden;
import dev.primordia.core.galaxy.CaveLife.Hang;

import java.util.List;

/**
 * What grows in the caves of the home world (docs/habitats.md, "Life in the Deep"): three kinds of garden, out of the
 * game's own blocks but for the grub nests in two of them. What is eaten of one grows back. Pure.
 */
public final class CaveGardens {
    private CaveGardens() {}

    /** The three kinds. {@code grubs} is the share of a patch's growth that is a grub nest. */
    public enum Kind {
        /** Lush and wet caves: plants to eat, and light. */
        GROVE(new Garden("minecraft:moss_block", "minecraft:moss_block", List.of("minecraft:brown_mushroom", "minecraft:brown_mushroom", "minecraft:red_mushroom", "minecraft:moss_carpet"),
                false, List.of(Hang.BERRIES, Hang.BERRIES, Hang.BLOSSOM)), 0),
        /** Plain stone: fungus, and grubs under it. */
        MAT(new Garden("minecraft:mycelium", "minecraft:mycelium", List.of("minecraft:brown_mushroom", "minecraft:brown_mushroom", "minecraft:red_mushroom"), false, List.of(Hang.DRIPSTONE)), 0.12),
        /** Under a forest, near the surface: roots, moss and grubs. */
        TANGLE(new Garden("minecraft:rooted_dirt", "minecraft:moss_block", List.of("minecraft:moss_carpet", "minecraft:brown_mushroom"), false, List.of(Hang.ROOTS, Hang.ROOTS, Hang.ROOTS, Hang.DRIPSTONE)), 0.16);

        public final Garden garden;
        public final double grubs;

        Kind(Garden garden, double grubs) {
            this.garden = garden;
            this.grubs = grubs;
        }
    }

    /** A root tangle grows no deeper than this under the top of the land, blocks. */
    public static final int ROOTS_REACH = 28;
    /** One chunk in this many has a garden, and it is so many patches close together. In a lush cave every chunk has one. */
    public static final int CHUNKS = 5, PATCHES = 4;
    /** Places looked at for the first patch of a chunk that has a garden. */
    public static final int TRIES = 12;

    /** The garden of a spot. {@code under}: blocks from the top of the land. */
    public static Kind of(boolean lush, boolean wet, boolean forest, int under) {
        if (lush || wet) return Kind.GROVE;
        return forest && under <= ROOTS_REACH ? Kind.TANGLE : Kind.MAT;
    }

    /** Ticks until ground that was grazed bare is green again (two days), and until a grub nest is full again (one). */
    public static final int GROWS_BACK = 48000, GRUBS_FILL = 24000;
    /** What a mouthful of a garden feeds, and what is in a grub nest. */
    public static final int GARDEN_MEAL = 3, GRUB_MEAL = 4;
}

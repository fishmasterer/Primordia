package dev.primordia.core.galaxy;

import java.util.Optional;
import java.util.SplittableRandom;

/**
 * The minerals of the planets (docs/minerals.md): one to each of the eight kinds of world, so what a captain digs for
 * says where to go. A seam shows only where the rock is open: in a cave's wall, a cliff or the sea floor, never on the
 * ground walked over. Pure.
 */
public final class PlanetMinerals {
    private PlanetMinerals() {}

    /** Ids are block and item names, and saved in worlds. */
    public enum Mineral {
        MOONPEARL("moonpearl", "Cratered moon", "hush"),
        CINDERITE("cinderite", "Volcano world", "scald"),
        SUNSTONE("sunstone", "Dune sea", ""),
        TIDESTONE("tidestone", "Archipelago", "selke"),
        CARNELITE("carnelite", "Mesa badlands", "fallow"),
        MOSSJADE("mossjade", "Sinkhole karst", "verdance"),
        RIMEGLASS("rimeglass", "Broken ice shelf", "brumal"),
        VIOLITE("violite", "Strange highlands", "loft");

        public final String id;
        /** The kind of world it is found on, as {@link PlanetRecipe#kind} names it. */
        public final String world;
        /** The story planet that has it, or "". */
        public final String story;

        Mineral(String id, String world, String story) {
            this.id = id;
            this.world = world;
            this.story = story;
        }
    }

    /** The first seam of a planet's mineral a captain breaks, in their journal. */
    public static final String FIRST = "mineral";
    public static final int FIRST_DNA = 15;

    /** How many places in a chunk are looked at for open rock, the most seams a chunk has, and the most blocks in one. */
    public static final int LOOKS = 56, SEAMS = 2, SEAM = 4;
    /** How many times as many looks and seams a world has where nothing lives. */
    public static final int DEAD = 2;
    /** Of the looks, how many in a hundred are near the top of the ground, where cliffs are. */
    public static final int HIGH = 35;
    /** How far under the top of its own column a seam lies, unless it is on a sea floor; and how deep that sea must be. */
    public static final int UNDER = 3, DEEP = 4;
    /** Under this height the rock is rich: this many more seams a chunk, each up to so many blocks, and this many more looks for them. */
    public static final int RICH = -8, RICH_SEAMS = 1, RICH_SEAM = 9, RICH_LOOKS = 40;
    /** The share of a sea's chunks with a seam on the floor. */
    public static final double FLOOR = 0.25;

    /** A generated planet's mineral. A world of no kind (an anomaly) has one of the eight, by its seed. */
    public static Optional<Mineral> of(PlanetRecipe recipe) {
        if (HiddenHome.is(recipe)) return Optional.empty();
        for (Mineral m : Mineral.values()) if (m.world.equals(recipe.kind())) return Optional.of(m);
        return Optional.of(Mineral.values()[new SplittableRandom(recipe.seed() ^ 0x4D696E6572616CL).nextInt(Mineral.values().length)]);
    }

    /** A story planet's, by the last part of its id. The Kiln and the End have none. */
    public static Optional<Mineral> ofStory(String planet) {
        for (Mineral m : Mineral.values()) if (!m.story.isEmpty() && planet.endsWith(":" + m.story)) return Optional.of(m);
        return Optional.empty();
    }
}

package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;

import java.util.List;
import java.util.Optional;

/**
 * What each kind of world is good for (docs/world-gifts.md): one job of the game's own that goes about four times as
 * fast there and without its usual cost, near a colony, at every level and for good; and one hardship, everywhere on
 * the planet, until it is Settled. The kinds are those of {@link PlanetMinerals}, so a world without a kind of its own
 * goes by its mineral. Goods only: nothing here touches Spice, Mood or prices. Pure.
 */
public enum WorldGifts {
    /** Amethyst and dripstone grow fast; nothing burns. */
    MOON(Mineral.MOONPEARL),
    /** Furnaces on magma or beside lava need no fuel; water dries up. */
    VOLCANO(Mineral.CINDERITE),
    /** The sun bakes sand and clay; farmland dries unless water touches it. */
    DUNES(Mineral.SUNSTONE),
    /** Kelp and sugar cane grow fast and coral spreads; crops need a roof. */
    ISLANDS(Mineral.TIDESTONE),
    /** TNT breaks a wider hole; saplings don't grow. */
    MESA(Mineral.CARNELITE),
    /** Bone meal spreads and crops grow in the dark; fuel lasts half as long. */
    KARST(Mineral.MOSSJADE),
    /** Water freezes and pistons pack ice; crops need a roof. */
    ICE(Mineral.RIMEGLASS),
    /** Brewing stands are fast and need no blaze powder; animals don't breed. */
    HIGHLANDS(Mineral.VIOLITE);

    /** How far from a colony's Outpost block its gift works, over the ground, as climate devices do. */
    public static final int REACH = 48;
    /** How many times as fast the job goes. */
    public static final int FASTER = 4;
    /** Game ticks until water poured in the open is ice, and until sand laid in the sun is glass. */
    public static final int FREEZES = 60, BAKES = 200;
    /** How much wider TNT's hole is, in blocks each way: about four times the blocks. And the most blocks that adds. */
    public static final int WIDER = 2, WIDER_MOST = 1500;
    /** The toughest block the wider hole takes: stone and deepslate, never obsidian. */
    public static final float WIDER_TOUGH = 6.5f;
    /** How far bone meal reaches round the plant it is used on, and how many corals it makes. */
    public static final int SPREADS = 2, CORALS = 4;
    /** Of the fuel burnt in damp air, how much is of use: one part in this many. */
    public static final int DAMP = 2;

    /** Part of lang keys and of the ids of the Test menu's guides. */
    public final String id = name().toLowerCase(java.util.Locale.ROOT);
    public final Mineral mineral;

    WorldGifts(Mineral mineral) {
        this.mineral = mineral;
    }

    public static WorldGifts of(Mineral mineral) {
        for (WorldGifts w : values()) if (w.mineral == mineral) return w;
        throw new IllegalArgumentException(mineral.id);
    }

    public static Optional<WorldGifts> of(PlanetRecipe recipe) {
        return PlanetMinerals.of(recipe).map(WorldGifts::of);
    }

    /** A story planet's, by the last part of its dimension's id. */
    public static Optional<WorldGifts> ofStory(String planet) {
        return PlanetMinerals.ofStory(planet).map(WorldGifts::of);
    }

    /** What it is good for and its hardship, as lines of {@link PlanetTraits}. */
    public List<String> lines() {
        return List.of("gift." + id, "hardship." + id);
    }

    /** Whether a colony here is near enough to a place for the gift to work there. */
    public static boolean near(int colonyX, int colonyZ, int x, int z) {
        long dx = colonyX - x, dz = colonyZ - z;
        return dx * dx + dz * dz <= (long) REACH * REACH;
    }

    /** How far a furnace's arrow or a brew is after the extra steps of one tick. Never the last step: the game takes that one itself. */
    public static int sooner(int done, int of) {
        return done <= 0 || done >= of ? done : Math.min(of - 1, done + FASTER - 1);
    }
}

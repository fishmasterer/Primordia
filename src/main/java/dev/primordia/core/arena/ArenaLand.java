package dev.primordia.core.arena;

import java.util.Arrays;
import java.util.function.BiConsumer;

/** The arenas there are: which apex each belongs to, and what lays its ground (docs/arenas.md). */
public enum ArenaLand {
    /** Vinefang Stalker: a road of boughs over the jungle floor. */ GROVE("jungle", GroveLand::lay),
    /** Frostmane Colossus: a frozen lake that breaks under both sides. */ LAKE("snowy", LakeLand::lay),
    /** Nightbellow: a hall in the dark with a chasm of warm wind. */ CAVE("caves", CaveLand::lay),
    /** Wreckback: a broken ship on a beach the tide covers. */ SHIP("coast", ShipLand::lay);

    /** The name of its apex's design in {@code data/primordia/apex}. */
    public final String design;
    final BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay;

    ArenaLand(String design, BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay) {
        this.design = design;
        this.lay = lay;
    }

    /** The arena of an apex, or null for one that still fights at its lair. */
    public static ArenaLand of(String design) {
        return Arrays.stream(values()).filter(l -> l.design.equals(design)).findFirst().orElse(null);
    }
}

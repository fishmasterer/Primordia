package dev.primordia.core.arena;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The arenas there are: which apex each belongs to, and what lays its ground (docs/arenas.md). */
public enum ArenaLand {
    /** Vinefang Stalker: a road of boughs over the jungle floor. */ GROVE("jungle", GroveLand::lay),
    /** Frostmane Colossus: a frozen lake that breaks under both sides. */ LAKE("snowy", LakeLand::lay),
    /** Nightbellow: a hall in the dark with a chasm of warm wind. */ CAVE("caves", CaveLand::lay),
    /** Wreckback: a broken ship on a beach the tide covers. */ SHIP("coast", ShipLand::lay),
    /** Redcrag Ravager: a red canyon where everything can be knocked down. */ MESA("badlands", MesaLand::lay),
    /** Dunesting Tyrant: stone floors in a sea of sand. */ TEMPLE("desert", TempleLand::lay),
    /** Rootcrown Hart: an old wood that fights on its side. */ WOOD("forest", WoodLand::lay),
    /** Goldenreap: wheat to hide in, for both. */ FIELD("plains", FieldLand::lay),
    /** Miremother: a drowned hollow under an old dam. */ HOLLOW("swamp", HollowLand::lay),
    /** Sunmane: dry grass round a waterhole. */ SAVANNA("savanna", SavannaLand::lay),
    /** Screeback: a mountainside that slides. */ SLOPE("hills", SlopeLand::lay),
    /** Tidecrown Elder: a city under the sea. */ CITY("reef", CityLand::lay);

    /** The name of its apex's design in {@code data/primordia/apex}. */
    public final String design;
    final BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay;

    ArenaLand(String design, BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay) {
        this.design = design;
        this.lay = lay;
    }

    /** The name of its biome, which gives it its light, its sky and the colour of its leaves. Its place name is the biome's. */
    public String biome() {
        return "arena_" + name().toLowerCase(Locale.ROOT);
    }

    /** The arena of an apex, or null for one that still fights at its lair. */
    public static ArenaLand of(String design) {
        return Arrays.stream(values()).filter(l -> l.design.equals(design)).findFirst().orElse(null);
    }
}

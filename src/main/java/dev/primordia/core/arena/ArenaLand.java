package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The arenas there are: which apex each belongs to, and what lays its ground (docs/arenas.md). */
public enum ArenaLand {
    /** Vinefang Stalker: a road of boughs over the jungle floor. */ GROVE("jungle", GroveLand::lay, Kind.LOG, Kind.SNAPJAW),
    /** Frostmane Colossus: a frozen lake that breaks under both sides. */ LAKE("snowy", LakeLand::lay, Kind.THIN_ICE, Kind.SHELF, Kind.PILLAR, Kind.HOT_POOL),
    /** Nightbellow: a hall in the dark with a chasm of warm wind. */ CAVE("caves", CaveLand::lay, Kind.TOOTH, Kind.CRYSTAL, Kind.WIND),
    /** Wreckback: a broken ship on a beach the tide covers. */ SHIP("coast", ShipLand::lay, Kind.TIDE, Kind.CANNON, Kind.BARREL, Kind.MAST),
    /** Redcrag Ravager: a red canyon where everything can be knocked down. */ MESA("badlands", MesaLand::lay, Kind.STACK, Kind.BOULDER, Kind.CART),
    /** Dunesting Tyrant: stone floors in a sea of sand. */ TEMPLE("desert", TempleLand::lay, Kind.STONE_FLOOR, Kind.GONG, Kind.QUICKSAND),
    /** Rootcrown Hart: an old wood that fights on its side. */ WOOD("forest", WoodLand::lay, Kind.ROOT_WALL, Kind.HIVE, Kind.MUSHROOM, Kind.HEART_ROOT),
    /** Goldenreap: wheat to hide in, for both. */ FIELD("plains", FieldLand::lay, Kind.WHEAT, Kind.SCARECROW, Kind.WINDMILL, Kind.BALE),
    /** Miremother: a drowned hollow under an old dam. */ HOLLOW("swamp", HollowLand::lay, Kind.LILY_PAD, Kind.GAS, Kind.DAM),
    /** Sunmane: dry grass round a waterhole. */ SAVANNA("savanna", SavannaLand::lay, Kind.DRY_GRASS, Kind.WATERHOLE, Kind.SHADE),
    /** Screeback: a mountainside that slides. */ SLOPE("hills", SlopeLand::lay, Kind.FIN, Kind.SCREE, Kind.PEN, Kind.BRIDGE),
    /** Tidecrown Elder: a city under the sea. */ CITY("reef", CityLand::lay, Kind.CURRENT, Kind.AIR, Kind.CLAM, Kind.COLUMN);

    /** The name of its apex's design in {@code data/primordia/apex}. */
    public final String design;
    /** What is in it to use, one of each: known without laying the ground. */
    public final List<Kind> kinds;
    final BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay;

    ArenaLand(String design, BiConsumer<ArenaCanvas, ArenaPlan.Layout> lay, Kind... kinds) {
        this.design = design;
        this.kinds = List.of(kinds);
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

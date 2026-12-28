package dev.primordia.core.arena;

import dev.primordia.core.dwell.Dwelling;

import java.util.Locale;
import java.util.function.BiConsumer;

/** The colosseums there are, one for each kind of land a city stands in (docs/championships.md). */
public enum ColosseumLand {
    /** The Court of Sails: two tiers of sandstone under striped sails, with stone beasts over the gates. */ DESERT(SailCourt::lay),
    /** The Rib Hall: timber stands and longhouses in a bowl of ice, under the ribs of a dead giant. */ SNOW(RibHall::lay),
    /** The Root Ring: an old stone ring that great trees have grown round, with galleries between them. */ JUNGLE(RootRing::lay),
    /** The Tilt Yard: painted timber stands with round towers and pennants, among tents on a green. */ PLAINS(TiltYard::lay),
    /** The Tusk Ring: a bowl of red earth with mud towers on its rim, and great tusks curving in over the sand. */ SAVANNA(TuskRing::lay),
    /** The Stilt Ring: an island of mud in black water, watched from stands on piles and by two stone toads. */ SWAMP(StiltRing::lay),
    /** The Standing Stones: terraces of turf in a hollow of the fir woods, inside a ring of giant stones. */ TAIGA(StoneRing::lay),
    /** The Shell Court: a court of prismarine on the sea floor, with giant shells standing open round it. */ SEA(ShellCourt::lay),
    /** The Geode: stands of deepslate inside a hollow stone, under teeth of amethyst. */ CAVES(GeodeHall::lay);

    final BiConsumer<ArenaCanvas, ColosseumBowl> lay;

    ColosseumLand(BiConsumer<ArenaCanvas, ColosseumBowl> lay) {
        this.lay = lay;
    }

    /** The one of a city whose people live there, in this group of biomes. */
    public static ColosseumLand of(Dwelling home, String group) {
        return switch (home) {
            case WATER -> SEA;
            case UNDERGROUND -> CAVES;
            default -> of(group);
        };
    }

    /** The one of a city on land whose biome is in this group of the camps' ({@link dev.primordia.core.tribe.CampPlan#biome}). */
    public static ColosseumLand of(String group) {
        return switch (group) {
            case "desert" -> DESERT;
            case "snow" -> SNOW;
            case "jungle" -> JUNGLE;
            case "savanna" -> SAVANNA;
            case "swamp" -> SWAMP;
            case "taiga" -> TAIGA;
            default -> PLAINS;
        };
    }

    /** The game's biome whose sky and leaves it has. */
    public String biome() {
        return switch (this) {
            case SNOW -> "snowy_plains";
            case SEA -> "warm_ocean";
            case CAVES -> "lush_caves";
            default -> id();
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}

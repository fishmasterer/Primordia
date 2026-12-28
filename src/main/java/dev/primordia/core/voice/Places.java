package dev.primordia.core.voice;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * What a place sounds like. A {@link Bed} is a long loop heard all round you (wind, insects, water); a {@link Life} is one
 * short sound from something unseen, far off, now and then. Where you stand picks the beds and how loud each is; the bed picks
 * which lives can be heard over it.
 *
 * <p>All of it is Primordia's own (tools/sounds/places.py). No Minecraft imports: the client looks at the world, fills in a
 * {@link Spot} and plays what comes back.
 */
public final class Places {
    private Places() {}

    /** The kind of land a biome is, as far as its sound goes. NONE is left silent. */
    public enum Land { NONE, MEADOW, FOREST, JUNGLE, SWAMP, DESERT, SNOW, HEIGHTS, COAST, SEA, THIN, EMBER, SPORES }

    public enum Life {
        DAY_PIPER, DAY_CHATTER, NIGHT_HOOT, NIGHT_CRY, JUNGLE_WHOOP, SWAMP_BOOM, DESERT_SKITTER, ICE_CRACK, GUST, CAVE_DRIP, CAVE_FALL, CAVE_GROAN,
        SEA_MOAN, SEA_CLICKS, EMBER_BURST, SPORE_BELL;

        /** Its sound event, without the namespace. */
        public String sound() { return "ambient.life." + name().toLowerCase(Locale.ROOT); }

        /** Made by something alive, so rain keeps it quiet. */
        public boolean animal() {
            return switch (this) {
                case ICE_CRACK, GUST, CAVE_DRIP, CAVE_FALL, CAVE_GROAN, EMBER_BURST, SPORE_BELL -> false;
                default -> true;
            };
        }
    }

    public enum Bed {
        MEADOW_DAY(Life.DAY_PIPER, Life.DAY_CHATTER, Life.GUST),
        MEADOW_NIGHT(Life.NIGHT_HOOT, Life.NIGHT_CRY),
        FOREST_DAY(Life.DAY_CHATTER, Life.DAY_PIPER, Life.GUST),
        FOREST_NIGHT(Life.NIGHT_HOOT, Life.NIGHT_CRY, Life.GUST),
        JUNGLE(Life.JUNGLE_WHOOP, Life.DAY_CHATTER),
        SWAMP(Life.SWAMP_BOOM, Life.NIGHT_HOOT),
        DESERT(Life.GUST, Life.DESERT_SKITTER),
        SNOW(Life.GUST, Life.ICE_CRACK),
        HEIGHTS(Life.GUST),
        COAST(Life.DAY_PIPER),
        CAVE(Life.CAVE_DRIP, Life.CAVE_FALL),
        DEEP_CAVE(Life.CAVE_GROAN, Life.CAVE_FALL, Life.CAVE_DRIP),
        UNDERSEA(Life.SEA_MOAN, Life.SEA_CLICKS),
        TOWN,
        THIN(Life.GUST),
        EMBER(Life.EMBER_BURST),
        SPORES(Life.SPORE_BELL);

        private final List<Life> lives;

        Bed(Life... lives) { this.lives = List.of(lives); }

        public List<Life> lives() { return lives; }

        /** Its sound event, without the namespace. */
        public String sound() { return "ambient.bed." + name().toLowerCase(Locale.ROOT); }

        /** Mostly insects and other small voices, which rain keeps quiet. */
        public boolean insects() {
            return switch (this) {
                case MEADOW_DAY, MEADOW_NIGHT, FOREST_DAY, FOREST_NIGHT, JUNGLE, SWAMP -> true;
                default -> false;
            };
        }
    }

    /**
     * Where someone's ears are.
     *
     * @param sky     how much open sky reaches them, 0 to 1
     * @param depth   blocks of ground above them, measured against the land round about; 0 or less is above ground
     * @param y       their height in the world
     * @param settled creatures and villagers of a camp, town or city close by
     */
    public record Spot(Land land, boolean night, double sky, double depth, double y, boolean underwater, boolean raining, int settled) {}

    /** Ground this thick with no sky at all is a cave; below this height a cave is a deep one. */
    public static final double CAVE_DEPTH = 6, DEEP_Y = 0;
    /** Above this height open land sounds like a mountain top. */
    public static final double HIGH_Y = 150;
    /** A town begins to be heard at this many people, and is at its loudest at the second number. */
    public static final int TOWN_FROM = 6, TOWN_FULL = 24;
    /** How loud the outdoors is with no sky overhead but not in a cave: heard through walls. */
    public static final double INDOORS = 0.25;
    /** How loud a bed is at its loudest. Background sound should only just be noticed. */
    public static final double LOUD = 0.3;
    /** A bed is heard for a spell of this many ticks, then rests for much longer, so its loop is never heard often enough to know. */
    public static final int SPELL_MIN = 500, SPELL_MAX = 900, REST_MIN = 1800, REST_MAX = 4800;
    /** Ticks between one far-off life and the next. */
    public static final int LIFE_MIN = 1000, LIFE_MAX = 3000;
    /** How far off a life is heard from, in blocks. */
    public static final double LIFE_NEAR = 16, LIFE_FAR = 30;

    /** The land of one of Primordia's own biomes, by its path. Biomes that aren't worlds you walk on (a ship's rooms, the Deep) are NONE. */
    public static Land ownLand(String biome) {
        String b = biome.startsWith("rolled_") ? biome.substring(7).replaceAll("_\\d+$", "") : biome;
        return switch (b) {
            case "home" -> Land.MEADOW;
            case "barren", "lithic", "cratered_moon" -> Land.THIN;
            case "mycel" -> Land.SPORES;
            case "scoria", "kiln_forge" -> Land.EMBER;
            case "mammoth" -> Land.SNOW;
            case "aerial", "verdance_heights" -> Land.HEIGHTS;
            case "abyssal", "selke_sea", "selke_deeps", "selke_reef", "brumal_sea" -> Land.SEA;
            case "selke_isles" -> Land.COAST;
            case "verdance_bog" -> Land.SWAMP;
            // The apexes' arenas (docs/arenas.md). The cave is told by its roof, as any cave is.
            case "arena_grove" -> Land.JUNGLE;
            case "arena_lake" -> Land.SNOW;
            case "arena_ship" -> Land.COAST;
            case "arena_mesa", "arena_temple" -> Land.DESERT;
            case "arena_wood" -> Land.FOREST;
            case "arena_field", "arena_savanna" -> Land.MEADOW;
            case "arena_hollow" -> Land.SWAMP;
            case "arena_slope" -> Land.HEIGHTS;
            case "arena_city" -> Land.SEA;
            case "arena_cave" -> Land.THIN;
            default -> {
                if (b.startsWith("hush_")) yield Land.THIN;
                if (b.startsWith("scald_")) yield Land.EMBER;
                if (b.startsWith("brumal_")) yield Land.SNOW;
                if (b.startsWith("fallow_")) yield Land.DESERT;
                if (b.startsWith("loft_")) yield Land.HEIGHTS;
                if (b.startsWith("verdance_")) yield Land.JUNGLE;
                yield Land.NONE;
            }
        };
    }

    /** The beds to hear at a spot, each with its loudness from 0 to 1. Beds that aren't listed fade out. */
    public static Map<Bed, Float> beds(Spot s) {
        Map<Bed, Float> out = new EnumMap<>(Bed.class);
        if (s.land() == Land.NONE) return out;
        boolean sea = s.land() == Land.SEA || s.land() == Land.COAST;
        if (s.underwater()) {
            // The game has its own sound for being under water; the sea adds its life, and a pond only dulls the land.
            if (sea) out.put(Bed.UNDERSEA, (float) (LOUD * 0.8));
            else if (!cave(s)) out.put(open(s), (float) (LOUD * 0.15));
            return out;
        }
        if (cave(s)) {
            out.put(s.y() < DEEP_Y ? Bed.DEEP_CAVE : Bed.CAVE, (float) LOUD);
            return out;
        }
        double through = INDOORS + (1 - INDOORS) * clamp(s.sky());
        double town = clamp((s.settled() - TOWN_FROM + 1) / (double) (TOWN_FULL - TOWN_FROM + 1)) * (s.night() ? 0.35 : 1);
        Bed open = open(s);
        double land = LOUD * through * (1 - 0.5 * town) * (s.raining() && open.insects() ? 0.4 : 1);
        out.put(open, (float) land);
        if (town > 0) out.put(Bed.TOWN, (float) (LOUD * through * town));
        return out;
    }

    /** The next life to hear out of those that fit: never the one before it, so silence rather than the same sound twice running. */
    public static Optional<Life> next(List<Life> fit, Life before, RandomGenerator r) {
        List<Life> others = fit.stream().filter(l -> l != before).distinct().toList();
        return others.isEmpty() ? Optional.empty() : Optional.of(others.get(r.nextInt(others.size())));
    }

    /** Whether a life may be heard at a spot over this bed. */
    public static boolean lively(Spot s, Bed bed, Life life) {
        if (s.raining() && life.animal() && bed != Bed.UNDERSEA) return false;
        return s.underwater() == (bed == Bed.UNDERSEA) && (bed == Bed.UNDERSEA || cave(s) || s.sky() >= 0.3);
    }

    private static boolean cave(Spot s) {
        return s.sky() <= 0 && s.depth() >= CAVE_DEPTH;
    }

    private static Bed open(Spot s) {
        boolean high = s.y() >= HIGH_Y;
        return switch (s.land()) {
            case MEADOW, NONE -> high ? Bed.HEIGHTS : s.night() ? Bed.MEADOW_NIGHT : Bed.MEADOW_DAY;
            case FOREST -> high ? Bed.HEIGHTS : s.night() ? Bed.FOREST_NIGHT : Bed.FOREST_DAY;
            case JUNGLE -> Bed.JUNGLE;
            case SWAMP -> Bed.SWAMP;
            case DESERT -> Bed.DESERT;
            case SNOW -> Bed.SNOW;
            case HEIGHTS -> Bed.HEIGHTS;
            case COAST, SEA -> Bed.COAST;
            case THIN -> Bed.THIN;
            case EMBER -> Bed.EMBER;
            case SPORES -> Bed.SPORES;
        };
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}

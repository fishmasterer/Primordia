package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.tribe.CampPlan;

import java.util.List;
import java.util.Locale;

/**
 * A city's materials (city-design/DESIGN.md sections 3 and 5, after {@code src/parts.py}'s {@code kit}): the look's
 * stone, plaster, roof and lamp, the biome's wood, and the rival's one highlight colour. Buildings are written once
 * with palette keys and placed through a kit, so six looks times seven biomes times eight colours need no more
 * blueprints than one. Blocks are plain ids without the {@code minecraft:} prefix, with optional states.
 */
public record CityKit(Look look, String hi, String wood, Mix ground, Mix wall, String roof, String roofFull, String chimney,
                      boolean jetty, boolean timber, RoofShape roofShape, Mix pave, String kerb, Pattern square, Mix stone,
                      String cap, String towerRoof, Mix wallStone, int wallHeight, String leaf, String log, Lamp lamp,
                      List<String> flowers, String trim, Land land, boolean townStone) {

    /** A kit whose towns have the wall their look and land give them: a palisade for most. */
    CityKit(Look look, String hi, String wood, Mix ground, Mix wall, String roof, String roofFull, String chimney, boolean jetty, boolean timber,
            RoofShape roofShape, Mix pave, String kerb, Pattern square, Mix stone, String cap, String towerRoof, Mix wallStone, int wallHeight,
            String leaf, String log, Lamp lamp, List<String> flowers, String trim, Land land) {
        this(look, hi, wood, ground, wall, roof, roofFull, chimney, jetty, timber, roofShape, pave, kerb, square, stone, cap, towerRoof, wallStone,
                wallHeight, leaf, log, lamp, flowers, trim, land, false);
    }

    /** A kit on no land in particular: the look's own materials. */
    CityKit(Look look, String hi, String wood, Mix ground, Mix wall, String roof, String roofFull, String chimney, boolean jetty, boolean timber,
            RoofShape roofShape, Mix pave, String kerb, Pattern square, Mix stone, String cap, String towerRoof, Mix wallStone, int wallHeight,
            String leaf, String log, Lamp lamp, List<String> flowers, String trim) {
        this(look, hi, wood, ground, wall, roof, roofFull, chimney, jetty, timber, roofShape, pave, kerb, square, stone, cap, towerRoof, wallStone,
                wallHeight, leaf, log, lamp, flowers, trim, null);
    }

    /** The six looks: one per rival trait, and the player's own timber market town. */
    public enum Look {
        MERCHANT("Merchant", "dark_oak", "yellow"), DEVOUT("Devout", "birch", "light_blue"), MARTIAL("Martial", "spruce", "red"),
        BUILDER("Builder", "oak", "orange"), HERMIT("Hermit", "dark_oak", "lime"), HEARTH("Hearth", "oak", "orange");

        public final String displayName, defaultWood, defaultColour;

        Look(String displayName, String defaultWood, String defaultColour) {
            this.displayName = displayName;
            this.defaultWood = defaultWood;
            this.defaultColour = defaultColour;
        }

        public static Look of(RivalTrait t) {
            return switch (t) {
                case MERCHANT -> MERCHANT;
                case DEVOUT -> DEVOUT;
                case MARTIAL -> MARTIAL;
                case BUILDER -> BUILDER;
                case HERMIT -> HERMIT;
            };
        }
    }

    /** FLAT is a deck behind a parapet; STEEP goes two up for one across on a small roof, and is white at the top of any ({@link LandShapes}). */
    public enum RoofShape { GABLE, HIP, FLAT, STEEP }

    /** The street lamp: Merchant lanterns on wooden arms, Devout sea lanterns on pillars, Martial braziers, Builder copper bulbs, Hermit soul lanterns, yours lanterns on fence posts. */
    public enum Lamp { ARM, PILLAR, BRAZIER, BULB, SOUL, POST }

    /** A block picked by position from weighted choices, so walls and ground look hand-made but stay fixed. */
    public interface Mix {
        String at(int x, int y, int z);
    }

    /** A paving pattern for the square. */
    public interface Pattern {
        String at(int x, int y, int z);
    }

    static Mix mix(Object... pairs) {
        int tot = 0;
        for (int i = 1; i < pairs.length; i += 2) tot += (Integer) pairs[i];
        final int total = tot;
        return (x, y, z) -> {
            double r = CampPlan.h(x, y, z, 0) * total;
            for (int i = 0; i < pairs.length; i += 2) {
                r -= (Integer) pairs[i + 1];
                if (r < 0) return (String) pairs[i];
            }
            return (String) pairs[pairs.length - 2];
        };
    }

    static Mix one(String b) {
        return (x, y, z) -> b;
    }

    static final Mix MARTIAL_DARK = mix("deepslate_bricks", 6, "cobbled_deepslate", 3, "cracked_deepslate_bricks", 1, "deepslate_tiles", 1);
    private static final Mix MARTIAL_GREY = mix("stone_bricks", 6, "andesite", 2, "cracked_stone_bricks", 1, "cobblestone", 1);
    /** Martial masonry: a deepslate footing 4 courses high, a polished band every fifth course, grey stone brick above. */
    static final Mix MARTIAL_STONE = (x, y, z) -> y <= 4 ? MARTIAL_DARK.at(x, y, z) : y % 5 == 0 ? "polished_deepslate" : MARTIAL_GREY.at(x, y, z);

    /** The wood a biome gives a city (spec section 3). Plains, and anything unknown, keeps the look's own wood. */
    public static String biomeWood(String biomeId, Look look) {
        return landWood(CampPlan.biome(biomeId).name(), look);
    }

    /** The wood of a land, by the name the camps' biome groups have ({@link CampPlan#biome}). */
    static String landWood(String land, Look look) {
        return switch (land) {
            case "taiga", "snow" -> "spruce";
            case "savanna" -> "acacia";
            case "jungle" -> "jungle";
            case "swamp" -> "mangrove";
            case "desert" -> "birch";
            default -> look.defaultWood;
        };
    }

    /** The eight highlight colours that stay apart on screen, as RGB, in the order of {@code CampPlan.COLOURS}. */
    public static final List<Integer> HIGHLIGHTS = List.of(0xf9d02a, 0x169c9c, 0xb02e26, 0x8932b8, 0xf9801d, 0x80c71f, 0xc74ebd, 0x3ab3da);

    /** The highlight colour nearest a species' paint (an RGB int). */
    public static String nearestColour(int rgb) {
        int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < HIGHLIGHTS.size(); i++) {
            int ref = HIGHLIGHTS.get(i), dr = r - (ref >> 16), dg = g - ((ref >> 8) & 0xff), db = b - (ref & 0xff);
            long d = (long) dr * dr + (long) dg * dg + (long) db * db;
            if (d < bestD) { bestD = d; best = i; }
        }
        return CampPlan.COLOURS.get(best);
    }

    /** A look's kit in a wood and a colour (either null for the look's own). */
    public static CityKit of(Look look, String wood, String hi) {
        String w = wood == null ? look.defaultWood : wood.toLowerCase(Locale.ROOT);
        String c = hi == null ? look.defaultColour : hi;
        return switch (look) {
            case MERCHANT -> new CityKit(look, c, w, mix("stone_bricks", 5, "andesite", 2, "cobblestone", 2, "cracked_stone_bricks", 1),
                    mix("mushroom_stem", 9, "calcite", 1), "brick", "bricks", "bricks", true, true, RoofShape.GABLE,
                    mix("stone_bricks", 4, "andesite", 2, "cobblestone", 3, "gravel", 1), "bricks",
                    (x, y, z) -> x % 5 == 0 || z % 5 == 0 ? "stone_bricks" : "bricks",
                    mix("bricks", 6, "granite", 1, "stone_bricks", 2, "cobblestone", 1), "stone_brick", "brick",
                    mix("stone_bricks", 6, "andesite", 2, "cobblestone", 2, "mossy_stone_bricks", 1), 5, "oak_leaves", "oak_log", Lamp.ARM,
                    List.of("poppy", "dandelion", "orange_tulip"), "stone_brick");
            case DEVOUT -> new CityKit(look, c, w, mix("smooth_sandstone", 5, "cut_sandstone", 2, "sandstone", 2),
                    mix("calcite", 6, "polished_diorite", 2, "quartz_bricks", 2, "diorite", 1), "dark_prismarine", "dark_prismarine", "diorite",
                    false, false, RoofShape.HIP, mix("smooth_sandstone", 5, "sandstone", 2, "calcite", 1, "diorite", 1), "polished_diorite",
                    (x, y, z) -> Math.floorMod(x + z, 2) == 0 ? "calcite" : "smooth_sandstone",
                    mix("calcite", 5, "polished_diorite", 3, "quartz_bricks", 2, "diorite", 1), "quartz", "dark_prismarine",
                    mix("calcite", 5, "polished_diorite", 3, "quartz_bricks", 2, "diorite", 1), 6, "flowering_azalea_leaves", "birch_log",
                    Lamp.PILLAR, List.of("cornflower", "white_tulip", "lily_of_the_valley", "allium"), "quartz");
            case MARTIAL -> new CityKit(look, c, w, mix("stone_bricks", 4, "cobblestone", 4, "andesite", 2, "mossy_cobblestone", 1),
                    one(w + "_planks"), "deepslate_tile", "deepslate_tiles", "cobbled_deepslate", false, true, RoofShape.GABLE,
                    mix("cobbled_deepslate", 4, "cobblestone", 3, "gravel", 2, "andesite", 1), "polished_deepslate",
                    (x, y, z) -> mix("gravel", 5, "coarse_dirt", 3, "cobblestone", 1).at(x, y, z),
                    MARTIAL_STONE, "deepslate_brick", null, MARTIAL_STONE, 8, "spruce_leaves", "spruce_log", Lamp.BRAZIER,
                    List.of("fern", "short_grass"), "deepslate_brick");
            case BUILDER -> new CityKit(look, c, w, mix("tuff_bricks", 6, "polished_tuff", 2, "chiseled_tuff_bricks", 1),
                    mix("smooth_stone", 5, "polished_andesite", 3, "stone", 1), "cut_copper", "cut_copper", "tuff_bricks", false, false,
                    RoofShape.HIP, mix("polished_andesite", 4, "stone_bricks", 3, "smooth_stone", 2), "polished_tuff",
                    (x, y, z) -> x % 4 == 0 || z % 4 == 0 ? "polished_tuff" : "smooth_stone",
                    mix("tuff_bricks", 6, "polished_tuff", 3, "chiseled_tuff_bricks", 1), "tuff_brick", "cut_copper",
                    mix("tuff_bricks", 6, "polished_tuff", 3, "chiseled_tuff_bricks", 1), 7, "oak_leaves", "oak_log", Lamp.BULB,
                    List.of("orange_tulip", "oxeye_daisy"), "polished_tuff");
            case HERMIT -> new CityKit(look, c, w, mix("mossy_cobblestone", 5, "cobblestone", 3, "moss_block", 1, "mossy_stone_bricks", 1),
                    one(w + "_planks"), "mossy_stone_brick", "mossy_stone_bricks", "mossy_cobblestone", false, true, RoofShape.GABLE,
                    mix("dirt_path", 4, "coarse_dirt", 3, "moss_block", 2, "grass_block", 2), "moss_block", (x, y, z) -> "grass_block",
                    mix("mossy_cobblestone", 5, "cobblestone", 3, "mossy_stone_bricks", 2), "mossy_cobblestone", "mossy_stone_brick",
                    mix("mossy_cobblestone", 5, "cobblestone", 3, "mossy_stone_bricks", 2), 3, "dark_oak_leaves", "dark_oak_log", Lamp.SOUL,
                    List.of("fern", "blue_orchid", "short_grass", "red_mushroom"), "mossy_cobblestone");
            case HEARTH -> new CityKit(look, c, w, mix("cobblestone", 6, "mossy_cobblestone", 1, "stone", 1, "andesite", 1),
                    one(w + "_planks"), "spruce", "spruce_planks", "cobblestone", false, true, RoofShape.GABLE,
                    mix("dirt_path", 6, "coarse_dirt", 2, "gravel", 1), "dirt_path", (x, y, z) -> "grass_block",
                    mix("cobblestone", 6, "mossy_cobblestone", 1, "stone_bricks", 2), "cobblestone", "spruce",
                    mix("cobblestone", 6, "mossy_cobblestone", 1, "stone_bricks", 2), 5, "oak_leaves", "oak_log", Lamp.POST,
                    List.of("poppy", "dandelion", "oxeye_daisy", "cornflower"), "cobblestone");
        };
    }

    /** This kit on a land: the land's walls, roofs, paving, masonry and plants, in the look's colour, with its lamps, jetties and wall height. */
    public CityKit on(Land l) {
        if (l == null) return this;
        Mix masonry = look != Look.MARTIAL ? l.stone()
                : (x, y, z) -> y <= 4 ? l.footing().at(x, y, z) : y % 5 == 0 ? l.band() : l.stone().at(x, y, z);
        return new CityKit(look, hi, wood, l.foot(), l.body(), l.roof(), l.roofFull(), l.chimney() == null ? chimney : l.chimney(),
                jetty && l.shape() != RoofShape.FLAT, timber && l.timber(), l.shape(), l.pave(), l.kerb() == null ? kerb : l.kerb(),
                l.square() ? (x, y, z) -> l.pave().at(x, y, z) : square, masonry, l.cap() == null ? cap : l.cap(),
                towerRoof == null || !l.towers() ? null : l.roof(), l.wall() == null ? masonry : l.wall(), wallHeight, l.leaf(), l.log(), lamp, l.flowers(),
                l.trim() == null ? trim : l.trim(), l);
    }

    /** This kit with other walls and tiles on its houses. */
    CityKit withCoat(Mix walls, String tiles, String tilesFull) {
        return new CityKit(look, hi, wood, ground, walls, tiles, tilesFull, chimney, jetty, timber, roofShape, pave, kerb, square, stone, cap, towerRoof, wallStone,
                wallHeight, leaf, log, lamp, flowers, trim, land, townStone);
    }

    /** This kit with a city wall at least {@code height} high, and of stone round a town too if {@code stone}. */
    CityKit withWall(int height, boolean stone) {
        return new CityKit(look, hi, wood, ground, wall, roof, roofFull, chimney, jetty, timber, roofShape, pave, kerb, square, this.stone, cap, towerRoof, wallStone,
                Math.max(wallHeight, height), leaf, log, lamp, flowers, trim, land, stone || townStone);
    }

    // ---- derived blocks (parts.py's K.update) ---------------------------------------------------------------------

    /** Frame posts: the wood's log (birch is stripped, so its white bark doesn't read as stone). */
    public String post() {
        return wood.equals("birch") ? "stripped_birch_log" : wood.equals("bamboo") ? "bamboo_block" : wood + "_log";
    }

    public String floor() {
        return wood.equals("spruce") ? "oak_planks" : "spruce_planks";
    }

    public String planks() {
        return wood + "_planks";
    }

    public String fence() {
        return wood + "_fence";
    }

    public String door() {
        return wood + "_door";
    }

    /** A roof stair facing {@code facing} (north, south, east, west). */
    public String roofStair(String facing, boolean top) {
        return roof + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + open() + "]";
    }

    public String roofSlab() {
        return roofSlab(false);
    }

    public String roofSlab(boolean top) {
        return roof + "_slab[type=" + (top ? "top" : "bottom") + open() + "]";
    }

    /** What tells a roof {@link LandShapes#cover} goes over from the steps, walks and seats made of the same stairs and slabs. */
    static final String OPEN = ",waterlogged=false";

    private String open() {
        return land != null && land.covered() ? OPEN : "";
    }

    /** A pot with the look's i-th flower (grass has no pot, so it takes a fern). */
    public String potted(int i) {
        String f = flowers.get(Math.floorMod(i, flowers.size()));
        return "potted_" + (f.equals("short_grass") ? "fern" : f);
    }

    public String wool() {
        return hi + "_wool";
    }

    public String carpet() {
        return hi + "_carpet";
    }

    public String banner() {
        return hi + "_banner";
    }

    /**
     * A street surface for a city's size (spec section 11): dirt path with grass in a village, a gravel mix in a town,
     * the look's own paving in a city.
     */
    public Mix street(CitySize size) {
        if (land != null) return pave;
        return switch (size) {
            case VILLAGE -> mix("dirt_path", 6, "grass_block", 2, "coarse_dirt", 1);
            case TOWN -> mix("gravel", 4, "cobblestone", 3, "dirt_path", 3);
            case CITY, GREAT_CITY, CAPITAL, CASTLE -> pave;
        };
    }

    /** What your own town's square is paved with. Two looks leave a rival's square in grass; a town's is always paved. */
    public String townSquare(int x, int z) {
        if (land != null && land.square()) return square.at(x, 0, z);
        return switch (look) {
            case HEARTH -> x % 5 == 0 || z % 5 == 0 ? "stone_bricks" : TOWN_COBBLE.at(x, 0, z);
            case HERMIT -> TOWN_MOSS.at(x, 0, z);
            default -> square.at(x, 0, z);
        };
    }

    private static final Mix TOWN_COBBLE = mix("cobblestone", 6, "andesite", 3, "mossy_cobblestone", 1);
    private static final Mix TOWN_MOSS = mix("mossy_cobblestone", 5, "cobblestone", 2, "mossy_stone_bricks", 3);

    /** The kerb of your own town's avenues: never a block the street itself is laid over. */
    public String townKerb() {
        if (land != null && land.kerb() != null) return land.kerb();
        return switch (look) {
            case HEARTH -> "cobblestone";
            case HERMIT -> "mossy_cobblestone";
            default -> kerb;
        };
    }

    /** The caps and corbels a wall is trimmed with: the land's where it has its own, else {@code usual}. */
    String cap(String usual) {
        return land != null && land.cap() != null ? land.cap() : usual;
    }

    /** The open ground where something of the town's stood: the land's, else grass. */
    public String earth(int x, int z) {
        return land != null ? land.earth().at(x, 0, z) : "grass_block";
    }

    /** What a dome is made of: the city's colour where the land builds domes, else {@code usual}. */
    String dome(String usual) {
        return roofShape == RoofShape.FLAT ? hi + "_concrete" : usual;
    }

    /** The street lamp, bottom to top, 2 to 5 blocks (spec "Street rules"). */
    public List<String> lampColumn() {
        return switch (lamp) {
            case ARM -> List.of(fence(), fence(), fence(), "lantern");
            case PILLAR -> List.of("polished_diorite", "diorite_wall", "diorite_wall", "sea_lantern", hi + "_candle[lit=true]");
            case BRAZIER -> List.of("cobbled_deepslate", "cobbled_deepslate_wall", "iron_bars", "campfire");
            case BULB -> List.of("polished_tuff", "tuff_wall", "tuff_wall", "copper_bulb[lit=true]");
            case SOUL -> List.of(fence(), "soul_lantern");
            case POST -> List.of(fence(), fence(), fence(), "lantern");
        };
    }
}

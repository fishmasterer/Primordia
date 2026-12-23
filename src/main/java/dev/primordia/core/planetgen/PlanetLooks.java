package dev.primordia.core.planetgen;

import dev.primordia.core.planetgen.Draft.Palette;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Band;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Region;
import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Zone;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static dev.primordia.core.terrain.LandForm.Kind.*;

/**
 * The looks a rolled planet can have: eight kinds of world, four looks to a kind. A look is a recipe with a range for
 * every number, its own colours, its own rocks and plants, and a landmark. Two planets with the same look are close
 * relations; planets with different looks should never be mistaken for each other, so a new idea is a new look and not
 * a wider range.
 */
final class PlanetLooks {
    private PlanetLooks() {}

    record Look(String kind, String name, Set<Climate> climates, boolean air, List<Palette> palettes, List<int[]> skies, Consumer<Draft> write) {}

    /** The kind of the rare looks. */
    static final String ANOMALY = "Anomaly";

    static final List<Look> ALL = new ArrayList<>();

    private static final int[] SPACE = {0x000000, 0x101018}, SPACE_BLUE = {0x04060E, 0x141C2C}, SPACE_RED = {0x0A0404, 0x24140F};
    private static final int[] DUST = {0xA89868, 0xC8B078}, RUST = {0x987058, 0xB07850}, MAUVE = {0x7A6A8A, 0xA898B0}, SLATE = {0x26344A, 0x5A6472};
    private static final int[] ASH = {0x2A2622, 0x4A423A}, EMBER = {0x3A1608, 0x5A2A10}, SULPHUR = {0x5A5420, 0x8A8038};
    private static final int[] COLD = {0xA8C8E8, 0xDDE9F0}, POLAR = {0x203050, 0x506C90}, AURORA = {0x183C40, 0x4C8C84};
    private static final int[] STORM = {0x3A4A5C, 0x55687A}, TEAL = {0x2A5A6A, 0x5A8A90}, BLUE = {0x78A7FF, 0xC0D8FF}, LILAC = {0x9A80C8, 0xC8B0D8};
    private static final int[] MINT = {0x6AB0A0, 0xA8D0C0}, PEACH = {0xE0A080, 0xF0CCB0}, DUSK = {0x34284C, 0x6C5078}, GREEN = {0x5C8A50, 0x9CB880};

    private static final int[] TURQUOISE = {0x2AA8A8, 0x98E4D8}, MAGENTA = {0xA84490, 0xF0A8CC}, GOLDEN = {0xE09A38, 0xFADC90}, LIME = {0x86BC44, 0xD4EC98}, ROYAL = {0x3454C8, 0x98B0F0}, VOID = {0x0C0820, 0x2C1C50};

    private static Palette palette(String name, String top, String under, String dark, String light, Object... bands) {
        List<Band> b = new ArrayList<>();
        for (int i = 0; i < bands.length; i += 2) b.add(new Band(Draft.id((String) bands[i]), (Integer) bands[i + 1]));
        return new Palette(name, top, under, dark, light, b);
    }

    private static final Palette GREY = palette("grey", "tuff", "andesite", "smooth_basalt", "calcite", "tuff", 5, "andesite", 3, "stone", 4, "polished_andesite", 1);
    private static final Palette PALE = palette("pale", "calcite", "diorite", "tuff", "smooth_quartz", "calcite", 4, "diorite", 3, "tuff", 1, "smooth_quartz", 2);
    private static final Palette BONE = palette("bone", "bone_block", "calcite", "dripstone_block", "smooth_quartz", "dripstone_block", 3, "calcite", 4, "bone_block", 2);
    private static final Palette DARK = palette("dark", "smooth_basalt", "basalt", "blackstone", "tuff", "smooth_basalt", 5, "deepslate", 3, "blackstone", 2, "tuff", 1);
    private static final Palette SOOT = palette("soot", "blackstone", "basalt", "obsidian", "gravel", "blackstone", 4, "basalt", 4, "cobbled_deepslate", 2);
    private static final Palette RUSTY = palette("rust", "red_sandstone", "terracotta", "brown_terracotta", "white_terracotta", "terracotta", 5, "red_terracotta", 2, "orange_terracotta", 3, "brown_terracotta", 2, "white_terracotta", 1);
    private static final Palette OCHRE = palette("ochre", "packed_mud", "terracotta", "brown_terracotta", "yellow_terracotta", "terracotta", 4, "yellow_terracotta", 2, "brown_terracotta", 3, "smooth_sandstone", 2, "orange_terracotta", 3);
    private static final Palette PLUM = palette("plum", "purple_terracotta", "terracotta", "blue_terracotta", "pink_terracotta", "purple_terracotta", 4, "magenta_terracotta", 2, "pink_terracotta", 1, "blue_terracotta", 3, "light_gray_terracotta", 1);
    private static final Palette OLIVE = palette("olive", "green_terracotta", "brown_terracotta", "gray_terracotta", "lime_terracotta", "green_terracotta", 3, "brown_terracotta", 3, "lime_terracotta", 1, "gray_terracotta", 2);
    private static final Palette SAND = palette("sand", "sand", "sandstone", "terracotta", "smooth_sandstone", "sandstone", 4, "smooth_sandstone", 2, "terracotta", 1, "cut_sandstone", 2);
    private static final Palette RED_SAND = palette("red sand", "red_sand", "red_sandstone", "brown_terracotta", "smooth_red_sandstone", "red_sandstone", 4, "smooth_red_sandstone", 2, "brown_terracotta", 2);
    private static final Palette SALT = palette("salt", "smooth_quartz", "calcite", "light_gray_terracotta", "snow_block", "calcite", 3, "smooth_quartz", 3, "light_gray_terracotta", 1, "white_terracotta", 1);
    private static final Palette SNOW = palette("snow", "snow_block", "packed_ice", "stone", "packed_ice", "packed_ice", 4, "blue_ice", 2, "snow_block", 2, "stone", 3);
    private static final Palette ICE = palette("ice", "packed_ice", "blue_ice", "deepslate", "snow_block", "blue_ice", 4, "packed_ice", 3, "prismarine", 1);
    private static final Palette MOSS = palette("moss", "moss_block", "dirt", "podzol", "mossy_cobblestone", "stone", 5, "mossy_cobblestone", 2, "calcite", 2, "andesite", 3);
    private static final Palette GRASS = palette("grass", "grass_block", "dirt", "podzol", "coarse_dirt", "stone", 6, "andesite", 2, "stone", 3, "tuff", 2);
    private static final Palette FUNGAL = palette("fungal", "mycelium", "dirt", "mud", "podzol", "tuff", 4, "dripstone_block", 3, "deepslate", 2);
    private static final Palette WARPED = palette("warped", "warped_nylium", "netherrack", "warped_wart_block", "blackstone", "dark_prismarine", 3, "deepslate", 4, "blackstone", 2);
    private static final Palette CRIMSON = palette("crimson", "crimson_nylium", "netherrack", "nether_wart_block", "blackstone", "red_terracotta", 3, "netherrack", 4, "blackstone", 2);

    // Bold ones: nothing at home looks like these.
    private static final Palette JADE = palette("jade", "prismarine", "dark_prismarine", "cyan_terracotta", "prismarine_bricks", "dark_prismarine", 4, "prismarine", 3, "prismarine_bricks", 2);
    private static final Palette VIOLET = palette("violet", "purpur_block", "purple_terracotta", "blue_terracotta", "magenta_terracotta", "purple_terracotta", 4, "purpur_block", 3, "magenta_terracotta", 2);
    private static final Palette AZURE = palette("azure", "light_blue_terracotta", "blue_terracotta", "cyan_terracotta", "white_terracotta", "blue_terracotta", 4, "light_blue_terracotta", 4, "white_terracotta", 1, "cyan_terracotta", 2);
    private static final Palette GOLD = palette("gold", "yellow_terracotta", "orange_terracotta", "brown_terracotta", "smooth_sandstone", "orange_terracotta", 4, "yellow_terracotta", 4, "smooth_sandstone", 1, "red_terracotta", 2);

    // The anomalies' own.
    private static final Palette CANDY = palette("candy", "pink_concrete_powder", "white_concrete", "magenta_concrete", "white_wool", "pink_concrete", 3, "white_concrete", 2, "light_blue_concrete", 2, "white_concrete", 2, "magenta_concrete", 1);
    private static final Palette MINT_CANDY = palette("mint candy", "lime_concrete_powder", "white_concrete", "green_concrete", "white_wool", "lime_concrete", 3, "white_concrete", 3, "yellow_concrete", 2);
    private static final Palette BERRY = palette("berry", "light_blue_concrete_powder", "white_concrete", "blue_concrete", "white_wool", "light_blue_concrete", 3, "white_concrete", 2, "purple_concrete", 2);
    private static final Palette BLACK = palette("black", "black_concrete", "polished_blackstone", "obsidian", "gray_concrete", "polished_blackstone", 6, "black_concrete", 5, "red_concrete", 1);
    private static final Palette WHITE = palette("white", "white_concrete", "smooth_quartz", "light_gray_concrete", "quartz_pillar", "smooth_quartz", 6, "white_concrete", 5, "light_gray_concrete", 1);
    private static final Palette NIGHT = palette("night", "blue_terracotta", "deepslate", "black_terracotta", "purple_terracotta", "deepslate", 5, "blue_terracotta", 3, "purple_terracotta", 1);
    private static final Palette COMB = palette("comb", "honeycomb_block", "yellow_terracotta", "brown_terracotta", "yellow_concrete", "honeycomb_block", 4, "orange_terracotta", 3, "yellow_terracotta", 3);

    // Colours only regions wear.
    private static final Palette ROSE = palette("rose", "pink_terracotta", "white_terracotta", "magenta_terracotta", "smooth_quartz", "pink_terracotta", 4, "white_terracotta", 3, "magenta_terracotta", 1);
    private static final Palette BOG = palette("bog", "mud", "dirt", "podzol", "coarse_dirt", "packed_mud", 4, "stone", 3, "mud", 1);
    private static final Palette HEATH = palette("heath", "podzol", "dirt", "grass_block", "coarse_dirt", "granite", 4, "stone", 3, "polished_granite", 1);
    private static final Region.Where ANY = Region.Where.ANY;

    private static void look(String kind, String name, Set<Climate> climates, boolean air, List<Palette> palettes, List<int[]> skies, Consumer<Draft> write) {
        ALL.add(new Look(kind, name, climates, air, palettes, skies, write));
    }

    /** Impact craters in three sizes: the ground of every moon. */
    private static Draft craters(Draft d, double much) {
        String dark = d.palette.dark(), light = d.palette.light();
        d.stamps("basins", Kind.CRATER, 512, 0.45 * much).size(90, 170, 0.17, 30).wobble(0.07)
                .paint(Zone.FLOOR, dark, 3, 0.9).paint(Zone.WALL, Dressing.BANDS, 3, 1).paint(Zone.RIM, light, 2, 0.6).paint(Zone.SKIRT, light, 1, 0.3).lay();
        d.stamps("craters", Kind.CRATER, 176, 0.6 * much).size(20, 60, 0.34, 20).wobble(0.05)
                .paint(Zone.FLOOR, dark, 2, 0.8).paint(Zone.RIM, light, 2, 0.85).paint(Zone.SKIRT, light, 1, 0.45).lay();
        return d.stamps("pocks", Kind.CRATER, 40, 0.6 * much).size(5, 14, 0.42, 6).field(0.6, 180).paint(Zone.RIM, light, 1, 0.5).lay();
    }

    static {
        final Set<Climate> any = Set.of(Climate.values()), hot = Set.of(Climate.HOT, Climate.MOLTEN), molten = Set.of(Climate.MOLTEN),
                dry = Set.of(Climate.HOT, Climate.MILD), mild = Set.of(Climate.MILD), cold = Set.of(Climate.COLD), cool = Set.of(Climate.MILD, Climate.COLD);

        // Moons: no air, black skies, rock and nothing living.
        look("Cratered moon", "Peaks of eternal light", any, false, List.of(GREY, PALE, DARK, PLUM, AZURE), List.of(SPACE, SPACE_BLUE), d -> {
            d.forms(BASIN, RIFT, NEEDLES, SHELVES, MAZE);
            craters(d.land(52, 64, 96, 300).hills(4, 20).peaks(70, 0.55), 0.8);
            d.stamps("massifs", Kind.CONE, 640, 0.3).size(50, 80, 0.8, 60).wobble(0.2).paint(Zone.SIDE, Dressing.BANDS, 3, 0.8).landmark(38, 52, 48);
            d.patch(d.palette.dark(), 0.25, 60).patch("gravel", 0.12, 18).thing(Shape.BOULDER, d.palette.dark(), "", 0.9, 1, 4).thing(Shape.BOULDER, d.palette.light(), "", 0.3, 1, 3);
            d.region("Dark seas", d.other(DARK, SOOT), SPACE_BLUE, 0.4, ANY.patches(0.34, 230).below(d.level(0.5)), r -> r.patch("gravel", 0.2, 26).patch(r.palette.light(), 0.15, 40).thing(Shape.PILLARS, "basalt", "", 0.4, 2, 6).thing(Shape.BOULDER, "smooth_basalt", "", 1, 1, 3));
            d.region("Silver heights", d.other(PALE, BONE), SPACE, 0.4, ANY.above(d.level(0.45)), r -> r.patch("diorite", 0.25, 30).grove(Shape.SHARD, "quartz_block", "white_stained_glass", 1, 3, 8, 0.5, 80).thing(Shape.BOULDER, r.palette.under(), "", 0.7, 1, 4));
        });
        look("Cratered moon", "Crystal moon", any, false, List.of(DARK, GREY, PALE, PLUM), List.of(SPACE_BLUE, SPACE), d -> {
            d.forms(BASIN, NEEDLES, RIFT, SINKS, SHELVES);
            craters(d.land(46, 62, 98, 240).hills(5, 26), 0.9);
            d.stamps("spires", Kind.STACK, 44, 0.6).size(8, 13, 3.4, 44).field(0.3, 240).paint(Zone.TOP, "amethyst_block", 60, 0.7).paint(Zone.TOP, "calcite", 60, 1).landmark(12, 14, 46);
            d.patch("calcite", 0.2, 40).patch(d.palette.dark(), 0.2, 22).grove(Shape.SHARD, "amethyst_block", "purple_stained_glass", 2.2, 3, 12, 0.45, 90)
                    .thing(Shape.BOULDER, d.palette.dark(), "", 0.7, 1, 3).grove(Shape.COVER, "large_amethyst_bud", "", 5, 1, 1, 0.3, 40);
            d.region("Amethyst fields", d.other(PLUM, DARK), SPACE_BLUE, 0.6, ANY.near("spires", 0), r -> r.patch("amethyst_block", 0.24, 16).patch("calcite", 0.2, 24).thing(Shape.SHARD, "amethyst_block", "magenta_stained_glass", 2.2, 3, 13).thing(Shape.COVER, "large_amethyst_bud", "", 8, 1, 1));
            d.region("Glass plains", d.other(SALT, SOOT), SPACE, 0.4, ANY.patches(0.32, 210), r -> r.patch("calcite", 0.3, 30).grove(Shape.SHARD, "quartz_block", "light_blue_stained_glass", 1.6, 2, 9, 0.6, 70).thing(Shape.BOULDER, "calcite", "", 0.6, 1, 4));
        });
        look("Cratered moon", "Rust moon", any, false, List.of(RUSTY, OCHRE, PLUM, OLIVE, GOLD), List.of(SPACE_RED, SPACE), d -> {
            d.forms(RIFT, BASIN, SHELVES, MAZE, NEEDLES);
            craters(d.land(50, 66, 104, 280).hills(4, 30).terrace(9), 0.7);
            d.stamps("tables", Kind.MESA, 300, 0.4).size(26, 60, 0.7, 34).wobble(0.28).field(0.6, 380).paint(Zone.SIDE, Dressing.BANDS, 34, 1).landmark(28, 44, 34);
            d.patch(d.palette.light(), 0.22, 48).patch(d.palette.dark(), 0.18, 26).thing(Shape.BOULDER, d.palette.dark(), "", 1, 1, 3).grove(Shape.PILLARS, d.palette.dark(), "", 0.8, 4, 12, 0.35, 120);
            d.region("Table country", d.other(OCHRE, RUSTY), SPACE_RED, 0.5, ANY.near("tables", 0).patches(0.6, 240), r -> r.patch(r.palette.light(), 0.25, 30).patch(r.palette.dark(), 0.2, 22).thing(Shape.PILLARS, r.palette.under(), "", 0.7, 3, 9).thing(Shape.BOULDER, r.palette.light(), "", 0.6, 1, 4));
            d.region("Iron flats", d.other(DARK, SOOT), SPACE, 0.4, ANY.patches(0.36, 220), r -> r.patch("orange_terracotta", 0.07, 12).patch("tuff", 0.3, 34).thing(Shape.BOULDER, "terracotta", "", 0.25, 1, 2).grove(Shape.PILLARS, "smooth_basalt", "", 1, 3, 10, 0.5, 90));
        });
        look("Cratered moon", "Bone moon", any, false, List.of(BONE, PALE, DARK, RUSTY), List.of(SPACE, SPACE_BLUE), d -> {
            d.forms(BASIN, RIFT, MAZE, SINKS, SPINE);
            craters(d.land(46, 64, 100, 230).hills(6, 34), 0.6);
            d.stamps("horns", Kind.STACK, 60, 0.5).size(9, 14, 2.6, 36).field(0.3, 260).paint(Zone.TOP, "bone_block", 50, 1).landmark(13, 16, 40);
            d.patch("dripstone_block", 0.3, 46).patch("gravel", 0.12, 20).grove(Shape.RIBS, "bone_block", "", 0.35, 5, 10, 0.6, 140).thing(Shape.ARCH, "calcite", "", 0.09, 8, 13)
                    .thing(Shape.BOULDER, "dripstone_block", "", 0.8, 1, 3);
            d.region("Graveyard", d.other(PALE, BONE), SPACE, 0.4, ANY.patches(0.3, 200), r -> r.patch("bone_block", 0.25, 20).patch("gravel", 0.15, 24).thing(Shape.RIBS, "bone_block", "", 0.5, 5, 11).thing(Shape.PILLARS, "bone_block", "", 0.5, 2, 6));
            d.region("Iron dust", d.other(RUSTY, OCHRE), SPACE_RED, 0.6, ANY.patches(0.38, 220), r -> r.patch(r.palette.dark(), 0.25, 32).patch(r.palette.light(), 0.12, 22).thing(Shape.BOULDER, r.palette.under(), "", 1.1, 1, 4).grove(Shape.ARCH, r.palette.under(), "", 0.25, 8, 13, 0.5, 150));
        });

        // Volcano worlds: hot ground, lava, ash skies.
        look("Volcano world", "Shield volcanoes", molten, true, List.of(DARK, SOOT, RUSTY), List.of(EMBER, ASH), d -> {
            d.forms(CONTINENTS, BASIN, RIFT, SPINE, SHELVES);
            d.land(26, 58, 92, 240).hills(7, 40).sea("lava", 40).bed("magma_block").rough = 0.8;
            d.stamps("volcanoes", Kind.CONE, 448, 0.55).size(56, 120, 0.6, 72).wobble(0.1).paint(Zone.FLOOR, "magma_block", 3, 1).paint(Zone.RIM, "obsidian", 2, 0.7)
                    .paint(Zone.SIDE, Dressing.BANDS, 3, 0.6).fill("lava", 0.45).landmark(48, 60, 52);
            d.stamps("channels", Kind.RILLE, 384, 0.5).size(150, 300, 0.2, 30).wobble(0.3).width(0.04).paint(Zone.FLOOR, "magma_block", 2, 0.7).paint(Zone.WALL, "obsidian", 2, 0.4).lay();
            d.patch("magma_block", 0.10, 14).patch(d.palette.light(), 0.42, 44).grove(Shape.PILLARS, "basalt", "", 1.4, 3, 11, 0.5, 90).thing(Shape.BOULDER, "obsidian", "", 0.5, 1, 3);
            d.region("Volcano slopes", d.other(SOOT, DARK), EMBER, 0.7, ANY.near("volcanoes", 1.3), r -> r.patch("obsidian", 0.14, 14).patch("magma_block", 0.12, 10).thing(Shape.SHARD, "obsidian", "", 0.8, 2, 7).thing(Shape.BOULDER, "blackstone", "", 0.8, 1, 3));
            d.region("Ash plains", d.other(GREY, PALE), ASH, 0.7, ANY.patches(0.4, 230), r -> r.patch("light_gray_concrete_powder", 0.4, 36).patch("gravel", 0.2, 22).grove(Shape.BRANCHES, "stripped_dark_oak_wood", "", 1.4, 5, 11, 0.5, 80).thing(Shape.BOULDER, "tuff", "", 0.5, 1, 3));
        });
        look("Volcano world", "Charred woods", hot, true, List.of(SOOT, GREY, PALE, RUSTY, VIOLET), List.of(ASH, SULPHUR, MAGENTA), d -> {
            d.forms(BASIN, RIFT, SHELVES, SINKS, SPINE);
            d.land(46, 66, 108, 230).hills(6, 30);
            d.stamps("cinder cones", Kind.CONE, 260, 0.5).size(28, 56, 0.8, 40).wobble(0.12).paint(Zone.FLOOR, "magma_block", 2, 0.9).paint(Zone.SIDE, "gravel", 2, 0.4).landmark(34, 46, 38);
            d.patch("gravel", 0.25, 34).patch("coarse_dirt", 0.2, 24).patch("light_gray_concrete_powder", 0.14, 50).grove(Shape.BRANCHES, "stripped_dark_oak_wood", "", 3.2, 6, 14, 0.65, 110)
                    .thing(Shape.BOULDER, "basalt", "", 0.7, 1, 3).grove(Shape.COVER, "dead_bush", "", 5, 1, 1, 0.5, 40);
            d.region("Cinder hills", d.other(DARK, SOOT), EMBER, 0.6, ANY.near("cinder cones", 1.5), r -> r.patch("magma_block", 0.12, 10).patch("gravel", 0.3, 24).thing(Shape.PILLARS, "basalt", "", 0.7, 2, 8).thing(Shape.BOULDER, "smooth_basalt", "", 0.9, 1, 3));
            d.region("Regrowth", MOSS, STORM, 0.5, ANY.patches(0.33, 210), r -> r.patch("coarse_dirt", 0.25, 22).patch("podzol", 0.25, 26).grove(Shape.ROUND, "spruce_wood", "azalea_leaves", 1.8, 5, 10, 0.7, 70).grove(Shape.BRANCHES, "stripped_dark_oak_wood", "", 0.8, 6, 12, 0.6, 90).thing(Shape.COVER, "fern", "", 9, 1, 1));
        });
        look("Volcano world", "Basalt steps", hot, true, List.of(DARK, GREY, RUSTY, JADE), List.of(ASH, EMBER, SLATE, TURQUOISE), d -> {
            d.forms(RIFT, BASIN, NEEDLES, SHELVES, MAZE);
            d.land(44, 64, 108, 220).hills(6, 46).terrace(8).rough = 0.2;
            d.stamps("organ pipes", Kind.MESA, 240, 0.5).size(20, 48, 1, 44).wobble(0.35).field(0.6, 300).paint(Zone.TOP, "tuff", 1, 0.8).paint(Zone.SIDE, "basalt", 44, 1).landmark(24, 36, 44);
            d.patch("tuff", 0.43, 40).patch("gravel", 0.17, 20).grove(Shape.PILLARS, "basalt", "", 2.4, 4, 16, 0.55, 80).thing(Shape.PILLARS, "smooth_basalt", "", 0.4, 2, 6);
            d.region("Sulphur beds", OCHRE, SULPHUR, 0.6, ANY.patches(0.3, 210), r -> r.patch("yellow_terracotta", 0.4, 26).patch("smooth_sandstone", 0.2, 20).thing(Shape.PILLARS, "dripstone_block", "", 0.9, 2, 7).thing(Shape.BOULDER, "yellow_terracotta", "", 0.6, 1, 3));
            d.region("Moss steps", MOSS, TEAL, 0.5, ANY.patches(0.42, 220).below(d.level(0.75)), r -> r.patch("tuff", 0.22, 22).patch("podzol", 0.2, 24).grove(Shape.UMBRELLA, "dark_oak_wood", "azalea_leaves", 1.3, 6, 12, 0.6, 80).thing(Shape.PILLARS, "basalt", "", 0.7, 3, 10).thing(Shape.COVER, "fern", "", 8, 1, 1));
        });
        look("Volcano world", "Sulphur springs", hot, true, List.of(OCHRE, SALT, OLIVE, GOLD), List.of(SULPHUR, PEACH, LIME), d -> {
            d.forms(BASIN, SINKS, RIFT, MAZE, NEEDLES);
            d.land(46, 64, 106, 200).hills(4, 24);
            d.stamps("springs", Kind.PIT, 64, 0.5).size(6, 16, 0.6, 9).wobble(0.25).field(0.5, 220).paint(Zone.FLOOR, "yellow_concrete", 2, 0.6).paint(Zone.FLOOR, "orange_concrete", 2, 1)
                    .paint(Zone.WALL, "honeycomb_block", 2, 0.8).fill("water", 0.55).lay();
            d.stamps("chimneys", Kind.CONE, 200, 0.5).size(16, 34, 1.4, 44).wobble(0.2).paint(Zone.SIDE, Dressing.BANDS, 4, 0.9).paint(Zone.RIM, "yellow_terracotta", 2, 1).landmark(24, 32, 42);
            d.patch("yellow_terracotta", 0.28, 30).patch("smooth_quartz", 0.14, 20).patch("orange_terracotta", 0.14, 26).thing(Shape.PILLARS, "dripstone_block", "", 1, 2, 7).thing(Shape.BOULDER, "yellow_terracotta", "", 0.5, 1, 3);
            d.region("Spring terraces", d.other(SALT, PALE), PEACH, 0.6, ANY.near("springs", 0).patches(0.7, 200), r -> r.patch("orange_terracotta", 0.15, 14).patch("yellow_terracotta", 0.2, 18).thing(Shape.PILLARS, "calcite", "", 0.7, 1, 5).thing(Shape.BULB, "dripstone_block", "yellow_terracotta", 0.4, 3, 7));
            d.region("Cinder ground", DARK, ASH, 0.6, ANY.patches(0.36, 220), r -> r.patch("gravel", 0.25, 26).patch("magma_block", 0.07, 9).grove(Shape.PILLARS, "basalt", "", 1.8, 3, 11, 0.6, 80).thing(Shape.BRANCHES, "stripped_dark_oak_wood", "", 0.4, 4, 9));
        });

        // Dune seas: long crests of sand, and something standing in them.
        look("Dune sea", "Great dunes", dry, true, List.of(SAND, RED_SAND, PALE, AZURE), List.of(DUST, RUST, MAUVE, GOLDEN, TURQUOISE), d -> {
            d.forms(MAZE, SINKS, RIFT, BASIN, SPINE);
            dunes(d.land(48, 66, 102, 260).hills(3, 30));
            d.stamps("inselbergs", Kind.DOME, 420, 0.4).size(30, 56, 1.1, 60).wobble(0.25).paint(Zone.TOP, Dressing.BANDS, 6, 1).paint(Zone.SKIRT, Dressing.BANDS, 4, 0.8).landmark(34, 46, 46);
            d.patch(d.palette.under(), 0.30, 24).patch(d.palette.dark(), 0.14, 30).patch(d.palette.light(), 0.22, 46).thing(Shape.BOULDER, d.palette.under(), "", 0.5, 1, 3).grove(Shape.COVER, "dead_bush", "", 3, 1, 1, 0.3, 50).grove(Shape.RIBS, "bone_block", "", 0.2, 5, 9, 0.5, 160);
            d.region("Stone desert", d.other(RUSTY, OCHRE), RUST, 0.6, ANY.patches(0.32, 230), r -> r.patch("gravel", 0.2, 26).patch(r.palette.dark(), 0.2, 30).grove(Shape.PILLARS, r.palette.under(), "", 1.1, 3, 11, 0.5, 90).thing(Shape.BOULDER, r.palette.dark(), "", 1, 1, 4));
            d.region("Dry scrub", OCHRE, PEACH, 0.5, ANY.patches(0.4, 210).below(d.level(0.6)), r -> r.patch("coarse_dirt", 0.3, 24).patch("grass_block", 0.24, 18).grove(Shape.UMBRELLA, "acacia_wood", "acacia_leaves", 1.1, 5, 10, 0.6, 80).thing(Shape.COVER, "dead_bush", "", 7, 1, 1));
        });
        look("Dune sea", "Arch desert", dry, true, List.of(RED_SAND, SAND, OCHRE, VIOLET), List.of(RUST, BLUE, PEACH, GOLDEN, MAGENTA), d -> {
            d.forms(MAZE, RIFT, NEEDLES, SHELVES, BASIN);
            dunes(d.land(48, 66, 104, 220).hills(4, 34));
            d.stamps("fins", Kind.RIDGE, 200, 0.55).size(40, 90, 0.5, 34).wobble(0.2).width(0.13).field(0.6, 300).paint(Zone.TOP, Dressing.BANDS, 10, 1).paint(Zone.SIDE, Dressing.BANDS, 8, 1).lay();
            d.stamps("buttes", Kind.MESA, 360, 0.4).size(16, 34, 1.4, 48).wobble(0.3).paint(Zone.TOP, d.palette.under(), 2, 1).paint(Zone.SIDE, Dressing.BANDS, 48, 1).landmark(20, 30, 46);
            d.patch(d.palette.under(), 0.35, 30).grove(Shape.ARCH, d.palette.under(), "", 0.3, 8, 15, 0.6, 180).thing(Shape.BOULDER, d.palette.dark(), "", 0.6, 1, 3).grove(Shape.COVER, "dead_bush", "", 3, 1, 1, 0.4, 40);
            d.region("Red fins", d.other(RUSTY, OCHRE), RUST, 0.6, ANY.near("fins", 0).patches(0.6, 230), r -> r.patch(r.palette.light(), 0.2, 26).patch(r.palette.dark(), 0.2, 24).grove(Shape.ARCH, r.palette.under(), "", 0.5, 8, 15, 0.7, 120).thing(Shape.BOULDER, r.palette.under(), "", 0.8, 1, 4));
            d.region("Thorn scrub", OLIVE, MINT, 0.4, ANY.patches(0.36, 210), r -> r.patch("coarse_dirt", 0.3, 24).patch("grass_block", 0.25, 20).grove(Shape.BRANCHES, "acacia_wood", "acacia_leaves", 1.2, 4, 9, 0.6, 80).thing(Shape.BULB, "green_terracotta", "lime_terracotta", 0.5, 3, 7).thing(Shape.COVER, "short_grass", "", 6, 1, 1));
        });
        look("Dune sea", "Salt pans", dry, true, List.of(SALT, PALE, BONE, AZURE), List.of(PEACH, BLUE, MINT, MAGENTA), d -> {
            d.forms(BASIN, SINKS, SHELVES, RIFT, NEEDLES);
            d.land(48, 64, 106, 230).hills(2, 20).terrace(6);
            d.stamps("brine pools", Kind.PIT, 90, 0.5).size(10, 26, 0.3, 6).wobble(0.35).field(0.5, 260).paint(Zone.FLOOR, "pink_concrete", 2, 0.8).paint(Zone.WALL, "white_terracotta", 1, 0.6).fill("water", 0.6).lay();
            d.stamps("salt domes", Kind.DOME, 260, 0.45).size(26, 50, 0.9, 44).wobble(0.2).paint(Zone.TOP, Dressing.BANDS, 3, 1).landmark(32, 44, 40);
            d.patch("white_terracotta", 0.24, 36).patch("light_gray_terracotta", 0.18, 28).patch("calcite", 0.25, 18).grove(Shape.SHARD, "quartz_block", "white_stained_glass", 1.6, 2, 9, 0.5, 90)
                    .thing(Shape.BOULDER, "calcite", "", 0.5, 1, 3).grove(Shape.PILLARS, "smooth_quartz", "", 0.5, 2, 8, 0.4, 100);
            d.region("Rose pans", ROSE, PEACH, 0.7, ANY.near("brine pools", 0), r -> r.patch("white_terracotta", 0.3, 22).patch("smooth_quartz", 0.2, 18).thing(Shape.SHARD, "quartz_block", "pink_stained_glass", 0.8, 2, 7).thing(Shape.BOULDER, "white_terracotta", "", 0.5, 1, 3));
            d.region("Cracked mud", OCHRE, DUST, 0.6, ANY.patches(0.38, 210), r -> r.patch("coarse_dirt", 0.25, 24).patch("yellow_terracotta", 0.2, 22).grove(Shape.BRANCHES, "stripped_acacia_wood", "", 1, 4, 9, 0.5, 80).thing(Shape.COVER, "dead_bush", "", 6, 1, 1).thing(Shape.BOULDER, "terracotta", "", 0.5, 1, 3));
        });
        look("Dune sea", "Oasis dunes", dry, true, List.of(SAND, OCHRE, RED_SAND, GOLD), List.of(BLUE, DUST, TURQUOISE), d -> {
            d.forms(SINKS, MAZE, RIFT, SPINE, SHELVES);
            dunes(d.land(48, 66, 102, 230).hills(4, 28));
            d.stamps("oases", Kind.PIT, 200, 0.6).size(14, 30, 0.35, 9).wobble(0.3).paint(Zone.FLOOR, "mud", 2, 0.8).paint(Zone.WALL, "grass_block", 1, 0.8).fill("water", 0.6).lay();
            d.stamps("mesas", Kind.MESA, 420, 0.4).size(24, 54, 0.8, 38).wobble(0.28).paint(Zone.SIDE, Dressing.BANDS, 38, 1).landmark(26, 40, 38);
            d.patch("grass_block", 0.20, 26).patch(d.palette.under(), 0.24, 22).patch(d.palette.light(), 0.2, 40).grove(Shape.UMBRELLA, "jungle_wood", "azalea_leaves", 1.2, 7, 13, 0.4, 70).thing(Shape.BULB, "green_terracotta", "lime_terracotta", 0.3, 3, 7)
                    .grove(Shape.COVER, "dead_bush", "", 3, 1, 1, 0.4, 40).thing(Shape.BOULDER, d.palette.under(), "", 0.35, 1, 3);
            d.region("Palm groves", GRASS, MINT, 0.5, ANY.near("oases", 2.1), r -> r.patch("moss_block", 0.3, 18).patch("sand", 0.15, 14).thing(Shape.UMBRELLA, "jungle_wood", "azalea_leaves", 2, 6, 13).thing(Shape.COVER, "fern", "", 9, 1, 1).thing(Shape.COVER, "short_grass", "", 7, 1, 1));
            d.region("Red desert", d.other(RED_SAND, RUSTY), RUST, 0.6, ANY.patches(0.38, 230), r -> r.patch(r.palette.under(), 0.25, 24).patch(r.palette.dark(), 0.15, 26).thing(Shape.BULB, "green_terracotta", "lime_terracotta", 0.7, 3, 8).grove(Shape.PILLARS, r.palette.under(), "", 0.8, 3, 10, 0.5, 100).thing(Shape.COVER, "dead_bush", "", 5, 1, 1));
        });

        // Archipelagos: islands in a sea shallow enough that land is never far.
        look("Archipelago", "Palm isles", mild, true, List.of(SAND, GRASS, RED_SAND), List.of(BLUE, TEAL, PEACH, TURQUOISE, MAGENTA), d -> {
            d.forms(CONTINENTS, SPINE, BASIN, SINKS, SHELVES);
            isles(d.land(54, 77, 98, 190).hills(5, 34), "sand");
            d.stamps("volcano isles", Kind.CONE, 420, 0.5).size(50, 90, 0.6, 58).wobble(0.15).paint(Zone.RIM, "stone", 3, 0.9).paint(Zone.SIDE, "moss_block", 1, 0.5).fill("water", 0.5).landmark(40, 52, 50);
            d.patch("grass_block", 0.45, 40).patch("coarse_dirt", 0.1, 18).patch("moss_block", 0.4, 26).grove(Shape.UMBRELLA, "jungle_wood", "azalea_leaves", 2.4, 6, 12, 0.7, 60).thing(Shape.BOULDER, "andesite", "", 0.4, 1, 3)
                    .grove(Shape.COVER, "fern", "", 8, 1, 1, 0.5, 30);
            d.region("Volcano slopes", DARK, ASH, 0.6, ANY.near("volcano isles", 1.25), r -> r.patch("gravel", 0.2, 18).patch("moss_block", 0.22, 20).grove(Shape.PILLARS, "basalt", "", 1.4, 2, 9, 0.6, 60).thing(Shape.BRANCHES, "stripped_dark_oak_wood", "", 0.5, 4, 9).thing(Shape.BOULDER, "blackstone", "", 0.7, 1, 3));
            d.region("Jungle", MOSS, GREEN, 0.6, ANY.patches(0.6, 190).above(d.sea + 8), r -> r.patch("podzol", 0.25, 20).patch("grass_block", 0.3, 26).thing(Shape.ROUND, "jungle_wood", "jungle_leaves", 2.4, 8, 16).thing(Shape.DROOP, "jungle_wood", "azalea_leaves", 0.8, 8, 14).thing(Shape.COVER, "fern", "", 14, 1, 1));
        });
        look("Archipelago", "Stack sea", cool, true, List.of(GREY, MOSS, DARK, RUSTY, JADE, VIOLET), List.of(STORM, TEAL, SLATE, LIME), d -> {
            d.forms(CONTINENTS, SHELVES, SPINE, BASIN, SINKS);
            isles(d.land(50, 76, 100, 170).hills(6, 44), "gravel");
            d.stamps("stacks", Kind.STACK, 52, 0.7).size(10, 16, 3.2, 50).field(0.5, 220).paint(Zone.TOP, Dressing.BANDS, 60, 1).landmark(14, 18, 54);
            d.stamps("cliffs", Kind.MESA, 220, 0.5).size(26, 60, 0.7, 34).wobble(0.35).paint(Zone.TOP, "moss_block", 1, 0.7).paint(Zone.SIDE, Dressing.BANDS, 34, 1).lay();
            d.patch("moss_block", 0.45, 26).patch("gravel", 0.21, 20).thing(Shape.BOULDER, "mossy_cobblestone", "", 1, 1, 3).grove(Shape.ARCH, "stone", "", 0.25, 8, 14, 0.7, 160).grove(Shape.TIERS, "spruce_wood", "spruce_leaves", 0.9, 6, 12, 0.4, 60);
            d.region("Spruce isles", d.other(GRASS, MOSS), STORM, 0.5, ANY.patches(0.38, 200).above(d.sea + 5), r -> r.patch("podzol", 0.35, 24).patch("coarse_dirt", 0.12, 18).thing(Shape.TIERS, "spruce_wood", "spruce_leaves", 2.6, 7, 16).thing(Shape.COVER, "fern", "", 9, 1, 1).thing(Shape.BOULDER, "mossy_cobblestone", "", 0.4, 1, 3));
            d.region("Black shore", d.other(DARK, SOOT), SLATE, 0.6, ANY.patches(0.42, 210), r -> r.patch("gravel", 0.35, 26).patch("moss_block", 0.15, 18).thing(Shape.PILLARS, "basalt", "", 1.2, 3, 12).thing(Shape.BOULDER, "smooth_basalt", "", 0.8, 1, 4));
        });
        look("Archipelago", "Coral shallows", dry, true, List.of(SAND, SALT, PLUM, JADE), List.of(MINT, LILAC, BLUE, MAGENTA, TURQUOISE), d -> {
            d.forms(CONTINENTS, BASIN, SINKS, SHELVES, SPINE);
            isles(d.land(58, 78, 102, 150).hills(4, 40), "sand");
            d.stamps("reefs", Kind.MESA, 130, 0.6).size(18, 46, 0.7, 16).wobble(0.38).field(0.65, 260).paint(Zone.SIDE, "prismarine", 16, 0.7).paint(Zone.TOP, "warped_wart_block", 1, 0.2).lay();
            d.stamps("sea domes", Kind.DOME, 300, 0.4).size(26, 46, 1, 44).wobble(0.2).paint(Zone.TOP, "dark_prismarine", 3, 0.5).paint(Zone.TOP, "prismarine", 3, 1).landmark(30, 40, 42);
            d.patch("prismarine", 0.22, 20).patch("pink_concrete_powder", 0.29, 28).wet(Shape.BRANCHES, "brain_coral_block", "brain_coral_block", 1.6, 3, 7).wet(Shape.CAP, "horn_coral_block", "fire_coral_block", 0.8, 3, 6)
                    .grove(Shape.BRANCHES, "magenta_concrete", "pink_concrete", 1.5, 4, 9, 0.6, 70).thing(Shape.BULB, "dead_brain_coral_block", "yellow_terracotta", 0.6, 3, 8).thing(Shape.BOULDER, "prismarine", "", 0.4, 1, 3);
            d.region("Coral gardens", ROSE, LILAC, 0.6, ANY.patches(0.36, 190), r -> r.patch("sand", 0.25, 18).patch("magenta_concrete_powder", 0.15, 14).thing(Shape.BRANCHES, "pink_concrete", "magenta_concrete", 1.6, 4, 10).thing(Shape.CAP, "white_terracotta", "orange_concrete", 0.7, 4, 9).wet(Shape.BRANCHES, "bubble_coral_block", "tube_coral_block", 2, 3, 7));
            d.region("Green cays", GRASS, TEAL, 0.5, ANY.patches(0.45, 180).above(d.sea + 6), r -> r.patch("sand", 0.2, 18).patch("moss_block", 0.3, 22).thing(Shape.UMBRELLA, "jungle_wood", "azalea_leaves", 1.8, 6, 12).thing(Shape.COVER, "short_grass", "", 10, 1, 1));
        });
        look("Archipelago", "Drowned forest", mild, true, List.of(MOSS, FUNGAL, GRASS), List.of(GREEN, STORM, DUSK, LIME), d -> {
            d.forms(CONTINENTS, SINKS, SHELVES, SPINE, BASIN);
            isles(d.land(58, 79, 102, 130).hills(4, 36), "mud");
            d.stamps("root hills", Kind.DOME, 260, 0.5).size(30, 60, 0.7, 40).wobble(0.25).paint(Zone.TOP, "podzol", 1, 0.5).paint(Zone.SKIRT, "rooted_dirt", 1, 0.5).landmark(34, 48, 38);
            d.patch("mud", 0.3, 24).patch("podzol", 0.18, 20).grove(Shape.DROOP, "mangrove_wood", "mangrove_leaves", 2, 8, 15, 0.75, 80).wet(Shape.BRANCHES, "mangrove_wood", "mangrove_leaves", 1, 10, 16)
                    .grove(Shape.COVER, "fern", "", 9, 1, 1, 0.6, 30).thing(Shape.CAP, "mushroom_stem", "brown_mushroom_block", 0.4, 4, 9);
            d.region("Fern hills", d.other(GRASS, MOSS), GREEN, 0.5, ANY.patches(0.6, 200).above(d.sea + 10), r -> r.patch("podzol", 0.2, 22).patch("moss_block", 0.25, 24).thing(Shape.ROUND, "oak_wood", "oak_leaves", 1.6, 6, 12).thing(Shape.COVER, "fern", "", 14, 1, 1).thing(Shape.BOULDER, "mossy_cobblestone", "", 0.4, 1, 3));
            d.region("Black bog", BOG, DUSK, 0.65, ANY.patches(0.4, 190), r -> r.patch("podzol", 0.25, 18).patch("moss_block", 0.15, 14).thing(Shape.BRANCHES, "stripped_dark_oak_wood", "", 1.8, 6, 14).thing(Shape.CAP, "mushroom_stem", "brown_mushroom_block", 0.8, 3, 8).wet(Shape.BRANCHES, "stripped_dark_oak_wood", "", 1.2, 8, 14));
        });

        // Ice worlds.
        look("Broken ice shelf", "Glacier shelf", cold, true, List.of(SNOW, ICE, GREY), List.of(COLD, POLAR, LILAC), d -> {
            d.forms(CONTINENTS, BASIN, SHELVES, SPINE, SINKS);
            d.land(48, 66, 90, 280).hills(4, 26).sea("water", 60).bed("gravel");
            d.stamps("glaciers", Kind.MESA, 420, 0.6).size(70, 160, 0.35, 34).wobble(0.35).paint(Zone.TOP, "snow_block", 3, 0.85).paint(Zone.SIDE, Dressing.BANDS, 34, 1).landmark(40, 56, 32);
            d.stamps("crevasses", Kind.RILLE, 192, 0.6).size(80, 150, 0.35, 26).wobble(0.25).width(0.05).field(0.6, 280).paint(Zone.FLOOR, "blue_ice", 3, 1).paint(Zone.WALL, "blue_ice", 8, 0.9).lay();
            d.patch("packed_ice", 0.45, 40).patch("gravel", 0.14, 16).patch(d.palette.name().equals("snow") ? "blue_ice" : "snow_block", 0.3, 50).grove(Shape.SHARD, "packed_ice", "blue_ice", 1, 3, 12, 0.4, 110).thing(Shape.BOULDER, "stone", "", 0.4, 1, 3);
            d.region("Thawed ground", d.other(GREY, DARK), STORM, 0.5, ANY.patches(0.36, 220), r -> r.patch("moss_block", 0.24, 22).patch("coarse_dirt", 0.22, 20).patch("gravel", 0.2, 26).thing(Shape.BOULDER, "andesite", "", 1, 1, 4).grove(Shape.TIERS, "spruce_wood", "spruce_leaves", 1, 4, 9, 0.5, 70));
            d.region("Blue ice", d.other(ICE, SNOW), POLAR, 0.6, ANY.near("crevasses", 0).patches(0.7, 220), r -> r.patch("blue_ice", 0.3, 24).patch("snow_block", 0.25, 26).thing(Shape.SHARD, "blue_ice", "light_blue_stained_glass", 1.4, 3, 12).thing(Shape.PILLARS, "packed_ice", "", 0.4, 2, 7));
        });
        look("Broken ice shelf", "Needle ice", cold, true, List.of(ICE, SNOW, DARK, AZURE), List.of(AURORA, POLAR, COLD, MAGENTA), d -> {
            d.forms(SPINE, SINKS, BASIN, NEEDLES, RIFT);
            d.land(46, 66, 108, 200).hills(6, 34);
            d.stamps("needles", Kind.STACK, 40, 0.7).size(8, 14, 3.8, 54).field(0.45, 230).paint(Zone.TOP, "blue_ice", 60, 0.6).paint(Zone.TOP, "packed_ice", 60, 1).landmark(13, 16, 54);
            d.patch("snow_block", 0.46, 34).patch("blue_ice", 0.14, 20).grove(Shape.SHARD, "blue_ice", "light_blue_stained_glass", 2.4, 3, 14, 0.6, 80).thing(Shape.PILLARS, "packed_ice", "", 0.6, 2, 9);
            d.region("Snow woods", d.other(SNOW, GREY), COLD, 0.6, ANY.patches(0.34, 210), r -> r.patch("coarse_dirt", 0.12, 16).patch("gravel", 0.12, 20).thing(Shape.TIERS, "spruce_wood", "spruce_leaves", 2, 6, 14).thing(Shape.BOULDER, "stone", "", 0.4, 1, 3));
            d.region("Bare rock", d.other(DARK, GREY), SLATE, 0.6, ANY.patches(0.36, 210), r -> r.patch("gravel", 0.25, 26).patch("packed_ice", 0.2, 20).thing(Shape.PILLARS, "basalt", "", 0.8, 2, 9).thing(Shape.BOULDER, "deepslate", "", 1, 1, 4));
        });
        look("Broken ice shelf", "Frozen forest", cold, true, List.of(SNOW, GREY, DARK), List.of(COLD, POLAR, LILAC, ROYAL), d -> {
            d.forms(SPINE, SHELVES, SINKS, BASIN, MAZE);
            d.land(54, 68, 102, 260).hills(7, 34).peaks(44, 0.4);
            d.stamps("tors", Kind.DOME, 320, 0.4).size(28, 50, 1, 50).wobble(0.25).paint(Zone.TOP, Dressing.BANDS, 4, 0.8).landmark(32, 44, 44);
            d.patch("snow_block", 0.4, 40).patch("coarse_dirt", 0.12, 18).patch("packed_ice", 0.1, 24).patch("gravel", 0.2, 30).grove(Shape.TIERS, "stripped_birch_wood", d.roll() < 0.5 ? "spruce_leaves" : "light_blue_wool", 3, 7, 17, 0.6, 90)
                    .thing(Shape.BRANCHES, "stripped_birch_wood", "", 0.4, 5, 10).thing(Shape.BOULDER, "andesite", "", 0.5, 1, 4);
            d.region("Frozen lakes", ICE, POLAR, 0.5, ANY.patches(0.4, 190).below(d.level(0.4)), r -> r.patch("blue_ice", 0.25, 22).patch("snow_block", 0.3, 24).thing(Shape.SHARD, "packed_ice", "light_blue_stained_glass", 1, 2, 9));
            d.region("Stone fells", d.other(DARK, GREY), STORM, 0.5, ANY.patches(0.4, 210), r -> r.patch("gravel", 0.25, 26).patch("snow_block", 0.25, 22).patch("moss_block", 0.12, 16).thing(Shape.BOULDER, "stone", "", 1.4, 1, 5).thing(Shape.PILLARS, "andesite", "", 0.6, 2, 8));
        });
        look("Broken ice shelf", "Black ice", cold, false, List.of(DARK, ICE, PALE), List.of(SPACE_BLUE, SPACE), d -> {
            d.forms(BASIN, RIFT, SHELVES, MAZE, SPINE);
            d.land(50, 64, 96, 220).hills(5, 50).terrace(7);
            d.stamps("rifts", Kind.RILLE, 260, 0.75).size(110, 220, 0.3, 30).wobble(0.35).width(0.05).paint(Zone.FLOOR, "blue_ice", 3, 1).paint(Zone.WALL, "packed_ice", 6, 0.8).lay();
            d.stamps("ice domes", Kind.DOME, 280, 0.5).size(30, 56, 0.9, 46).wobble(0.12).paint(Zone.TOP, "blue_ice", 3, 0.6).paint(Zone.TOP, "packed_ice", 3, 1).landmark(34, 46, 44);
            d.patch("packed_ice", 0.40, 44).patch("blue_ice", 0.15, 20).grove(Shape.SHARD, "blue_ice", "white_stained_glass", 1.4, 3, 11, 0.5, 100).thing(Shape.BOULDER, "blackstone", "", 0.7, 1, 3);
            d.region("White frost", SNOW, SPACE_BLUE, 0.6, ANY.patches(0.34, 220), r -> r.patch("packed_ice", 0.25, 24).patch("light_gray_concrete_powder", 0.2, 30).thing(Shape.SHARD, "packed_ice", "white_stained_glass", 1, 2, 8).thing(Shape.BOULDER, "stone", "", 0.5, 1, 3));
            d.region("Slag fields", d.other(SOOT, GREY), SPACE_RED, 0.5, ANY.patches(0.36, 220), r -> r.patch("gravel", 0.25, 24).patch("obsidian", 0.12, 14).thing(Shape.PILLARS, "basalt", "", 0.9, 2, 9).thing(Shape.BOULDER, "blackstone", "", 1, 1, 4));
        });

        // Badlands: layered rock, cut and stepped.
        look("Mesa badlands", "Banded buttes", dry, true, List.of(RUSTY, OCHRE, PLUM, OLIVE, AZURE, GOLD), List.of(RUST, SLATE, PEACH, DUST, GOLDEN), d -> {
            d.forms(SHELVES, NEEDLES, MAZE, RIFT, BASIN);
            d.land(54, 64, 90, 280).hills(4, 28);
            d.stamps("buttes", Kind.MESA, 230, 0.6).size(24, 90, 0.8, 48).wobble(0.3).field(0.7, 380).paint(Zone.SIDE, Dressing.BANDS, 50, 1).landmark(28, 44, 46);
            d.stamps("dry rivers", Kind.RILLE, 480, 0.6).size(200, 380, 0.06, 14).wobble(0.35).width(0.05).paint(Zone.FLOOR, "packed_mud", 2, 0.85).lay();
            d.patch(d.palette.light(), 0.29, 40).patch("coarse_dirt", 0.21, 22).thing(Shape.BOULDER, d.palette.dark(), "", 0.7, 1, 3).grove(Shape.COVER, "dead_bush", "", 5, 1, 1, 0.5, 40).grove(Shape.BRANCHES, "acacia_wood", "", 0.6, 4, 8, 0.5, 80);
            d.region("Scrubland", d.other(OCHRE, RUSTY), PEACH, 0.5, ANY.patches(0.36, 220), r -> r.patch("grass_block", 0.3, 24).patch("coarse_dirt", 0.3, 22).thing(Shape.UMBRELLA, "acacia_wood", "acacia_leaves", 0.9, 5, 11).thing(Shape.COVER, "short_grass", "", 8, 1, 1).thing(Shape.COVER, "dead_bush", "", 4, 1, 1));
            d.region("Sand sheets", d.other(RED_SAND, SAND), RUST, 0.5, ANY.patches(0.4, 230), r -> r.patch(r.palette.under(), 0.2, 24).patch(r.palette.light(), 0.15, 30).grove(Shape.RIBS, "bone_block", "", 0.25, 5, 9, 0.6, 120).thing(Shape.PILLARS, r.palette.under(), "", 0.7, 3, 10).thing(Shape.COVER, "dead_bush", "", 4, 1, 1));
        });
        look("Mesa badlands", "Stepped canyons", dry, true, List.of(RUSTY, OLIVE, RED_SAND, PLUM, JADE), List.of(RUST, BLUE, DUSK, GOLDEN, MAGENTA), d -> {
            d.forms(RIFT, MAZE, SHELVES, SPINE, SINKS);
            d.land(40, 74, 116, 240).hills(6, 50).terrace(12).rough = 0.15;
            d.stamps("canyons", Kind.RILLE, 360, 0.75).size(160, 320, 0.2, 40).wobble(0.35).width(0.09).paint(Zone.WALL, Dressing.BANDS, 14, 1).paint(Zone.FLOOR, d.palette.dark(), 2, 0.6).lay();
            d.stamps("towers", Kind.MESA, 260, 0.45).size(12, 26, 1.8, 50).wobble(0.25).field(0.6, 300).paint(Zone.SIDE, Dressing.BANDS, 52, 1).landmark(18, 26, 48);
            d.patch(d.palette.dark(), 0.22, 34).patch(d.palette.light(), 0.16, 22).thing(Shape.BOULDER, d.palette.light(), "", 0.7, 1, 3).grove(Shape.PILLARS, d.palette.under(), "", 0.7, 3, 10, 0.4, 100);
            d.region("Canyon gardens", GRASS, MINT, 0.5, ANY.below(d.level(-0.3)), r -> r.patch("moss_block", 0.3, 20).patch("coarse_dirt", 0.2, 18).thing(Shape.ROUND, "oak_wood", "oak_leaves", 1.6, 5, 11).thing(Shape.COVER, "fern", "", 9, 1, 1).thing(Shape.BOULDER, "andesite", "", 0.4, 1, 3));
            d.region("High desert", d.other(SAND, RED_SAND), DUST, 0.6, ANY.above(d.level(0.35)), r -> r.patch(r.palette.under(), 0.3, 26).patch("coarse_dirt", 0.12, 18).thing(Shape.BRANCHES, "acacia_wood", "", 0.5, 4, 8).thing(Shape.BOULDER, r.palette.under(), "", 0.7, 1, 4).thing(Shape.COVER, "dead_bush", "", 5, 1, 1));
        });
        look("Mesa badlands", "Hoodoo forest", dry, true, List.of(OCHRE, RUSTY, PLUM, AZURE, VIOLET), List.of(PEACH, MAUVE, SLATE, TURQUOISE), d -> {
            d.forms(NEEDLES, MAZE, RIFT, BASIN, SINKS);
            d.land(48, 64, 102, 200).hills(6, 34);
            d.stamps("hoodoos", Kind.STACK, 34, 0.75).size(8, 13, 2.8, 34).field(0.5, 240).paint(Zone.TOP, Dressing.BANDS, 40, 1).landmark(13, 17, 44);
            d.stamps("walls", Kind.RIDGE, 260, 0.5).size(60, 130, 0.35, 34).wobble(0.3).width(0.12).paint(Zone.TOP, Dressing.BANDS, 10, 1).paint(Zone.SIDE, Dressing.BANDS, 8, 1).lay();
            d.patch(d.palette.light(), 0.3, 30).patch("coarse_dirt", 0.15, 20).grove(Shape.PILLARS, d.palette.dark(), "", 1.6, 4, 13, 0.5, 90).thing(Shape.BOULDER, d.palette.light(), "", 0.6, 1, 3).grove(Shape.COVER, "dead_bush", "", 4, 1, 1, 0.4, 40);
            d.region("Juniper flats", OLIVE, MINT, 0.45, ANY.patches(0.34, 200), r -> r.patch("grass_block", 0.35, 24).patch("coarse_dirt", 0.2, 20).thing(Shape.TIERS, "spruce_wood", "spruce_leaves", 1.4, 5, 10).thing(Shape.COVER, "short_grass", "", 8, 1, 1).thing(Shape.BOULDER, "brown_terracotta", "", 0.4, 1, 3));
            d.region("White badlands", PALE, SLATE, 0.5, ANY.patches(0.38, 210), r -> r.patch("white_terracotta", 0.3, 26).patch("light_gray_terracotta", 0.2, 22).thing(Shape.PILLARS, "diorite", "", 1.5, 3, 11).thing(Shape.BOULDER, "calcite", "", 0.6, 1, 4));
        });
        look("Mesa badlands", "Painted savanna", dry, true, List.of(OCHRE, RUSTY, OLIVE, GOLD), List.of(PEACH, DUST, BLUE, GOLDEN, LIME), d -> {
            d.forms(SHELVES, RIFT, NEEDLES, SPINE, SINKS);
            d.land(46, 66, 112, 240).hills(5, 30);
            d.stamps("kopjes", Kind.DOME, 280, 0.5).size(24, 46, 1, 44).wobble(0.3).paint(Zone.TOP, Dressing.BANDS, 6, 1).landmark(28, 40, 40);
            d.patch("grass_block", 0.3, 44).patch("coarse_dirt", 0.22, 24).patch(d.palette.light(), 0.14, 28).grove(Shape.UMBRELLA, "acacia_wood", "acacia_leaves", 1.6, 7, 14, 0.7, 100).thing(Shape.BOULDER, d.palette.dark(), "", 0.5, 1, 4)
                    .grove(Shape.COVER, "short_grass", "", 12, 1, 1, 0.5, 40);
            d.region("Green plains", GRASS, BLUE, 0.6, ANY.patches(0.4, 230).below(d.level(0.7)), r -> r.patch("coarse_dirt", 0.12, 18).patch("moss_block", 0.15, 22).grove(Shape.ROUND, "acacia_wood", "acacia_leaves", 1.2, 6, 11, 0.6, 80).thing(Shape.COVER, "short_grass", "", 18, 1, 1));
            d.region("Red rocks", d.other(RUSTY, OCHRE), RUST, 0.6, ANY.patches(0.36, 210), r -> r.patch(r.palette.dark(), 0.2, 24).patch(r.palette.light(), 0.12, 20).thing(Shape.BOULDER, r.palette.under(), "", 1.3, 1, 5).thing(Shape.PILLARS, r.palette.under(), "", 0.8, 3, 10).thing(Shape.COVER, "dead_bush", "", 4, 1, 1));
        });

        // Karst: soft rock eaten by water.
        look("Sinkhole karst", "Tower karst", mild, true, List.of(MOSS, GRASS, RUSTY, JADE), List.of(MINT, LILAC, STORM, TURQUOISE), d -> {
            d.forms(SINKS, CONTINENTS, SHELVES, SPINE, BASIN);
            d.land(50, 66, 90, 200).hills(5, 34).sea("water", 60).bed("gravel");
            d.stamps("towers", Kind.DOME, 110, 0.7).size(16, 38, 1.8, 66).wobble(0.2).field(0.65, 320).paint(Zone.TOP, "moss_block", 1, 0.35).paint(Zone.SKIRT, Dressing.BANDS, 8, 1).landmark(26, 36, 62);
            d.stamps("sinkholes", Kind.PIT, 80, 0.4).size(8, 22, 1.2, 22).wobble(0.2).field(0.4, 260).paint(Zone.FLOOR, "mud", 2, 1).paint(Zone.WALL, Dressing.BANDS, 5, 1).fill("water", 0.35).lay();
            d.patch("podzol", 0.18, 24).patch(d.palette.top().equals("moss_block") ? "grass_block" : "moss_block", 0.3, 34).grove(Shape.ROUND, "oak_wood", "azalea_leaves", 1.5, 6, 12, 0.6, 80).thing(Shape.BOULDER, "mossy_cobblestone", "", 0.5, 1, 3)
                    .grove(Shape.COVER, "fern", "", 9, 1, 1, 0.6, 30);
            d.region("Mist marsh", BOG, STORM, 0.6, ANY.below(d.sea + 6), r -> r.patch("moss_block", 0.35, 18).patch("podzol", 0.12, 16).thing(Shape.DROOP, "mangrove_wood", "mangrove_leaves", 1.6, 7, 13).thing(Shape.COVER, "fern", "", 6, 1, 1));
            d.region("Red earth", d.other(RUSTY, GRASS), PEACH, 0.5, ANY.patches(0.34, 210), r -> r.patch("coarse_dirt", 0.3, 24).patch("grass_block", 0.25, 20).thing(Shape.UMBRELLA, "jungle_wood", "jungle_leaves", 1.1, 7, 14).thing(Shape.BOULDER, r.palette.under(), "", 0.5, 1, 3).thing(Shape.COVER, "short_grass", "", 7, 1, 1));
        });
        look("Sinkhole karst", "Blossom vale", mild, true, List.of(GRASS, MOSS, PALE), List.of(LILAC, PEACH, BLUE, MAGENTA), d -> {
            d.forms(SPINE, SINKS, SHELVES, BASIN, NEEDLES);
            d.land(56, 68, 104, 260).hills(7, 34).peaks(40, 0.35);
            d.stamps("tarns", Kind.PIT, 150, 0.55).size(14, 34, 0.4, 12).wobble(0.3).paint(Zone.FLOOR, "clay", 2, 0.8).paint(Zone.WALL, "moss_block", 1, 0.8).fill("water", 0.6).lay();
            d.stamps("crags", Kind.DOME, 300, 0.4).size(26, 44, 1.2, 52).wobble(0.3).paint(Zone.TOP, Dressing.BANDS, 5, 0.75).landmark(30, 40, 48);
            d.patch("pink_concrete_powder", 0.17, 18).patch("podzol", 0.17, 20).patch("moss_block", 0.35, 30).grove(Shape.DROOP, "cherry_wood", "cherry_leaves", 1.5, 7, 13, 0.55, 90).grove(Shape.ROUND, "cherry_wood", "cherry_leaves", 0.8, 6, 11, 0.6, 70)
                    .grove(Shape.COVER, "allium", "", 5, 1, 1, 0.4, 24).grove(Shape.COVER, "short_grass", "", 8, 1, 1, 0.6, 30).thing(Shape.BOULDER, "andesite", "", 0.3, 1, 3);
            d.region("Birch woods", d.other(MOSS, GRASS), GREEN, 0.4, ANY.patches(0.38, 210).below(d.level(0.7)), r -> r.patch("grass_block", 0.3, 26).patch("podzol", 0.2, 20).thing(Shape.ROUND, "birch_wood", "birch_leaves", 2.2, 7, 14).thing(Shape.COVER, "fern", "", 10, 1, 1).thing(Shape.BOULDER, "mossy_cobblestone", "", 0.3, 1, 3));
            d.region("Stone meadows", d.other(PALE, GREY), COLD, 0.5, ANY.patches(0.45, 200).above(d.level(0.05)), r -> r.patch("grass_block", 0.35, 22).patch("gravel", 0.15, 18).thing(Shape.BOULDER, "calcite", "", 1.3, 1, 5).thing(Shape.PILLARS, "diorite", "", 0.5, 2, 7).thing(Shape.COVER, "oxeye_daisy", "", 7, 1, 1));
        });
        look("Sinkhole karst", "Fungal hollows", cool, true, List.of(FUNGAL, MOSS, PLUM, VIOLET), List.of(DUSK, GREEN, AURORA, MAGENTA), d -> {
            d.forms(SINKS, NEEDLES, MAZE, RIFT, BASIN);
            d.land(52, 66, 90, 200).hills(6, 40);
            d.stamps("hollows", Kind.PIT, 90, 0.55).size(12, 28, 1, 24).wobble(0.25).field(0.6, 260).paint(Zone.FLOOR, "mud", 2, 0.9).paint(Zone.WALL, Dressing.BANDS, 6, 1).fill("water", 0.3).lay();
            d.stamps("mounds", Kind.DOME, 240, 0.5).size(24, 50, 0.9, 42).wobble(0.25).paint(Zone.SKIRT, "podzol", 1, 0.5).landmark(30, 42, 42);
            String cap = d.pick(List.of("red_mushroom_block", "brown_mushroom_block", "purple_wool", "shroomlight"));
            d.patch("podzol", 0.30, 26).patch("moss_block", 0.18, 20).grove(Shape.CAP, "mushroom_stem", cap, 1.6, 5, 15, 0.7, 90).thing(Shape.CAP, "mushroom_stem", "brown_mushroom_block", 0.6, 3, 7).thing(Shape.BULB, "stripped_warped_hyphae", "shroomlight", 0.3, 4, 8)
                    .grove(Shape.COVER, "brown_mushroom", "", 4, 1, 1, 0.5, 24);
            d.region("Blue wood", WARPED, TEAL, 0.6, ANY.patches(0.32, 200), r -> r.patch("warped_wart_block", 0.15, 16).patch("mud", 0.15, 18).thing(Shape.BULB, "stripped_warped_hyphae", "shroomlight", 1, 4, 10).thing(Shape.CAP, "warped_hyphae", "warped_wart_block", 1.2, 5, 13).thing(Shape.COVER, "warped_roots", "", 10, 1, 1));
            d.region("Root moor", d.other(GRASS, MOSS), GREEN, 0.5, ANY.patches(0.38, 210), r -> r.patch("rooted_dirt", 0.2, 20).patch("podzol", 0.25, 24).thing(Shape.BRANCHES, "dark_oak_wood", "", 1.2, 5, 12).thing(Shape.DROOP, "dark_oak_wood", "dark_oak_leaves", 0.7, 7, 13).thing(Shape.COVER, "fern", "", 8, 1, 1));
        });
        look("Sinkhole karst", "Broken plateau", mild, true, List.of(GRASS, GREY, PALE, GOLD), List.of(STORM, BLUE, SLATE, ROYAL), d -> {
            d.forms(SHELVES, SINKS, RIFT, MAZE, NEEDLES);
            d.land(50, 84, 104, 240).hills(4, 40).terrace(10);
            d.stamps("shafts", Kind.PIT, 100, 0.6).size(12, 34, 1.4, 44).wobble(0.35).field(0.6, 300).paint(Zone.FLOOR, "moss_block", 2, 0.8).paint(Zone.WALL, Dressing.BANDS, 20, 1).lay();
            d.stamps("blocks", Kind.MESA, 260, 0.5).size(24, 54, 0.9, 40).wobble(0.38).paint(Zone.SIDE, Dressing.BANDS, 42, 1).landmark(28, 40, 40);
            d.patch("gravel", 0.16, 22).patch("moss_block", 0.22, 26).grove(Shape.TIERS, "spruce_wood", "spruce_leaves", 1.3, 7, 14, 0.5, 80).thing(Shape.BOULDER, "andesite", "", 0.9, 1, 4).grove(Shape.COVER, "fern", "", 6, 1, 1, 0.4, 30);
            d.region("Heather", HEATH, LILAC, 0.5, ANY.patches(0.36, 220), r -> r.patch("purple_concrete_powder", 0.32, 20).patch("moss_block", 0.2, 22).thing(Shape.COVER, "allium", "", 12, 1, 1).thing(Shape.ROUND, "birch_wood", "birch_leaves", 0.5, 5, 9).thing(Shape.BOULDER, "stone", "", 0.7, 1, 4));
            d.region("Bare karst", d.other(PALE, GREY), COLD, 0.5, ANY.near("shafts", 0).patches(0.65, 210), r -> r.patch("moss_block", 0.2, 16).patch("gravel", 0.2, 22).thing(Shape.PILLARS, "calcite", "", 1.1, 2, 9).thing(Shape.BOULDER, "diorite", "", 0.9, 1, 4));
        });

        // Highlands: the tallest ground there is, and strange woods.
        look("Strange highlands", "Cloud peaks", cool, true, List.of(GRASS, GREY, SNOW, RUSTY, VIOLET), List.of(BLUE, COLD, MINT, ROYAL), d -> {
            d.forms(SPINE, SHELVES, BASIN, RIFT, SINKS);
            d.land(58, 72, 110, 300).hills(8, 44).peaks(105, 0.6);
            d.stamps("horns", Kind.CONE, 420, 0.4).size(34, 60, 1.1, 64).wobble(0.3).paint(Zone.SIDE, Dressing.BANDS, 5, 0.9).landmark(36, 48, 58);
            d.steep(Dressing.BANDS, 0.95).patch("gravel", 0.14, 22).patch("moss_block", 0.2, 34).grove(Shape.TIERS, "spruce_wood", "spruce_leaves", 2, 7, 16, 0.5, 100).thing(Shape.BOULDER, "stone", "", 0.8, 1, 4).grove(Shape.COVER, "fern", "", 6, 1, 1, 0.5, 30);
            d.region("Snow line", d.other(SNOW, PALE), COLD, 0.7, ANY.above(d.level(0.95)), r -> r.patch("packed_ice", 0.12, 18).patch("gravel", 0.15, 22).thing(Shape.BOULDER, "stone", "", 0.8, 1, 4).thing(Shape.SHARD, "packed_ice", "", 0.4, 2, 7));
            d.region("Flower valleys", d.other(MOSS, GRASS), MINT, 0.5, ANY.below(d.level(0.05)), r -> r.patch("grass_block", 0.4, 26).patch("podzol", 0.12, 18).grove(Shape.ROUND, "birch_wood", "birch_leaves", 1.5, 6, 12, 0.6, 80).thing(Shape.COVER, "oxeye_daisy", "", 7, 1, 1).thing(Shape.COVER, "cornflower", "", 6, 1, 1));
        });
        look("Strange highlands", "Glow woods", cool, true, List.of(WARPED), List.of(DUSK, AURORA), d -> {
            d.forms(SPINE, SINKS, NEEDLES, BASIN, MAZE);
            d.land(54, 68, 100, 240).hills(7, 40).peaks(50, 0.4);
            d.stamps("knolls", Kind.DOME, 240, 0.5).size(26, 48, 1, 46).wobble(0.25).paint(Zone.TOP, Dressing.BANDS, 4, 0.6).landmark(30, 42, 44);
            d.patch("warped_wart_block", 0.19, 20).patch("blackstone", 0.22, 26).grove(Shape.ROUND, "warped_hyphae", "warped_wart_block", 1.4, 7, 15, 0.6, 90).thing(Shape.BULB, "stripped_warped_hyphae", "shroomlight", 0.6, 4, 10)
                    .grove(Shape.COVER, "warped_roots", "", 10, 1, 1, 0.6, 30).thing(Shape.BOULDER, "blackstone", "", 0.4, 1, 3);
            d.region("Red woods", CRIMSON, EMBER, 0.5, ANY.patches(0.32, 200), r -> r.patch("nether_wart_block", 0.18, 18).patch("netherrack", 0.15, 20).thing(Shape.CAP, "crimson_hyphae", "nether_wart_block", 1.8, 6, 14).thing(Shape.COVER, "crimson_roots", "", 10, 1, 1).thing(Shape.BULB, "stripped_crimson_hyphae", "shroomlight", 0.4, 4, 9));
            d.region("Glass barrens", DARK, SLATE, 0.6, ANY.patches(0.38, 210), r -> r.patch("blackstone", 0.25, 26).patch("dark_prismarine", 0.2, 20).thing(Shape.SHARD, "prismarine", "cyan_stained_glass", 1.3, 3, 11).thing(Shape.BOULDER, "dark_prismarine", "", 0.7, 1, 3));
        });
        look("Strange highlands", "Crimson tangle", dry, true, List.of(CRIMSON), List.of(EMBER, PEACH, MAUVE), d -> {
            d.forms(RIFT, NEEDLES, SINKS, MAZE, SHELVES);
            d.land(52, 66, 104, 220).hills(8, 50).peaks(46, 0.4);
            d.stamps("thorns", Kind.STACK, 60, 0.55).size(9, 15, 3, 44).field(0.4, 240).paint(Zone.TOP, "nether_wart_block", 50, 0.5).paint(Zone.TOP, "red_terracotta", 50, 1).landmark(14, 17, 48);
            d.patch("nether_wart_block", 0.19, 20).patch("netherrack", 0.26, 26).grove(Shape.BRANCHES, "crimson_hyphae", "nether_wart_block", 2, 6, 14, 0.65, 90).grove(Shape.CAP, "crimson_hyphae", "nether_wart_block", 0.8, 5, 12, 0.5, 80)
                    .grove(Shape.COVER, "crimson_roots", "", 9, 1, 1, 0.6, 30).thing(Shape.BOULDER, "blackstone", "", 0.4, 1, 3);
            d.region("Ash barrens", SOOT, ASH, 0.6, ANY.patches(0.34, 210), r -> r.patch("gravel", 0.3, 26).patch("light_gray_concrete_powder", 0.2, 24).thing(Shape.BRANCHES, "stripped_dark_oak_wood", "", 1.2, 5, 12).thing(Shape.PILLARS, "basalt", "", 0.6, 2, 8));
            d.region("Gold steppe", OCHRE, DUST, 0.6, ANY.patches(0.38, 210), r -> r.patch("yellow_terracotta", 0.3, 26).patch("coarse_dirt", 0.2, 20).thing(Shape.UMBRELLA, "crimson_hyphae", "orange_wool", 1, 6, 13).thing(Shape.COVER, "dead_bush", "", 6, 1, 1).thing(Shape.BOULDER, "terracotta", "", 0.5, 1, 3));
        });
        look("Strange highlands", "Violet steppe", mild, true, List.of(PLUM, OLIVE, VIOLET, AZURE), List.of(LILAC, DUSK, MINT, MAGENTA, LIME), d -> {
            d.forms(SPINE, SHELVES, MAZE, BASIN, RIFT);
            d.land(46, 66, 110, 230).hills(6, 34).terrace(5);
            d.stamps("standing stones", Kind.STACK, 56, 0.5).size(9, 14, 2.4, 32).field(0.3, 220).paint(Zone.TOP, Dressing.BANDS, 40, 1).landmark(13, 17, 42);
            String leaf = d.pick(List.of("purple_wool", "magenta_wool", "cyan_wool", "flowering_azalea_leaves"));
            d.patch("moss_block", 0.34, 36).patch(d.palette.light(), 0.24, 24).grove(Shape.UMBRELLA, "stripped_dark_oak_wood", leaf, 1.5, 8, 16, 0.6, 100).thing(Shape.BULB, "purpur_pillar", leaf, 0.5, 4, 9)
                    .thing(Shape.BOULDER, d.palette.dark(), "", 0.5, 1, 3);
            d.region("Green sea", GRASS, BLUE, 0.5, ANY.patches(0.34, 220), r -> r.patch("moss_block", 0.3, 26).patch("podzol", 0.1, 18).grove(Shape.ROUND, "cherry_wood", "flowering_azalea_leaves", 1.1, 6, 12, 0.6, 80).thing(Shape.COVER, "short_grass", "", 14, 1, 1).thing(Shape.COVER, "allium", "", 5, 1, 1));
            d.region("White stones", PALE, COLD, 0.5, ANY.patches(0.36, 210), r -> r.patch("light_gray_terracotta", 0.3, 24).patch("moss_block", 0.15, 16).thing(Shape.PILLARS, "smooth_quartz", "", 1, 2, 9).thing(Shape.BOULDER, "diorite", "", 0.8, 1, 4));
        });

        // Anomalies: one planet in a couple of dozen, and like nothing else. PlanetRoller deals them apart from the rest.
        look(ANOMALY, "Candy hills", any, true, List.of(CANDY, MINT_CANDY, BERRY), List.of(MAGENTA, TURQUOISE), d -> {
            d.forms(SPINE, BASIN, SINKS);
            d.land(50, 66, 104, 210).hills(7, 40);
            d.stamps("drops", Kind.DOME, 130, 0.6).size(18, 42, 1.1, 46).wobble(0.05).field(0.7, 300).paint(Zone.TOP, Dressing.BANDS, 5, 1).landmark(28, 40, 48);
            d.patch(d.palette.light(), 0.24, 22).patch("red_concrete_powder", 0.08, 12).grove(Shape.BULB, "quartz_pillar", "red_wool", 1.4, 5, 13, 0.6, 80).thing(Shape.CAP, "white_wool", "magenta_wool", 0.6, 4, 10).thing(Shape.BOULDER, d.palette.dark(), "", 0.4, 1, 3);
            d.region("Lollipop wood", d.other(MINT_CANDY, CANDY), LIME, 0.6, ANY.patches(0.36, 210), r -> r.patch("white_wool", 0.2, 20).thing(Shape.BULB, "quartz_pillar", "orange_wool", 1.4, 6, 14).thing(Shape.BULB, "quartz_pillar", "lime_wool", 1, 4, 10).thing(Shape.ROUND, "white_wool", "yellow_wool", 0.5, 5, 9));
            d.region("Berry flats", d.other(BERRY, CANDY), ROYAL, 0.6, ANY.patches(0.38, 210), r -> r.patch("white_wool", 0.25, 22).patch("purple_concrete_powder", 0.12, 14).thing(Shape.BOULDER, "blue_wool", "", 1.2, 1, 5).thing(Shape.BOULDER, "purple_wool", "", 0.6, 1, 4).thing(Shape.TIERS, "white_wool", "light_blue_wool", 0.6, 6, 12));
        });
        look(ANOMALY, "Monolith plain", any, false, List.of(BLACK, WHITE), List.of(SPACE_RED, SPACE_BLUE), d -> {
            d.forms(NEEDLES, MAZE, BASIN);
            d.land(52, 62, 100, 320).hills(3, 60).terrace(12);
            d.stamps("monoliths", Kind.STACK, 90, 0.7).size(9, 14, 4.5, 62).wobble(0.02).paint(Zone.TOP, d.other(WHITE, BLACK).under(), 70, 1).landmark(13, 17, 64);
            d.stamps("plinths", Kind.MESA, 240, 0.5).size(26, 60, 0.6, 24).wobble(0.02).paint(Zone.SIDE, Dressing.BANDS, 26, 1).lay();
            d.patch(d.palette.light(), 0.3, 60).grove(Shape.PILLARS, d.other(WHITE, BLACK).under(), "", 0.9, 4, 16, 0.5, 120).thing(Shape.SHARD, "crying_obsidian", "purple_stained_glass", 0.3, 4, 12);
            d.region("Opposite court", d.other(WHITE, BLACK), SPACE_BLUE, 0.7, ANY.patches(0.4, 240), r -> r.patch(r.palette.light(), 0.3, 40).thing(Shape.PILLARS, r.palette.under(), "", 1.1, 4, 18).thing(Shape.ARCH, r.palette.under(), "", 0.15, 8, 15));
            d.region("Red signal", NIGHT, SPACE_RED, 1, ANY.patches(0.34, 200), r -> r.patch("red_concrete", 0.14, 10).patch("black_concrete", 0.25, 30).thing(Shape.SHARD, "red_concrete", "red_stained_glass", 1.4, 3, 14).thing(Shape.BOULDER, "obsidian", "", 0.6, 1, 4));
        });
        look(ANOMALY, "Lantern dark", any, true, List.of(NIGHT, JADE), List.of(VOID, SPACE_BLUE), d -> {
            d.forms(SINKS, RIFT, NEEDLES);
            d.land(48, 66, 102, 220).hills(7, 40).peaks(40, 0.4);
            d.stamps("hollows", Kind.PIT, 110, 0.5).size(12, 28, 0.8, 18).wobble(0.25).field(0.6, 260).paint(Zone.FLOOR, "verdant_froglight", 1, 0.25).paint(Zone.WALL, Dressing.BANDS, 4, 1).fill("water", 0.5).lay();
            d.stamps("horns", Kind.STACK, 80, 0.5).size(9, 14, 3, 42).field(0.4, 240).paint(Zone.TOP, Dressing.BANDS, 50, 1).landmark(13, 17, 48);
            d.patch("deepslate", 0.25, 26).patch(d.palette.light(), 0.15, 20).thing(Shape.BULB, "stripped_dark_oak_wood", "pearlescent_froglight", 1.5, 5, 13).thing(Shape.UMBRELLA, "stripped_dark_oak_wood", "purple_wool", 0.5, 8, 15).thing(Shape.BOULDER, "deepslate", "", 0.5, 1, 3);
            d.region("Green lamps", d.other(JADE, NIGHT), AURORA, 0.7, ANY.patches(0.36, 210), r -> r.patch("dark_prismarine", 0.3, 22).thing(Shape.CAP, "stripped_warped_hyphae", "verdant_froglight", 1.3, 5, 12).thing(Shape.BULB, "stripped_warped_hyphae", "verdant_froglight", 0.8, 3, 8).thing(Shape.COVER, "sea_pickle", "", 1, 1, 1));
            d.region("Ember lamps", SOOT, EMBER, 0.7, ANY.patches(0.38, 210), r -> r.patch("magma_block", 0.1, 10).patch("black_terracotta", 0.25, 24).thing(Shape.BRANCHES, "stripped_dark_oak_wood", "ochre_froglight", 1.2, 5, 12).thing(Shape.BULB, "stripped_dark_oak_wood", "ochre_froglight", 0.8, 4, 10));
        });
        look(ANOMALY, "Hive world", any, true, List.of(COMB, GOLD), List.of(GOLDEN, LIME), d -> {
            d.forms(SINKS, NEEDLES, MAZE);
            d.land(54, 68, 104, 240).hills(5, 36);
            d.stamps("cells", Kind.PIT, 34, 0.9).size(9, 13, 1, 14).wobble(0.04).field(0.6, 320).paint(Zone.FLOOR, "orange_concrete", 2, 1).paint(Zone.WALL, "honeycomb_block", 3, 1).lay();
            d.stamps("hives", Kind.DOME, 240, 0.55).size(24, 44, 1.5, 60).wobble(0.05).paint(Zone.TOP, Dressing.BANDS, 5, 1).landmark(28, 38, 58);
            d.patch("yellow_concrete", 0.2, 18).patch(d.palette.under(), 0.25, 26).thing(Shape.BULB, "honeycomb_block", "shroomlight", 0.9, 4, 10).thing(Shape.PILLARS, "honeycomb_block", "", 0.7, 3, 11).thing(Shape.BOULDER, "orange_terracotta", "", 0.4, 1, 3);
            d.region("Meadow", GRASS, MINT, 0.6, ANY.patches(0.36, 210), r -> r.patch("moss_block", 0.25, 22).patch("yellow_concrete", 0.08, 8).thing(Shape.ROUND, "birch_wood", "flowering_azalea_leaves", 1.3, 6, 12).thing(Shape.COVER, "dandelion", "", 12, 1, 1).thing(Shape.COVER, "short_grass", "", 8, 1, 1));
            d.region("Wax country", d.other(SALT, PALE), PEACH, 0.6, ANY.patches(0.38, 210), r -> r.patch("honeycomb_block", 0.2, 16).patch("yellow_terracotta", 0.2, 24).thing(Shape.PILLARS, "smooth_quartz", "", 1.2, 3, 12).thing(Shape.CAP, "smooth_quartz", "honeycomb_block", 0.8, 5, 12));
        });
    }

    private static Draft dunes(Draft d) {
        String light = d.palette.light();
        d.stamps("great dunes", Kind.RIDGE, 260, 0.8).size(110, 200, 0.14, 22).wobble(0.25).width(0.2).lay();
        return d.stamps("dunes", Kind.RIDGE, 112, 0.75).size(40, 90, 0.13, 8).wobble(0.2).width(0.2).paint(Zone.TOP, light, 1, 0.3).lay();
    }

    private static Draft isles(Draft d, String bed) {
        return d.sea("water", 74).bed(bed);
    }
}

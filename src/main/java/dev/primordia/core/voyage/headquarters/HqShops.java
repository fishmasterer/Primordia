package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.Spice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The two shops of each kind of headquarters, in its Exchange, open to anybody. Each kind sells what it is good at, so where a
 * thing is to be had is worth knowing. Prices are credits, by a licence's 1,600, which is about one job's pay. Pure.
 */
public final class HqShops {
    private HqShops() {}

    /** Shops in every headquarters. */
    public static final int EACH = 2;
    /** How many wares of other shops a Trader's dealer has in a day. */
    public static final int DEALS = 6;
    /** What a spice costs at a Trader's cellar, of its worth: a post's good day still pays more. */
    public static final double SPICE = 1.5;

    /**
     * Something for sale.
     *
     * @param item an item's id, and for a potion or an enchanted book what is in it after a #
     */
    public record Ware(String item, int count, int price) {}

    /** @param id what its words in the language file are under */
    public record Shop(String id, List<Ware> wares) {}

    private static Ware ware(String item, int count, int price) {
        return new Ware(item.indexOf(':') < 0 ? "minecraft:" + item : item, count, price);
    }

    /** The shops of a kind, but for a Trader's: its cellar has {@link #spice} and its dealer {@link #deals}. */
    private static final List<List<Shop>> SHOPS = List.of(
            List.of(new Shop("spices", List.of()), new Shop("dealer", List.of())),
            List.of(new Shop("parts", List.of(ware("iron_block", 4, 1_000), ware("copper_block", 4, 800), ware("diamond", 4, 1_200), ware("blaze_rod", 8, 800), ware("ender_pearl", 8, 800), ware("obsidian", 16, 400))),
                    new Shop("tools", List.of(ware("diamond_pickaxe", 1, 800), ware("diamond_axe", 1, 800), ware("diamond_shovel", 1, 400), ware("scaffolding", 32, 200), ware("lantern", 16, 300), ware("anvil", 1, 600)))),
            List.of(new Shop("books", List.of(ware("enchanted_book#minecraft:efficiency", 1, 1_600), ware("enchanted_book#minecraft:unbreaking", 1, 1_600), ware("enchanted_book#minecraft:mending", 1, 3_200), ware("enchanted_book#minecraft:silk_touch", 1, 1_600), ware("experience_bottle", 16, 1_000), ware("bookshelf", 4, 300))),
                    new Shop("instruments", List.of(ware("spyglass", 1, 200), ware("compass", 1, 150), ware("clock", 1, 200), ware("recovery_compass", 1, 1_200), ware("ender_eye", 4, 800), ware("end_rod", 16, 400)))),
            List.of(new Shop("gifts", List.of(ware("primordia:gift_bundle", 4, 400), ware("cake", 1, 150), ware("golden_apple", 1, 400), ware("pink_petals", 16, 150), ware("painting", 4, 150), ware("flower_pot", 8, 100))),
                    new Shop("rooms", List.of(ware("red_carpet", 16, 150), ware("blue_carpet", 16, 150), ware("quartz_block", 16, 300), ware("sea_lantern", 8, 500), ware("chiseled_bookshelf", 4, 250), ware("decorated_pot", 2, 150)))),
            List.of(new Shop("arms", List.of(ware("diamond_sword", 1, 800), ware("shield", 1, 200), ware("crossbow", 1, 300), ware("diamond_helmet", 1, 1_000), ware("diamond_chestplate", 1, 1_600), ware("diamond_leggings", 1, 1_400))),
                    new Shop("rations", List.of(ware("cooked_beef", 16, 200), ware("golden_carrot", 16, 600), ware("arrow", 64, 300), ware("spectral_arrow", 32, 400), ware("primordia:pack_ration", 8, 200), ware("tnt", 8, 600)))),
            List.of(new Shop("candles", List.of(ware("candle", 16, 200), ware("white_candle", 16, 200), ware("soul_lantern", 8, 200), ware("bell", 1, 800), ware("lodestone", 1, 1_200), ware("glowstone", 8, 300))),
                    new Shop("healer", List.of(ware("potion#minecraft:strong_healing", 2, 300), ware("potion#minecraft:long_regeneration", 2, 400), ware("splash_potion#minecraft:strong_healing", 2, 400), ware("golden_apple", 2, 700), ware("milk_bucket", 1, 100), ware("totem_of_undying", 1, 4_000)))),
            List.of(new Shop("seeds", List.of(ware("bone_meal", 32, 200), ware("torchflower_seeds", 4, 400), ware("pitcher_pod", 4, 400), ware("mangrove_propagule", 4, 200), ware("azalea", 4, 200), ware("moss_block", 16, 200))),
                    new Shop("beasts", List.of(ware("name_tag", 1, 300), ware("saddle", 1, 400), ware("lead", 2, 150), ware("hay_block", 8, 200), ware("sniffer_egg", 1, 2_400), ware("turtle_egg", 2, 500)))),
            List.of(new Shop("music", List.of(ware("primordia:reed_flute", 1, 200), ware("primordia:tusk_horn", 1, 300), ware("jukebox", 1, 500), ware("note_block", 8, 200), ware("music_disc_cat", 1, 600), ware("music_disc_otherside", 1, 1_200))),
                    new Shop("feast", List.of(ware("firework_rocket", 16, 200), ware("cookie", 32, 150), ware("pumpkin_pie", 8, 150), ware("honey_bottle", 8, 200), ware("glow_berries", 16, 150), ware("cake", 1, 150)))));

    public static List<Shop> of(HqKind kind) {
        return SHOPS.get(kind.ordinal());
    }

    /** What a lot of a spice costs. */
    public static int spice(Spice s) {
        return (int) Math.round(s.base * SPICE);
    }

    /** What a dealer has from the other kinds' shops on a day: another choice each day, the same for everyone. */
    public static List<Ware> deals(long seed, long day) {
        List<Ware> all = new ArrayList<>();
        SHOPS.forEach(two -> two.forEach(s -> all.addAll(s.wares())));
        Collections.shuffle(all, new Random(seed * 31 + day));
        return all.stream().distinct().limit(DEALS).toList();
    }
}

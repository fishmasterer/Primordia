package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Nether rival camps (Nether integration design, step 3): one or two rival tribes of Nether-native species live below
 * the player's village, placed from the Totem by the 8 to 1 rule, so a portal lit in the village opens near them. The
 * first appears when one of the tribe's players first enters the Nether; a second once the first is won. They never
 * raid through portals, they barter Nether goods for Overworld ones, and they are never needed for the town.
 */
public final class NetherCampRules {
    private NetherCampRules() {}

    /** The Nether's dimension id. */
    public static final String NETHER = "minecraft:the_nether";
    /** At most this many Nether rivals per tribe. */
    public static final int MAX = 2;
    /** How far from the spot under the Totem a Nether camp is first looked for, in Nether blocks. */
    public static final int MIN_DISTANCE = 24, MAX_DISTANCE = 56;
    /** How far the site search goes from the spot under the Totem before giving up for now. */
    public static final int SEARCH_RADIUS = 112, SEARCH_STEP = 16;
    /** The camp's floor must sit above the lava sea and well below the roof. */
    public static final int FLOOR_MIN = 34, FLOOR_MAX = 100;
    /** Head room cleared over a Nether camp's floor (tall warped huts need about ten). */
    public static final int CLEAR_ABOVE = 12;
    /** Barter trades a Nether rival makes per day. */
    public static final int TRADES_PER_DAY = 6;

    /** The Nether spot under an Overworld position: one Nether block is eight Overworld blocks. */
    public static int below(int overworld) {
        return Math.floorDiv(overworld, 8);
    }

    /** How many Nether rivals a tribe should have: one at first, a second once the first is won. */
    public static int due(int have, int won) {
        if (have == 0) return 1;
        return Math.min(MAX, Math.max(have, won >= 1 ? 2 : 1));
    }

    /** Where to look for Nether rival {@code n} (0 or 1) first: a ring round the spot under the Totem, the two apart. */
    public static RivalRules.Spot spot(int n, int anchorX, int anchorZ, Random rng) {
        double angle = rng.nextDouble() * Math.PI * 2 + n * Math.PI;
        int d = MIN_DISTANCE + rng.nextInt(MAX_DISTANCE - MIN_DISTANCE + 1);
        return new RivalRules.Spot(anchorX + (int) Math.round(Math.cos(angle) * d), anchorZ + (int) Math.round(Math.sin(angle) * d));
    }

    /** Other sites to try, nearest first: rings round the spot under the Totem, eight to a ring, each turned a little. */
    public static List<RivalRules.Spot> candidates(int anchorX, int anchorZ) {
        List<RivalRules.Spot> out = new ArrayList<>();
        for (int d = SEARCH_STEP; d <= SEARCH_RADIUS; d += SEARCH_STEP)
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4 + d * 0.37;
                out.add(new RivalRules.Spot(anchorX + (int) Math.round(Math.cos(a) * d), anchorZ + (int) Math.round(Math.sin(a) * d)));
            }
        return out;
    }

    /** A Nether good a Nether rival barters: quartz, glowstone, wart, magma cream, blackstone (item id and count). */
    public record Good(String item, int count) {}

    public static final List<Good> GOODS = List.of(new Good("minecraft:quartz", 8), new Good("minecraft:glowstone_dust", 8),
            new Good("minecraft:nether_wart", 4), new Good("minecraft:magma_cream", 2), new Good("minecraft:blackstone", 16));

    /** The good a rival hands over for its {@code n}th trade on {@code day}: rotates, offset by the rival's seed. */
    public static Good goodOn(long seed, long day, int n) {
        return GOODS.get((int) Math.floorMod(seed + day * 3 + n, (long) GOODS.size()));
    }

    /**
     * What a Nether rival asks for each day: Overworld goods the Nether lacks (wood, hay and crops, wool, a bucket of
     * water) and the food its diet eats.
     */
    public static List<RivalRules.Ask> asksFor(dev.primordia.core.progress.Diet diet) {
        return switch (diet) {
            case HERBIVORE -> List.of(RivalRules.Ask.WOOD, RivalRules.Ask.CROPS, RivalRules.Ask.WOOL, RivalRules.Ask.WATER, RivalRules.Ask.BERRIES);
            case CARNIVORE -> List.of(RivalRules.Ask.MEAT, RivalRules.Ask.WOOD, RivalRules.Ask.WOOL, RivalRules.Ask.WATER, RivalRules.Ask.FISH);
            case OMNIVORE -> List.of(RivalRules.Ask.MEAT, RivalRules.Ask.WOOD, RivalRules.Ask.CROPS, RivalRules.Ask.WATER, RivalRules.Ask.WOOL);
            case NONE -> List.of(RivalRules.Ask.WOOD, RivalRules.Ask.WOOL, RivalRules.Ask.WATER, RivalRules.Ask.CROPS);
        };
    }

    /** The barter price in Overworld goods for one lot, by kind: 8 wood, 8 crops or a hay bale, 4 wool, 1 water bucket. */
    public static int price(RivalRules.Ask kind, boolean hayBale) {
        return switch (kind) {
            case WOOD, CROPS -> hayBale ? 1 : 8;
            case WOOL -> 4;
            case WATER -> 1;
            default -> 0;
        };
    }
}

package dev.primordia.core.tribe;

import dev.primordia.core.progress.Diet;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The numbers behind rival tribes, from the Tribe stage spec ("The goal: rival tribes"). Counts, sizes and spawn
 * distance come from {@link RivalsConfig} so a datapack can tune them; the rest are invented and checked at the
 * play-test checkpoints unless a source is named.
 */
public final class RivalRules {
    private RivalRules() {}

    /** DNA for winning a rival, the same on every route so peaceful play is never the weaker choice. */
    public static final int WIN_DNA = 150;

    // ---- raid (Spore wiki: guards, Totem, chief who returns until the Totem is gone) ---------------------------
    /** A defeated rival chief returns after this long while their Totem still stands (3 minutes). */
    public static final long CHIEF_RETURN_TICKS = 3 * 60 * 20;
    /**
     * A rival chief has twice its wild body's health, and never less than {@link #CHIEF_MIN_HEALTH} with
     * {@link #CHIEF_MIN_ARMOUR} armour (Tribe playtest, Dec 2026: a small-bodied chief went down to three sword
     * hits). The floor makes the chief a fight of about eight hits for the strongest body with a sword, more for
     * an ordinary one, before crits, lunges and kin help.
     */
    public static final double CHIEF_HEALTH_MULTIPLIER = 2.0, CHIEF_MIN_HEALTH = 80, CHIEF_MIN_ARMOUR = 4;

    /** Max health a chief adds on top of its body's (wild) health. */
    public static double chiefHealthBonus(double bodyHealth) {
        return Math.max(bodyHealth * (CHIEF_HEALTH_MULTIPLIER - 1), CHIEF_MIN_HEALTH - bodyHealth);
    }

    /** Armour a chief adds on top of its body's own. */
    public static double chiefArmourBonus(double bodyArmour) {
        return Math.max(0, CHIEF_MIN_ARMOUR - bodyArmour);
    }
    /** Spore's Normal difficulty sends about 4 to 6 raiders. */
    public static final int RAID_MIN = 4, RAID_MAX = 6;
    /** Food points one theft from a rival's store takes; each regrown member costs {@link #REGROW_FOOD}. */
    public static final int STEAL_FOOD = 20, REGROW_FOOD = 40;

    // ---- trade ---------------------------------------------------------------------------------------------
    /**
     * Deliveries that make an ally. Traders take about 30 minutes per rival at one every {@link #DELIVERY_GAP_TICKS};
     * the chief carrying loads in person takes as long as gathering them (core gameplay plan, step 2: "play the
     * routes, don't wait for them").
     */
    public static final int ALLY_DELIVERIES = 6;
    /** A Trader's delivery counts at most once every 5 minutes; extras are thanks, not progress. */
    public static final long DELIVERY_GAP_TICKS = 5 * 60 * 20;
    /**
     * Items of today's ask the chief carries for one delivery by hand, which counts at once with no gap. A load is a
     * real errand (six loads of meat are a hunt), so a hand-carried route is effort, not a spammed click.
     */
    public static final int HAND_LOAD = 16;

    /** The hand load for an ask: water buckets don't stack, so a load of water is a few buckets. */
    public static int handLoad(Ask ask) {
        return ask == Ask.WATER ? 3 : HAND_LOAD;
    }
    /** Food points a day a won trade route adds to the tribe. */
    public static final int ROUTE_FOOD_PER_DAY = 15;
    /**
     * Food points a Trader takes from the tribe's store for one delivery. Traders set out by day whenever a route's
     * next delivery can count, one rival each, and never to a hostile one (Civilization's trade caravans: a route
     * costs goods, and you can't trade with someone you're at war with).
     */
    public static final int DELIVERY_FOOD = 10;
    /** What a rival can ask a Trader to carry. The day's ask rotates through the ones its diet allows. */
    public enum Ask { MEAT, FISH, BERRIES, CROPS, WOOD, STONE, WOOL, BONES, WATER }

    // ---- the chief's trials ---------------------------------------------------------------------------------
    /**
     * Trials that win a rival. They run back to back, one of each kind in turn (core gameplay plan, step 2: the old
     * one-per-half-day gate made the route 25 minutes of waiting).
     */
    public static final int TRIALS_TO_WIN = 3;
    /** After a failed trial the chief needs a short breather before the next try (1 minute); a Drum Circle or banked goodwill skips it. */
    public static final long TRIAL_RETRY_TICKS = 60 * 20;
    /** Seconds to stand through a bluff charge without striking, and how far the chief may back off. */
    public static final int BLUFF_SECONDS = 20;
    public static final double BLUFF_RANGE = 16;
    /** Time to defeat the alpha threatening the camp, and how far from the camp it appears. */
    public static final int ALPHA_TICKS = 3 * 60 * 20, ALPHA_DISTANCE = 12;
    /** How far from its camp the chief may go before a running trial fails. */
    public static final double TRIAL_RANGE = 64;
    public enum Trial { FAVOURITE_FOOD, DEFEAT_ALPHA, STAND_GROUND }

    /** How a bluff charge ended: still going, passed, or failed by striking or backing away. */
    public enum Bluff { GOING, PASSED, STRUCK, BACKED_OFF }

    public static Bluff bluff(int ticksStood, boolean struck, double distanceFromCamp) {
        if (struck) return Bluff.STRUCK;
        if (distanceFromCamp > BLUFF_RANGE) return Bluff.BACKED_OFF;
        return ticksStood >= BLUFF_SECONDS * 20 ? Bluff.PASSED : Bluff.GOING;
    }

    /**
     * The food item a rival's chief favours, as a vanilla item id: one of three for its diet, picked by its seed, so
     * the chief reads the rival to know what to bring.
     */
    public static String favouriteFood(Diet diet, long seed) {
        List<String> foods = switch (diet) {
            case HERBIVORE -> List.of("minecraft:sweet_berries", "minecraft:melon_slice", "minecraft:carrot");
            case CARNIVORE -> List.of("minecraft:cooked_beef", "minecraft:cooked_porkchop", "minecraft:cooked_mutton");
            case OMNIVORE -> List.of("minecraft:cooked_salmon", "minecraft:honey_bottle", "minecraft:cooked_chicken");
            case NONE -> List.of("minecraft:glow_berries");
        };
        return foods.get((int) Math.floorMod(seed, (long) foods.size()));
    }

    // ---- gifts (Spore: gifts help, and fade) ----------------------------------------------------------------
    /** Goodwill from food the chief carries in, its cap, and the share lost each day. */
    public static final int GOODWILL_PER_GIFT = 10, GOODWILL_MAX = 40, GOODWILL_FADE_PERCENT = 25;
    /** Banked goodwill a route spends for its small help (one fewer guard, a forgiven missed day, a free retry). */
    public static final int GOODWILL_HELP = 20;

    // ---- stance (from the relations ledger meter, -100..100) --------------------------------------------------
    public enum Mood { FRIENDLY, WARY, HOSTILE }
    /** Meter changes: a delivery, a passed trial, a gift, and an attack on their camp. */
    public static final int METER_DELIVERY = 6, METER_TRIAL = 15, METER_GIFT = 4, METER_ATTACK = -25;

    /**
     * Gifts warm a rival but can't win it (playtest: "I can just spam food at their Totem to ally with them"): only
     * {@link #GIFTS_PER_DAY} a day count, and gifts alone lift the relation no higher than {@link #GIFT_METER_CAP},
     * short of an alliance. Trade and trials carry it the rest of the way.
     */
    public static final int GIFTS_PER_DAY = 3, GIFT_METER_CAP = 55;

    /** How a gift is taken: counted, counted but past what gifts alone can do, or one too many today. */
    public enum GiftTaken { COUNTS, CAPPED, TOO_MANY }

    public static GiftTaken giftTaken(int giftsToday, int meter) {
        if (giftsToday >= GIFTS_PER_DAY) return GiftTaken.TOO_MANY;
        return meter >= GIFT_METER_CAP ? GiftTaken.CAPPED : GiftTaken.COUNTS;
    }

    /** The meter a counted gift adds, never past {@link #GIFT_METER_CAP}. */
    public static int giftMeter(int meter, int delta) {
        return Math.max(0, Math.min(delta, GIFT_METER_CAP - meter));
    }

    public static Mood mood(int meter) {
        if (meter <= -50) return Mood.HOSTILE;
        if (meter < 10) return Mood.WARY;
        return Mood.FRIENDLY;
    }

    /** Only hostile rivals steal food and raid at night. */
    public static boolean raids(int meter) {
        return mood(meter) == Mood.HOSTILE;
    }

    /**
     * How many rivals should exist for a tribe of this population: all of them by the release size, which is 1 in the
     * built-in settings so every rival settles at founding and the chief picks a target from the first minute
     * (core gameplay plan, step 2). A datapack with a higher release size still gets one rival first.
     */
    public static int due(RivalsConfig c, int population) {
        if (population <= 0) return 0;
        return population >= c.releasePopulation() ? c.count() : Math.min(1, c.count());
    }

    /** Starting members of rival number {@code index} (0-based); the last size repeats if the list is short. */
    public static int size(RivalsConfig c, int index) {
        List<Integer> s = c.sizes();
        return s.isEmpty() ? 6 : s.get(Math.min(Math.max(0, index), s.size() - 1));
    }

    /** Where to look for rival {@code index}'s camp: a ring around the Totem, the rivals spread evenly round it. */
    public record Spot(int x, int z) {}

    public static Spot campSpot(RivalsConfig c, int index, int totemX, int totemZ, RandomGenerator rng) {
        double base = rng.nextDouble() * Math.PI * 2;
        double angle = base + index * (Math.PI * 2 / Math.max(3, c.count())) + (rng.nextDouble() - 0.5) * 0.6;
        int span = Math.max(0, c.maxDistance() - c.minDistance());
        int d = c.minDistance() + (span == 0 ? 0 : rng.nextInt(span + 1));
        return ringPoint(c, totemX, totemZ, angle, d);
    }

    /**
     * The block nearest the point {@code d} out from the Totem at {@code angle} that still lies inside the ring. Rounding x
     * and z on their own can pull a spot at the minimum distance up to 0.7 blocks inside it, so the four whole-block
     * corners round the exact point are tried, nearest first, and the first one inside the ring wins.
     */
    public static Spot ringPoint(RivalsConfig c, int totemX, int totemZ, double angle, double d) {
        double ex = Math.cos(angle) * d, ez = Math.sin(angle) * d;
        Spot best = new Spot(totemX + (int) Math.round(ex), totemZ + (int) Math.round(ez));
        double bestGap = Double.MAX_VALUE;
        for (double ox : new double[]{Math.floor(ex), Math.ceil(ex)})
            for (double oz : new double[]{Math.floor(ez), Math.ceil(ez)}) {
                double r = Math.hypot(ox, oz), gap = Math.hypot(ox - ex, oz - ez);
                if (r >= c.minDistance() && r <= c.maxDistance() && gap < bestGap) {
                    bestGap = gap;
                    best = new Spot(totemX + (int) ox, totemZ + (int) oz);
                }
            }
        return best;
    }

    /** Whether a spot is a fair distance from the Totem (horizontal). */
    public static boolean inRing(RivalsConfig c, int totemX, int totemZ, int x, int z) {
        double d = Math.hypot(x - totemX, z - totemZ);
        return d >= c.minDistance() && d <= c.maxDistance();
    }

    /** A raid party: 4 to 6, never more than the rival has. */
    public static int raidSize(int members, RandomGenerator rng) {
        return Math.min(members, RAID_MIN + rng.nextInt(RAID_MAX - RAID_MIN + 1));
    }

    /** The asks a rival of this diet makes, in rotation order. */
    public static List<Ask> asksFor(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> List.of(Ask.BERRIES, Ask.WOOD, Ask.CROPS, Ask.STONE, Ask.WOOL);
            case CARNIVORE -> List.of(Ask.MEAT, Ask.WOOD, Ask.FISH, Ask.STONE, Ask.BONES);
            case OMNIVORE -> List.of(Ask.MEAT, Ask.BERRIES, Ask.WOOD, Ask.FISH, Ask.CROPS, Ask.STONE);
            case NONE -> List.of(Ask.WOOD, Ask.STONE, Ask.WOOL, Ask.BONES);
        };
    }

    /** What the rival asks for on {@code day}: rotates daily, offset by the rival's seed so rivals differ. */
    public static Ask askOn(Diet diet, long seed, long day) {
        List<Ask> asks = asksFor(diet);
        return asks.get((int) Math.floorMod(day + seed, (long) asks.size()));
    }

    /**
     * The trial the rival chief sets after {@code passed} trials: suited to its species, so a no-mouth rival never asks
     * for food, and stepping through the kinds so three in a row are one of each (two kinds repeat the first).
     */
    public static Trial trialOn(Diet diet, long seed, long passed) {
        List<Trial> list = diet == Diet.NONE ? List.of(Trial.DEFEAT_ALPHA, Trial.STAND_GROUND) : List.of(Trial.values());
        return list.get((int) Math.floorMod(passed + seed, (long) list.size()));
    }

    /** Goodwill after one day of fading. */
    public static int fade(int goodwill) {
        return Math.max(0, goodwill - (goodwill * GOODWILL_FADE_PERCENT + 99) / 100);
    }

    /**
     * Whether a rival member may target this player. Spawnlings and micro-swimmers are never targets (the stage
     * rules' no-harm rule). Otherwise only the tribe the rival belongs to, and its teammates who live in it, are in
     * play; a creature-stage player passing by is left alone unless they strike first.
     */
    public static boolean mayTarget(boolean spawnling, boolean inRivalsTribe, boolean struckFirst) {
        if (spawnling) return false;
        return inRivalsTribe || struckFirst;
    }
}

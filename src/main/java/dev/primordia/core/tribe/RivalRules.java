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

    /** How many chunks round a rival's camp chunk are its land: no one founds a tribe or places a Nest there. */
    public static final int CAMP_LAND_CHUNKS = 1;

    /** Whether block {@code x, z} is on the land of a camp at block {@code campX, campZ} (same dimension). */
    public static boolean onCampLand(int campX, int campZ, int x, int z) {
        return Math.abs((campX >> 4) - (x >> 4)) <= CAMP_LAND_CHUNKS && Math.abs((campZ >> 4) - (z >> 4)) <= CAMP_LAND_CHUNKS;
    }

    /** DNA for winning a rival, the same on every route so peaceful play is never the weaker choice. */
    public static final int WIN_DNA = 150;

    // ---- raid (Spore wiki: guards, Totem, chief who returns until the Totem is gone) ---------------------------
    /** A defeated rival chief returns after this long while their Totem still stands (3 minutes). */
    public static final long CHIEF_RETURN_TICKS = 3 * 60 * 20;
    /**
     * A rival chief has twice its wild body's health, and never less than {@link #CHIEF_MIN_HEALTH} with
     * {@link #CHIEF_MIN_ARMOUR} armour. The floor makes its champion fight 30 to 45 seconds for a level-3 player in
     * iron with three kin, by {@code FightModel} in the core tests. (It was 80 when a chief had no fight of its own.)
     */
    public static final double CHIEF_HEALTH_MULTIPLIER = 2.0, CHIEF_MIN_HEALTH = 450, CHIEF_MIN_ARMOUR = 6;
    /** And at least this attack: one heavy hit takes 20 to 25% of the health of that same player. */
    public static final double CHIEF_MIN_ATTACK = 6.2;
    /** The floors of a chief whose tribe is won, who fights nobody as a champion; its attack is its body's. */
    public static final double WON_CHIEF_MIN_HEALTH = 80, WON_CHIEF_MIN_ARMOUR = 4;

    /** Max health a chief adds on top of its body's (wild) health. */
    public static double chiefHealthBonus(double bodyHealth, boolean won) {
        return Math.max(bodyHealth * (CHIEF_HEALTH_MULTIPLIER - 1), (won ? WON_CHIEF_MIN_HEALTH : CHIEF_MIN_HEALTH) - bodyHealth);
    }

    /** Armour a chief adds on top of its body's own. */
    public static double chiefArmourBonus(double bodyArmour, boolean won) {
        return Math.max(0, (won ? WON_CHIEF_MIN_ARMOUR : CHIEF_MIN_ARMOUR) - bodyArmour);
    }

    /** Attack a chief adds on top of its body's own. */
    public static double chiefAttackBonus(double bodyAttack, boolean won) {
        return won ? 0 : Math.max(0, CHIEF_MIN_ATTACK - bodyAttack);
    }
    /** Spore's Normal difficulty sends about 4 to 6 raiders. */
    public static final int RAID_MIN = 4, RAID_MAX = 6;
    /** Food points one theft from a rival's store takes; each regrown member costs {@link #REGROW_FOOD}. */
    public static final int STEAL_FOOD = 20, REGROW_FOOD = 40;

    // ---- the tribes that are left get tougher (Spore: later rivals carry better tools) ----------------------------
    /**
     * Each rival tribe won makes the ones still unwon stronger by this share of health and damage: their camp members,
     * their chief and their raiders. Invented, checked at the next play-test.
     */
    public static final double TOUGHER_PER_WIN = 0.10;
    /** From this many tribes won, raiders carry fire: a raid that reaches the Totem also burns a hut. */
    public static final int TORCH_WINS = 2;
    /** Share of a hut's blocks a torch burns away: enough to wreck it until the builders repair it. */
    public static final double TORCH_SHARE = 0.35;

    /** The health and damage bonus of unwon rivals once the player's tribe has won {@code won} others. */
    public static double tougher(int won) {
        return TOUGHER_PER_WIN * Math.max(0, won);
    }

    /** Extra raiders once {@code won} tribes are won: one more for every two. */
    public static int extraRaiders(int won) {
        return Math.max(0, won) / 2;
    }

    public static boolean torches(int won) {
        return won >= TORCH_WINS;
    }

    /**
     * Room for members a tribe gains for each rival it has won, on top of its Dens (Spore: the village grows with each
     * tribe won). The town still needs the same {@link TribeRules#TOWN_MEMBERS}.
     */
    public static final int ROOM_PER_WIN = 1;

    // ---- trade ---------------------------------------------------------------------------------------------
    /**
     * Route points that fill a trade route (Dec 2026: deals and the pact). A Trader's standing run is a point, at most
     * one every {@link #DELIVERY_GAP_TICKS} and only up to {@link #TRADER_CAP}; the rest comes from the rival's deals
     * ({@link TradeDeals}). A full route doesn't win the rival: it opens the pact with its chief ({@link PactRules}).
     */
    public static final int TRADE_GOAL = 12;
    /** Points Traders' standing runs carry a route to on their own: half of it (playtest: "only a matter of time"). */
    public static final int TRADER_CAP = 6;
    /** A Trader's delivery counts at most once every 5 minutes; extras are thanks, not progress. */
    public static final long DELIVERY_GAP_TICKS = 5 * 60 * 20;
    /**
     * Items in one load of a deal ({@link TradeDeals}): a big order is two. A load is a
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
     * Food points a tribe befriended by music brings as a gift each dusk while the alliance lasts (Spore: allied
     * tribes come over with food). Less than a trade route's, which was worked for with goods.
     */
    public static final int FRIEND_GIFT_FOOD = 10;
    /**
     * Food points a Trader takes from the tribe's store for one delivery. Traders set out by day whenever a route's
     * next delivery can count, one rival each, and never to a hostile one (Civilization's trade caravans: a route
     * costs goods, and you can't trade with someone you're at war with).
     */
    public static final int DELIVERY_FOOD = 10;
    /** What a rival can ask a Trader to carry. The day's ask rotates through the ones its diet allows. */
    public enum Ask { MEAT, FISH, BERRIES, CROPS, WOOD, STONE, WOOL, BONES, WATER }

    // ---- music (the befriending route; the rules of a performance are in MusicRules) --------------------------
    /**
     * Passed performances that befriend a rival. They run back to back. (Saved as "trials": before Dec 2026 this
     * route was the chief's trials, which music replaced after the Tribe playtest.)
     */
    public static final int TRIALS_TO_WIN = 3;
    /** After a failed performance the chief needs a short breather before the next try (1 minute); a Drum Circle or banked goodwill skips it. */
    public static final long TRIAL_RETRY_TICKS = 60 * 20;
    /** A wild alpha sent against an ally's camp appears this far from it and glows this long (Alliances). */
    public static final int ALPHA_TICKS = 3 * 60 * 20, ALPHA_DISTANCE = 12;

    // ---- gifts (Spore: gifts help, and fade) ----------------------------------------------------------------
    /** Goodwill from food the chief carries in, its cap, and the share lost each day. */
    public static final int GOODWILL_PER_GIFT = 10, GOODWILL_MAX = 40, GOODWILL_FADE_PERCENT = 25;
    /** Banked goodwill a route spends for its small help (one fewer guard, a forgiven missed day, a free retry). */
    public static final int GOODWILL_HELP = 20;

    // ---- stance (from the relations ledger meter, -100..100) --------------------------------------------------
    public enum Mood { FRIENDLY, WARY, HOSTILE }
    /** Meter changes: a delivery, a passed performance, a gift, and an attack on their camp. */
    public static final int METER_DELIVERY = 6, METER_TRIAL = 15, METER_GIFT = 4, METER_ATTACK = -25;
    /** Meter changes for one of their guards or raiders falling, and for food taken from their store. */
    public static final int METER_GUARD = -10, METER_THEFT = -15;
    /** Items lifted from a rival camp's barrel in one go that count as a full {@link #METER_THEFT}; fewer cost less. */
    public static final int STORE_FULL_THEFT = 8;
    /** The least a grab from their barrels costs, however small: they saw a hand in their stores. */
    public static final int STORE_THEFT_MIN = -3;

    /**
     * Meter change for {@code items} taken by hand from a rival camp's barrel or chest (or spilled by breaking it):
     * like Spore's tribal stage, raiding a rival's food store is theft. Scales with the haul up to a full theft.
     */
    public static int storeTheftMeter(int items) {
        if (items <= 0) return 0;
        return Math.max(METER_THEFT, Math.min(STORE_THEFT_MIN, METER_THEFT * items / STORE_FULL_THEFT));
    }
    /** A raider killed defending the camp: they came to you, so they take it less hard than a guard killed at home. */
    public static final int METER_RAIDER = -5;
    /** Friendly from here up, hostile from here down, wary between. A rival joins by music only once it is friendly. */
    public static final int FRIEND_METER = 10, HOSTILE_METER = -50;
    /** After a counted gift a hostile camp holds off this long, unless one of them is struck, so there is time to play (1 minute). */
    public static final int FED_TRUCE_TICKS = 60 * 20;

    /** Whether a rival will listen to music: a friendly one always, any other only when fed today (Spore: food first). */
    public static boolean listens(Mood mood, boolean fedToday) {
        return mood == Mood.FRIENDLY || fedToday;
    }

    /**
     * Gifts warm a rival but can't win it (playtest: "I can just spam food at their Totem to ally with them"): only
     * {@link #GIFTS_PER_DAY} a day count, and gifts alone lift the relation no higher than {@link #GIFT_METER_CAP},
     * short of an alliance. Music and trade carry it the rest of the way.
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
        if (meter <= HOSTILE_METER) return Mood.HOSTILE;
        if (meter < FRIEND_METER) return Mood.WARY;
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
     * Where a camp at {@code x, z} may move to, best first: round its own ring at the same distance, 10 degrees at a
     * time to either side, then nearer and further inside the ring, then outside it up to twice as far.
     */
    public static java.util.List<Spot> round(RivalsConfig c, int totemX, int totemZ, int x, int z) {
        double d = Math.hypot(x - totemX, z - totemZ), a0 = Math.atan2(z - totemZ, x - totemX);
        java.util.List<Double> ways = new java.util.ArrayList<>();
        for (int r = c.minDistance(); r <= c.maxDistance(); r += 50) if (Math.abs(r - d) >= 25) ways.add((double) r);
        ways.sort(java.util.Comparator.comparingDouble(r -> Math.abs(r - d)));
        ways.add(0, d);
        for (int r = c.maxDistance() + 50; r <= 2 * c.maxDistance(); r += 50) ways.add((double) r);
        java.util.List<Spot> out = new java.util.ArrayList<>();
        for (double r : ways) for (int k = r == d ? 1 : 0; k <= 18; k++) for (int sign = -1; sign <= 1; sign += 2) {
            if ((k == 0 || k == 18) && sign > 0) continue;
            double a = a0 + sign * k * Math.PI / 18;
            out.add(r <= c.maxDistance() ? ringPoint(c, totemX, totemZ, a, r)
                    : new Spot(totemX + (int) Math.round(Math.cos(a) * r), totemZ + (int) Math.round(Math.sin(a) * r)));
        }
        return out;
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
        return raidSize(members, rng, 0);
    }

    /** A raid party once the player's tribe has won {@code won} others: {@link #extraRaiders} more, if the rival has them. */
    public static int raidSize(int members, RandomGenerator rng, int won) {
        return Math.min(members, RAID_MIN + rng.nextInt(RAID_MAX - RAID_MIN + 1) + extraRaiders(won));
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

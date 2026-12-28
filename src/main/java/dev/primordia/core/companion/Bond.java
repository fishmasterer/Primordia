package dev.primordia.core.companion;

import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * How close a pack member is to its owner (0.13.0). Sources, so the design follows games that tested it:
 * <ul>
 *   <li>ARK imprinting (ark.wiki.gg/wiki/Imprinting): care requests of three kinds (cuddle, walk, a food), no
 *       penalty for a missed one, no decay, and up to +20% stats scaling evenly with the bond.</li>
 *   <li>Pokémon affection (bulbapedia.bulbagarden.net/wiki/Affection): petting and preferred food raise it,
 *       limited by enjoyment (our groom cooldown), and a close partner may survive a lethal hit at 1 HP
 *       (10%, 15%, 25% by level).</li>
 * </ul>
 * No Minecraft imports: the entity stores one of these and calls it with the game time.
 */
public final class Bond {
    public static final int MAX = 100;

    /** Grooming: an empty-hand right-click from the owner, once per cooldown. */
    public static final int GROOM_GAIN = 4;
    public static final long GROOM_COOLDOWN_TICKS = 6000; // 5 minutes
    /** Food: any meal it eats, and more for its favourite. */
    public static final int FOOD_GAIN = 1, FAVOURITE_GAIN = 3;
    /** Meals that build bond per in-game day; more feed it but add no bond. */
    public static final int MEALS_PER_DAY = 2;
    public static final long DAY_TICKS = 24000;
    /** A WALK want is answered by travelling this far (straight line) from where it was asked, like ARK's walk. */
    public static final double WALK_DISTANCE = 20;
    /** Time near its owner: this much every interval. */
    public static final int TOGETHER_GAIN = 1;
    public static final long TOGETHER_INTERVAL_TICKS = 6000;
    /** A care request answered in time. */
    public static final int WANT_GAIN = 12;
    /** A want comes every 15 to 25 minutes and waits five minutes for an answer. */
    public static final long WANT_MIN_GAP_TICKS = 18000, WANT_MAX_GAP_TICKS = 30000, WANT_WINDOW_TICKS = 6000;
    /** The most health and attack a full bond adds (ARK's imprint gives 30%; ours is smaller). */
    public static final double MAX_STAT_BONUS = 0.20;
    /** Chance to hold on at 1 HP instead of going down, by tier (Pokémon affection: 10%, 15%, 25%). */
    public static final double[] HOLD_ON_CHANCE = {0, 0, 0.10, 0.15, 0.25};
    /** Pouch slots (every ARK tame has its own inventory). */
    public static final int POUCH_SLOTS = 18;

    public enum Tier {
        WARY(0), FAMILIAR(20), TRUSTED(45), LOYAL(70), DEVOTED(100);

        public final int from;

        Tier(int from) { this.from = from; }

        public static Tier of(int bond) {
            Tier t = WARY;
            for (Tier x : values()) if (bond >= x.from) t = x;
            return t;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public String title() { return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT); }

        /** The next tier's threshold, or MAX at the top. */
        public int next() { return ordinal() + 1 < values().length ? values()[ordinal() + 1].from : MAX; }
    }

    /** A care request. */
    public enum Want {
        GROOM("wants grooming"), FAVOURITE("is craving %s"), WALK("wants to go for a walk with you (20 blocks)");

        private final String text;

        Want(String text) { this.text = text; }

        public String describe(String favouriteName) { return String.format(Locale.ROOT, text, favouriteName); }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Want parse(String s) {
            for (Want w : values()) if (w.id().equals(s)) return w;
            return null;
        }
    }

    private int value;
    private long lastGroom = Long.MIN_VALUE / 2;
    /** The in-game day of the last meals that counted, and how many counted that day. */
    private long mealDay = Long.MIN_VALUE;
    private int mealsToday;
    private double walkX, walkZ;
    private long togetherTicks;
    private Want want;
    private long wantUntil, nextWant = -1;
    private String favourite = "";
    /** Its keeper has yet to be told its favourite food. Not saved. */
    public boolean tellFavourite;
    /** How much faster it grows fond of them, by their talents. Not saved. */
    public double warmer;
    private double rest;

    public int value() { return value; }

    public Tier tier() { return Tier.of(value); }

    public String favourite() { return favourite; }

    public void setFavourite(String itemId) { favourite = itemId == null ? "" : itemId; }

    /** The current want, or null. */
    public Want want() { return want; }

    /** Adds bond, clamped; returns true when this crosses into a new tier. */
    public boolean add(int amount) {
        Tier before = tier();
        if (amount > 0 && warmer > 0) {
            double all = amount * (1 + warmer) + rest;
            amount = (int) (all + 1e-9);
            rest = all - amount;
        }
        value = Math.max(0, Math.min(MAX, value + amount));
        return tier() != before;
    }

    /** Health and attack multiplier bonus: grows evenly with the bond, like ARK's imprint. */
    public double statBonus() { return MAX_STAT_BONUS * value / MAX; }

    public double holdOnChance() { return HOLD_ON_CHANCE[tier().ordinal()]; }

    // ---- events -----------------------------------------------------------------------------------------

    public boolean canGroom(long now) { return now - lastGroom >= GROOM_COOLDOWN_TICKS; }

    /** Ticks until grooming is ready again (0 when ready). */
    public long groomWait(long now) { return Math.max(0, GROOM_COOLDOWN_TICKS - (now - lastGroom)); }

    /** Returns the bond gained (0 when on cooldown). Also answers a GROOM want. */
    public int groom(long now) {
        if (!canGroom(now)) return 0;
        lastGroom = now;
        return gain(GROOM_GAIN + answer(Want.GROOM, now));
    }

    /** A meal from the owner. Returns the bond gained. Also answers a FAVOURITE want. */
    public int fed(String itemId, long now) {
        boolean fav = !favourite.isEmpty() && favourite.equals(itemId);
        int request = fav ? answer(Want.FAVOURITE, now) : 0;
        // 0.16.3, after Stardew Valley's gift limit (two gifts a week, one a day): only the first meals of a day build
        // bond, so feeding can't be spammed to the top. A requested favourite still counts in full.
        long day = Math.floorDiv(now, DAY_TICKS);
        if (day != mealDay) { mealDay = day; mealsToday = 0; }
        int meal = 0;
        if (mealsToday < MEALS_PER_DAY) {
            mealsToday++;
            meal = fav ? FAVOURITE_GAIN : FOOD_GAIN;
        }
        return gain(meal + request);
    }

    /** Whether today's bond-building meals are used up. */
    public boolean fullToday(long now) {
        return Math.floorDiv(now, DAY_TICKS) == mealDay && mealsToday >= MEALS_PER_DAY;
    }

    /** Where it is now; answers a WALK want once it is far enough from where it asked. Returns the bond gained. */
    public int walkedTo(double x, double z, long now) {
        if (want != Want.WALK) return 0;
        double dx = x - walkX, dz = z - walkZ;
        if (dx * dx + dz * dz < WALK_DISTANCE * WALK_DISTANCE) return 0;
        return gain(answer(Want.WALK, now));
    }

    /** One tick-batch of time; {@code near} means its owner is close. Returns the bond gained. */
    public int passTime(long now, long ticks, boolean near) {
        if (!near) return 0;
        togetherTicks += ticks;
        int gained = 0;
        while (togetherTicks >= TOGETHER_INTERVAL_TICKS) {
            togetherTicks -= TOGETHER_INTERVAL_TICKS;
            gained += gain(TOGETHER_GAIN);
        }
        return gained;
    }

    /**
     * Expires an unanswered want and, when it is time and the owner is near, starts a new one. Returns the new
     * want, or null when nothing started. A creature without a favourite never craves food.
     */
    public Want updateWant(long now, boolean near, Random random) { return updateWant(now, near, random, 0, 0); }

    /** As above; {@code x, z} is where it stands, the start of a walk. */
    public Want updateWant(long now, boolean near, Random random, double x, double z) {
        if (want != null && now > wantUntil) want = null;
        if (nextWant < 0) nextWant = now + gap(random);
        if (want != null || !near || now < nextWant || value >= MAX) return null;
        List<Want> options = new ArrayList<>(List.of(Want.GROOM, Want.WALK));
        if (!favourite.isEmpty()) options.add(Want.FAVOURITE);
        want = options.get(random.nextInt(options.size()));
        wantUntil = now + WANT_WINDOW_TICKS;
        walkX = x;
        walkZ = z;
        nextWant = now + gap(random);
        return want;
    }

    /** Ticks left to answer the current want (0 when none). */
    public long wantTicksLeft(long now) { return want == null ? 0 : Math.max(0, wantUntil - now); }

    private int answer(Want w, long now) {
        if (want != w || now > wantUntil) return 0;
        want = null;
        return WANT_GAIN;
    }

    private int gain(int amount) {
        int before = value;
        add(amount);
        return value - before;
    }

    private static long gap(Random r) {
        return WANT_MIN_GAP_TICKS + (long) (r.nextDouble() * (WANT_MAX_GAP_TICKS - WANT_MIN_GAP_TICKS));
    }

    // ---- favourites -------------------------------------------------------------------------------------

    private static final List<String> PLANTS = List.of("minecraft:sweet_berries", "minecraft:apple", "minecraft:carrot",
            "minecraft:melon_slice", "minecraft:beetroot", "minecraft:glow_berries");
    private static final List<String> MEATS = List.of("minecraft:beef", "minecraft:porkchop", "minecraft:chicken",
            "minecraft:mutton", "minecraft:rabbit", "minecraft:cod", "minecraft:salmon");

    /** Foods a creature with this diet can pick as its favourite (raw, easy to find). */
    public static List<String> favouriteChoices(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> PLANTS;
            case CARNIVORE -> MEATS;
            case OMNIVORE -> { List<String> all = new ArrayList<>(PLANTS); all.addAll(MEATS); yield all; }
            default -> List.of();
        };
    }

    // ---- saving -----------------------------------------------------------------------------------------

    /** Plain fields for the entity's NBT: value, lastGroom, togetherTicks, wantUntil, nextWant, walkX, walkZ. */
    public long[] saveTimes() {
        return new long[] {value, lastGroom, togetherTicks, wantUntil, nextWant, Double.doubleToLongBits(walkX), Double.doubleToLongBits(walkZ),
                mealDay, mealsToday};
    }

    public void load(long[] t, String wantId, String favourite) {
        if (t.length >= 7) {
            value = (int) Math.max(0, Math.min(MAX, t[0]));
            lastGroom = t[1];
            togetherTicks = t[2];
            wantUntil = t[3];
            nextWant = t[4];
            walkX = Double.longBitsToDouble(t[5]);
            walkZ = Double.longBitsToDouble(t[6]);
        }
        if (t.length >= 9) {
            mealDay = t[7];
            mealsToday = (int) t[8];
        }
        want = Want.parse(wantId == null ? "" : wantId);
        setFavourite(favourite);
    }

    public String wantId() { return want == null ? "" : want.id(); }
}

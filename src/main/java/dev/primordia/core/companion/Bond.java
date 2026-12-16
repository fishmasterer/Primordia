package dev.primordia.core.companion;

import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * How close a pack member is to its owner (0.13.0), after ARK's imprinting: grooming, its favourite food, care
 * requests ("wants") and time spent together raise it, and a closer bond makes it stronger and more loyal. No
 * Minecraft imports: the entity stores one of these and calls it with the game time.
 */
public final class Bond {
    public static final int MAX = 100;

    /** Grooming: an empty-hand right-click from the owner, once per cooldown. */
    public static final int GROOM_GAIN = 4;
    public static final long GROOM_COOLDOWN_TICKS = 6000; // 5 minutes
    /** Food: any meal it eats, and more for its favourite. */
    public static final int FOOD_GAIN = 1, FAVOURITE_GAIN = 3;
    /** A kill it makes with its owner nearby, at most once per cooldown. */
    public static final int KILL_GAIN = 1;
    public static final long KILL_COOLDOWN_TICKS = 600;
    /** Time near its owner: this much every interval. */
    public static final int TOGETHER_GAIN = 1;
    public static final long TOGETHER_INTERVAL_TICKS = 6000;
    /** A care request answered in time. */
    public static final int WANT_GAIN = 12;
    /** A want comes every 15 to 25 minutes and waits five minutes for an answer. */
    public static final long WANT_MIN_GAP_TICKS = 18000, WANT_MAX_GAP_TICKS = 30000, WANT_WINDOW_TICKS = 6000;
    /** The most health and attack a full bond adds (ARK's imprint gives 30%; ours is smaller). */
    public static final double MAX_STAT_BONUS = 0.20;
    /** Revive window multiplier from Trusted up. */
    public static final double TRUSTED_REVIVE_MULTIPLIER = 1.5;
    /** A Devoted companion gets back up by itself once per in-game day. */
    public static final long SELF_REVIVE_COOLDOWN_TICKS = 24000;
    /** Pouch slots: one row, two rows from Loyal. */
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
        GROOM("wants grooming"), FAVOURITE("is craving %s"), HUNT("wants to hunt with you");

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
    private long lastGroom = Long.MIN_VALUE / 2, lastKill = Long.MIN_VALUE / 2, lastSelfRevive = Long.MIN_VALUE / 2;
    private long togetherTicks;
    private Want want;
    private long wantUntil, nextWant = -1;
    private String favourite = "";

    public int value() { return value; }

    public Tier tier() { return Tier.of(value); }

    public String favourite() { return favourite; }

    public void setFavourite(String itemId) { favourite = itemId == null ? "" : itemId; }

    /** The current want, or null. */
    public Want want() { return want; }

    /** Adds bond, clamped; returns true when this crosses into a new tier. */
    public boolean add(int amount) {
        Tier before = tier();
        value = Math.max(0, Math.min(MAX, value + amount));
        return tier() != before;
    }

    /** Health and attack multiplier bonus: grows evenly with the bond, like ARK's imprint. */
    public double statBonus() { return MAX_STAT_BONUS * value / MAX; }

    public double reviveMultiplier() { return tier().ordinal() >= Tier.TRUSTED.ordinal() ? TRUSTED_REVIVE_MULTIPLIER : 1.0; }

    public int pouchSlots() { return tier().ordinal() >= Tier.LOYAL.ordinal() ? POUCH_SLOTS : POUCH_SLOTS / 2; }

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
        return gain((fav ? FAVOURITE_GAIN : FOOD_GAIN) + (fav ? answer(Want.FAVOURITE, now) : 0));
    }

    /** A kill with its owner close. Returns the bond gained. Also answers a HUNT want. */
    public int killedWithOwner(long now) {
        int w = answer(Want.HUNT, now);
        if (w == 0 && now - lastKill < KILL_COOLDOWN_TICKS) return 0;
        lastKill = now;
        return gain(KILL_GAIN + w);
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
    public Want updateWant(long now, boolean near, Random random) {
        if (want != null && now > wantUntil) want = null;
        if (nextWant < 0) nextWant = now + gap(random);
        if (want != null || !near || now < nextWant || value >= MAX) return null;
        List<Want> options = new ArrayList<>(List.of(Want.GROOM, Want.HUNT));
        if (!favourite.isEmpty()) options.add(Want.FAVOURITE);
        want = options.get(random.nextInt(options.size()));
        wantUntil = now + WANT_WINDOW_TICKS;
        nextWant = now + gap(random);
        return want;
    }

    /** Ticks left to answer the current want (0 when none). */
    public long wantTicksLeft(long now) { return want == null ? 0 : Math.max(0, wantUntil - now); }

    /** A Devoted companion may get up on its own; this uses the day's chance. */
    public boolean trySelfRevive(long now) {
        if (tier() != Tier.DEVOTED || now - lastSelfRevive < SELF_REVIVE_COOLDOWN_TICKS) return false;
        lastSelfRevive = now;
        return true;
    }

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

    /** Plain fields for the entity's NBT: value, lastGroom, lastKill, lastSelfRevive, togetherTicks, wantUntil, nextWant. */
    public long[] saveTimes() {
        return new long[] {value, lastGroom, lastKill, lastSelfRevive, togetherTicks, wantUntil, nextWant};
    }

    public void load(long[] t, String wantId, String favourite) {
        if (t.length >= 7) {
            value = (int) Math.max(0, Math.min(MAX, t[0]));
            lastGroom = t[1];
            lastKill = t[2];
            lastSelfRevive = t[3];
            togetherTicks = t[4];
            wantUntil = t[5];
            nextWant = t[6];
        }
        want = Want.parse(wantId == null ? "" : wantId);
        setFavourite(favourite);
    }

    public String wantId() { return want == null ? "" : want.id(); }
}

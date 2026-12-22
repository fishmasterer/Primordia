package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * The spice trade's numbers (voyage.md, "Empires and spice", layer 1). As in Spore, a Trade Post buys only three
 * spices, never its own, each at its own price from 0.6 to 3 times the spice's worth, so it pays to look for the post
 * that pays most. On top of Spore: the spice its empire craves is always one of the three
 * and worth half as much again, prices drift a little from day to day, and each lot sold to a post pushes its price
 * for that spice down until the glut clears, so no route can be milked (the anti-grind contract). The choices follow
 * from the world's seed, so every player sees the same post buying the same spices. Pure.
 */
public final class SpiceRules {
    private SpiceRules() {}

    /** Spice items in one lot. Prices are money a lot. */
    public static final int LOT = 4;
    /** Spices each post buys. */
    public static final int WANTED = 3;
    /** Spore's ten price steps for a wanted spice, from 0.6 to 3 times its worth. */
    private static final double[] STEPS = new double[10];
    static {
        for (int i = 0; i < STEPS.length; i++) STEPS[i] = 0.6 + i * (3.0 - 0.6) / (STEPS.length - 1);
    }
    /** What a post asks for its own planet's spice, as a share of its worth (before the day's drift). */
    public static final double NATIVE = 0.5;
    /** What the spice an empire craves is worth at its posts. */
    public static final double CRAVED = 1.5;
    /** What an allied empire's posts pay on top. */
    public static final double ALLIED = 1.25;
    /** Prices drift between these two shares from day to day. */
    public static final double DRIFT_LOW = 0.9, DRIFT_HIGH = 1.1;
    /** Each lot sold lowers a post's price for that spice by this share, down to the floor. */
    public static final double GLUT_STEP = 0.1, GLUT_FLOOR = 0.4;
    /** The most glut a post remembers: the floor is reached here. */
    public static final int GLUT_MAX = 6;
    /** Lots of its own spice a post sells a town each day. */
    public static final int STOCK_PER_DAY = 4;
    /** Spice a colony gathers by hand each dawn, and the most its store holds; each Works makes room for as much again. */
    public static final int GATHERED = 2, STORE = 16;
    /** What a post pays for spice a colony's route brings, as a share of the day's price. */
    public static final double BY_ROUTE = 0.7;
    /** DNA for the first sale of each spice. Later sales pay money only. */
    public static final int FIRST_SALE_DNA = 40;

    /** Today's drift for one spice at one post: the same for everyone, different tomorrow. */
    public static double drift(long seed, String post, Spice s, long day) {
        long h = seed * 0x9E3779B97F4A7C15L ^ ((long) Spice.bare(post).hashCode() << 20) ^ ((long) s.ordinal() << 8) ^ day * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        double unit = (h >>> 11) / (double) (1L << 53);
        return DRIFT_LOW + unit * (DRIFT_HIGH - DRIFT_LOW);
    }

    /**
     * The spices a post buys and the share of its worth each fetches there, before the day's drift: three, never
     * the post's own, and the craved one always among them (at its step times {@link #CRAVED}). The rest are drawn
     * from the seed and the post, so they stay the same for the life of the world.
     *
     * @param own    the spice the post's planet (or star) grows, which it sells and never buys
     * @param craved the spice the post's empire craves
     */
    public static Map<Spice, Double> wants(long seed, String post, Optional<Spice> own, Optional<Spice> craved) {
        long h = mix(seed ^ mix(Spice.bare(post).hashCode()));
        List<Spice> pool = new ArrayList<>();
        for (Spice s : Spice.values()) if (own.filter(o -> o == s).isEmpty() && craved.filter(c -> c == s).isEmpty()) pool.add(s);
        Collections.shuffle(pool, new Random(h));
        List<Spice> picked = new ArrayList<>();
        craved.filter(c -> own.filter(o -> o == c).isEmpty()).ifPresent(picked::add);
        for (Spice s : pool) if (picked.size() < WANTED) picked.add(s);
        Map<Spice, Double> out = new EnumMap<>(Spice.class);
        for (Spice s : picked) {
            double step = STEPS[(int) Math.floorMod(mix(h ^ (s.ordinal() + 1) * 0x9E3779B97F4A7C15L), (long) STEPS.length)];
            out.put(s, craved.filter(c -> c == s).isPresent() ? step * CRAVED : step);
        }
        return out;
    }

    /** The share of the price left after {@code glut} lots sold here lately. */
    public static double glutFactor(int glut) {
        return Math.max(GLUT_FLOOR, 1 - GLUT_STEP * Math.max(0, glut));
    }

    /**
     * What a post pays for one lot, or 0 if it doesn't buy this spice.
     *
     * @param glut   lots of this spice sold here lately ({@link #glutAfterSale}, {@link #glutNextDay})
     * @param allied whether the seller's town is allied with the post's empire
     */
    public static int pays(Spice s, String post, Optional<Spice> own, Optional<Spice> craved, long seed, long day, int glut, boolean allied) {
        Double share = wants(seed, post, own, craved).get(s);
        if (share == null) return 0;
        double p = s.base * share * drift(seed, post, s, day) * glutFactor(glut) * (allied ? ALLIED : 1);
        return Math.max(1, (int) Math.round(p));
    }

    /** What a post asks for one lot of its own planet's spice. It never buys that spice back, so the ask is all. */
    public static int asks(Spice s, String post, long seed, long day, boolean allied) {
        return Math.max(1, (int) Math.round(s.base * NATIVE * drift(seed, post, s, day) * (allied ? ALLIED : 1))) + 1;
    }

    public static int glutAfterSale(int glut, int lots) {
        return Math.min(GLUT_MAX, Math.max(0, glut) + Math.max(0, lots));
    }

    /** A glut clears by a third each dawn. */
    public static int glutNextDay(int glut) {
        return Math.max(0, glut) * 2 / 3;
    }

    public static int glutAfterDays(int glut, long days) {
        for (long i = 0; i < days && glut > 0; i++) glut = glutNextDay(glut);
        return glut;
    }

    /** Lots of its own spice a post still has for a town today. */
    public static int stockLeft(long lastDay, int boughtThatDay, long today) {
        return lastDay == today ? Math.max(0, STOCK_PER_DAY - boughtThatDay) : STOCK_PER_DAY;
    }

    /** Scrambles a number, for choices that follow from a seed. */
    public static long mix(long h) {
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    /** How many generated planets in a hundred grow each spice, in {@link Spice}'s order: the dearer, the fewer. */
    static final int[] SHARE = {24, 24, 17, 17, 8, 7, 3};

    /**
     * The spice of any planet: a story planet's own, or the one a generated planet rolls from the world's seed and its
     * address. Other planets (the End, a datapack's) grow none.
     */
    public static Optional<Spice> of(String planetId, long seed) {
        Optional<Spice> story = Spice.ofPlanet(planetId);
        if (story.isPresent() || dev.primordia.core.galaxy.PlanetId.ofDimension(planetId).isEmpty()) return story;
        int roll = (int) Math.floorMod(mix(seed ^ mix(planetId.hashCode())), 100L);
        for (Spice s : Spice.values()) if ((roll -= SHARE[s.ordinal()]) < 0) return Optional.of(s);
        return Optional.of(Spice.MOONSALT);
    }

    /**
     * Spice the kin of a colony gather by hand each dawn, before any Works. The better the land the more they find,
     * and Dustroot grows only on a Living world.
     */
    public static int gathers(Optional<Spice> spice, TerraRules.Stage stage) {
        if (spice.isEmpty() || spice.get() == Spice.DUSTROOT && stage != TerraRules.Stage.LIVING) return 0;
        return GATHERED + stage.lots;
    }

    /** The store after {@code days} dawns: it fills and then rests, and nothing is thrown away. */
    public static int stored(int stored, long days, int perDawn, int room) {
        int had = Math.max(0, stored);
        return (int) Math.max(had, Math.min(room, had + Math.max(0, days) * Math.max(0, perDawn)));
    }

    /** What a post pays for a lot a route brings, when it pays {@code price} at the counter. */
    public static int byRoute(int price) {
        return Math.max(1, (int) Math.floor(price * BY_ROUTE));
    }
}

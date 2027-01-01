package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * The spice trade's numbers (voyage.md, "Empires and spice", layer 1). As in Spore, a Trade Post buys only three
 * spices, never its own, each at its own price from 0.6 to 3 times the spice's worth, and draws the three and their
 * prices again each time its store refreshes: every day, here. So it pays to look for the post that pays most today. For
 * many players, each lot sold to a post pushes its price for that spice down until the glut clears, and the draw follows
 * from the world's seed and the day, so every player sees the same post buying the same spices and nobody can reroll
 * it. Pure.
 */
public final class SpiceRules {
    private SpiceRules() {}

    /** What a post asks on top for its own spice, so buying and selling at one counter never pays. */
    public static final int MARKUP = 50;
    /** Spice items in one lot. Prices are money a lot. */
    public static final int LOT = 4;
    /** Spices each post buys. */
    public static final int WANTED = 3;
    /** Spore's ten price steps for a wanted spice, from 0.6 to 3 times its worth. */
    private static final double[] STEPS = new double[10];
    static {
        for (int i = 0; i < STEPS.length; i++) STEPS[i] = 0.6 + i * (3.0 - 0.6) / (STEPS.length - 1);
    }
    /** How much a spice of a world just like its own weighs in a post's draw, where each step unlike it weighs 1 more. */
    private static final double ANY_WORLD = 0.5;
    /** What a post asks for its own planet's spice, as a share of its worth */
    public static final double NATIVE = 0.5;
    /** What an allied empire's posts pay on top. */
    public static final double ALLIED = 1.25;
    /** Each lot sold lowers a post's price for that spice by this share, down to the floor. */
    public static final double GLUT_STEP = 0.04, GLUT_FLOOR = 0.4;
    /** The most glut a post remembers: the floor is reached here. */
    public static final int GLUT_MAX = 15;
    /** Lots of its own spice a post sells a town each day. */
    public static final int STOCK_PER_DAY = 4;
    /** Spice a colony gathers by hand each dawn, and the most its store holds; each Works makes room for as much again. */
    public static final int GATHERED = 2, STORE = 16;
    /** What they find on top at each level of the planet. */
    private static final int[] MORE_GATHERED = {0, 1, 2, 4};
    /** Spice a new colony has in its store: a lot to sell the day after it is founded. */
    public static final int FIRST = LOT;
    /** What a post pays for spice a colony's route brings, as a share of the day's price. */
    public static final double BY_ROUTE = 0.7;
    /** DNA for the first sale of each spice. Later sales pay money only. */
    public static final int FIRST_SALE_DNA = 40;

    /**
     * The spices a post buys today and the share of its worth each fetches there: three, never the post's own, drawn
     * from the seed, the post and the day. What grows nowhere near is the treat: the more unlike its own a spice's world
     * is ({@link Spice#unlike}), the more often a post wants it.
     *
     * @param own the spice the post's planet (or star) grows, which it sells and never buys
     */
    public static Map<Spice, Double> wants(long seed, String post, Optional<Spice> own, long day) {
        long h = mix(seed ^ mix(Spice.bare(post).hashCode()) ^ mix(day * 0xC2B2AE3D27D4EB4FL));
        List<Spice> pool = new ArrayList<>();
        for (Spice s : Spice.values()) if (own.filter(o -> o == s).isEmpty()) pool.add(s);
        Random r = new Random(h);
        Collections.shuffle(pool, r);
        own.ifPresent(o -> {
            Map<Spice, Double> luck = new EnumMap<>(Spice.class);
            for (Spice s : pool) luck.put(s, Math.pow(r.nextDouble(), 1 / (ANY_WORLD + o.unlike(s)))); // a draw by weight, without putting back
            pool.sort(Comparator.comparingDouble((Spice s) -> -luck.get(s)));
        });
        Map<Spice, Double> out = new EnumMap<>(Spice.class);
        for (Spice s : pool.subList(0, WANTED)) out.put(s, STEPS[(int) Math.floorMod(mix(h ^ (s.ordinal() + 1) * 0x9E3779B97F4A7C15L), (long) STEPS.length)]);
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
    public static int pays(Spice s, String post, Optional<Spice> own, long seed, long day, int glut, boolean allied) {
        Double share = wants(seed, post, own, day).get(s);
        if (share == null) return 0;
        return Math.max(1, (int) Math.round(s.base * share * glutFactor(glut) * (allied ? ALLIED : 1)));
    }

    /** What a post asks for one lot of its own planet's spice. It never buys that spice back, so the ask is all. */
    public static int asks(Spice s, boolean allied) {
        return Math.max(1, (int) Math.round(s.base * NATIVE * (allied ? ALLIED : 1))) + MARKUP;
    }

    public static int glutAfterSale(int glut, int lots) {
        return Math.min(GLUT_MAX, Math.max(0, glut) + Math.max(0, lots));
    }

    /** Half a glut clears each dawn. */
    public static int glutNextDay(int glut) {
        return Math.max(0, glut) / 2;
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
        return GATHERED + MORE_GATHERED[stage.ordinal()];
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

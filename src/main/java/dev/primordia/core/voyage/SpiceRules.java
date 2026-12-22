package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * The spice trade's numbers (voyage.md, "Empires and spice", layer 1). A Trade Post pays little for the spice of its
 * own planet, more for spice from other rings and for the one its empire craves, and its prices drift a little every
 * day. Each lot sold to a post pushes its price for that spice down until the glut clears, so no route can be milked
 * (the anti-grind contract). Pure.
 */
public final class SpiceRules {
    private SpiceRules() {}

    /** Spice items in one lot. Prices are emeralds a lot. */
    public static final int LOT = 4;
    /** A post's own planet's spice is worth this share there. */
    public static final double NATIVE = 0.5;
    /** Added for each ring between where a spice grows and where it is sold. */
    public static final double PER_RING = 0.25;
    /** What the spice an empire craves is worth at its posts. */
    public static final double CRAVED = 1.5;
    /** What an allied empire's posts pay on top. */
    public static final double ALLIED = 1.25;
    /** Prices drift between these two shares from day to day. */
    public static final double DRIFT_LOW = 0.75, DRIFT_HIGH = 1.25;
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
    /** DNA for the first sale of each spice. Later sales pay emeralds only. */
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

    /** How a post sees a spice before the day's drift: cheap if it grows here, dearer from further off or if craved. */
    public static double demand(Spice s, String postPlanet, int postRing, Optional<Spice> craved) {
        boolean local = s.planet.equals(Spice.bare(postPlanet));
        double f = local ? NATIVE : 1 + PER_RING * Math.abs(s.ring - postRing);
        if (!local && craved.isPresent() && craved.get() == s) f *= CRAVED;
        return f;
    }

    /** The share of the price left after {@code glut} lots sold here lately. */
    public static double glutFactor(int glut) {
        return Math.max(GLUT_FLOOR, 1 - GLUT_STEP * Math.max(0, glut));
    }

    /**
     * Emeralds a post pays for one lot.
     *
     * @param glut   lots of this spice sold here lately ({@link #glutAfterSale}, {@link #glutNextDay})
     * @param allied whether the seller's town is allied with the post's empire
     */
    public static int pays(Spice s, String postPlanet, int postRing, Optional<Spice> craved, long seed, long day, int glut, boolean allied) {
        double p = s.base * demand(s, postPlanet, postRing, craved) * drift(seed, postPlanet, s, day) * glutFactor(glut) * (allied ? ALLIED : 1);
        return Math.max(1, (int) Math.round(p));
    }

    /**
     * Emeralds a post asks for one lot of its own planet's spice: always more than it would pay for it back, so
     * nothing is made by standing at one counter.
     */
    public static int asks(Spice s, String postPlanet, int postRing, long seed, long day, boolean allied) {
        return pays(s, postPlanet, postRing, Optional.empty(), seed, day, 0, allied) + 1;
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

    /** Emeralds a post pays for a lot a route brings, when it pays {@code price} at the counter. */
    public static int byRoute(int price) {
        return Math.max(1, (int) Math.floor(price * BY_ROUTE));
    }
}

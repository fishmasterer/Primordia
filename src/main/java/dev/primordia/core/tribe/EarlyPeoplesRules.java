package dev.primordia.core.tribe;

import java.util.List;
import java.util.Random;

/**
 * The peoples a new world starts with (docs/early-peoples.md): how many, how big, and where they are looked for. They
 * are placed once, by the world's seed, before anyone joins, and only on ground that was never made, so an explored
 * world is never built over.
 */
public final class EarlyPeoplesRules {
    private EarlyPeoplesRules() {}

    /** Three small tribes, 300 to 700 blocks from the world's spawn (Sky's choice, 26 Dec 2026: the young world). */
    public static final RivalsConfig TRIBES = new RivalsConfig(3, List.of(4, 5, 6), 1, 300, 700);
    /** One civilization of two villages, further out than the tribes and half a day's walk from each other. */
    public static final int CITIES = 2, CITY_FROM = 1000, CITY_TO = 1600, CITIES_APART = 300, CITIES_REACH = 500;
    /** Without room for both villages this near, an old world does without them. */
    public static final int CITY_FAR = 3000;
    /** A Totem stands at least this far from an early village: the inner edge of the ring its town will look for cities in. */
    public static final int TOTEM_FROM_CITY = dev.primordia.core.civ.rival.RivalCityRules.BANDS.get(0).from();
    /** How far out they are looked for when an old world has no unmade ground nearer. */
    public static final int FAR = 2400;
    /** Nothing is placed this near a Hall, Totem or Nest that stands already. */
    public static final int KEEP_AWAY = 1200;
    /** No two early camps are nearer than this. */
    public static final int CAMPS_APART = 250;
    /** Places tried for each people in each ring before it is given up, so a server's start is never held up. */
    public static final int TRIES = 24;
    /** Blocks round a place that must never have been made: a camp, its cleared ring and a little more. */
    public static final int CLEAR = 40;
    /** A free tribe whose chief fell has one again after a day. */
    public static final long CHIEF_BACK_TICKS = 24_000;
    /** Members of a free camp chase whoever wronged them no further than this from their Totem. */
    public static final int CHASE = 48;

    /**
     * The {@code n}-th place to try for tribe {@code index}: the first {@link #TRIES} in the ring round spawn, the
     * tribes spread evenly round it; then as many further out, up to {@link #FAR}. The same seed gives the same places.
     */
    public static RivalRules.Spot tribeSpot(long seed, int index, int n, int spawnX, int spawnZ) {
        int count = TRIBES.count();
        double base = new Random(seed ^ 0x5EEDL).nextDouble() * Math.PI * 2;
        Random rng = new Random(seed * 31 + index * 1_000_003L + n * 0x9E3779B97F4A7C15L);
        boolean near = n < TRIES;
        double slice = Math.PI * 2 / count;
        // Near spawn each tribe keeps to its own third; further out any direction will do.
        double angle = base + index * slice + (rng.nextDouble() - 0.5) * (near ? slice * 0.8 : Math.PI * 2);
        int from = near ? TRIBES.minDistance() : TRIBES.maxDistance(), to = near ? TRIBES.maxDistance() : FAR;
        double d = from + 1 + rng.nextDouble() * (to - from - 2);
        return new RivalRules.Spot(spawnX + (int) Math.round(Math.cos(angle) * d), spawnZ + (int) Math.round(Math.sin(angle) * d));
    }

    /** The {@code n}-th place to try for the first village: the first {@link #TRIES} within {@link #CITY_TO}, the rest out to {@link #CITY_FAR}. */
    public static RivalRules.Spot citySpot(long seed, int n, int spawnX, int spawnZ) {
        Random rng = new Random(seed * 31 + 0xC171E5L + n * 0x9E3779B97F4A7C15L);
        boolean near = n < TRIES;
        return away(rng, spawnX, spawnZ, near ? CITY_FROM : CITY_TO, near ? CITY_TO : CITY_FAR);
    }

    /** The {@code n}-th place to try for the second village, a walk from the first. It must keep the first's distance from spawn too ({@link #cityReach}). */
    public static RivalRules.Spot sisterSpot(long seed, int n, RivalRules.Spot first, dev.primordia.core.civ.rival.Rings rings) {
        return away(new Random(seed * 31 + 0x5157E2L + n * 0x9E3779B97F4A7C15L), first.x(), first.z(), rings.wide(CITIES_APART), rings.wide(CITIES_REACH));
    }

    /** Whether a village may stand this far from spawn; {@code far} once the near ring had no room. */
    public static boolean cityReach(double fromSpawn, boolean far) {
        return fromSpawn >= CITY_FROM && fromSpawn <= (far ? CITY_FAR : CITY_TO);
    }

    private static RivalRules.Spot away(Random rng, int x, int z, int from, int to) {
        double angle = rng.nextDouble() * Math.PI * 2, d = from + 1 + rng.nextDouble() * (to - from - 2);
        return new RivalRules.Spot(x + (int) Math.round(Math.cos(angle) * d), z + (int) Math.round(Math.sin(angle) * d));
    }

    /** Whether {@code x, z} is at least {@code apart} blocks from every one of {@code others}. */
    public static boolean clearOf(int x, int z, List<int[]> others, int apart) {
        for (int[] o : others) if (Math.hypot(o[0] - x, o[1] - z) < apart) return false;
        return true;
    }

    /**
     * Whether a free camp this far from a new tribe's Totem is its neighbour, to be its rival when a place is due. One
     * nearer than a rival would settle counts too, or it would sleep beside the tribe for good.
     */
    public static boolean neighbour(RivalsConfig c, double distance) {
        return distance <= c.maxDistance();
    }
}

package dev.primordia.core.sim;

/**
 * When a repeating check runs. Every periodic piece of work on a creature, a tribe member or a worker goes through
 * here, so the rule is in one place.
 *
 * <p>A check that runs on {@code tick % every == 0} runs on the same tick for every creature that spawned together:
 * a herd of twelve, a raid party or a new tribe all do their bond, Nest, memory and path work at once, and the
 * server gets a spike every second instead of an even load. Colony mods give each check its own offset so the work
 * spreads out; here the offset is the owner's own number (an entity id), so it is fixed for its life and costs
 * nothing to store.
 *
 * <p>No Minecraft imports.
 */
public final class Cadence {
    private Cadence() {}

    /**
     * True on one tick out of every {@code every}, on a tick set by {@code seed}. Owners with different seeds fall on
     * different ticks; the same owner always falls on the same one. {@code every} of 1 or less is due every tick.
     */
    public static boolean due(long tick, int seed, int every) {
        if (every <= 1) return true;
        return Math.floorMod(tick + spread(seed), (long) every) == 0;
    }

    /**
     * How many ticks after {@code tick} the next due tick is (0 if this tick is due). Use it to tell how long a
     * check waits at most, for example in tests.
     */
    public static int untilDue(long tick, int seed, int every) {
        if (every <= 1) return 0;
        long r = Math.floorMod(tick + spread(seed), (long) every);
        return r == 0 ? 0 : (int) (every - r);
    }

    /**
     * Mixes the seed, so owners with neighbouring ids (a herd spawned in one go) spread over the whole period
     * instead of falling on neighbouring ticks of a short one.
     */
    static int spread(int seed) {
        int h = seed * 0x9E3779B1;
        return (h ^ (h >>> 16)) & 0x7FFFFFFF;
    }
}

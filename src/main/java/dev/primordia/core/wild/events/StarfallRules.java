package dev.primordia.core.wild.events;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Starfall, pure: how many stars streak over an area, which come down, where and when. Two streams of stars run side by
 * side, each spaced by its own random delay, as in the decomp's meteor strike. No griefing by the sky: a star never
 * lands in claimed land, near a Nest, a Totem or a Town Hall, or beside a block a player placed, and breaks nothing.
 */
public final class StarfallRules {
    private StarfallRules() {}

    public static final int MIN_STREAKS = 12, MAX_STREAKS = 20;
    public static final int MIN_LANDINGS = 3, MAX_LANDINGS = 6;
    /** The landings fall within a circle this wide (rolled between the two) round a point near the players. */
    public static final int MIN_RADIUS = 24, MAX_RADIUS = 48;
    /** The point the landings centre on is this close to a player. */
    public static final int CENTRE_SPREAD = 16;
    /** A ring shows on the ground this long before a star lands there. */
    public static final int RING_TICKS = 40;
    public static final float DAMAGE = 6;
    public static final double BLAST = 2.5;
    /** Keep-outs: from a Nest, a Totem or a Town Hall, and from any block a player placed. */
    public static final int SITE_KEEP_OUT = 8, PLACED_KEEP_OUT = 2;
    /** A shard nobody breaks is gone after ten minutes. */
    public static final long SHARD_LIFE_TICKS = 20 * 60 * 10;
    public static final int SHARD_DNA = 8;
    public static final double SHARD_FOSSIL_CHANCE = 0.1;
    /** Tries for each landing before it is given up: a star that finds nowhere safe simply streaks on. */
    static final int TRIES = 16;
    /** The gap between two stars of one stream, in ticks. */
    static final int MIN_GAP = 30, MAX_GAP = 110;

    /** What a landing point must stay away from. The game side answers from claims, its Nest list and the blocks. */
    public interface Ground {
        boolean claimed(int x, int z);

        /** A Nest, a Totem or a Town Hall within {@code r} blocks. */
        boolean nearSite(int x, int z, int r);

        /** A block a player placed within {@code r} blocks. */
        boolean nearPlaced(int x, int z, int r);
    }

    /** Whether a star may come down at this column. */
    public static boolean allowed(Ground g, int x, int z) {
        return !g.claimed(x, z) && !g.nearSite(x, z, SITE_KEEP_OUT) && !g.nearPlaced(x, z, PLACED_KEEP_OUT);
    }

    /** One star: when it streaks over (ticks after the start), and where it lands, if it does. */
    public record Streak(int at, boolean lands, int x, int z) {}

    /** All the stars of one Starfall, by time. */
    public record Plan(List<Streak> streaks) {
        public List<Streak> landings() {
            return streaks.stream().filter(Streak::lands).toList();
        }
    }

    /**
     * Plans a Starfall of {@code durationTicks} round ({@code cx}, {@code cz}), a point near the players. Landings that
     * find no allowed ground in {@value #TRIES} tries become streaks that don't land.
     */
    public static Plan plan(RandomGenerator rng, int cx, int cz, int durationTicks, Ground g) {
        int count = MIN_STREAKS + rng.nextInt(MAX_STREAKS - MIN_STREAKS + 1);
        int landing = MIN_LANDINGS + rng.nextInt(MAX_LANDINGS - MIN_LANDINGS + 1);
        int radius = MIN_RADIUS + rng.nextInt(MAX_RADIUS - MIN_RADIUS + 1);
        // The last star must leave its ring time and a moment after before the end.
        int last = Math.max(RING_TICKS, durationTicks - RING_TICKS - 20);
        int[] stream = {rng.nextInt(MIN_GAP), rng.nextInt(MAX_GAP)};
        List<Streak> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int s = i % 2;
            int at = Math.min(last, stream[s]);
            stream[s] += MIN_GAP + rng.nextInt(MAX_GAP - MIN_GAP + 1);
            out.add(new Streak(at, false, cx, cz));
        }
        // Pick which stars land: spread over the shower rather than all at the start.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < count; i++) order.add(i);
        for (int i = order.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int t = order.get(i);
            order.set(i, order.get(j));
            order.set(j, t);
        }
        int placed = 0;
        for (int idx : order) {
            if (placed >= landing) break;
            Streak st = out.get(idx);
            for (int t = 0; t < TRIES; t++) {
                double ang = rng.nextDouble() * Math.PI * 2, d = Math.sqrt(rng.nextDouble()) * radius;
                int x = cx + (int) Math.round(Math.cos(ang) * d), z = cz + (int) Math.round(Math.sin(ang) * d);
                if (!allowed(g, x, z)) continue;
                out.set(idx, new Streak(st.at(), true, x, z));
                placed++;
                break;
            }
            if (!out.get(idx).lands()) placed++; // given up: it counts, so a crowded place gets fewer, never more tries
        }
        out.sort(Comparator.comparingInt(Streak::at));
        return new Plan(List.copyOf(out));
    }

    /** Damage a star does to something {@code distance} blocks from where it lands. */
    public static float damageAt(double distance) {
        return distance <= BLAST ? DAMAGE : 0;
    }
}

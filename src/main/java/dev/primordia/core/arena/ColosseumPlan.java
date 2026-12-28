package dev.primordia.core.arena;

import java.util.List;

/**
 * One colosseum, worked out block by block with no world running, as {@link ArenaPlan} does an apex's arena and of the same reach. Its middle is
 * at 0, 0 and people on the sand have their feet at 0. The same land and seed give the same one, and it never changes once it is made.
 */
public final class ColosseumPlan {
    /** A place to watch from: the block somebody's feet are in, and the way they look in degrees. */
    public record Seat(int x, int y, int z, int yaw) {}

    private final ArenaCanvas blocks;
    private final List<Seat> seats;
    private final Seat throne;

    private ColosseumPlan(ColosseumLand land, long seed) {
        blocks = new ArenaCanvas(seed);
        ColosseumBowl bowl = new ColosseumBowl();
        land.lay.accept(blocks, bowl);
        seats = bowl.seats.stream().filter(s -> blocks.get(s.x, s.y - 1, s.z).contains("_stairs") && blocks.free(s.x, s.y, s.z) && blocks.free(s.x, s.y + 1, s.z)).toList();
        throne = bowl.throne;
    }

    public static ColosseumPlan of(ColosseumLand land, long seed) {
        return new ColosseumPlan(land, seed);
    }

    /** Every block used, by number. 0 is air. */
    public List<String> palette() {
        return blocks.palette();
    }

    /** The number in {@link #palette} of the block here. */
    public int number(int x, int y, int z) {
        return blocks.number(x, y, z);
    }

    /** Every seat that is free, the ruler's not among them. */
    public List<Seat> seats() {
        return seats;
    }

    public Seat throne() {
        return throne;
    }

    /** Whether a spot is on the sand, {@code in} blocks or more from its edge. */
    public static boolean onSand(double x, double z, double in) {
        return Math.pow(x / (ColosseumBowl.LONG - in), 2) + Math.pow(z / (ColosseumBowl.SHORT - in), 2) <= 1;
    }
}

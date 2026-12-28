package dev.primordia.core.arena;

import java.util.List;

/**
 * One colosseum, worked out block by block with no world running, as {@link ArenaPlan} does an apex's arena. Its middle is
 * at 0, 0. The sand has slopes: at the gates people have their feet at 0, elsewhere at {@link #floor}. The same land and seed give the same one, and it never changes once it is made.
 */
public final class ColosseumPlan {
    /** A place to watch from: the block somebody's feet are in, and the way they look in degrees. */
    public record Seat(int x, int y, int z, int yaw) {}

    /** It reaches this far from the middle, along x and along z; up and down as an {@link ArenaPlan}. */
    public static final int HALF = ColosseumBowl.HALF;

    private final ArenaCanvas blocks;
    private final ColosseumBowl bowl;
    private final List<Seat> seats;
    private final Seat throne;

    private ColosseumPlan(ColosseumLand land, long seed) {
        blocks = new ArenaCanvas(seed, HALF);
        bowl = new ColosseumBowl();
        land.lay.accept(blocks, bowl);
        seats = bowl.seats.stream().filter(s -> blocks.get(s.x, s.y - 1, s.z).contains("_stairs") && clear(s.x, s.y, s.z) && clear(s.x, s.y + 1, s.z)).toList();
        throne = bowl.throne;
    }

    private boolean clear(int x, int y, int z) {
        return blocks.free(x, y, z) || blocks.drowned && blocks.get(x, y, z).equals("water");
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

    /** The height somebody's feet are at on the bare ground of the sand here, whatever stands on it. */
    public int floor(int x, int z) {
        return bowl.floor(x, z);
    }

    /** Whether somebody can stand on the sand here, with two blocks of room and nothing in the way. */
    public boolean open(int x, int z) {
        int y = bowl.floor(x, z);
        return onSand(x, z, 1) && clear(x, y, z) && clear(x, y + 1, z);
    }

    /** Whether a spot is on the sand, {@code in} blocks or more from its edge. */
    public static boolean onSand(double x, double z, double in) {
        return Math.pow(x / (ColosseumBowl.LONG - in), 2) + Math.pow(z / (ColosseumBowl.SHORT - in), 2) <= 1;
    }
}

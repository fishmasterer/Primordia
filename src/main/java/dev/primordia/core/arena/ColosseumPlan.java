package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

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
        ColosseumLid.close(blocks, bowl);
    }

    private boolean clear(int x, int y, int z) {
        return blocks.free(x, y, z) || blocks.drowned && blocks.get(x, y, z).equals("water");
    }

    /** Blocks from the middle of the sand to its edge, along x and along z. */
    public static final double LONG = ColosseumBowl.LONG, SHORT = ColosseumBowl.SHORT;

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

    /** Seats for {@code n} who come to watch, no two side by side, most of them low down. The same ones each time. */
    public List<Seat> crowd(int n) {
        Random dice = new Random(seats.size());
        List<double[]> order = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) order.add(new double[]{seats.get(i).y() + dice.nextDouble() * 9, i});
        order.sort(Comparator.comparingDouble(o -> o[0]));
        List<Seat> out = new ArrayList<>();
        Set<Long> taken = new HashSet<>();
        for (double[] o : order) {
            if (out.size() >= n) break;
            Seat s = seats.get((int) o[1]);
            boolean beside = false;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) beside |= taken.contains((s.x() + x) * 1000L + s.z() + z);
            if (beside) continue;
            taken.add(s.x() * 1000L + s.z());
            out.add(s);
        }
        return out;
    }

    /** Where fighter {@code i} of {@code n} on one of {@code sides} begins, round the middle and looking at it: x, y, z and yaw in degrees. */
    public double[] start(int side, int sides, int i, int n) {
        double turn = 2 * Math.PI * side / sides + (sides == 4 ? Math.PI / 4 : 0), ax = Math.cos(turn) * ColosseumBowl.LONG * .6, az = Math.sin(turn) * ColosseumBowl.SHORT * .6, len = Math.hypot(ax, az);
        List<int[]> before = new ArrayList<>(); // whoever stands beside them has their own spot, also where a rock moves them closer
        int[] at = null;
        for (int j = 0; j <= i; j++) {
            double off = (j - (n - 1) / 2.0) * 2.4;
            at = near((int) Math.floor(ax - az / len * off), (int) Math.floor(az + ax / len * off), before);
            before.add(at);
        }
        return new double[]{at[0] + .5, floor(at[0], at[1]), at[1] + .5, Math.toDegrees(Math.atan2(ax, -az))};
    }

    /** The nearest spot to this one, on the sand, that has room for somebody big. */
    public int[] near(int x, int z) { return near(x, z, List.of()); }

    private int[] near(int x, int z, List<int[]> but) {
        int[] best = {0, 0};
        double least = Double.MAX_VALUE;
        for (int a = -(int) ColosseumBowl.LONG; a <= ColosseumBowl.LONG; a++) for (int b = -(int) ColosseumBowl.SHORT; b <= ColosseumBowl.SHORT; b++) {
            double d = Math.hypot(a - x, b - z);
            if (d < least && roomy(a, b) && apart(a, b, but)) {
                least = d;
                best = new int[]{a, b};
            }
        }
        return best;
    }

    private static boolean apart(int x, int z, List<int[]> from) {
        for (int[] f : from) if (Math.max(Math.abs(f[0] - x), Math.abs(f[1] - z)) < 2) return false;
        return true;
    }

    private boolean roomy(int x, int z) {
        if (!onSand(x, z, 3)) return false;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (!open(x + a, z + b) || !clear(x + a, floor(x + a, z + b) + 2, z + b)) return false;
        return true;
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

    /** The lowest height over the ground here that is closed off, because nobody could follow there; far over everything where nothing is. */
    public int lid(int x, int z) {
        for (int y = bowl.floor(x, z); y <= ArenaPlan.HIGH; y++) if (blocks.get(x, y, z).startsWith("barrier")) return y;
        return ArenaPlan.HIGH + 1;
    }

    /** Whether it lies under water. */
    public boolean drowned() { return blocks.drowned; }

    /** How high over the sand the lid is off in a race through the air. */
    public static final int LIFTED = 32;

    /** Whether the lid closes this spot over the sand, which a race through the air takes off ({@link ColosseumLid}). What keeps people out of the seats is no part of it. */
    public boolean lifts(int x, int y, int z) {
        return y <= LIFTED && ColosseumBowl.out(x, z) <= 0 && blocks.get(x, y, z).equals("barrier");
    }

    /** Whether nothing stands here but air, or water where there is water, when the lid is off. */
    public boolean through(int x, int y, int z) { return clear(x, y, z) || lifts(x, y, z); }

    /** Whether a spot is on the sand, {@code in} blocks or more from its edge. */
    public static boolean onSand(double x, double z, double in) {
        return Math.pow(x / (ColosseumBowl.LONG - in), 2) + Math.pow(z / (ColosseumBowl.SHORT - in), 2) <= 1;
    }
}

package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.List;

/**
 * One arena, worked out block by block with no world running (docs/arenas.md). The same land and seed give the same
 * arena. A plan never changes once it is made, so chunks may be made from it on any thread.
 *
 * <p>Its middle is at 0, 0 and its floor at height 0; whoever builds it moves it to its place in the world.
 * {@code y} is the height of a block, so somebody standing on the floor has their feet at 0 and the ground is -1.
 */
public final class ArenaPlan {
    /** Blocks from the middle that the fight may use. Nobody goes further, and past it is only scenery. */
    public static final int RADIUS = 50;
    /** The plan covers {@code -HALF} up to but not including {@code HALF} along x and z. Past it there is nothing. */
    public static final int HALF = 88;
    /** The lowest and the highest block of a plan. */
    public static final int LOW = -24, HIGH = 71;
    /** The most players there are places for, and the most companions with each. */
    public static final int PLAYERS = 4, PACK = 3;

    /** Where somebody stands: the block their feet are in. */
    public record Spot(int x, int y, int z) {}

    /** What the lay of a land leaves behind besides its blocks. */
    static final class Layout {
        final long seed;
        final List<ArenaThing> things = new ArrayList<>();
        /** The middle of the line the players start on, and where the apex waits. Their heights are found on the ground. */
        int startX = 0, startZ = 33, apexX = 0, apexZ = -8;

        Layout(long seed) {
            this.seed = seed;
        }

        /** Where the apex goes at the start of its second phase, and of its third: see {@link GroundRules}. */
        final List<int[]> grounds = new ArrayList<>();

        void ground(int x, int z) {
            grounds.add(new int[]{x, z});
        }

        void add(ArenaThing.Kind kind, int x, int y, int z, int reach, int turn, int from) {
            things.add(new ArenaThing(kind, x, y, z, reach, turn, from));
        }
    }

    private final ArenaLand land;
    private final ArenaCanvas blocks;
    private final List<ArenaThing> things;
    private final List<Spot> starts = new ArrayList<>();
    private final List<List<Spot>> packs = new ArrayList<>();
    private final Spot apex;
    private final List<Spot> grounds;

    private ArenaPlan(ArenaLand land, long seed) {
        this.land = land;
        Layout l = new Layout(seed);
        blocks = new ArenaCanvas(seed);
        land.lay.accept(blocks, l);
        things = List.copyOf(l.things);
        for (int i = 0; i < PLAYERS; i++) {
            int x = l.startX + (i * 2 - PLAYERS + 1) * 4;
            starts.add(foot(x, l.startZ));
            List<Spot> pack = new ArrayList<>();
            for (int k = 0; k < PACK; k++) pack.add(foot(x + (k - 1) * 2, l.startZ + (k == 1 ? 5 : 3)));
            packs.add(List.copyOf(pack));
        }
        apex = foot(l.apexX, l.apexZ);
        grounds = l.grounds.stream().map(g -> foot(g[0], g[1])).toList();
    }

    public static ArenaPlan of(ArenaLand land, long seed) {
        return new ArenaPlan(land, seed);
    }

    private Spot foot(int x, int z) {
        return new Spot(x, ground(x, z), z);
    }

    public ArenaLand land() {
        return land;
    }

    /** The block here as a command writes it, such as {@code jungle_log[axis=x]}; {@code air} outside the plan. */
    public String block(int x, int y, int z) {
        return blocks.get(x, y, z);
    }

    /** Every block used, by number. 0 is air. */
    public List<String> palette() {
        return blocks.palette();
    }

    /** The number in {@link #palette} of the block here: quicker than {@link #block} for a whole column. */
    public int number(int x, int y, int z) {
        return blocks.number(x, y, z);
    }

    /** The lowest free height with room to stand on something solid, not on a roof or a bough. 0 where there is none. */
    public int ground(int x, int z) {
        return blocks.ground(x, z);
    }

    /** Where each player starts, side by side, looking to -z. */
    public List<Spot> starts() {
        return List.copyOf(starts);
    }

    /** Where the companions of the player in place {@code i} start. */
    public List<Spot> pack(int i) {
        return packs.get(i);
    }

    public Spot apex() {
        return apex;
    }

    /** The grounds its apex takes as the fight goes on: the first for its second phase, the next for its third. None where it fights in one place. */
    public List<Spot> grounds() {
        return grounds;
    }

    public List<ArenaThing> things() {
        return things;
    }

    /** Whether the fight may go here. */
    public static boolean inside(double x, double z) {
        return x * x + z * z <= RADIUS * RADIUS;
    }
}

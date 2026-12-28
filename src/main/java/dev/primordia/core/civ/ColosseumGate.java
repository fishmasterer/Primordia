package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * The gatehouse of a square city's colosseum (docs/championships.md): two towers with flags either side of an arch, a hall behind it that ends at a
 * barred passage, and a paved court in front with the keeper in it. {@link #WIDE} along its front and {@link #DEEP} back from it.
 *
 * <p>Pure: the same ground and kit always give the same blocks.
 */
public final class ColosseumGate implements ColosseumDoor {
    public static final int WIDE = 19, DEEP = 14;
    /** The highest block, a mast's. */
    public static final int TOP = 15;

    /** Along the front, the middle; and back from it, the front wall, the bars, the dark behind them and the back wall. */
    private static final int MID = WIDE / 2, WALL = 5, BARS = 10, DARK = 11, BACK = 12;
    private static final int CEILING = 6, ROOF = 8, TOWER = 10;
    private static final String PALE = "smooth_sandstone";
    private static final String[] SIDES = {"south", "west", "north", "east"};
    /** Where people stand about, along and back: some in the court and some in the hall, none in the way in. */
    private static final int[][] STAND = {{3, 1}, {5, 2}, {13, 2}, {15, 1}, {2, 3}, {16, 3}, {4, 4}, {5, 6}, {13, 6}, {5, 8}, {13, 8}};

    private final int width, depth, front;

    /** @param front the side its street runs along: 0 south, 1 west, 2 north, 3 east */
    public ColosseumGate(int width, int depth, int front) {
        boolean along = front % 2 == 0;
        if (width != (along ? WIDE : DEEP) || depth != (along ? DEEP : WIDE)) throw new IllegalArgumentException("No room for a colosseum's gate on " + width + " by " + depth + ", front " + front);
        this.width = width;
        this.depth = depth;
        this.front = front;
    }

    /** The column {@code a} blocks along the front, to the left of whoever comes in, and {@code back} from it. */
    private int[] column(int a, int back) {
        return switch (front) {
            case 0 -> new int[] {a, depth - 1 - back};
            case 1 -> new int[] {back, a};
            case 2 -> new int[] {width - 1 - a, back};
            default -> new int[] {width - 1 - back, depth - 1 - a};
        };
    }

    @Override
    public int[] host() {
        int[] at = column(MID + 4, 3);
        return new int[] {at[0], at[1], front};
    }

    @Override
    public int[] gate() { return column(MID, 0); }

    @Override
    public double[] middle() {
        int[] at = column(MID, 8);
        return new double[] {at[0] + .5, at[1] + .5};
    }

    @Override
    public List<Colosseum.Seat> seats() {
        List<Colosseum.Seat> out = new ArrayList<>();
        for (int[] s : STAND) {
            int[] at = column(s[0], s[1]);
            out.add(new Colosseum.Seat(at[0], 0, at[1], front));
        }
        return out;
    }

    @Override
    public int top() { return TOP; }

    /** All of it. Whatever stood above the ground here has to be gone. */
    @Override
    public void build(CityKit kit, CityBuilder.Plan.Visitor to) {
        for (int a = 0; a < WIDE; a++)
            for (int back = 0; back < DEEP; back++) {
                int[] at = column(a, back);
                int side = Math.abs(a - MID), up = 0;
                boolean lane = side <= 2 && back <= BARS;
                to.at(at[0], 0, at[1], lane ? (a * 7 + back * 5) % 11 == 0 ? "coarse_dirt" : "sand" : back < WALL && side == 3 ? PALE : kit.pave().at(at[0], 0, at[1]));
                for (String b : over(kit, a, back, at)) {
                    up++;
                    if (b != null) to.at(at[0], up, at[1], b);
                }
            }
    }

    /** What stands on a column, from the ground up. */
    private String[] over(CityKit kit, int a, int back, int[] at) {
        String[] up = new String[TOP];
        int side = Math.abs(a - MID);
        if (back < WALL) { // the court: a lamp at each front corner
            if (back == 1 && side == MID - 1) for (int y = 1; y <= 4; y++) up[y - 1] = y < 4 ? kit.post() : "lantern";
            return up;
        }
        if (side > MID - 1 || back > BACK) return up;
        boolean tower = side >= 5 && back <= WALL + 3, face = back == WALL, wall = face || back == BACK || side == MID - 1 || side == 5 && tower;
        int top = tower ? TOWER : ROOF;
        for (int y = 1; y <= top; y++) {
            String b = wall ? kit.stone().at(at[0], y, at[1]) : tower && y < TOWER ? kit.stone().at(at[0], y, at[1]) : null;
            if (y == CEILING && !wall) b = kit.wood() + "_planks";
            if (wall && (y == CEILING || y == TOWER)) b = PALE;
            if (y == top && !wall) b = tower ? PALE : null;
            if (y > CEILING && !wall && !tower) b = null;
            up[y - 1] = b;
        }
        if (side <= 2 && face) for (int y = 1; y <= (side == 2 ? 4 : 5); y++) up[y - 1] = null; // the arch
        if (side == 3 && face) for (int y = 1; y <= 5; y++) up[y - 1] = PALE;
        if (back == BARS) for (int y = 1; y < CEILING; y++) up[y - 1] = side <= 2 && y <= 4 ? "iron_bars" : kit.stone().at(at[0], y, at[1]);
        if (back == DARK) for (int y = 1; y < CEILING; y++) up[y - 1] = side <= 2 && y <= 4 ? "black_concrete" : kit.stone().at(at[0], y, at[1]);
        // The parapet, open every other block like the arches of a colosseum's upper storey.
        if (!tower && wall) up[top] = (a + back) % 2 == 0 ? kit.cap() + "_slab[type=bottom]" : null;
        if (tower && wall && (a + back) % 2 == 0) up[top] = kit.cap() + "_slab[type=bottom]";
        if (side == 7 && face) for (int y = 3; y <= 9; y++) up[y - 1] = y == 3 || y == 9 ? "white_wool" : kit.wool(); // a long banner on each tower
        if (side == 7 && back == WALL + 1) for (int y = TOWER + 1; y <= TOP; y++) up[y - 1] = kit.post();
        if ((side == 5 || side == 6) && back == WALL + 1) for (int y = TOP - 2; y <= TOP; y++) up[y - 1] = side == 5 && y != TOP - 1 ? null : a < MID ? kit.wool() : "white_wool";
        // The hall: lanterns, and a bench along each side.
        if (!tower && side == 3 && (back == WALL + 2 || back == BARS - 1)) up[CEILING - 2] = "lantern[hanging=true]";
        if (!tower && side == MID - 2 && back < BARS) up[0] = kit.wood() + "_stairs[facing=" + SIDES[Math.floorMod(front + (a < MID ? 1 : 3), 4)] + ",half=bottom]";
        return up;
    }
}

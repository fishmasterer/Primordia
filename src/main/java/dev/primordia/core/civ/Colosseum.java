package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * A city's colosseum (docs/championships.md): an oval of sand with ten rows of seats round it, inside two storeys of arches. It stands on ground of
 * {@link #LONG} by {@link #SHORT} blocks, either way round, and faces the street with an open gate; the fighters' gates are barred, and the ruler's
 * box is on a long side that isn't the front.
 *
 * <p>Blocks are from the ground's own corner, y 0 is the ground layer, as in {@link CityBuilder}. Pure: the same ground and kit always give the same blocks.
 */
public final class Colosseum implements ColosseumDoor {
    public static final int LONG = 72, SHORT = 60;
    /** The highest block, a mast's. */
    public static final int TOP = 21;
    /** The sand reaches this far from the middle, along and across. */
    public static final double SAND_LONG = 20.5, SAND_SHORT = 14.5;

    /** From the sand out: a rail, the rows of seats, the walk behind them, a passage round the building and its outer wall. */
    private static final int RAIL = 1, FIRST_ROW = 2, LAST_ROW = 10, WALK = 12, PASSAGE = 13, OUTER = 14;
    private static final int WALK_TOP = 12, WALL_TOP = 15;
    /** Half the width of a gate, and how high it is. */
    private static final int GATE = 3, GATE_HEIGHT = 5;
    /** The stairs up to the seats, either side of the front gate: how far off its middle. */
    private static final int STAIRS_FROM = 4, STAIRS_TO = 6;
    private static final int BOX = 6, BOX_ROWS = 6, BOX_FLOOR = 5;
    private static final String[] SIDES = {"south", "west", "north", "east"};

    /** A place to sit in the seats, the block its seat is, and which way it looks: 0 south, 1 west, 2 north, 3 east. */
    public record Seat(int x, int y, int z, int facing) {}

    public final int width, depth, front;
    /** The side the ruler's box is on. */
    public final int box;
    private final double cx, cz, ax, az;

    /** @param front the side its street runs along: 0 south, 1 west, 2 north, 3 east */
    public Colosseum(int width, int depth, int front) {
        if (Math.max(width, depth) != LONG || Math.min(width, depth) != SHORT) throw new IllegalArgumentException("No room for a colosseum on " + width + " by " + depth);
        this.width = width;
        this.depth = depth;
        this.front = front;
        boolean along = width == LONG;
        cx = (width - 1) / 2.0;
        cz = (depth - 1) / 2.0;
        ax = along ? SAND_LONG : SAND_SHORT;
        az = along ? SAND_SHORT : SAND_LONG;
        boolean longSide = along == (front % 2 == 0);
        box = longSide ? (front + 2) % 4 : (front + 1) % 4;
    }

    // ---- where things are ---------------------------------------------------------------------------------------------

    /** How many rings out from the sand a column is: 0 on it, {@link #OUTER} + 1 outside the building. */
    private int ring(double dx, double dz) {
        for (int k = 0; k <= OUTER; k++) if (Math.pow(dx / (ax + k), 2) + Math.pow(dz / (az + k), 2) <= 1) return k;
        return OUTER + 1;
    }

    /** Whether a place, in blocks from the ground's corner, is on the sand, {@code in} blocks or more from its edge. */
    public boolean onSand(double x, double z, double in) {
        return Math.pow((x - cx - .5) / (ax - in), 2) + Math.pow((z - cz - .5) / (az - in), 2) <= 1;
    }

    /** The middle of the sand. */
    @Override
    public double[] middle() { return new double[] {cx + .5, cz + .5}; }

    /** Where fighter {@code i} of {@code n} on one of {@code sides} begins, round the sand and looking at the middle: x, z and yaw in degrees. */
    public double[] start(int side, int sides, int i, int n) {
        // Two sides come out of the two ends, the longest way apart.
        double turn = 2 * Math.PI * side / sides + (width == LONG ? 0 : Math.PI / 2) + (sides == 4 ? Math.PI / 4 : 0);
        double x = Math.cos(turn) * (ax - 5), z = Math.sin(turn) * (az - 5), len = Math.hypot(x, z), off = (i - (n - 1) / 2.0) * 2.2;
        return new double[] {cx + .5 + x - z / len * off, cz + .5 + z + x / len * off, Math.toDegrees(Math.atan2(x, -z))};
    }

    /** Where a champion's host stands, just outside the front gate and beside it, looking out: x, z and the side. */
    @Override
    public int[] host() { return new int[] {(int) Math.floor(px(front, STAIRS_TO + 2.5, reach(front) + OUTER + 1)), (int) Math.floor(pz(front, STAIRS_TO + 2.5, reach(front) + OUTER + 1)), front}; }

    /** The middle of the front gate's threshold. */
    @Override
    public int[] gate() { return new int[] {(int) Math.floor(px(front, .5, reach(front) + OUTER)), (int) Math.floor(pz(front, .5, reach(front) + OUTER))}; }

    /** Every seat but the ruler's, lower rows first. */
    @Override
    public List<Seat> seats() {
        List<Seat> out = new ArrayList<>();
        for (int k = FIRST_ROW; k <= LAST_ROW; k++)
            for (int x = 0; x < width; x++)
                for (int z = 0; z < depth; z++) {
                    double dx = x - cx, dz = z - cz;
                    if (ring(dx, dz) == k && seat(dx, dz, k)) out.add(new Seat(x, top(k), z, (outward(dx, dz) + 2) % 4));
                }
        return out;
    }

    private double reach(int side) { return side % 2 == 0 ? az : ax; }

    /** From the middle out through a side, and along it to the right of whoever goes out. */
    private static double out(int side, double dx, double dz) {
        return switch (side) { case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx; };
    }

    private static double along(int side, double dx, double dz) { return side % 2 == 0 ? dx : dz; }

    private double px(int side, double along, double out) { return cx + (side == 1 ? -out : side == 3 ? out : along); }

    private double pz(int side, double along, double out) { return cz + (side == 0 ? out : side == 2 ? -out : along); }

    /** The side a place's row faces away from. */
    private int outward(double dx, double dz) {
        double x = dx / ((ax + 7) * (ax + 7)), z = dz / ((az + 7) * (az + 7));
        return Math.abs(x) > Math.abs(z) ? x > 0 ? 3 : 1 : z > 0 ? 0 : 2;
    }

    private static int top(int k) { return k <= RAIL ? 5 : k <= LAST_ROW ? k + 3 : k <= WALK ? WALK_TOP + 1 : WALL_TOP + 1; }

    private boolean inGate(double dx, double dz) {
        for (int s = 0; s < 4; s++) if (s != box && Math.abs(along(s, dx, dz)) < GATE && out(s, dx, dz) > 0) return true;
        return false;
    }

    private boolean onStairs(double dx, double dz) {
        double a = Math.abs(along(front, dx, dz));
        return a > STAIRS_FROM && a < STAIRS_TO && out(front, dx, dz) > 0 && stairs(dx, dz) > 0;
    }

    private boolean inBox(double dx, double dz, int k) { return k <= BOX_ROWS && Math.abs(along(box, dx, dz)) < BOX && out(box, dx, dz) > 0; }

    private boolean aisle(double dx, double dz, int k) {
        double at = Math.atan2(dz / (az + k), dx / (ax + k)), step = Math.PI / 4, off = Math.abs(at - (Math.floor(at / step) + .5) * step);
        return off * (24 + k) < 1.1;
    }

    private boolean seat(double dx, double dz, int k) {
        return k >= FIRST_ROW && k <= LAST_ROW && !aisle(dx, dz, k) && !inBox(dx, dz, k) && !(inGate(dx, dz) && top(k) <= GATE_HEIGHT + 2) && !onStairs(dx, dz);
    }

    /** How high the stairs beside the front gate are here, a block for each step in from the outer wall, or 0 where they have come out among the seats. */
    private int stairs(double dx, double dz) {
        int ox = front == 1 ? -1 : front == 3 ? 1 : 0, oz = front == 0 ? 1 : front == 2 ? -1 : 0, up = 0;
        for (double x = dx, z = dz; ring(x, z) <= OUTER; x += ox, z += oz) up++;
        int k = ring(dx, dz);
        return k <= LAST_ROW && up >= top(k) - 1 ? 0 : up;
    }

    // ---- the blocks -----------------------------------------------------------------------------------------------------

    /** All of it but the crowd. Whatever stood above the ground here has to be gone. */
    @Override
    public int top() { return TOP; }

    @Override
    public void build(CityKit k, CityBuilder.Plan.Visitor to) {
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) column(k, x, z, to);
        box(k, to);
        masts(k, to);
    }

    private void column(CityKit kit, int x, int z, CityBuilder.Plan.Visitor to) {
        double dx = x - cx, dz = z - cz;
        int k = ring(dx, dz);
        if (k == 0) {
            to.at(x, 0, z, CampPlan.h(x, 3, z, 0) < .04 ? "coarse_dirt" : "sand");
            return;
        }
        to.at(x, 0, z, kit.pave().at(x, 0, z));
        if (k > OUTER) return;
        boolean gate = inGate(dx, dz), stairs = onStairs(dx, dz);
        int side = outward(dx, dz), top = top(k), up = stairs ? stairs(dx, dz) : 0;
        double arc = Math.floorMod((long) Math.floor(Math.atan2(dz / (az + k), dx / (ax + k)) / (2 * Math.PI) * 180), 5);
        for (int y = 1; y <= top; y++) {
            String b = kit.stone().at(x, y, z);
            boolean band = y == 6 || y == 7 || y == 12 || y == 13;
            if (k == OUTER) {
                boolean arch = arc >= 1 && arc < 4, crown = !(arc == 2);
                if (arch && (y <= 4 || y == 5 && !crown)) continue; // open to the passage
                if (arch && (y >= 8 && y <= 10 || y == 11 && !crown)) b = null;
                else if (band) b = PALE;
            } else if (k == PASSAGE) {
                if (y <= 5) continue;
                if (y >= 8 && y <= 11) b = kit.wood() + "_planks"; // what is seen behind the upper arches
            } else if (k == RAIL && y == top || y == top && k > LAST_ROW) b = PALE;
            else if (y == top && !inBox(dx, dz, k)) b = aisle(dx, dz, k) ? kit.cap() + "_stairs" + facing(side) : kit.wood() + "_stairs" + facing(side);
            if (b != null) to.at(x, y, z, b);
        }
        if (k == OUTER && Math.floorMod(Math.round(arc), 2) == 0) to.at(x, top + 1, z, kit.cap() + "_slab[type=bottom]");
        if (k == PASSAGE && arc == 2 && Math.floorMod(x + z, 3) == 0) to.at(x, 5, z, "lantern[hanging=true]");
        if (gate) gate(kit, x, z, k, dx, dz, to);
        if (stairs) {
            for (int y = 1; y <= Math.max(top, up + 4); y++) {
                boolean roof = k > WALK && y > up + 4;
                if (y < up) to.at(x, y, z, kit.stone().at(x, y, z));
                else if (y == up) to.at(x, y, z, kit.cap() + "_stairs" + facing((front + 2) % 4));
                else if (!roof) to.at(x, y, z, "air");
            }
        }
    }

    /** A gate goes from the sand to the street through everything. Only the front one is open. */
    private void gate(CityKit kit, int x, int z, int k, double dx, double dz, CityBuilder.Plan.Visitor to) {
        boolean open = Math.abs(along(front, dx, dz)) < GATE && out(front, dx, dz) > 0;
        for (int y = 1; y <= GATE_HEIGHT; y++) to.at(x, y, z, k == RAIL && !open ? "iron_bars" : "air");
        // The rows in front of it are too low to go over it, so a landing does.
        if (top(k) <= GATE_HEIGHT + 2) to.at(x, GATE_HEIGHT + 1, z, PALE);
        if (top(k) == GATE_HEIGHT + 2) to.at(x, GATE_HEIGHT + 2, z, "air");
        if (k % 4 == 2 && Math.abs(Math.abs(along(open ? front : outward(dx, dz), dx, dz)) - (GATE - .5)) < .1) to.at(x, GATE_HEIGHT, z, "lantern[hanging=true]");
    }

    /** The pale courses and rails. */
    private static final String PALE = "smooth_sandstone";

    private static String facing(int side) { return "[facing=" + SIDES[side] + ",half=bottom]"; }

    private void box(CityKit kit, CityBuilder.Plan.Visitor to) {
        double from = reach(box);
        for (double a = -BOX + .5; a < BOX; a++)
            for (int o = 0; o < BOX_ROWS; o++) {
                int x = (int) Math.round(px(box, a, from + o)), z = (int) Math.round(pz(box, a, from + o));
                boolean side = Math.abs(a) > BOX - 1, end = o == 0 || o == BOX_ROWS - 1;
                for (int y = 1; y < BOX_FLOOR; y++) to.at(x, y, z, kit.stone().at(x, y, z));
                to.at(x, BOX_FLOOR, z, "dark_oak_planks");
                to.at(x, BOX_FLOOR + 1, z, side && end ? kit.post() : o == 0 ? "dark_oak_fence" : "red_carpet");
                for (int y = BOX_FLOOR + 2; y <= BOX_FLOOR + 5; y++) to.at(x, y, z, side && end ? kit.post() : "air");
                to.at(x, BOX_FLOOR + 6, z, Math.floorMod((int) Math.floor(a), 2) == 0 ? kit.wool() : "white_wool");
                if (Math.abs(a) == .5 && o == 3) to.at(x, BOX_FLOOR + 1, z, "dark_oak_stairs" + facing(box));
                if (Math.abs(a) == 2.5 && o == 3) to.at(x, BOX_FLOOR + 1, z, kit.wood() + "_stairs" + facing(box));
            }
    }

    /** Where the ruler sits. */
    public Seat throne() { return new Seat((int) Math.round(px(box, .5, reach(box) + 3)), BOX_FLOOR + 1, (int) Math.round(pz(box, .5, reach(box) + 3)), (box + 2) % 4); }

    /** Masts on the walk with long flags, the city's colour every other time. */
    private void masts(CityKit kit, CityBuilder.Plan.Visitor to) {
        String[] others = {"red_wool", "yellow_wool", "blue_wool", "green_wool"};
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8 + Math.PI / 16;
            int x = (int) Math.round(cx + (ax + WALK + .3) * Math.cos(a)), z = (int) Math.round(cz + (az + WALK + .3) * Math.sin(a));
            for (int y = WALK_TOP + 2; y <= TOP; y++) to.at(x, y, z, kit.post());
            int out = z > cz ? -1 : 1; // over the seats, so that nothing hangs past the wall
            for (int y = TOP - 3; y <= TOP; y++) for (int j = 1; j <= 2; j++) to.at(x, y, z + out * j, i % 2 == 0 ? kit.wool() : others[i / 2 % 4]);
        }
    }
}

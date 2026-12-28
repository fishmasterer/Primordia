package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.List;

/**
 * What every colosseum shares: an oval of sand with its middle at 0, 0, gates at its two ends, the ruler's box on the north side, and the seats.
 * A place is told by how far it is from the sand ({@link #out}) and which way ({@link #turn}).
 */
final class ColosseumBowl {
    /** The sand reaches this far from the middle, along x and along z. */
    static final double LONG = 42.5, SHORT = 34.5;
    /** A colosseum and the land round it reach this far from the middle, along x and along z. */
    static final int HALF = 104;
    /** Half the width of a gate, and how high it is. */
    static final int GATE = 3, GATE_HEIGHT = 7;
    /** Half the width of the ruler's box. */
    static final int BOX = 7;

    /** A place in the seats: the block somebody's feet are in, and which way they look, as {@link ColosseumPlan.Seat}. */
    final List<ColosseumPlan.Seat> seats = new ArrayList<>();
    ColosseumPlan.Seat throne;

    /** How the sand rises and falls. It runs out flat to the wall and the gates, whatever this says. */
    ArenaCanvas.Lie rise = (x, z) -> 0;

    /** The height somebody's feet are at on the sand here, on the bare ground. */
    int floor(int x, int z) {
        double edge = (1 - Math.hypot(x / LONG, z / SHORT)) * SHORT, gate = Math.hypot(Math.max(0, Math.abs(z) - 6), LONG - Math.abs(x)) - 3;
        double k = Math.clamp(Math.min(edge / 9, gate / 10), 0, 1);
        return (int) Math.round(rise.at(x, z) * k * k * (3 - 2 * k));
    }

    /** One column of the sand: {@code top} at the height it has here, {@code under} below. */
    void sand(ArenaCanvas c, int x, int z, String top, String under) {
        int y = floor(x, z);
        for (int h = -8; h < y - 1; h++) c.set(x, h, z, under);
        c.set(x, y - 1, z, top);
        for (int h = y; h < 1; h++) c.set(x, h, z, ArenaCanvas.AIR);
    }

    /** {@link #sand}, with a pool a block deep wherever it lies below the level of the gates. */
    void wet(ArenaCanvas c, int x, int z, String top, String under, String bed, String water) {
        boolean pool = floor(x, z) < 0;
        sand(c, x, z, pool ? bed : top, under);
        for (int h = floor(x, z); h < 0; h++) c.set(x, h, z, water);
    }

    /** How many blocks from the edge of the sand a column is; 0 or less on it. */
    static double out(double x, double z) {
        if (x * x / (LONG * LONG) + z * z / (SHORT * SHORT) <= 1) return 0;
        double low = 0, high = 150;
        for (int i = 0; i < 18; i++) {
            double t = (low + high) / 2, a = LONG + t, b = SHORT + t;
            if (x * x / (a * a) + z * z / (b * b) <= 1) high = t;
            else low = t;
        }
        return high;
    }

    /** Which way a column lies from the middle, from 0 to 1 round the oval, beginning at the east gate and going by the south. */
    static double turn(double x, double z, double out) {
        double a = Math.atan2(z / (SHORT + out), x / (LONG + out)) / (2 * Math.PI);
        return a < 0 ? a + 1 : a;
    }

    /** The place {@code out} blocks from the sand, {@code turn} of the way round. */
    static double[] at(double turn, double out) {
        return new double[]{Math.cos(turn * 2 * Math.PI) * (LONG + out), Math.sin(turn * 2 * Math.PI) * (SHORT + out)};
    }

    /** The side a row of seats climbs to here, as stairs name it. */
    static String up(double x, double z, double out) {
        double a = x / Math.pow(LONG + out, 2), b = z / Math.pow(SHORT + out, 2);
        return Math.abs(a) > Math.abs(b) ? a > 0 ? "east" : "west" : b > 0 ? "south" : "north";
    }

    static String stair(String kind, String facing) {
        return kind + "_stairs[facing=" + facing + ",half=bottom,shape=straight]";
    }

    static boolean inGate(double x, double z) {
        return Math.abs(z) <= GATE && Math.abs(x) > LONG - 4;
    }

    static boolean inBox(double x, double z, double out) {
        return z < 0 && Math.abs(x) <= BOX && out <= 9;
    }

    /** How far round the oval, in blocks, a place is from the nearest of {@code n} spokes; the first lies half a step from the gate. */
    static double spoke(double turn, double out, int n) {
        double t = turn * n - .5;
        return Math.abs(t - Math.round(t)) / n * 2 * Math.PI * ((LONG + SHORT) / 2 + out);
    }

    /** A seat with somebody's feet at {@code y}, who looks down at the sand. */
    void seat(int x, int y, int z, String up) {
        seats.add(new ColosseumPlan.Seat(x, y, z, switch (up) { case "south" -> 180; case "north" -> 0; case "east" -> 90; default -> 270; }));
    }

    /** The way straight out from the middle at a turn, one block long: x and z. The way along the oval is {@code -z, x}. */
    static double[] away(double turn) {
        double x = Math.cos(turn * 2 * Math.PI) / LONG, z = Math.sin(turn * 2 * Math.PI) / SHORT, d = Math.hypot(x, z);
        return new double[]{x / d, z / d};
    }

    /**
     * Stands of one tier: a wall of {@code wall} blocks round the sand with a {@code rim} on it, then {@code rows} of seats, each a block higher.
     *
     * @param ways  how many ways up cut through them, and {@code way} the stairs of those
     * @param steps the stairs of the seats, by name
     */
    record Stands(int wall, int rows, int ways, ArenaCanvas.Brush stone, String rim, ArenaCanvas.Brush steps, String way) {
        /** The height somebody behind the last row stands at. */
        int top() {
            return wall + rows;
        }
    }

    /** One column of stands, {@code t} blocks from the sand; false where it isn't one of theirs. */
    boolean stands(ArenaCanvas c, Stands s, int x, int z, double t) {
        int k = (int) Math.ceil(t);
        if (k < 1 || k > s.rows + 1) return false;
        int top = k == 1 ? s.wall : s.wall + k - 2;
        for (int y = -4; y < top; y++) c.set(x, y, z, s.stone.at(x, y, z));
        if (k == 1) {
            c.set(x, top, z, s.rim);
            return true;
        }
        boolean way = spoke(turn(x, z, t), t, s.ways) < 1.2;
        String up = up(x, z, t);
        c.set(x, top, z, stair(way ? s.way : s.steps.at(x, top, z), up));
        for (int y = top + 1; y < top + 4; y++) c.set(x, y, z, ArenaCanvas.AIR);
        if (!way) seat(x, top + 1, z, up);
        return true;
    }

    /** Barred gates at both ends, through everything to the outside: {@code frame} round them and {@code floor} below. */
    static void gates(ArenaCanvas c, int deep, String frame, String floor) {
        for (int s = -1; s <= 1; s += 2) for (int d = 0; d <= deep; d++) for (int z = -GATE - 1; z <= GATE + 1; z++) for (int y = -1; y <= GATE_HEIGHT; y++) {
            int x = s * ((int) LONG + d);
            boolean edge = Math.abs(z) == GATE + 1 || y == GATE_HEIGHT || y == GATE_HEIGHT - 1 && Math.abs(z) == GATE;
            c.set(x, y, z, y < 0 ? floor : edge ? frame : d == 2 ? "iron_bars[north=true,south=true]" : ArenaCanvas.AIR);
        }
    }

    /** A bowl of fire on a post. */
    static void brazier(ArenaCanvas c, int x, int y, int z, int tall, String post, String rim) {
        for (int i = 0; i < tall; i++) c.set(x, y + i, z, post);
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) c.set(x + o[0], y + tall, z + o[1], rim);
        c.set(x, y + tall, z, "netherrack");
        c.set(x, y + tall + 1, z, "fire");
    }
}

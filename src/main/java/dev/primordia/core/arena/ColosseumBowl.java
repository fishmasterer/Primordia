package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.List;

/**
 * What every colosseum shares: an oval of sand with its middle at 0, 0, gates at its two ends, the ruler's box on the north side, and the seats.
 * A place is told by how far it is from the sand ({@link #out}) and which way ({@link #turn}).
 */
final class ColosseumBowl {
    /** The sand reaches this far from the middle, along x and along z. */
    static final double LONG = 28.5, SHORT = 22.5;
    /** Half the width of a gate, and how high it is. */
    static final int GATE = 3, GATE_HEIGHT = 7;
    /** Half the width of the ruler's box. */
    static final int BOX = 7;

    /** A place in the seats: the block somebody's feet are in, and which way they look, as {@link ColosseumPlan.Seat}. */
    final List<ColosseumPlan.Seat> seats = new ArrayList<>();
    ColosseumPlan.Seat throne;

    /** How many blocks from the edge of the sand a column is; 0 or less on it. */
    static double out(double x, double z) {
        if (x * x / (LONG * LONG) + z * z / (SHORT * SHORT) <= 1) return 0;
        double low = 0, high = 130;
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

package dev.primordia.core.voyage.ship;

/**
 * Where the insides of ships are and what their shell looks like. Every ship that has been entered has a plot of its own in
 * one world, numbered from 1 and never used again, on a grid wide enough that nobody inside one keeps another loaded.
 * For now every ship has the same single room, behind its bay door.
 */
public final class Rooms {
    private Rooms() {}

    /** Blocks between two plots: more than the farthest view reaches. */
    public static final int APART = 1024;
    private static final int ROW = 1000;
    /** The height of the floor, and how far from the plot's corner the room is. The room lies in one chunk. */
    public static final int FLOOR = 64;
    private static final int IN = 4;
    /** The shell's size, walls included. */
    public static final int WIDE = 6, HIGH = 5, LONG = 6;
    /** The door is two blocks high in the north wall. */
    private static final int DOOR_X = 2;

    /** One block of a room. */
    public enum Piece { WALL, LIGHT, DOOR, FREE }

    /** The lowest, north-western corner of a plot's shell. */
    public record Corner(int x, int y, int z) {}

    public static Corner corner(int plot) {
        if (plot < 1) throw new IllegalArgumentException("Plots start at 1: " + plot);
        return new Corner((plot - 1) % ROW * APART + IN, FLOOR, (plot - 1) / ROW * APART + IN);
    }

    /** The plot a place belongs to, or 0 for none. */
    public static int plotAt(int x, int z) {
        int half = APART / 2, col = Math.floorDiv(x + half, APART), row = Math.floorDiv(z + half, APART);
        return col < 0 || col >= ROW || row < 0 || row >= Integer.MAX_VALUE / ROW ? 0 : row * ROW + col + 1;
    }

    /** What the shell has at a place counted from its corner, or null outside it. */
    public static Piece piece(int dx, int dy, int dz) {
        if (dx < 0 || dy < 0 || dz < 0 || dx >= WIDE || dy >= HIGH || dz >= LONG) return null;
        if (dz == 0 && dx == DOOR_X && (dy == 1 || dy == 2)) return Piece.DOOR;
        if (dy == HIGH - 1 && (dx == 1 || dx == WIDE - 2) && (dz == 1 || dz == LONG - 2)) return Piece.LIGHT;
        return dx == 0 || dy == 0 || dz == 0 || dx == WIDE - 1 || dy == HIGH - 1 || dz == LONG - 1 ? Piece.WALL : Piece.FREE;
    }

    /** What is at a place in the world, or null outside every shell. */
    public static Piece pieceAt(int x, int y, int z) {
        int plot = plotAt(x, z);
        if (plot == 0) return null;
        Corner c = corner(plot);
        return piece(x - c.x(), y - c.y(), z - c.z());
    }

    /** Where someone who comes in stands: x, y, z, with their back to the door. */
    public static double[] entry(int plot) {
        Corner c = corner(plot);
        return new double[]{c.x() + DOOR_X + 0.5, c.y() + 1, c.z() + 1.5};
    }
}

package dev.thumbwise.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The blocks one held press puts down. The first may go anywhere; the second settles the direction, and from then on there is only that line.
 * Somebody who moves fast gets the places in between as well, and no place twice.
 */
public final class Row {
    /** How many places further on at once: more than that is somewhere else. */
    public static final int LEAP = 4;

    public record Cell(int x, int y, int z) {
        Cell on(int[] d) { return new Cell(x + d[0], y + d[1], z + d[2]); }
    }

    private Cell last;
    private int[] way; // one step, once settled

    public Row(Cell first) { last = first; }
    public Cell last() { return last; }
    /** One step along the row as {x, y, z}, or null while there is only one block. */
    public int[] way() { return way == null ? null : way.clone(); }

    /**
     * The places to fill now, in order.
     * @param want where a block would go by where the player looks
     * @param climbing the player stands over the last block, so that the row may go up; otherwise looking at its top would stack blocks nobody asked for
     */
    public List<Cell> next(Cell want, boolean climbing) {
        int[] d = {want.x - last.x, want.y - last.y, want.z - last.z}, w = way;
        int axis = -1;
        if (w == null) {
            for (int i = 0; i < 3; i++) if (d[i] != 0) {
                if (axis >= 0) return List.of(); // askew
                axis = i;
            }
            if (axis < 0 || axis == 1 && !(climbing && d[1] == 1)) return List.of();
            w = new int[3];
            w[axis] = Integer.signum(d[axis]);
        } else {
            for (int i = 0; i < 3; i++) if (w[i] != 0) axis = i;
            // An aim that wanders a block to the side still means the row, but another height does not.
            for (int i = 0; i < 3; i++) if (i != axis && Math.abs(d[i]) > (i == 1 || axis == 1 ? 0 : 1)) return List.of();
        }
        int n = d[axis] * w[axis];
        if (n < 1 || n > LEAP) return List.of();
        List<Cell> out = new ArrayList<>();
        for (Cell c = last.on(w); out.size() < n; c = c.on(w)) out.add(c);
        return out;
    }

    /**
     * Whether a look at the block just laid means the place in front of it. The next block hides the ground behind it, so somebody who has not gone that way
     * is only looking where they looked before, and would get a row towards themselves.
     * @param x how far the player has gone since the press; @param z likewise
     */
    public boolean meant(Cell want, double x, double z) { return way != null || want.y != last.y || (want.x - last.x) * x + (want.z - last.z) * z > 0.5; }

    /** A block went down there. */
    public void placed(Cell c) {
        if (way == null) way = new int[] {Integer.signum(c.x - last.x), Integer.signum(c.y - last.y), Integer.signum(c.z - last.z)};
        last = c;
    }
}

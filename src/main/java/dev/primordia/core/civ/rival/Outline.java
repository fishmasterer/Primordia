package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityBuilder;

import java.util.Arrays;

/**
 * How far each spot round a place lies outside its own ground, whatever shape that has: the land is graded round the shape itself, and what the
 * plan leaves alone inside its rectangle stays as it was. Read from the plan: its ground is every column it lays.
 */
public final class Outline {
    private final int half, width;
    private final byte[] out;

    /** @param bank how far out it is asked, at most 100 */
    public Outline(CityBuilder.Plan plan, int bank) {
        half = plan.half + bank;
        width = 2 * half + 1;
        out = new byte[width * width];
        Arrays.fill(out, (byte) (bank + 1));
        plan.forEach((x, y, z, b) -> { if (y == 0) out[at(x, z)] = 0; });
        // Each spot is one further out than the nearest of its eight neighbours: once down and once back up reaches every one of them.
        for (int i = 0; i < out.length; i++) nearer(i, -1);
        for (int i = out.length - 1; i >= 0; i--) nearer(i, 1);
    }

    private void nearer(int i, int way) {
        int x = i / width, z = i % width, least = out[i] - 1;
        for (int[] d : new int[][] {{0, way}, {way, -1}, {way, 0}, {way, 1}}) {
            int nx = x + d[0], nz = z + d[1];
            if (nx >= 0 && nz >= 0 && nx < width && nz < width) least = Math.min(least, out[nx * width + nz]);
        }
        out[i] = (byte) (least + 1);
    }

    private int at(int dx, int dz) {
        return (dx + half) * width + dz + half;
    }

    /** Blocks from the nearest of its ground, diagonals counted as one; 0 on it. */
    public int out(int dx, int dz) {
        return Math.max(Math.abs(dx), Math.abs(dz)) > half ? Integer.MAX_VALUE : out[at(dx, dz)];
    }
}

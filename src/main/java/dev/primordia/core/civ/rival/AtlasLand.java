package dev.primordia.core.civ.rival;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The land a town has explored, as its Atlas keeps and draws it. Every chunk is {@link #PER_CHUNK} cells of
 * {@link #CELL} blocks, one byte each: what lies there, how the light falls on it, and whether it was only guessed from
 * the biome. 0 is land nobody in the town has seen. After the cells a chunk keeps how high each of them is. Pure: the mod side reads the world, the screen paints the grid.
 */
public final class AtlasLand {
    private AtlasLand() {}

    /** What a cell can be. Saved by its place in this list, so add new ones at the end (at most 15). */
    public enum Kind { DEEP, WATER, MEADOW, FOREST, CONIFER, JUNGLE, SWAMP, SAVANNA, DESERT, BADLANDS, SNOW, ROCK, SAND;
        public boolean water() { return this == DEEP || this == WATER; }
    }

    public static final int CELL = 4, SIDE = 16 / CELL, PER_CHUNK = SIDE * SIDE, KEPT = 2 * PER_CHUNK;
    /** Shades run 0 (turned away from the light) to 4; {@link #FLAT} is level ground. */
    public static final int FLAT = 2, SHADES = 5;
    private static final int GUESS = 0x80;
    private static final Kind[] KINDS = Kind.values();

    public static byte cell(Kind kind, int shade, boolean guess) {
        return (byte) (kind.ordinal() + 1 | Math.max(0, Math.min(SHADES - 1, shade)) << 4 | (guess ? GUESS : 0));
    }

    /** What a cell is, or null for unseen land. */
    public static Kind kind(byte cell) {
        int k = (cell & 15) - 1;
        return k < 0 || k >= KINDS.length ? null : KINDS[k];
    }

    public static int shade(byte cell) {
        return Math.min(SHADES - 1, cell >> 4 & 7);
    }

    public static boolean guess(byte cell) {
        return (cell & GUESS) != 0;
    }

    /** The shade of ground that rises {@code rise} blocks from its north-west to its south-east, over two cells. */
    public static int shadeOf(int rise) {
        return FLAT + Math.max(-2, Math.min(2, Math.round(rise / 3f)));
    }

    /** The lowest height kept, and how many blocks lie between one kept height and the next. */
    private static final int LOWEST = -64, RISE = 2;
    /** What {@link Grid#high} says of land whose height nobody has read. */
    public static final int UNKNOWN = Integer.MIN_VALUE;

    /** A height in one byte; 0 is kept for one that isn't known. */
    public static byte height(int y) {
        return (byte) (1 + Math.max(0, Math.min(254, Math.floorDiv(y - LOWEST, RISE))));
    }

    /** The height a byte stands for, or {@link #UNKNOWN}. */
    public static int heightOf(byte b) {
        return b == 0 ? UNKNOWN : ((b & 255) - 1) * RISE + LOWEST;
    }

    public static long key(int chunkX, int chunkZ) {
        return (long) chunkZ << 32 | chunkX & 0xFFFFFFFFL;
    }

    public static int keyX(long key) { return (int) key; }

    public static int keyZ(long key) { return (int) (key >> 32); }

    /** A grid sent to one screen is never more than this many cells a side; a bigger map uses coarser cells. */
    public static final int MAX_SIDE = 640;

    /** A square of land: {@code side} by {@code side} cells of {@code step} blocks from (x0, z0), row by row. */
    public record Grid(int x0, int z0, int step, int side, byte[] cells, byte[] heights) {
        public static final Grid EMPTY = new Grid(0, 0, CELL, 0, new byte[0], new byte[0]);

        /** Whether another grid shows the same land. */
        public boolean same(Grid o) {
            return x0 == o.x0 && z0 == o.z0 && step == o.step && side == o.side && Arrays.equals(cells, o.cells) && Arrays.equals(heights, o.heights);
        }

        /** How high the land is there, or {@link #UNKNOWN}. */
        public int high(int x, int z) {
            int i = Math.floorDiv(x - x0, step), j = Math.floorDiv(z - z0, step);
            return i < 0 || j < 0 || i >= side || j >= side ? UNKNOWN : heightOf(heights[j * side + i]);
        }

        public byte at(int x, int z) {
            int i = Math.floorDiv(x - x0, step), j = Math.floorDiv(z - z0, step);
            return i < 0 || j < 0 || i >= side || j >= side ? 0 : cells[j * side + i];
        }

        public byte[] pack() {
            Deflater d = new Deflater(Deflater.BEST_SPEED);
            try {
                byte[] all = Arrays.copyOf(cells, cells.length * 2);
                System.arraycopy(heights, 0, all, cells.length, cells.length);
                d.setInput(all);
                d.finish();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                while (!d.finished()) out.write(buf, 0, d.deflate(buf));
                return out.toByteArray();
            } finally {
                d.end();
            }
        }

        /** Reads {@link #pack}; anything broken or too big gives an empty grid, so the Atlas still opens. */
        public static Grid unpack(int x0, int z0, int step, int side, byte[] packed) {
            if (side <= 0 || side > MAX_SIDE || step <= 0) return EMPTY;
            byte[] all = new byte[2 * side * side];
            Inflater f = new Inflater();
            try {
                f.setInput(packed);
                int n = 0;
                while (n < all.length) {
                    int got = f.inflate(all, n, all.length - n);
                    if (got <= 0) return EMPTY;
                    n += got;
                }
                return new Grid(x0, z0, step, side, Arrays.copyOf(all, side * side), Arrays.copyOfRange(all, side * side, all.length));
            } catch (DataFormatException e) {
                return EMPTY;
            } finally {
                f.end();
            }
        }
    }

    /** The explored chunks within {@code reach} blocks of a point, as one grid. */
    public static Grid grid(Map<Long, byte[]> chunks, int x, int z, int reach) {
        int step = CELL;
        while (2L * reach / step + 2 * 16 / step > MAX_SIDE) step *= 2;
        int align = Math.max(16, step);
        int x0 = Math.floorDiv(x - reach, align) * align, z0 = Math.floorDiv(z - reach, align) * align;
        int side = Math.min(MAX_SIDE, 2 * reach / step + 2 * 16 / step);
        byte[] cells = new byte[side * side], heights = new byte[side * side];
        for (var e : chunks.entrySet()) {
            byte[] c = e.getValue();
            if (c.length < PER_CHUNK) continue;
            int bx = keyX(e.getKey()) * 16 - x0, bz = keyZ(e.getKey()) * 16 - z0;
            if (bx < 0 || bz < 0 || bx / step >= side || bz / step >= side) continue;
            for (int j = 0; j < SIDE; j++)
                for (int i = 0; i < SIDE; i++) {
                    int gx = (bx + i * CELL) / step, gz = (bz + j * CELL) / step;
                    if (gx >= side || gz >= side) continue;
                    cells[gz * side + gx] = c[j * SIDE + i];
                    if (c.length == KEPT) heights[gz * side + gx] = c[PER_CHUNK + j * SIDE + i];
                }
        }
        return new Grid(x0, z0, step, side, cells, heights);
    }

    /** Whether a chunk still needs a real look: never seen, only guessed, or read before heights were kept. */
    public static boolean unseen(byte[] chunk) {
        return chunk == null || chunk.length != KEPT || guess(chunk[0]);
    }

    public static boolean same(byte[] a, byte[] b) {
        return Arrays.equals(a, b);
    }

    /**
     * How far a nation's border runs round one of its cities, by the city's size. The border only shows who answers to
     * whom: no rule reads it.
     */
    public static int reach(String size) {
        return switch (size) { case "city" -> 200; case "town" -> 160; default -> 120; };
    }
}

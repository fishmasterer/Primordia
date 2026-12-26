package dev.primordia.core.field;

import dev.primordia.core.battle.Ground;

/** A battlefield from above for the map its leaders use (docs/battlefields.md, "The map"): what each two blocks are and how high. A byte each. Pure. */
public record FieldMap(int half, byte[] cells) {
    /** What a cell is, the last that applies. */
    public enum What { OPEN, WOOD, WET, DEEP, SOLID }

    /** Blocks to a cell, and how many heights are told apart, from the lowest cell up. */
    public static final int CELL = 2, HEIGHTS = 50;

    public static FieldMap of(Ground ground, FieldSize size) {
        int half = size.half(), wide = size.across / CELL;
        double low = Double.MAX_VALUE;
        for (int i = 0; i < wide * wide; i++) low = Math.min(low, ground.height(at(i % wide, half), at(i / wide, half)));
        byte[] cells = new byte[wide * wide];
        for (int i = 0; i < cells.length; i++) {
            double x = at(i % wide, half), z = at(i / wide, half);
            What w = ground.solid(x, z) ? What.SOLID : ground.deep(x, z) ? What.DEEP : ground.wet(x, z) ? What.WET : ground.wooded(x, z) ? What.WOOD : What.OPEN;
            cells[i] = (byte) (w.ordinal() * HEIGHTS + (int) Math.min(HEIGHTS - 1, ground.height(x, z) - low));
        }
        return new FieldMap(half, cells);
    }

    private static double at(int cell, int half) {
        return cell * CELL - half + CELL / 2.0;
    }

    public int wide() {
        return half * 2 / CELL;
    }

    /** Whether it holds as many cells as it says, and nothing unknown: it may come from anywhere. */
    public boolean sound() {
        if (half <= 0 || half > 1024 || cells.length != wide() * wide()) return false;
        for (byte b : cells) if ((b & 255) >= What.values().length * HEIGHTS) return false;
        return true;
    }

    public What what(int cx, int cz) {
        return What.values()[(cells[cx + cz * wide()] & 255) / HEIGHTS];
    }

    public int height(int cx, int cz) {
        return (cells[cx + cz * wide()] & 255) % HEIGHTS;
    }
}

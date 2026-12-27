package dev.primordia.core.wild;

/**
 * Currents of the sea (docs/habitats.md, "Currents"): a band of water that runs along every coast, a little way out, always with the
 * land on its left. Where one runs follows from where the land is, so the server and every client find the same one and
 * nothing is saved or sent. Pure.
 */
public final class Currents {
    private Currents() {}

    /** Nearer land than this there is none, and land must be within {@link #FAR}: the band is what lies between, in blocks. */
    public static final int NEAR = 20, FAR = 36;
    /** A current is worked out for squares this wide. */
    public static final int CELL = 8;
    /** How far below the surface it runs. */
    public static final int DEEP = 14;
    /** What it adds to a swimmer's speed each tick: about half of what a fast swimmer does by itself. */
    public static final double PUSH = 0.014;
    /** Schools travel at dawn and dusk, times of day in ticks. */
    private static final long DAWN = 22800, MORNING = 1200, DUSK = 11800, NIGHT = 13800;
    /** How far from a current a school will go to it, and how far it goes in one swim along it. */
    public static final int JOIN = 24, LEG = 12;
    /** Travelling with a school: this near one, for so many checks, which come every {@link #CHECK} ticks. */
    public static final int WITH = 16, CHECKS = 10, CHECK = 40;

    private static final int WAYS = 16;

    public interface Land {
        /** Whether there is land, not sea, at a column. */
        boolean at(int x, int z);
    }

    /** Which way the water runs in this square: {x, z}, one long, or null where it stands still. */
    public static double[] in(int cellX, int cellZ, Land land) {
        int x = cellX * CELL + CELL / 2, z = cellZ * CELL + CELL / 2;
        if (land.at(x, z)) return null;
        double lx = 0, lz = 0;
        for (int i = 0; i < WAYS; i++) {
            double a = 2 * Math.PI * i / WAYS, dx = Math.cos(a), dz = Math.sin(a);
            if (land.at((int) Math.round(x + dx * NEAR), (int) Math.round(z + dz * NEAR))) return null;
            if (land.at((int) Math.round(x + dx * FAR), (int) Math.round(z + dz * FAR))) {
                lx += dx;
                lz += dz;
            }
        }
        double len = Math.hypot(lx, lz);
        return len < 0.5 ? null : new double[]{-lz / len, lx / len}; // none, or land on both sides: a strait lies still
    }

    /** Whether schools are on the move at this time of day. */
    public static boolean travels(long dayTime) {
        long t = Math.floorMod(dayTime, 24000);
        return t >= DAWN || t < MORNING || t >= DUSK && t < NIGHT;
    }
}

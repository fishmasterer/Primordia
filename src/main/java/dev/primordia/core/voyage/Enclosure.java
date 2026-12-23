package dev.primordia.core.voyage;

/**
 * Whether a body stands somewhere shut in: a cave, a dug hole, a room with a roof and walls (docs/planet-sky.md,
 * "Weather"). Looks out from the head in {@link #WAYS} directions and counts how many meet rock before they meet open
 * sky. A lone roof, a tree or an overhang lets most of them out; a doorway lets one or two. Pure.
 */
public final class Enclosure {
    private Enclosure() {}

    /** Directions looked in: sixteen round, at three heights. */
    public static final int WAYS = 48;
    /** How many may see out, so a door or a cave mouth round a bend can stay open. */
    public static final int OPEN_ALLOWED = 5;
    /** How far a look goes, in blocks. One that meets nothing by then, with a roof all the way, is still inside. */
    public static final int FAR = 10;
    private static final double[] PITCH = {0, 0.5, 1.1};

    public interface Ground {
        /** Whether a block stops the weather: anything a body can't walk through. */
        boolean solid(int x, int y, int z);

        /** Whether nothing at all is above a place. */
        boolean sky(int x, int y, int z);
    }

    public static boolean shut(Ground g, double x, double y, double z) {
        if (g.sky(floor(x), floor(y), floor(z))) return false;
        int out = 0;
        for (double pitch : PITCH) for (int i = 0; i < WAYS / PITCH.length; i++) {
            double a = 2 * Math.PI * i * PITCH.length / WAYS, dx = Math.cos(a) * Math.cos(pitch), dz = Math.sin(a) * Math.cos(pitch), dy = Math.sin(pitch);
            if (seesOut(g, x, y, z, dx, dy, dz) && ++out > OPEN_ALLOWED) return false;
        }
        return true;
    }

    private static boolean seesOut(Ground g, double x, double y, double z, double dx, double dy, double dz) {
        for (double d = 0.5; d <= FAR; d += 0.5) {
            int bx = floor(x + dx * d), by = floor(y + dy * d), bz = floor(z + dz * d);
            if (g.solid(bx, by, bz)) return false;
            if (g.sky(bx, by, bz)) return true;
        }
        return false;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }
}

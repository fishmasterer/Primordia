package dev.primordia.core.tidepool;

/**
 * The water and light of the Tide Pool as a Spawnling sees them: the colour of the murk in every direction, the net of
 * light the surface throws on the seabed, and where shafts of sun stand. Only for the client: no rule reads any of it.
 */
public final class PoolLight {
    private PoolLight() {}

    // ---- colours ----------------------------------------------------------------------------------------------

    /**
     * The water's colours, each red, green and blue from 0 to 1.
     *
     * @param up straight up, @param level towards the horizon (and what everything far off fades to), @param down straight down
     * @param window the sky as it shows through the surface overhead, @param sun the colour of the light that falls through
     */
    public record Water(float[] up, float[] level, float[] down, float[] window, float[] sun) {}

    private static final Water
            YOUNG = water(0x66CCA8, 0x1B746E, 0x0A2E36, 0xCCFFE6, 0xFFF5B8),
            GROWN = water(0x6BDBE6, 0x1A809E, 0x083352, 0xDBFFFF, 0xFFF5C2),
            NIGHT = water(0x1B4C80, 0x0B2A4C, 0x05121F, 0x406B9E, 0x739ED9);

    private static Water water(int up, int level, int down, int window, int sun) {
        return new Water(rgb(up), rgb(level), rgb(down), rgb(window), rgb(sun));
    }

    private static float[] rgb(int c) {
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    private static float[] mix(float[] a, float[] b, double k) {
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = (float) (a[i] + (b[i] - a[i]) * k);
        return out;
    }

    /** How much of a biome's own water colour shows: hardly any in a hatchling's green murk, more as the water clears. */
    private static double biome(double grown) {
        return 0.05 + 0.25 * unit(grown);
    }

    /**
     * The water round a Spawnling.
     *
     * @param grown 0 for a hatchling (green murk) to 1 at full size (clear blue)
     * @param day   0 at night to 1 at noon
     * @param open  how much of the sky reaches the eyes, 0 in a cave to 1
     * @param biome the biome's water colour
     */
    public static Water water(double grown, double day, double open, int biome) {
        double lit = unit(day) * unit(open), dark = 0.35 + 0.65 * unit(open);
        float[] own = rgb(biome);
        float most = Math.max(0.01f, Math.max(own[0], Math.max(own[1], own[2])));
        return new Water(colour(YOUNG.up, GROWN.up, NIGHT.up, grown, lit, dark, own, most), colour(YOUNG.level, GROWN.level, NIGHT.level, grown, lit, dark, own, most),
                colour(YOUNG.down, GROWN.down, NIGHT.down, grown, lit, dark, own, most), mix(NIGHT.window, mix(YOUNG.window, GROWN.window, unit(grown)), lit),
                mix(NIGHT.sun, mix(YOUNG.sun, GROWN.sun, unit(grown)), lit));
    }

    private static float[] colour(float[] young, float[] old, float[] night, double grown, double lit, double dark, float[] biome, float most) {
        float[] c = mix(night, mix(young, old, unit(grown)), lit);
        float bright = Math.max(c[0], Math.max(c[1], c[2]));
        c = mix(c, new float[]{biome[0] / most * bright, biome[1] / most * bright, biome[2] / most * bright}, biome(grown));
        for (int i = 0; i < 3; i++) c[i] *= (float) dark;
        return c;
    }

    /** The murk's colour in a direction: {@code y} is up, -1 to 1, and {@code sunward} the cosine of the angle to the sun. */
    public static float[] murk(Water w, double y, double sunward, double sun) {
        float[] c = y > 0 ? mix(w.level, w.up, Math.pow(y, 0.8)) : mix(w.level, w.down, Math.pow(-y, 0.6));
        // None of it at the horizon: there the far land fades to one flat colour, which must be the same.
        double k = 0.35 * sun * Math.pow(Math.max(0, sunward), 5) * unit(y * 3);
        for (int i = 0; i < 3; i++) c[i] = (float) Math.min(1, c[i] + w.sun[i] * k);
        return c;
    }

    /** How far the sky shows through the surface when looking up this steeply: most of it overhead, as under real water, with a soft edge. */
    public static double window(double y) {
        double t = unit((y - 0.25) / 0.65);
        return t * t * (3 - 2 * t);
    }

    /** What is left of a light this far off, 0 to 1. */
    public static double through(double distance, double murk) {
        double q = Math.max(0, distance) / Math.max(1, murk);
        return q >= 1 ? 0 : (1 - q) * (1 - q);
    }

    private static double unit(double v) {
        return Math.max(0, Math.min(1, v));
    }

    // ---- the net of light -------------------------------------------------------------------------------------

    /** The net's picture is this many pixels a side and repeats; it moves through this many pictures and starts over. */
    public static final int NET = 64, FRAMES = 48;
    /** How long a picture stays, in ticks. */
    public static final int FRAME_TICKS = 3;

    /** The turns each layer of ripples makes in one round: whole numbers, so the last picture leads back to the first. */
    private static final int[] TURNS = {-2, -1, 1, 1};

    /** One picture of the net: {@link #NET} by {@link #NET} brightnesses from 0 to 255, seamless on all sides. */
    public static byte[] net(int frame) {
        byte[] out = new byte[NET * NET];
        double round = Math.PI * 2, at = round * Math.floorMod(frame, FRAMES) / FRAMES;
        for (int py = 0; py < NET; py++)
            for (int px = 0; px < NET; px++) {
                double x = round * px / NET - 250, y = round * py / NET - 250, ix = x, iy = y, c = 1;
                for (int n = 0; n < TURNS.length; n++) {
                    double t = at * TURNS[n] + n * 1.7;
                    double nx = x + Math.cos(t - ix) + Math.sin(t + iy), ny = y + Math.sin(t - iy) + Math.cos(t + ix);
                    ix = nx;
                    iy = ny;
                    c += 1 / Math.hypot(x / (Math.sin(ix + t) / 0.0045), y / (Math.cos(iy + t) / 0.0045));
                }
                double v = Math.pow(Math.abs(1.17 - Math.pow(c / TURNS.length, 1.4)), 8);
                out[py * NET + px] = (byte) (int) (255 * Math.pow(unit(v), 0.65));
            }
        return out;
    }

    // ---- shafts of sun ----------------------------------------------------------------------------------------

    /** A shaft of sun through the surface: where in its cell it stands, its width in blocks, how bright (0 to 1) and its own time. */
    public record Shaft(double x, double z, double width, double bright, double phase) {}

    /** Shafts stand in cells this many blocks wide, and in this share of them. */
    public static final int SHAFT_CELL = 2;
    private static final double SHAFT_CHANCE = 0.5;

    /** The shaft in a cell, or null. The same for everyone, and it stays where it is as you swim past. */
    public static Shaft shaft(int cellX, int cellZ) {
        if (SeaFlora.unit(cellX, 0, cellZ, 200) >= SHAFT_CHANCE) return null;
        double wide = SeaFlora.unit(cellX, 0, cellZ, 203);
        return new Shaft((cellX + SeaFlora.unit(cellX, 0, cellZ, 201)) * SHAFT_CELL, (cellZ + SeaFlora.unit(cellX, 0, cellZ, 202)) * SHAFT_CELL, 0.5 + 1.7 * wide * wide,
                0.4 + 0.6 * SeaFlora.unit(cellX, 0, cellZ, 204), SeaFlora.unit(cellX, 0, cellZ, 205) * Math.PI * 2);
    }

    /** How bright a shaft is now, 0 to 1: it comes and goes as the waves pass over. */
    public static double shine(Shaft s, double seconds) {
        return s.bright * (0.55 + 0.45 * Math.sin(seconds * 0.55 + s.phase));
    }

    /** The way the light goes down through the water, for a time of day (0 at noon, as the game counts): bent towards straight down. */
    public static double[] slant(double timeOfDay) {
        double x = 0.18 + 0.45 * Math.sin(timeOfDay * Math.PI * 2), z = 0.38, l = Math.sqrt(x * x + z * z + 1);
        return new double[]{x / l, -1 / l, z / l};
    }
}

package dev.primordia.core.galaxy.deep;

/**
 * What lies behind everything in the Deep: the galaxy seen from inside, a band of light with dark lanes of dust, and
 * clouds of gas in each star's own colours. Six square pictures on the inside of a box, in the game's own coarse
 * pixels and a few flat tones. Pure, and slow enough to be made on another thread.
 */
public final class Backdrop {
    private Backdrop() {}

    /** Pixels along a face: 0.47 degrees each, near the half texel of the game's sun the planets' skies are drawn in. */
    public static final int SIDE = 192;
    /** Two gases and the band's own light, for each look. */
    private static final int[][] GASES = {
            {0x4A3FA8, 0x1F6FA0, 0xB9A6D8}, {0x1E7F86, 0x7A2F78, 0xA8C4D4}, {0xA04A2C, 0x5A2470, 0xE0BFA0}, {0x2C7A54, 0x24508E, 0xB4D0BC},
            {0x8E2F56, 0x2E3F9A, 0xD8B0C0}, {0x2F5FB4, 0x238C8C, 0xAFC6E6}, {0x8A6A24, 0x7E2E3A, 0xE4D0A0}, {0x5A2E9A, 0xA03C80, 0xCDB2E0}};
    /** The tones light is drawn in. */
    private static final int TONES = 20;

    public static int looks() { return GASES.length; }

    /** One face as 0xFFRRGGBB, row by row. */
    public static int[] face(long seed, int face) {
        return face(seed, face, SIDE, TONES);
    }

    /** The same, {@code side} pixels along and in this many tones: the galaxy map's is finer than a ship's window. */
    public static int[] face(long seed, int face, int side, int tones) {
        int[] gas = GASES[Math.floorMod(Grain.mix(seed + 1), GASES.length)], out = new int[side * side];
        for (int j = 0; j < side; j++) for (int i = 0; i < side; i++) {
            double[] b = CubeBall.box(face, i + 0.5, j + 0.5, side);
            double len = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
            out[j * side + i] = 0xFF000000 | at(seed, gas, b[0] / len, b[1] / len, b[2] / len, i, j, tones);
        }
        return out;
    }

    /** The colour in a direction, from all six faces. For previews and tests; the game draws the box. */
    public static int look(int[][] faces, double[] way) {
        double ax = Math.abs(way[0]), ay = Math.abs(way[1]), az = Math.abs(way[2]), most = Math.max(ax, Math.max(ay, az));
        int face = most == ax ? way[0] > 0 ? 0 : 1 : most == ay ? way[1] > 0 ? 2 : 3 : way[2] > 0 ? 4 : 5;
        double[] o = CubeBall.box(face, 0, 0, 1), i = CubeBall.box(face, 1, 0, 1), j = CubeBall.box(face, 0, 1, 1);
        double a = 0, b = 0;
        for (int k = 0; k < 3; k++) {
            a += (i[k] - o[k]) / 2 * way[k] / most;
            b += (j[k] - o[k]) / 2 * way[k] / most;
        }
        return faces[face][(int) Math.max(0, Math.min(SIDE - 1, (b + 1) / 2 * SIDE)) * SIDE + (int) Math.max(0, Math.min(SIDE - 1, (a + 1) / 2 * SIDE))];
    }

    private static final int[] DITHER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private static int at(long seed, int[] gas, double x, double y, double z, int i, int j, int tones) {
        // Everything is blown about by the same wind, so that the clouds have wisps and not blobs.
        double wx = Grain.hills(seed + 11, x * 1.9 + 5, y * 1.9 + 5, z * 1.9 + 5, 3) - 0.5, wy = Grain.hills(seed + 12, x * 1.9 + 5, y * 1.9 + 5, z * 1.9 + 5, 3) - 0.5;
        double px = x + wx * 0.9, py = y + wy * 0.6, pz = z - wx * 0.5;
        double band = Math.exp(-Math.pow((y + wy * 0.16) / 0.17, 2)), wide = Math.exp(-Math.pow(y / 0.42, 2));
        double core = 0.55 + 0.45 * Grain.clamp((x * Math.cos(seed & 7) + z * Math.sin(seed & 7)) * 1.2);
        double grain = Grain.hills(seed + 21, px * 5 + 3, py * 5 + 3, pz * 5 + 3, 5);
        double lane = Grain.clamp((Grain.ridges(seed + 31, px * 2.2 + 3, py * 3.6 + 3, pz * 2.2 + 3, 4) - 0.25) * 1.5) * Math.exp(-Math.pow((y + wy * 0.2) / 0.1, 2));
        double milk = band * core * Grain.clamp(grain * 2.2 - 0.6) * (1 - 0.85 * lane);
        double one = Grain.clamp((Grain.hills(seed + 41, px * 1.5 + 8, py * 1.9 + 8, pz * 1.5 + 8, 5) - 0.52) * 4.2) * (0.35 + 0.65 * wide);
        double two = Grain.clamp((Grain.hills(seed + 51, px * 1.7 - 8, py * 2.1 - 8, pz * 1.7 - 8, 5) - 0.54) * 4.2) * (0.35 + 0.65 * wide);
        double thin = 0.55 + 0.9 * (grain - 0.5) * 2;
        one *= Math.max(0, thin);
        two *= Math.max(0, thin);
        double edge = (DITHER[(j & 3) * 4 + (i & 3)] + 0.5) / 16 - 0.5;
        int out = 0;
        double light = Math.min(1, 0.62 * milk + 0.62 * one + 0.62 * two), step = Math.max(0, Math.round(light * tones + edge * 0.3)) / (double) tones;
        if (light <= 1e-6 || step == 0) return 0x030408;
        for (int s = 0; s <= 16; s += 8) {
            double c = (0.62 * milk * (gas[2] >> s & 255) + 0.62 * one * (gas[0] >> s & 255) + 0.62 * two * (gas[1] >> s & 255)) / light;
            out |= (int) Math.min(255, (0x030408 >> s & 255) + c * step * 0.95) << s;
        }
        return out;
    }
}

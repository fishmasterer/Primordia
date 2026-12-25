package dev.primordia.core.galaxy.deep;

/** A gas giant's cloud tops: bands of its two colours with ragged edges, streaks along them, and storms. Pure. */
public final class GiantBands {
    private GiantBands() {}

    public static int at(long seed, int light, int dark, double[] n) {
        double x = n[0], y = n[1], z = n[2];
        double curl = (Grain.hills(seed + 3, x * 2.3 + 8, y * 7 + 8, z * 2.3 + 8, 4) - 0.5) * 0.17;
        double[] storm = null;
        double in = 9;
        for (int i = 0; i < 4; i++) { // one great storm and a few small ones
            double sy = (Grain.unit(seed + 20 + i) - 0.5) * 1.1, a = 2 * Math.PI * Grain.unit(seed + 30 + i), wide = i == 0 ? 0.3 : 0.1;
            double r = Math.sqrt(1 - sy * sy), dot = x * Math.cos(a) * r + z * Math.sin(a) * r;
            if (dot < 0) continue;
            double side = (-x * Math.sin(a) + z * Math.cos(a)) / wide, up = (y - sy) / (wide * 0.5), d = Math.sqrt(side * side + up * up);
            if (d < in) {
                in = d;
                storm = new double[]{side, up, i};
            }
        }
        if (storm != null && in < 1) {
            int k = (int) (in * 4 + 0.5 * Math.sin(Math.atan2(storm[1], storm[0]) + in * 5));
            int eye = storm[2] == 0 ? Grain.mix(dark, 0xD8583A, 0.4) : Grain.mix(light, 0xFFFFFF, 0.55);
            return k % 2 == 0 ? eye : Grain.mix(eye, light, 0.45);
        }
        double where = (y + curl) * 7.5 + 20;
        long band = (long) Math.floor(where);
        double k = Math.floorMod(band, 2) == 0 ? 0.28 * Grain.unit(seed + band * 13) : 0.55 + 0.45 * Grain.unit(seed + band * 13);
        double streak = Grain.hills(seed + 9, x * 2 + 5, (y + curl) * 34 + 5, z * 2 + 5, 2);
        k += (streak - 0.5) * 0.7;
        double pole = Grain.clamp((Math.abs(y) - 0.72) * 3);
        return Grain.scale(Grain.mix(light, dark, Math.round(Grain.clamp(k) * 6) / 6.0), 1 - 0.3 * Math.round(pole * 3) / 3.0);
    }
}

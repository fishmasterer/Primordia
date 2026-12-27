package dev.primordia.core.terrain;

/**
 * The plain ground of a rolled planet, before its stamps: slow swells, small hills and, on some planets, ranges of
 * peaks. Heights are in blocks. A story planet draws its plain ground from the game's own noises instead; a rolled
 * one uses this, so its ground can be worked out (and judged by {@code PlanetScore}) with no world running, and is
 * the same to the block when the world makes it.
 *
 * @param seed      the planet's own number: it places the land, the stamps and everything standing on them
 * @param low       the ground's height in the hollows
 * @param mid       its height in between
 * @param high      its height on the swells
 * @param scale     how wide a swell is
 * @param hills     how high the small hills on it stand
 * @param hillScale how wide they are
 * @param warp      how far the land is bent out of its smooth noise shapes
 * @param peaks     how high the ranges stand, 0 for none
 * @param range     the share of the planet the ranges cover, 0 to 1
 * @param terrace   the height of a step where the land is cut in steps, 0 where it is smooth
 * @param form      the one big shape the land is bent into ({@link LandForm}); {@link LandForm#PLAIN} for none, as on
 *                  every planet saved before there were forms
 */
public record Land(long seed, double low, double mid, double high, int scale, double hills, int hillScale, double warp,
                   double peaks, double range, double terrace, LandForm form) {
    public Land {
        if (form == null) form = LandForm.PLAIN;
        if (low > mid || mid > high) throw new IllegalArgumentException("Land: " + low + ", " + mid + ", " + high + " must rise");
        if (scale < 16 || hillScale < 8) throw new IllegalArgumentException("Land: scales of " + scale + " and " + hillScale + " are too small");
        if (hills < 0 || warp < 0 || peaks < 0 || terrace < 0 || range < 0 || range > 1) throw new IllegalArgumentException("Land: a height below 0");
    }

    /** Plain ground with no form, as every planet had before there were forms. */
    public Land(long seed, double low, double mid, double high, int scale, double hills, int hillScale, double warp, double peaks, double range, double terrace) {
        this(seed, low, mid, high, scale, hills, hillScale, warp, peaks, range, terrace, LandForm.PLAIN);
    }

    /** The same land bent into another form. */
    public Land with(LandForm form) {
        return new Land(seed, low, mid, high, scale, hills, hillScale, warp, peaks, range, terrace, form);
    }

    /** The plain ground's height at x, z. */
    public double at(double x, double z) {
        double wx = x + warp * noise(1, x / 110, z / 110), wz = z + warp * noise(2, x / 110, z / 110);
        double swell = noise(3, wx / scale, wz / scale) * 0.7 + noise(4, wx * 2.1 / scale, wz * 2.1 / scale) * 0.3;
        double t = Math.max(-1, Math.min(1, swell * 1.7));
        double h = t < 0 ? mid + (low - mid) * StampShapes.smooth(-t) : mid + (high - mid) * StampShapes.smooth(t);
        h += hills * (noise(5, wx / hillScale, wz / hillScale) * 0.75 + noise(6, wx * 2.3 / hillScale, wz * 2.3 / hillScale) * 0.25);
        if (peaks > 0) {
            double cut = 0.45 - 0.9 * range;
            double mask = StampShapes.step(cut, cut + 0.35, noise(7, x / (scale * 0.9), z / (scale * 0.9)));
            if (mask > 0) {
                double crest = Math.max(0, 1 - 2.4 * Math.abs(noise(8, wx / 170, wz / 170)));
                double spur = Math.max(0, 1 - 2.4 * Math.abs(noise(9, wx / 70, wz / 70)));
                h += peaks * mask * (crest * crest * 0.75 + crest * spur * 0.25);
            }
        }
        h = form.apply(this, x, z, wx, wz, h);
        if (terrace > 0) {
            // Flat treads with a steep riser in the last quarter of each step.
            double step = Math.floor(h / terrace), in = h / terrace - step;
            h = terrace * (step + StampShapes.step(0.72, 1.0, in) * 0.92 + in * 0.08);
        }
        return h;
    }

    public double min() {
        return form.min(this, low - hills) - terrace;
    }

    public double max() {
        return form.max(this, high + hills + peaks) + terrace;
    }

    /** Smooth noise, about -1 to 1, of its own for each {@code channel}. */
    double noise(int channel, double x, double z) {
        return noise(seed, channel, x, z);
    }

    /** The same noise for any seed: the battlefields use it too. */
    public static double noise(long seed, int channel, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        double u = fx * fx * fx * (fx * (fx * 6 - 15) + 10), v = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
        double a = slope(seed, channel, x0, z0, fx, fz), b = slope(seed, channel, x0 + 1, z0, fx - 1, fz);
        double c = slope(seed, channel, x0, z0 + 1, fx, fz - 1), d = slope(seed, channel, x0 + 1, z0 + 1, fx - 1, fz - 1);
        return Math.max(-1, Math.min(1, 1.45 * (a + (b - a) * u + ((c + (d - c) * u) - (a + (b - a) * u)) * v)));
    }

    private static double slope(long seed, int channel, int x, int z, double dx, double dz) {
        double turn = StampField.unit(StampField.mix(StampField.mix(seed + channel * 0x9E3779B97F4A7C15L) ^ StampField.mix(x * 0xC2B2AE3D27D4EB4FL + 1) ^ StampField.mix(z * 0xD6E8FEB86659FD93L + 2))) * Math.PI * 2;
        return Math.cos(turn) * dx + Math.sin(turn) * dz;
    }
}

package dev.primordia.core.voyage.ship;

import java.util.List;

/**
 * An engine's burn as it is drawn: not a box, but a cone of light out of the nozzle that narrows and fades along its length,
 * wavers as it burns and, on a boost, pinches into bright rings (the way rocket games draw exhaust: a tapered, see-through
 * mesh in layers, brightest at the nozzle, eroded at its tail, with shock diamonds at full burn). Worked out from the flame box a
 * module's file gives, so its size and its stretch with the throttle stay data. Pure, so its shape is tested.
 *
 * @param base   the middle of the nozzle, in pixels of rig space
 * @param way    which way it burns, a unit
 * @param length how long it is now, in pixels
 * @param radius how wide it is at the nozzle, in pixels
 */
public record Plume(float[] base, float[] way, float length, float radius) {
    /** Rings along it and sides round it. */
    public static final int RINGS = 7, SIDES = 12;

    /**
     * The plume of a flame box, from the corners of its faces as its motions have placed them.
     *
     * @param from where it grows from, and {@code way} which way: the stretch motion's
     */
    public static Plume of(List<float[]> corners, float[] from, float[] way) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        double[] mid = new double[3];
        for (float[] c : corners) {
            float d = dot(c, from, way);
            lo = Math.min(lo, d);
            hi = Math.max(hi, d);
            for (int k = 0; k < 3; k++) mid[k] += c[k];
        }
        for (int k = 0; k < 3; k++) mid[k] /= Math.max(1, corners.size());
        // The middle of the box, slid back along the way to where it starts.
        float along = dot(new float[]{(float) mid[0], (float) mid[1], (float) mid[2]}, from, way);
        float[] base = new float[3];
        for (int k = 0; k < 3; k++) base[k] = (float) mid[k] + way[k] * (lo - along);
        double r = 0;
        for (float[] c : corners) {
            double d = dot(c, from, way), off = 0;
            for (int k = 0; k < 3; k++) {
                double p = c[k] - base[k] - way[k] * (d - lo);
                off += p * p;
            }
            r = Math.max(r, Math.sqrt(off));
        }
        // A box's corners stand out past the round of the burn.
        return new Plume(base, way.clone(), hi - lo, (float) (r / Math.sqrt(2)));
    }

    private static float dot(float[] c, float[] from, float[] way) {
        return (c[0] - from[0]) * way[0] + (c[1] - from[1]) * way[1] + (c[2] - from[2]) * way[2];
    }

    /**
     * How wide it is this far along (0 at the nozzle, 1 at the tail), as a share of its width at the nozzle: it swells a
     * little past the nozzle, narrows to a point, wavers as it burns, and on a boost pinches into rings.
     */
    public static double width(double t, double boost, double time, int seed) {
        double swell = 1 + 0.18 * Math.sin(Math.min(1, t * 3) * Math.PI);
        double taper = Math.pow(Math.max(0, 1 - t), 0.85);
        double waver = 1 + 0.07 * Math.sin(time * 1.9 + t * 9 + seed) + 0.04 * Math.sin(time * 4.3 - t * 15 + seed * 2);
        double rings = 1 - 0.28 * boost * Math.pow(Math.abs(Math.sin(t * Math.PI * 3.5)), 3) * (1 - t);
        return Math.max(0, swell * taper * waver * rings);
    }

    /** How much light it gives this far along, 0 to 1: all of it at the nozzle, none at the tail, with bright rings on a boost. */
    public static double light(double t, double boost) {
        double fade = Math.pow(Math.max(0, 1 - t), 1.6);
        double rings = boost * 0.6 * Math.pow(Math.abs(Math.cos(t * Math.PI * 3.5)), 6) * (1 - t);
        return Math.min(1, fade + rings);
    }

    /** Its colour this far along: white hot at the nozzle, the engine's blue in the middle, a deep blue at the tail; whiter and violet on a boost. */
    public static int colour(double t, double boost) {
        double[] hot = {255, 250, 240}, mid = boost > 0.5 ? new double[]{215, 225, 255} : new double[]{120, 210, 255}, tail = boost > 0.5 ? new double[]{150, 110, 255} : new double[]{50, 110, 255};
        double[] a, b;
        double k;
        if (t < 0.3) {
            a = hot;
            b = mid;
            k = t / 0.3;
        } else {
            a = mid;
            b = tail;
            k = (t - 0.3) / 0.7;
        }
        int r = (int) (a[0] + (b[0] - a[0]) * k), g = (int) (a[1] + (b[1] - a[1]) * k), bl = (int) (a[2] + (b[2] - a[2]) * k);
        return r << 16 | g << 8 | bl;
    }
}

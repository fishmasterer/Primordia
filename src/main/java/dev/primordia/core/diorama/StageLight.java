package dev.primordia.core.diorama;

import dev.primordia.core.anim.Vec3;

import java.util.List;

/**
 * The editor's three lamps: a soft fill from all round (more from above), a key light high on the viewer's left that throws
 * the shadow, and a cool rim from behind. Directions are in the viewer's frame (x right, y up, z toward the viewer) and level
 * with the ground, so the light stays put while the creature turns on its stage. Colours are 0 to 1 and may add up past 1.
 */
public record StageLight(double[] fill, double[] key, double[] rim, double[] ground, double shadow, double glow) {
    /** Where the key and rim lights shine from. */
    public static final Vec3 KEY = new Vec3(-0.45, 0.8, 0.75).normalize(), RIM = new Vec3(0.7, 0.35, -0.7).normalize();
    /** Where the shadow's light shines from: lower and more from the side than the key, so the shadow shows beside the body. */
    public static final Vec3 SUN = new Vec3(-0.8, 1.1, 0.4).normalize();

    /** A light a body part gives off. */
    public record Glow(Vec3 at, double r, double g, double b) {}

    /** How far a glow reaches, in blocks. */
    static final double REACH = 4.4;

    public static StageLight of(Setting setting, Daylight hour) {
        StageLight open = switch (hour) {
            case DAY -> new StageLight(rgb(0.46, 0.49, 0.55), rgb(0.62, 0.57, 0.47), rgb(0.40, 0.38, 0.30), rgb(1, 0.98, 0.92), 0.5, 0.15);
            case DUSK -> new StageLight(rgb(0.40, 0.36, 0.46), rgb(0.66, 0.42, 0.24), rgb(0.42, 0.30, 0.46), rgb(0.86, 0.66, 0.56), 0.45, 0.6);
            case NIGHT -> new StageLight(rgb(0.25, 0.30, 0.46), rgb(0.27, 0.33, 0.50), rgb(0.32, 0.45, 0.80), rgb(0.33, 0.40, 0.60), 0.35, 1.15);
        };
        return switch (setting) {
            // The floor keeps the warmth of sand: as blue as the rest it was taken for the water's surface.
            case SEABED -> open.tinted(0.62, 0.95, 1.02, 0.9, 0.3).floored(open, 0.84, 0.86, 0.80);
            case CAVES -> open.tinted(0.72, 0.76, 0.84, 0.72, 0.5);
            case NETHER -> open.tinted(1.08, 0.72, 0.58, 0.85, 0.4);
            case END -> open.tinted(0.88, 0.82, 1.0, 0.85, 0.35);
            default -> open;
        };
    }

    /** The same lamps with the ground of {@code open} in a colour of its own. */
    private StageLight floored(StageLight open, double r, double g, double b) {
        return new StageLight(fill, key, rim, times(open.ground, rgb(r, g, b)), shadow, glow);
    }

    /** The same lamps through coloured air, with the ground {@code floor} as bright and the glow at least {@code glow}. */
    private StageLight tinted(double r, double g, double b, double floor, double glow) {
        double[] t = {r, g, b}, f = {r * floor, g * floor, b * floor};
        return new StageLight(times(fill, t), times(key, t), times(rim, t), times(ground, f), shadow, Math.max(this.glow, glow));
    }

    /**
     * The colour of a point on the creature, as an opaque ARGB tint.
     *
     * @param n which way its surface faces, in the viewer's frame
     * @param y its height over the ground: what is near the ground gets less of the fill
     */
    public int body(Vec3 n, Vec3 at, List<Glow> glows) {
        double low = 0.74 + 0.26 * Math.min(1, Math.max(0, at.y()) / 0.6);
        double k = Math.max(0, n.dot(KEY)), r = Math.max(0, n.dot(RIM)) * 0.55, f = (0.62 + 0.38 * n.y()) * low;
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) c[i] = fill[i] * f + key[i] * k + rim[i] * r;
        shine(c, at, glows, 0.6);
        return argb(c, 1);
    }

    /** The colour of a point on the ground or a plant: {@code shade} is how much of the light its corner and side let in. */
    public int land(Vec3 at, double shade, List<Glow> glows) {
        double[] c = {ground[0] * shade, ground[1] * shade, ground[2] * shade};
        shine(c, at, glows, shade);
        return argb(c, 1);
    }

    private void shine(double[] c, Vec3 at, List<Glow> glows, double much) {
        for (Glow g : glows) {
            double near = 1 - at.distanceTo(g.at()) / REACH;
            if (near <= 0) continue;
            double k = near * near * glow * much;
            c[0] += g.r() * k;
            c[1] += g.g() * k;
            c[2] += g.b() * k;
        }
    }

    /** How much light a block's side lets in, as the game shades blocks: top 1, north and south 0.8, east and west 0.6, below 0.5. */
    static double side(int dx, int dy) {
        return dy > 0 ? 1 : dy < 0 ? 0.5 : dx != 0 ? 0.6 : 0.8;
    }

    static int argb(double[] c, double a) {
        return ((int) (a * 255) << 24) | (byt(c[0]) << 16) | (byt(c[1]) << 8) | byt(c[2]);
    }

    private static int byt(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * 255); }

    private static double[] rgb(double r, double g, double b) { return new double[]{r, g, b}; }

    private static double[] times(double[] a, double[] b) { return new double[]{a[0] * b[0], a[1] * b[1], a[2] * b[2]}; }
}

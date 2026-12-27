package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the view stands for each page of the Totem's screen, and where the kin and the rival chiefs stand in it. All of it is laid out from
 * the fire and a direction: {@code dir} is the way from the fire to the viewer, flat and one block long.
 */
public final class CampShots {
    private CampShots() {}

    public enum Page { CAMP, KIN, WORK, HUTS, RIVALS }

    /** Where the view stands, what it looks at, and how wide it sees (degrees, up and down). */
    public record Shot(double[] eye, double[] at, double fov) {}

    /** Kin to a row, and the rows of a page. */
    public static final int ROW = 6, ROWS = 2;
    /** The nearest and furthest a rival's chief stands from the fire, by how warm its people are. */
    static final double WARM = 2.6, COLD = 6.4;
    /** Meters run from -100 to 100. */
    private static final double METER = 100;

    /** The way from the Totem to the fire, or {@code yaw} (degrees, as a player's) turned round where the two are one place. */
    public static double[] dir(double totemX, double totemZ, double fireX, double fireZ, double yaw) {
        double x = fireX - totemX, z = fireZ - totemZ, far = Math.hypot(x, z);
        if (far > 0.9) return new double[]{x / far, z / far};
        double r = Math.toRadians(yaw);
        return new double[]{Math.sin(r), -Math.cos(r)};
    }

    /** {@code dir} turned by some eighths of a circle. */
    public static double[] turned(double[] dir, int eighths) {
        double a = Math.PI / 4 * eighths, c = Math.cos(a), s = Math.sin(a);
        return new double[]{dir[0] * c - dir[1] * s, dir[0] * s + dir[1] * c};
    }

    /** A spot {@code out} towards the viewer and {@code side} to the right as they see it. */
    static double[] spot(double[] from, double[] dir, double out, double side) {
        return new double[]{from[0] + dir[0] * out + dir[1] * side, from[1], from[2] + dir[1] * out - dir[0] * side};
    }

    private static double[] up(double[] at, double by) { return new double[]{at[0], at[1] + by, at[2]}; }

    /**
     * The view of a page.
     *
     * @param totem the foot of the Totem's middle
     * @param fire  the fire's middle
     * @param size  how large the kin are, in blocks: bigger ones are looked at from further off
     * @param reach how far from the Totem the things to be seen from above lie
     */
    public static Shot shot(Page page, double[] totem, double[] fire, double[] dir, double size, double reach) {
        double big = Math.clamp(size, 1, 3), far = Math.clamp(reach, 8, 18);
        return switch (page) {
            case CAMP -> new Shot(up(spot(totem, dir, 5.4, -1.6), 1.9), up(spot(totem, dir, 0, 0.9), 1.25), 50);
            case KIN -> new Shot(up(spot(fire, dir, 4.4 + 3 * big, 0), 1.4 + big), up(spot(fire, dir, -1, 0), 0.1 + 0.3 * big), 50);
            case WORK -> new Shot(up(spot(totem, dir, far * 0.95, 0), far * 1.1), up(spot(totem, dir, far * 0.12, 0), 0), 55);
            case HUTS -> new Shot(up(spot(totem, dir, far * 1.35, 0), far * 0.85), up(spot(totem, dir, far * 0.1, 0), 0.5), 55);
            case RIVALS -> new Shot(up(spot(fire, dir, 5.6 + 1.6 * big, 0), 1.6 + 1.1 * big), up(spot(fire, dir, -2.4, 0), 0.4 + 0.4 * big), 55);
        };
    }

    /** One kin close to, standing to the right of the middle so that there is room for words at the left. {@code size} is how large it is, in blocks. */
    public static Shot close(double[] feet, double[] dir, double size) {
        double big = Math.clamp(size, 0.7, 4), out = 1.3 + 1.75 * big, side = -0.24 * out;
        return new Shot(up(spot(feet, dir, out, side), 0.35 + 0.65 * big), up(spot(feet, dir, 0, side), 0.42 * big), 45);
    }

    /** How much higher than meant a view may stand, to look over what is in its way. */
    public static final double[] LIFTS = {0, 1.2, 2.6, 4.2};

    /** The same view from higher up. */
    public static Shot lifted(Shot s, double by) { return by == 0 ? s : new Shot(up(s.eye(), by), s.at(), s.fov()); }

    /** How much more another view must show to be taken before the plain one: turned by eighths, lifted, or with everyone {@code out} before the fire. */
    public static double trouble(int eighths, double lift, double out) { return 0.03 * Math.abs(eighths) + 0.03 * lift + 0.02 * out; }

    /** Where {@code n} kin stand: up to {@link #ROW} in front, the rest behind and higher in the picture, with the middle left open for the fire. */
    public static List<double[]> rows(double[] fire, double[] dir, int n, double size) {
        double big = Math.clamp(size, 1, 3), gap = 0.9 + 0.75 * big;
        List<double[]> out = new ArrayList<>();
        int front = Math.min(n, ROW), back = Math.min(n - front, ROW);
        for (int i = 0; i < front; i++) out.add(spot(fire, dir, -1.3 - 0.5 * big, side(i, front) * gap));
        for (int i = 0; i < back; i++) out.add(spot(fire, dir, -2.5 - 1.7 * big, side(i, back) * gap + (back % 2 == front % 2 ? gap / 2 : 0)));
        return out;
    }

    private static double side(int i, int of) { return i - (of - 1) / 2.0; }

    /** Where {@code n} chiefs stand round the far side of the fire, the warmest nearest to it. */
    public static List<double[]> round(double[] fire, double[] dir, List<Integer> meters) {
        List<double[]> out = new ArrayList<>();
        int n = meters.size();
        for (int i = 0; i < n; i++) {
            double warm = Math.clamp((meters.get(i) + METER) / (2 * METER), 0, 1), r = COLD + (WARM - COLD) * warm;
            double a = n == 1 ? 0 : Math.toRadians(-80 + 160.0 * i / (n - 1));
            out.add(spot(fire, dir, -Math.cos(a) * r * 0.8, Math.sin(a) * r));
        }
        return out;
    }

    /** The yaw (degrees, as a creature's body has it) that looks from one spot to another. */
    public static double facing(double[] from, double[] to) { return Math.toDegrees(Math.atan2(from[0] - to[0], to[2] - from[2])); }
}

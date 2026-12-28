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
    public static double[] turned(double[] dir, int eighths) { return swung(dir, 45 * eighths); }

    /** {@code dir} turned by some degrees. */
    public static double[] swung(double[] dir, double degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return new double[]{dir[0] * c - dir[1] * s, dir[0] * s + dir[1] * c};
    }

    /** A spot {@code out} towards the viewer and {@code side} to the right as they see it. */
    public static double[] spot(double[] from, double[] dir, double out, double side) {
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
            case HUTS -> new Shot(up(spot(totem, dir, far * 1.15, 0), far * 1.25), up(spot(totem, dir, far * 0.05, 0), 0), 55);
            case RIVALS -> new Shot(up(spot(fire, dir, 5.6 + 1.6 * big, 0), 1.6 + 1.1 * big), up(spot(fire, dir, -2.4, 0), 0.4 + 0.4 * big), 55);
        };
    }

    /** The way from the viewer to a point of the screen (0 to 1 each way, from the top left), one block long. {@code aspect} is its width over its height. */
    public static double[] ray(Shot s, double sx, double sy, double aspect) {
        double x = s.at[0] - s.eye[0], y = s.at[1] - s.eye[1], z = s.at[2] - s.eye[2], flat = Math.hypot(x, z), far = Math.hypot(flat, y);
        double[] ahead = {x / far, y / far, z / far}, right = {-z / flat, 0, x / flat};
        double[] up = {-ahead[1] * ahead[0] * far / flat, flat / far, -ahead[1] * ahead[2] * far / flat};
        double tall = Math.tan(Math.toRadians(s.fov) / 2), across = (2 * sx - 1) * tall * aspect, over = (1 - 2 * sy) * tall;
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = ahead[i] + right[i] * across + up[i] * over;
        double len = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
        for (int i = 0; i < 3; i++) out[i] /= len;
        return out;
    }

    /** How far the view goes, {x, z}, for the ground under one point of the screen to come under another. No way at all when either looks over the land. */
    public static double[] dragged(Shot s, double fromX, double fromY, double toX, double toY, double aspect) {
        double[] a = ray(s, fromX, fromY, aspect), b = ray(s, toX, toY, aspect);
        double high = s.eye[1] - s.at[1];
        if (high <= 0 || a[1] > -0.1 || b[1] > -0.1) return new double[]{0, 0};
        return new double[]{high * (a[0] / -a[1] - b[0] / -b[1]), high * (a[2] / -a[1] - b[2] / -b[1])};
    }

    /** How much a fire's smoke is in the way of somebody who is looked at, 0 to 1: most for a fire right between them and the viewer. */
    public static double smoke(double[] eye, double[] feet, double[] fire) {
        double x = feet[0] - eye[0], z = feet[2] - eye[2], far = Math.hypot(x, z);
        if (far < 0.1) return 0;
        double along = ((fire[0] - eye[0]) * x + (fire[2] - eye[2]) * z) / far, aside = Math.abs((fire[0] - eye[0]) * z - (fire[2] - eye[2]) * x) / far;
        return along < -0.5 || along > far + 0.6 ? 0 : Math.clamp((2.6 - aside) / 1.4, 0, 1);
    }

    /** One kin close to, standing to the right of the middle so that there is room for words at the left. {@code size} is how large it is, in blocks. */
    public static Shot close(double[] feet, double[] dir, double size) {
        double big = Math.clamp(size, 0.7, 4), out = 1.3 + 1.75 * big, side = -0.24 * out;
        return new Shot(up(spot(feet, dir, out, side), 0.35 + 0.65 * big), up(spot(feet, dir, 0, side), 0.42 * big), 45);
    }

    // ---- a town: its people before one of their Houses, and its crews from above

    /** How far before a House's front the middle of its people is. */
    public static final double STREET = 2.6;

    /**
     * The view of people standing in the street with a House behind them.
     *
     * @param middle what they stand round, as for {@link #rows}
     * @param dir    the way the House's front looks
     */
    public static Shot street(double[] middle, double[] dir, double size) {
        double big = Math.clamp(size, 1, 3);
        return new Shot(up(spot(middle, dir, 5.6 + 3 * big, 0), 1.9 + big), up(spot(middle, dir, -3, 0), 1.1 + 0.3 * big), 50);
    }

    /** The view of a town from above. {@code reach} is how far from its middle the Houses lie. */
    public static Shot over(double[] middle, double[] dir, double reach) {
        double far = Math.clamp(reach, 10, 30);
        return new Shot(up(spot(middle, dir, far * 0.95, 0), far * 0.95), up(spot(middle, dir, far * 0.1, 0), 0), 55);
    }

    // ---- founding a tribe: the bare Totem, you at its left, those who join at its right and the first eggs at its foot. Each spot is {out, side}.

    private static final double[] CHIEF = {2.1, -3.2}, CHIEF_AFTER = {2.9, -3.3};
    private static final double[][] JOIN = {{0.9, 3.9}, {-1.6, 6.1}, {-3.2, 3.4}, {0.4, 8.2}, {-4.6, 6}, {-3.4, 8.6}},
            JOIN_AFTER = {{2.7, 3.8}, {0.4, 5.8}, {-2.2, 3.6}, {2, 7.6}, {-3.6, 5.8}, {-1.6, 8}},
            EGG = {{1.5, 0.8}, {2.1, 1.5}, {1.9, 2.2}, {1.1, 1.7}}, EGG_AFTER = {{1.6, -1.7}, {2.1, -1.1}, {1.9, 1.9}, {2.4, 1.3}};
    /** The most who join and the most eggs there is room for in the picture. */
    public static final int JOINERS = JOIN.length, EGGS = EGG.length;
    /** How far before the Totem its first fire goes. */
    public static final double FIRST_FIRE = 4;

    /** The view of a Totem that a tribe is being founded at, or {@code after} it was. {@code dir} is the way from the Totem to the viewer. */
    public static Shot found(double[] totem, double[] dir, boolean after) {
        return after ? new Shot(up(spot(totem, dir, 10.4, 1), 2.5), up(spot(totem, dir, 0, 0.25), 2.1), 46)
                : new Shot(up(spot(totem, dir, 9.5, 1.4), 3), up(spot(totem, dir, 0, 0.4), 1.55), 45);
    }

    public static double[] chief(double[] totem, double[] dir, boolean after) { return at(totem, dir, after ? CHIEF_AFTER : CHIEF, 1); }

    /** Where {@code n} who join stand, further apart the larger they are. */
    public static List<double[]> joiners(double[] totem, double[] dir, int n, double size, boolean after) {
        double wide = 0.75 + 0.25 * Math.clamp(size, 1, 3);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, JOINERS); i++) out.add(at(totem, dir, (after ? JOIN_AFTER : JOIN)[i], wide));
        return out;
    }

    public static List<double[]> eggs(double[] totem, double[] dir, int n, boolean after) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, EGGS); i++) out.add(at(totem, dir, (after ? EGG_AFTER : EGG)[i], 1));
        return out;
    }

    private static double[] at(double[] from, double[] dir, double[] spot, double by) { return spot(from, dir, spot[0], spot[1] * by); }

    /** How much higher than meant a view may stand, to look over what is in its way. */
    public static final double[] LIFTS = {0, 1.2, 2.6, 4.2};

    /** The same for a street, which can have a House on its other side too. */
    public static final double[] STREET_LIFTS = {0, 1.5, 3, 5, 8};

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
    public static List<double[]> round(double[] fire, double[] dir, List<Integer> meters) { return round(fire, dir, meters, 1); }

    /** @param wide how much further out than usual they all stand */
    public static List<double[]> round(double[] fire, double[] dir, List<Integer> meters, double wide) {
        List<double[]> out = new ArrayList<>();
        int n = meters.size();
        for (int i = 0; i < n; i++) {
            double warm = Math.clamp((meters.get(i) + METER) / (2 * METER), 0, 1), r = wide * (COLD + (WARM - COLD) * warm);
            double a = n == 1 ? 0 : Math.toRadians(-80 + 160.0 * i / (n - 1));
            out.add(spot(fire, dir, -Math.cos(a) * r * 0.8, Math.sin(a) * r));
        }
        return out;
    }

    /** How much further out chiefs of this size (blocks) stand, for two warm neighbours not to stand in each other. */
    public static double spread(double size) { return Math.clamp((size + 0.4) / 2, 1, 1.5); }

    /**
     * The nearest view that has all of these spots in it, whatever the shape of the window.
     *
     * @param dir    the way to the viewer
     * @param down   how steeply it looks down, in degrees, under 90
     * @param aspect the picture's width over its height
     * @param top    the share of its height at the top that is kept for names, and {@code bottom} the one at the bottom for words
     */
    public static Shot whole(List<double[]> spots, double[] dir, double down, double fov, double aspect, double top, double bottom) {
        double p = Math.toRadians(down), c = Math.cos(p), s = Math.sin(p), tall = Math.tan(Math.toRadians(fov) / 2);
        double[] ahead = {-dir[0] * c, -s, -dir[1] * c}, up = {-dir[0] * s, c, -dir[1] * s}, right = {dir[1], 0, -dir[0]};
        double side = tall * aspect * 0.94, over = tall * (1 - 2 * top), under = tall * (1 - 2 * bottom);
        double left = Double.MAX_VALUE, rightmost = -Double.MAX_VALUE, low = Double.MAX_VALUE, high = -Double.MAX_VALUE, near = Double.MAX_VALUE, far = -Double.MAX_VALUE;
        for (double[] q : spots) {
            double r = dot(q, right), u = dot(q, up), a = dot(q, ahead);
            left = Math.min(left, r + a * side);
            rightmost = Math.max(rightmost, r - a * side);
            low = Math.min(low, u + a * under);
            high = Math.max(high, u - a * over);
            near = Math.min(near, a);
            far = Math.max(far, a);
        }
        // How far ahead the viewer may stand for each edge of the picture to still take in the spots beside it.
        double a = Math.min(near - 1.5, Math.min((left - rightmost) / (2 * side), (low - high) / (over + under)));
        double r = (left + rightmost) / 2, u = (low - a * under + high + a * over) / 2, look = (near + far) / 2 - a;
        double[] eye = new double[3], at = new double[3];
        for (int i = 0; i < 3; i++) {
            eye[i] = right[i] * r + up[i] * u + ahead[i] * a;
            at[i] = eye[i] + ahead[i] * look;
        }
        return new Shot(eye, at, fov);
    }

    /** Where a spot is in the picture, 0 to 1 each way from the top left, or null when it is behind the viewer. */
    public static double[] seen(Shot s, double[] spot, double aspect) {
        double[] v = new double[3], ahead = new double[3];
        for (int i = 0; i < 3; i++) {
            v[i] = spot[i] - s.eye[i];
            ahead[i] = s.at[i] - s.eye[i];
        }
        double len = Math.sqrt(dot(ahead, ahead)), flat = Math.hypot(ahead[0], ahead[2]);
        double a = dot(v, ahead) / len, r = (-v[0] * ahead[2] + v[2] * ahead[0]) / flat;
        double u = (v[1] * flat - ahead[1] * (v[0] * ahead[0] + v[2] * ahead[2]) / flat) / len, tall = Math.tan(Math.toRadians(s.fov) / 2) * a;
        return a < 0.05 ? null : new double[]{(1 + r / (tall * aspect)) / 2, (1 - u / tall) / 2};
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    /** The yaw (degrees, as a creature's body has it) that looks from one spot to another. */
    public static double facing(double[] from, double[] to) { return Math.toDegrees(Math.atan2(from[0] - to[0], to[2] - from[2])); }

    /**
     * Whether a body stands in the way of a view: it is nearer than what is looked at and would fill a large part of the picture.
     * What is looked at itself never is.
     *
     * @param middle the middle of the body, and {@code half} half its longest side
     */
    public static boolean inTheWay(double[] eye, double[] at, double fov, double[] middle, double half) {
        double ax = at[0] - eye[0], ay = at[1] - eye[1], az = at[2] - eye[2], far = Math.sqrt(ax * ax + ay * ay + az * az);
        double bx = middle[0] - eye[0], by = middle[1] - eye[1], bz = middle[2] - eye[2], off = Math.sqrt(bx * bx + by * by + bz * bz);
        if (Math.sqrt(sq(middle[0] - at[0]) + sq(middle[1] - at[1]) + sq(middle[2] - at[2])) < half + 0.5) return false;
        if (off < half + 1) return true; // the viewer is in it, or as good as
        double ahead = (bx * ax + by * ay + bz * az) / far, tall = Math.tan(Math.toRadians(fov) / 2);
        if (ahead <= 0 || ahead > far * 0.75) return false;
        double aside = Math.sqrt(Math.max(0, off * off - ahead * ahead));
        return aside < half + tall * 1.8 * ahead && half / ahead > tall * 0.4;
    }

    private static double sq(double v) { return v * v; }
}

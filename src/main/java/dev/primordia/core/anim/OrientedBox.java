package dev.primordia.core.anim;

import java.util.List;

/**
 * A box with its own axes, in rig space. Creatures are drawn as a few dozen of these: blocky like the rest
 * of Minecraft, and cheap to rebuild every frame from the pose.
 *
 * @param ax, ay, az unit axes (right-handed, orthogonal)
 * @param hx, hy, hz half sizes along each axis, in blocks
 */
public record OrientedBox(Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, double hx, double hy, double hz, Paint paint,
                          dev.primordia.core.look.Skin skin) {
    /** A box tinted by its paint over the plain creature skin (parts that have no hand-built art yet). */
    /** This box turned about the upright axis through the origin, then raised: a body walking about, on ground that stays. */
    public OrientedBox turned(double radians, double up) {
        double c = Math.cos(radians), s = Math.sin(radians);
        return new OrientedBox(spin(center, c, s).add(new Vec3(0, up, 0)), spin(ax, c, s), spin(ay, c, s), spin(az, c, s), hx, hy, hz, paint, skin);
    }

    /** This box of a body that is so many times its size and stands so far from where it did. */
    public OrientedBox placed(double size, Vec3 by) {
        return new OrientedBox(center.scale(size).add(by), ax, ay, az, hx * size, hy * size, hz * size, paint, skin);
    }

    private static Vec3 spin(Vec3 v, double c, double s) { return new Vec3(v.x() * c + v.z() * s, v.y(), v.z() * c - v.x() * s); }

    public OrientedBox(Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, double hx, double hy, double hz, Paint paint) {
        this(center, ax, ay, az, hx, hy, hz, paint, null);
    }

    /** A box textured from a creature's atlas; paint is only a fallback for callers that ignore skins. */
    public static OrientedBox skinned(Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, double hx, double hy, double hz,
                                      dev.primordia.core.look.Skin skin) {
        return new OrientedBox(center, ax, ay, az, hx, hy, hz, Paint.BASE, skin);
    }

    /** BASE/ACCENT/DETAIL come from the genome's paint; WHITE is fixed (eye whites, teeth). On a box with a skin it only marks the pieces of an eye. */
    public enum Paint { BASE, ACCENT, DETAIL, WHITE }

    /** Corner i (0..7): bit 0 = +x side, bit 1 = +y side, bit 2 = +z side. */
    public Vec3 corner(int i) {
        double sx = (i & 1) != 0 ? hx : -hx, sy = (i & 2) != 0 ? hy : -hy, sz = (i & 4) != 0 ? hz : -hz;
        return center.add(ax.scale(sx)).add(ay.scale(sy)).add(az.scale(sz));
    }

    /**
     * The three directions that measure how far along each axis a point is: its dot with the first is its place between -hx and hx, and so on.
     * They are the axes themselves, but for a sheet of skin that is pulled out of square between a wing's bones.
     */
    public Vec3[] measures() {
        if (Math.abs(ax.dot(az)) < 1e-6 && Math.abs(ax.dot(ax) - 1) < 1e-6 && Math.abs(az.dot(az) - 1) < 1e-6) return new Vec3[]{ax, ay, az};
        Vec3 x = ay.cross(az), y = az.cross(ax), z = ax.cross(ay);
        double all = ax.dot(x);
        if (Math.abs(all) < 1e-9) return new Vec3[]{ax, ay, az};
        return new Vec3[]{x.scale(1 / all), y.scale(1 / all), z.scale(1 / all)};
    }

    /** The six faces as corner indices, counter-clockwise seen from outside, with each face's outward axis. */
    public static final List<int[]> FACES = List.of(
            new int[]{0, 4, 6, 2}, // -x
            new int[]{1, 3, 7, 5}, // +x
            new int[]{0, 1, 5, 4}, // -y
            new int[]{2, 6, 7, 3}, // +y
            new int[]{0, 2, 3, 1}, // -z
            new int[]{4, 5, 7, 6}  // +z
    );

    public Vec3 faceNormal(int face) {
        return switch (face) {
            case 0 -> ax.scale(-1);
            case 1 -> ax;
            case 2 -> ay.scale(-1);
            case 3 -> ay;
            case 4 -> az.scale(-1);
            default -> az;
        };
    }

    /**
     * A box stretched from {@code a} to {@code b} (its z axis), with the given half width and height.
     * {@code upHint} picks which way its y axis faces; any direction not parallel to a→b works.
     */
    public static OrientedBox between(Vec3 a, Vec3 b, double halfWidth, double halfHeight, Vec3 upHint, Paint paint) {
        Vec3 d = b.sub(a);
        double len = d.length();
        Vec3 az = len < 1e-9 ? new Vec3(0, 0, 1) : d.scale(1 / len);
        Frame f = frame(az, upHint);
        return new OrientedBox(a.add(b).scale(0.5), f.x, f.y, az, halfWidth, halfHeight, Math.max(len / 2, 1e-3), paint);
    }

    record Frame(Vec3 x, Vec3 y) {}

    /** Orthonormal x and y for a given z, with y as close to {@code upHint} as possible. */
    static Frame frame(Vec3 az, Vec3 upHint) {
        Vec3 up = upHint.sub(az.scale(upHint.dot(az)));
        if (up.length() < 1e-6) {
            Vec3 alt = Math.abs(az.y()) < 0.9 ? Vec3.UP : new Vec3(1, 0, 0);
            up = alt.sub(az.scale(alt.dot(az)));
        }
        Vec3 ay = up.normalize();
        Vec3 ax = ay.cross(az).normalize();
        return new Frame(ax, ay);
    }
}

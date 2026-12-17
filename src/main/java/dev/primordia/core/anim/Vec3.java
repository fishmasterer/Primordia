package dev.primordia.core.anim;

/** Minimal immutable 3D vector, kept free of Minecraft classes so the core can be unit-tested anywhere. */
public record Vec3(double x, double y, double z) {
    public static final Vec3 ZERO = new Vec3(0, 0, 0);
    public static final Vec3 UP = new Vec3(0, 1, 0);

    public Vec3 add(Vec3 o) { return new Vec3(x + o.x, y + o.y, z + o.z); }
    public Vec3 sub(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
    public Vec3 scale(double s) { return new Vec3(x * s, y * s, z * s); }
    public double dot(Vec3 o) { return x * o.x + y * o.y + z * o.z; }
    public Vec3 cross(Vec3 o) { return new Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x); }
    public double length() { return Math.sqrt(dot(this)); }
    public double distanceTo(Vec3 o) { return sub(o).length(); }

    /**
     * This direction laid flat (its height dropped), as a unit vector. A spine bent all the way up or down points
     * straight up or down and has no flat part, so then it is the body's forward, +z.
     */
    public Vec3 flatDir() {
        double len = Math.sqrt(x * x + z * z);
        return len < 1e-6 ? new Vec3(0, 0, 1) : new Vec3(x / len, 0, z / len);
    }

    /**
     * The up direction square to this one (world up with this direction's part taken out), as a unit vector. Straight
     * up or down there is none, so the back faces away from where a body bent that way came from: a spine turned up
     * from +z has its back to -z, one turned down has its back to +z.
     */
    public Vec3 upAcross() {
        Vec3 up = UP.sub(scale(y));
        double len = up.length();
        return len < 1e-6 ? new Vec3(0, 0, y >= 0 ? -1 : 1) : up.scale(1 / len);
    }

    public Vec3 normalize() {
        double len = length();
        return len < 1e-9 ? ZERO : scale(1.0 / len);
    }
}

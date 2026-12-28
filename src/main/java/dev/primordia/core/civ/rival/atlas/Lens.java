package dev.primordia.core.civ.rival.atlas;

/**
 * Where the Atlas is looked at from: always north up and from the south, high over the land, or low beside one place.
 * {@code x}, {@code z} and {@code far} are blocks, whatever the level; everything {@link #project}ed is in the columns
 * of its own level. Pure.
 *
 * @param level how coarse the land is drawn: {@link #level(double)}, or the one before while that is still being laid
 * @param far  from the eye to the middle of the view, in blocks
 * @param y    the height of what is looked at, in columns
 * @param near 0 over the land to 1 beside the place at (x, z)
 * @param room how much room that place takes, in columns as wide as the land's seen from {@code far}
 * @param lean the way down it is looked at from beside it: {@link #LOW}, or more where a hill stands before it
 */
public record Lens(int level, double x, double z, double far, double y, double near, double room, double lean) {
    /** The columns between the eye and the middle of the view, at least: from farther off than half as many again the land is drawn a level coarser. */
    static final double LEAST = 84;
    /** Where a place is drawn as big as it is built. */
    private static final double WHOLE = 100;
    /** The largest that {@link #size} gets. */
    static final double LARGEST = LEAST * Math.sqrt(2) / WHOLE;
    public static final double CLOSEST = LEAST * 4 + 1, FARTHEST = LEAST * Ground.wide(Ground.LEVELS) - 1;
    /** Half the height of the view, as a share of the way to it, and the way the eye looks down. */
    private static final double HALF = Math.tan(Math.toRadians(21)), HIGH = Math.toRadians(44);
    public static final double LOW = Math.toRadians(25);

    /** The level that suits a distance. */
    public static int level(double far) {
        int l = (int) Math.floor(2 * Math.log(far / (LEAST * 4)) / Math.log(2));
        return Math.max(0, Math.min(Ground.LEVELS - 1, l));
    }

    public double wide() { return Ground.wide(level); }

    /** How large places are drawn, in columns, so that they look as large whatever the level. */
    public double size() { return size(level, far); }

    public static double size(int level, double far) { return far / Ground.wide(level) / WHOLE; }

    /** Blocks to a column of a place that is drawn whole, seen from this far. */
    static double blocks(double far) { return far / WHOLE; }

    /** From the eye to the middle of the view, in columns. */
    public double off() {
        double high = far / wide(), low = room * size() * 4.6;
        return high * Math.pow(low / high, near);
    }

    public double tilt() { return HIGH + (lean - HIGH) * near; }

    public double eyeX() { return x / wide(); }

    public double eyeY() { return y + Math.sin(tilt()) * off(); }

    public double eyeZ() { return z / wide() + Math.cos(tilt()) * off(); }

    /** Screen heights to a column that is one column off. */
    public double focal(double height) { return height / 2 / HALF; }

    /** Where a spot falls on a screen {@code w} by {@code h} with the view's middle at ({@code midX}, {@code midY}): x, y and how far off it is, which is 0 or less behind the eye. */
    public double[] project(double px, double py, double pz, double midX, double midY, double h) {
        double dx = px - eyeX(), dy = py - eyeY(), dz = pz - eyeZ(), c = Math.cos(tilt()), s = Math.sin(tilt());
        double deep = -dy * s - dz * c, up = dy * c - dz * s, f = focal(h);
        return deep < 0.01 ? new double[]{midX, midY, deep} : new double[]{midX + dx / deep * f, midY - up / deep * f, deep};
    }

    /** The way from the eye through a spot on the screen. */
    public double[] ray(double sx, double sy, double midX, double midY, double h) {
        double f = focal(h), a = (sx - midX) / f, up = (midY - sy) / f, c = Math.cos(tilt()), s = Math.sin(tilt());
        return new double[]{a, up * c - s, -up * s - c};
    }

    /** The spot in blocks where a spot on the screen meets the plane at a height, or null over the horizon or too far off to mean anything. */
    public double[] ground(double sx, double sy, double midX, double midY, double h, double at) {
        double[] r = ray(sx, sy, midX, midY, h);
        if (r[1] > -0.05) return null;
        double k = (at - eyeY()) / r[1];
        return k <= 0 ? null : new double[]{(eyeX() + r[0] * k) * wide(), (eyeZ() + r[2] * k) * wide()};
    }
}

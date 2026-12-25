package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.SystemLayout;

import java.util.Optional;

/** The way down to a planet and up from it: where a ship will come down, and the air that hides the change between space and sky. Pure. */
public final class Descent {
    private Descent() {}

    /** A landing spot is shown from this many of a planet's radii away. */
    public static final double SHOWN = 9;
    /** Slower than this, in blocks a second, a ship is taken to be going where it points. */
    private static final double CREEP = 4;

    /**
     * Where a ship will touch a planet.
     *
     * @param way from the ball's middle to where the ship meets its air, which is the spot it comes down over ({@link SystemLayout#ground})
     * @param far how far off that is, in blocks
     */
    public record Aim(SystemLayout.Body body, double[] way, double far) {}

    /**
     * The first thing in a ship's way, if that is a planet and it is near.
     *
     * @param v      how the ship moves, blocks a second
     * @param facing the way it points, for one that hardly moves
     */
    public static Optional<Aim> aim(SystemLayout s, double x, double y, double z, double[] v, double[] facing) {
        double[] d = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) < CREEP ? facing : v;
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (len < 1e-6) return Optional.empty();
        double dx = d[0] / len, dy = d[1] / len, dz = d[2] / len, first = Double.MAX_VALUE;
        SystemLayout.Body hit = null;
        for (SystemLayout.Body b : s.bodies()) {
            double ox = x - b.x(), oy = y - b.y(), oz = z - b.z(), r = b.air();
            double along = ox * dx + oy * dy + oz * dz, off = ox * ox + oy * oy + oz * oz - r * r, root = along * along - off;
            if (off < 0) { // in its air: right under the ship
                first = 0;
                hit = b;
                break;
            }
            if (along >= 0 || root < 0) continue;
            double t = -along - Math.sqrt(root);
            if (t < first) {
                first = t;
                hit = b;
            }
        }
        if (hit == null || !hit.planet() || first > hit.radius() * SHOWN) return Optional.empty();
        double wx = x + dx * first - hit.x(), wy = y + dy * first - hit.y(), wz = z + dz * first - hit.z(), w = Math.max(1e-9, Math.sqrt(wx * wx + wy * wy + wz * wz));
        return Optional.of(new Aim(hit, new double[]{wx / w, wy / w, wz / w}, first));
    }

    // ---- the air ----------------------------------------------------------------------------------------------

    /** The air closes in over the last this many seconds before a ship meets it. */
    private static final double SECONDS = 1.1;
    /** It never shuts out the view while the pilot can still turn away. */
    public static final double MOST = 0.7;
    /** How long the air takes to clear once the new sky is there, in seconds. */
    public static final double CLEARS = 1.6;
    /** The sky thins to space over this many blocks under {@link DeepRules#LEAVE}. */
    private static final double THINS = 45;

    /** How thick the air is round a ship on its way down to a planet, 0 to {@link #MOST}, by where it goes and how fast (blocks a second). */
    public static double down(Aim aim, double speed) {
        return speed < CREEP ? 0 : MOST * ease(1 - aim.far() / (speed * SECONDS));
    }

    /** The same for a ship climbing out of a sky at a height. */
    public static double up(double y, double climb) {
        return climb <= 0.5 ? 0 : MOST * ease(1 - (DeepRules.LEAVE - y) / THINS);
    }

    /** How thick it still is, this many seconds after the new sky came. */
    public static double after(double seconds) {
        return 1 - ease(seconds / CLEARS);
    }

    private static double ease(double k) {
        k = Grain.clamp(k);
        return k * k * (3 - 2 * k);
    }

    // ---- as it is drawn ---------------------------------------------------------------------------------------

    /** Paints a square of the screen. */
    @FunctionalInterface
    public interface Tile {
        void fill(int x, int y, int x1, int y1, int argb);
    }

    /** How the air of a planet looks from inside it: its own colour, or -1 for a world with none, where only dust is thrown up. */
    public record Air(int rgb, boolean falling) {}

    /** The side of a block of air on the screen, more on a large one so that there are never more than about {@link #TILES}; and how many steps from thin to thick. */
    private static final int SIDE = 9, TILES = 1800, STEPS = 8;

    /**
     * Air rushing past, in flat blocks: it closes in from the edges as it thickens, streaked with cloud, and hot at its rim
     * on the way down. At 1 it covers everything.
     *
     * @param k       how thick it is, 0 to 1
     * @param seconds a clock for how it moves
     */
    public static void paint(Tile g, int wide, int tall, double k, double seconds, Air air) {
        if (k <= 0) return;
        int side = Math.max(SIDE, (int) Math.ceil(Math.sqrt(wide * (double) tall / TILES)));
        double cx = wide / 2.0, cy = tall / 2.0, reach = Math.hypot(cx, cy);
        int base = air.rgb < 0 ? 0x2A2830 : Grain.mix(air.rgb, 0xFFFFFF, 0.35), pale = air.rgb < 0 ? 0x57535C : 0xF2F7FC, hot = air.rgb < 0 ? 0x8A7F78 : 0xFFB066;
        for (int y = 0; y < tall; y += side) for (int x = 0; x < wide; x += side) {
            double dx = x + side / 2.0 - cx, dy = y + side / 2.0 - cy, out = Math.hypot(dx, dy) / reach, turn = Math.atan2(dy, dx) / (2 * Math.PI) + 0.5;
            // Long streaks from the middle outward, and rounder cloud between them, both flying past.
            double rush = Math.log(out + 0.06) * 3.2 - seconds * 2.6;
            double streak = ring(turn, 44, rush * 0.8, 11), cloud = ring(turn, 13, rush * 1.5 + 40, 57), n = 0.55 * cloud + 0.45 * streak;
            double thick = Grain.clamp(k * 2.3 - 1.25 * (1 - out) - 0.75 * (1 - n) + 0.12);
            if (k >= 1) thick = 1;
            int a = (int) (255 * Math.ceil(thick * STEPS) / STEPS);
            if (a <= 0) continue;
            int rgb = Grain.mix(base, pale, Math.round(Grain.clamp(n * 1.7 - 0.45) * 5) / 5.0);
            if (air.falling) rgb = Grain.mix(rgb, hot, Math.round(Grain.clamp((out - 0.45) * 1.8 * (1.1 - k) + (streak - 0.6) * 0.8) * 5) / 5.0 * 0.85);
            g.fill(x, y, Math.min(wide, x + side), Math.min(tall, y + side), a << 24 | rgb);
        }
    }

    /** Smooth noise that meets itself all the way round, 0 to 1. */
    private static double ring(double turn, int many, double along, long seed) {
        double u = turn * many, v = along;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = u - i, fv = v - j;
        fu = fu * fu * (3 - 2 * fu);
        fv = fv * fv * (3 - 2 * fv);
        double a = dot(i, j, many, seed), b = dot(i + 1, j, many, seed), c = dot(i, j + 1, many, seed), d = dot(i + 1, j + 1, many, seed);
        return (a + (b - a) * fu) * (1 - fv) + (c + (d - c) * fu) * fv;
    }

    private static double dot(int i, int j, int many, long seed) {
        return Grain.unit(Math.floorMod(i, many) * 73856093L ^ j * 19349663L ^ seed * 83492791L);
    }
}

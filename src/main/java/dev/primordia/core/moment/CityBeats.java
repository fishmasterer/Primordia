package dev.primordia.core.moment;

import dev.primordia.core.moment.LightRing.Light;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The eight seconds in which a city becomes a town's, one scene for each way of winning it (docs/city-moments.md): what happens on its square,
 * and then, from above, the ring of light that turns its banners. Places are the city plan's: x east and z south of the bell stone's middle, y up
 * from the bottom of the pavement, so that feet stand at 1. Its Hall is to the north.
 */
public final class CityBeats {
    private CityBeats() {}

    public static final double LENGTH = 8;
    /** Where the short version begins, which is all there is after the first city won in a way. */
    public static final double SHORT_FROM = 5;
    /** Force: the old banner is down, and the new one is planted. Influence: the people pull theirs down. Trade: the ruler bows, and it is sealed. */
    public static final double FALLEN = 1.5, PLANTED = 1.9, PULLED = 3.5, BOWS = 1.2, SEALED = 2.6;
    /** How far into its sound the stamp falls. */
    public static final double STAMPS = 0.55;

    /** The second the view goes up and the ring sets out, in a scene that begins at {@code from}. */
    public static double turns(Light way, double from) { return Math.max(way == Light.INFLUENCE ? 5 : 4, from); }

    public static double card(Light way, double from) { return turns(way, from) + (from > 0 ? 0.6 : 1); }

    /** @param far how far the city goes from its bell stone */
    public static LightRing ring(Light way, double x, double y, double z, double far, double from) {
        double at = turns(way, from) + (from > 0 ? LightRing.LEADS : 0.15); // the short one has nothing before it for the sound to draw in over
        return new LightRing(x, y + 1, z, far, at, Math.min(LightRing.seconds(far), LENGTH - 0.6 - at));
    }

    /** What the scene asks of the ground, in the plan's places. */
    public interface Ground {
        /** The height one stands at there, or NaN where one can't. */
        double top(double x, double z);

        /** Whether nothing is between two places. */
        boolean clear(double[] a, double[] b);
    }

    // ---- who stands where -------------------------------------------------------------------------------------------------

    /** @param yaw Minecraft's; @param late which of its crowd it is, 0 to 1: they don't all do a thing at once */
    public record Spot(double x, double y, double z, double yaw, double size, double late) {}

    /** Minecraft's yaw from one place to another. */
    public static double facing(double x, double z, double tx, double tz) { return Math.toDegrees(Math.atan2(-(tx - x), tz - z)); }

    private static double[] spot(double... p) { return p; }

    /** Where the one who won it stands, and what they face. */
    private static double[] hero(Light way) {
        return switch (way) {
            case INFLUENCE -> spot(-4.2, 6.4, 2, 9);
            case TRADE -> spot(-2.5, 5.2, 2.6, 5.6);
            default -> spot(-1.5, 5.6, 3, 11);
        };
    }

    public static Spot hero(Light way, Ground g) {
        double[] h = hero(way);
        return new Spot(h[0], stand(g, h[0], h[1]), h[1], facing(h[0], h[1], h[2], h[3]), 1.15, 0);
    }

    /** Its ruler, at the other side of the table. Only for Trade. */
    public static Spot ruler(Ground g) { return new Spot(2.6, stand(g, 2.6, 5), 5, facing(2.6, 5, -2.5, 5.6), 1.35, 0); }

    /** Where the cart that sang to them, or the town's trade carts, stand: x, z and yaw. */
    public static double[] cart(Light way) { return way == Light.INFLUENCE ? spot(-3.4, 1.6, -25) : spot(-7, 1.2, -60); }

    private static double stand(Ground g, double x, double z) {
        double y = g.top(x, z);
        return Double.isNaN(y) ? 1 : y;
    }

    /** The town's own people round the one who won it, and the city's. Fewer than asked for where the square is full. */
    public static List<Spot> crowd(Light way, boolean ours, int n, long seed, Ground g) {
        double[] in = ours ? way == Light.INFLUENCE ? spot(-9.5, -6, 3, 8, 2, 4) : way == Light.TRADE ? spot(-9.5, -5, 4, 8, 3, 5) : spot(-9.5, -4, -3, 7, 3, 9)
                : way == Light.INFLUENCE ? spot(-1, 9.5, -8, 8, -3, 5) : way == Light.TRADE ? spot(4.5, 9.5, -6, 3, 0, 5) : spot(2.6, 9.5, -6, 7, -0.6, 6);
        Random r = new Random(seed * 31 + way.ordinal() * 2 + (ours ? 1 : 0));
        List<Spot> out = new ArrayList<>();
        for (int i = 0; i < n; i++) for (int tries = 0; tries < 30; tries++) {
            double x = in[0] + r.nextDouble() * (in[1] - in[0]), z = in[2] + r.nextDouble() * (in[3] - in[2]), y = g.top(x, z);
            if (Double.isNaN(y) || y < 0.4 || y > 2.2 || out.stream().anyMatch(s -> Math.hypot(s.x - x, s.z - z) < 1.7)) continue;
            out.add(new Spot(x, y, z, facing(x, z, in[4], in[5]) + r.nextGaussian() * 9, !ours && r.nextInt(6) == 0 ? 0.62 : 0.92 + r.nextDouble() * 0.16, (i + 0.5) / n));
            break;
        }
        return out;
    }

    /** How far, 0 to 1, one of a beaten city's people has come out of the side streets to where it bows. */
    public static double out(Spot s, double t) { return Ease.soft(0.4 + s.late, 2.2 + s.late, t); }

    // ---- the view -----------------------------------------------------------------------------------------------------------

    /** The two places the view stands at, once they are known to be clear. {@code above} is null where there is no seeing the city from above, as in a cave. */
    public record Eyes(double[] near, double[] above) {}

    private static final double[] OVER = {1, 1, -3};

    public static Eyes eyes(Ground g) {
        double[] near = null, above = null;
        // As far back as the stalls round the square let the whole of it be seen; what stands before the edge of the picture is worse than a step nearer.
        double[] won = {-1.5, 1.8, 5.6}, them = {2.6, 1.8, 5};
        double[][] wide = {{8, 2, 0}, {8.6, 6, -8.6}, {-8, 2, 0}, {-8.6, 6, -8.6}};
        int most = -1;
        for (double z : new double[]{12.8, 11.4, 10.2, 9.2}) for (double x : new double[]{0.8, -0.8, 2, -2}) {
            double[] e = {x, 2.3, z};
            if (!g.clear(e, won) || !g.clear(e, them)) continue;
            int sees = 0;
            for (double[] w : wide) if (g.clear(e, w)) sees++;
            if (sees > most) {
                most = sees;
                near = e;
            }
        }
        // From any corner, and nearer where a hill is in the way.
        for (double s : new double[]{1, 0.8, 0.62, 0.45}) for (int turn = 0; turn < 4 && above == null; turn++) {
            double x = -34 * s, z = 58 * s;
            double[] e = turn == 0 ? spot(x, 33 * s, z) : turn == 1 ? spot(-x, 33 * s, z) : turn == 2 ? spot(z, 33 * s, x) : spot(-z, 33 * s, x);
            if (g.clear(e, spot(OVER[0], 24, OVER[2])) && g.clear(e, spot(e[0] * 0.35, 22 * s + 2, e[2] * 0.35))) above = e;
        }
        return new Eyes(near == null ? spot(0.8, 3.4, 8) : near, above);
    }

    /** What the screen shows. Every shot creeps in a little; at the start of Force it comes down from the falling banner. */
    public static View view(Light way, double[] at, Eyes eyes, double t, double from) {
        double turns = turns(way, from), fov = (way == Light.TRADE ? 54 : 58) + 2.6 * Math.max(0, 12.8 - eyes.near[2]), k;
        double[] eye, to;
        if (t < turns || eyes.above == null) {
            eye = eyes.near.clone();
            k = way == Light.FORCE ? Ease.soft(0.9, 2, t) : 1;
            to = way == Light.TRADE ? spot(0, 2.1, -3) : way == Light.INFLUENCE ? spot(-0.2, 2.9, -5) : spot(-0.2, Ease.mix(8.5, 3.3, k), Ease.mix(-9, -5, k));
            k = 0.06 * Ease.line(from, eyes.above == null ? LENGTH : turns, t);
        } else {
            eye = eyes.above.clone();
            to = OVER;
            fov = 46;
            k = 0.07 * Ease.line(turns, LENGTH, t);
        }
        for (int i = 0; i < 3; i++) eye[i] += (to[i] - eye[i]) * k;
        double black = Math.max(1 - Ease.soft(from, from + 0.4, t), Ease.soft(LENGTH - 0.4, LENGTH - 0.05, t));
        double shake = way == Light.FORCE && t > PLANTED && t < turns ? 1.2 * Math.exp(-(t - PLANTED) * 5) : 0;
        return View.at(spot(at[0] + eye[0], at[1] + eye[1], at[2] + eye[2]), spot(at[0] + to[0], at[1] + to[1], at[2] + to[2]), fov).outside().bars(1).faded(black, 0).shaken(shake);
    }

    /** The colour of the air and how thick it lies: dusk and smoke, evening, or a clear day. */
    public static int air(Light way) { return way == Light.FORCE ? 0x3A0E10 : 0x141A3A; }

    public static double airs(Light way) { return way == Light.FORCE ? 0.36 : way == Light.INFLUENCE ? 0.24 : 0; }
}

package dev.primordia.core.moment;

import static dev.primordia.core.moment.Ease.clamp;
import static dev.primordia.core.moment.Ease.in;
import static dev.primordia.core.moment.Ease.mix;
import static dev.primordia.core.moment.Ease.out;
import static dev.primordia.core.moment.Ease.soft;

/**
 * The ship that takes you: what a player who picks "Begin in the sea" sees between the Nest and their first swim. Written
 * once, on a 70 second clock, with no Minecraft in it: where the ship, its light, the player and the stone are at each
 * moment, and where the view is. {@code docs/opening.md} lists the shots.
 *
 * <p>It is a show over a result the server has already decided. At {@link #SWAP}, when the screen is dark, the server
 * makes the player a Spawnling in the pool; nothing here changes the world.
 */
public final class Opening {
    private Opening() {}

    /** The light comes on; the player leaves the ground; the door shuts on them; the server swaps their body; the stone drops; it hits the water; it cracks; the end. */
    public static final double LIGHT = 14.7, LIFT = 15.7, TAKEN = 25.35, SWAP = 42, DROP = 52.95, SPLASH = 60, CRACK = 64, FREE = 66.4, END = 70;
    /** When the ship is over the Nest with its lights still out. */
    static final double WAITS = 11;
    /** The three shudders, each harder: when, and how hard. */
    static final double[][] SHUDDERS = {{31.6, 0.38}, {34.9, 0.66}, {38.4, 1.15}};
    private static final double SHUDDER_LASTS = 2.6;

    /** How much of the opening a player asks for. */
    public enum Length { FULL, SHORT, OFF }

    /** All of it; twelve seconds of it; and for a Nest under a roof, only what happens in your own eyes. */
    public static final Cut FULL = Cut.of(0, END), SHORT = Cut.of(14.6, 17, 38.2, 40.2, 52.6, 54.4, 58.4, 64.2), ENCLOSED = Cut.of(0, 3.4, 23.6, TAKEN, SWAP, 51.9, SPLASH, END);

    /** For a Nest the ship hangs over already ({@link Watch}): all of it but the ship's coming. */
    public static final Cut HANGING = Cut.of(WAITS, END);

    /** @param open whether there is open sky over the Nest; {@code there} whether the ship hangs over it already */
    public static Cut cut(Length length, boolean open, boolean there) {
        if (!open) return ENCLOSED;
        return length == Length.SHORT ? SHORT : there ? HANGING : FULL;
    }

    // ---- the ship -----------------------------------------------------------------------------------------------

    /** How high the middle of the hull hangs over the Nest, and over the pool. */
    static final double OVER_NEST = 36.3, OVER_POOL = 26.3;
    /** Down from the middle of the hull to the door in its belly. */
    public static final double KEEL = 6;
    static final double[] AMBER = {1, 0.58, 0.20}, SEA = {0.26, 0.95, 0.78};

    /** @param reveal how far the light has run along the seams, 0 to 1.15; {@code open} how far the keel has parted; angles in radians, on top of {@link Place#turn} */
    public record Ship(double x, double y, double z, double yaw, double pitch, double roll, double reveal, double seam, double open, double core, double[] rgb) {}

    /**
     * How large the ship is drawn, 0 to 1. A client can't draw as far off as it comes from, so out there it is drawn small
     * instead: only its light shows at first, and it grows as it slides in.
     */
    public static double looms(double t) { return mix(0.03, 1, in(3.2, 9.2, t)); }

    /** Whether the player it takes sees it: not while they rise into it and look down, nor inside it, nor from the stone. */
    public static boolean shipShown(double t) { return t < LIFT + 3.4 || t > TAKEN && t < SWAP || t >= 52 && t < 54.6 || t >= SPLASH; }

    /** How hard the hull shakes at a moment. */
    static double shudder(double t) {
        double most = 0;
        for (double[] s : SHUDDERS) {
            double x = t - s[0];
            if (x > 0 && x < SHUDDER_LASTS) most = Math.max(most, Math.min(1, x * 9) * Math.exp(-x * 1.35) * s[1]);
        }
        return most;
    }

    /** From amber to sea green, a step with each shudder. */
    static double tint(double t) {
        return 0.30 * soft(31.6, 32.6, t) + 0.36 * soft(34.9, 35.9, t) + 0.34 * soft(38.4, 39.6, t);
    }

    static double[] seam(double t) {
        double k = tint(t);
        return new double[]{mix(AMBER[0], SEA[0], k), mix(AMBER[1], SEA[1], k), mix(AMBER[2], SEA[2], k)};
    }

    /** @param reach how far off the ship may come from, in blocks: what the player can see */
    public static Ship ship(double t, Place p, double reach) {
        double side = 0, up = OVER_NEST, ahead = 0, yaw = 0, pitch = 0, roll = 0;
        if (t < LIGHT) {
            double left = 1 - out(3.2, 13.6, t), far = Math.min(250, reach);
            side = left * far * 0.064;
            up += left * far * 0.10;
            ahead = left * far;
            pitch = -left * 0.05;
        }
        double go = soft(25.6, 30.5, t);
        double[] at = p.at(side, up, ahead);
        double poolUp = p.water() + OVER_POOL;
        at[0] = mix(at[0], p.poolX(), go);
        at[1] = mix(at[1], poolUp, go);
        at[2] = mix(at[2], p.poolZ(), go);
        roll -= 0.05 * Math.sin(go * Math.PI);
        yaw += 1.12 * go;
        at[1] += 0.25 * Math.sin(t * 0.8);
        double hard = shudder(t);
        if (hard > 0) {
            at[0] += Math.sin(t * 41) * hard * 0.55;
            at[1] += Math.sin(t * 53 + 1) * hard * 0.40;
            at[2] += Math.sin(t * 47 + 2) * hard * 0.40;
            roll += Math.sin(t * 37) * hard * 0.060;
            pitch += Math.sin(t * 31) * hard * 0.028;
        }
        double kick = t > DROP ? Math.exp(-(t - DROP) * 3) : 0;
        at[1] += kick * 1.3 * Math.sin(clamp((t - DROP) * 3) * Math.PI / 2);
        // Seen from under the water at the end, it slides away over the pool.
        double leave = soft(66, 69.9, t);
        double[] off = p.way(-70 * leave, 14 * leave, -20 * leave);
        double open = soft(14.2, 15, t) * (1 - soft(24.3, 25.5, t)) + 0.75 * soft(52.1, 52.8, t) * (1 - soft(54.6, 56, t));
        double core = 1.25 * soft(14.2, 15, t) * (1 - soft(24.3, 25.5, t)) + 1.1 * soft(52.1, 52.8, t) * (1 - soft(54.6, 56, t));
        double seam = t < 11 ? 0 : 0.95 + hard * 1.6 + 0.7 * soft(40.5, 42, t) * (1 - soft(52, 53, t)) + kick * 2;
        return new Ship(at[0] + off[0], at[1] + off[1], at[2] + off[2], yaw, pitch, roll, t < 11 ? 0 : 1.15 * soft(11, 13.6, t), seam, open, core, seam(t));
    }

    // ---- its light, the player in it, and the stone ----------------------------------------------------------------

    /** How bright the light on the Nest is, 0 to 1. It flickers as it catches. */
    public static double beam(double t) {
        double k = soft(LIGHT, LIGHT + 0.2, t) * (1 - soft(24.9, TAKEN, t));
        return t < LIGHT + 0.6 ? k * (0.75 + 0.25 * Math.sin(t * 40)) : k;
    }

    /** The player in the light. {@code up} is how far their feet are off the ground, the angles are in radians. */
    public record Lifted(double up, double spin, double lean, double arms, double sway, double toNest) {}

    public static Lifted lifted(double t) {
        double k = Math.max(0, t - LIFT);
        return new Lifted(0.55 * k * k, 0.40 * k, 0.30 * soft(LIFT, LIFT + 1.5, t), 0.95 * soft(LIFT - 0.1, LIFT + 1.7, t),
                0.2 * Math.sin(t * 1.5) * soft(LIFT, LIFT + 1.3, t), soft(LIFT - 0.4, LIFT + 0.8, t));
    }

    /** Whether others can see the taken player at all: not once the light has carried them to the hull, until the stone breaks. */
    public static boolean bodyShown(double t) { return t < LIFT + 7.4 || t >= CRACK; }

    /** The stone's height as it falls from the ship, or NaN when it isn't in the air. */
    public static double stone(double t, Place p) {
        if (t < DROP || t >= SPLASH) return Double.NaN;
        double f = t - DROP, y = p.water() + OVER_POOL - KEEL - 3 - f * 7 - f * f * 22;
        return y < p.water() - 1 ? Double.NaN : y;
    }

    /** When the stone meets the water, seen from outside. */
    public static double hit() {
        double fall = OVER_POOL - KEEL - 3;
        return DROP + (-7 + Math.sqrt(49 + 88 * fall)) / 44;
    }

    /** Rings on the pool: how strong, and for how many seconds they have run; null when it is still. */
    public static double[] rings(double t) {
        double x = t - hit();
        if (x > 0 && x < 5) return new double[]{1.3 * (1 - x / 5), x};
        for (double[] s : SHUDDERS) {
            x = t - s[0];
            if (x > 0 && x < 3.3) return new double[]{s[1] * (1 - soft(2.5, 3.3, x)), x};
        }
        return null;
    }

    // ---- inside ------------------------------------------------------------------------------------------------

    /** Whether the player is inside the ship: nothing of the world shows. */
    public static boolean inside(double t) { return t >= SWAP && t < 52; }

    /** The walls: how far off they seem (1 to 34), how far your hands have gone (0 to 1), how wide the port below is, and the beat of a heart. */
    public record Womb(double reach, double gone, double port, double beat) {}

    public static Womb womb(double t) {
        double x = t - SWAP, k = soft(3.2, 8.6, x);
        double gap = x < 4 ? 1.05 : x < 7 ? 0.62 : 0.36;
        return new Womb(1 + 33 * k * k, mix(-0.15, 1.05, soft(2.2, 5.8, x)), in(8, 10, x) + 0.10 * soft(7.7, 8.2, x), Math.exp(-(x % gap) / gap * 4));
    }

    /** Beats of a heart up to this moment, slow at first and then small and very fast. For the sound: one is due when this goes up. */
    public static int beats(double t) {
        if (t < 31) return 0;
        double at = 31;
        int n = 0;
        while (at <= Math.min(t, 59.2) && n < 200) {
            n++;
            at += beatGap(at);
        }
        return n;
    }

    static double beatGap(double t) { return 1.05 - 0.72 * clamp((t - 34) / 16); }

    /** How far the heart has gone from a human's to a tiny one, 0 to 1. */
    public static double smallness(double t) { return clamp((t - 34) / 16); }

    /** The stone round the player's view: how much of it shows, how far it has broken open, how bright its cracks are. */
    public record Shell(double k, double open, double cracks) {}

    public static Shell shell(double t) {
        if (t < 54.6 || t > 65.8) return null;
        if (t < SPLASH) return new Shell(1, 0, 0.6 + 0.2 * Math.sin(t * 5));
        return new Shell(1 - soft(64.9, 65.6, t), in(CRACK, 65.5, t), 0.6 + 0.9 * Math.exp(-Math.abs(t - CRACK) * 3));
    }

    /** When the logo begins to put itself together ({@link Logo}). */
    public static final double TITLE = 66.5;

    /** How strongly the logo shows. */
    public static double title(double t) { return t < TITLE ? 0 : 1 - soft(69.4, END, t); }

    /** How high a human's eyes are. */
    private static final double EYE = 1.62;

    // ---- the view -----------------------------------------------------------------------------------------------

    /**
     * The view at a moment.
     *
     * @param stand where the player's own eyes are; they watch the ship arrive from there
     * @param open whether there is open sky; without it, no view leaves the player's own eyes
     */
    public static View view(double t, Place p, Spots s, double[] stand, boolean open) {
        if (t < LIGHT) return waiting(t, p, stand, open);
        double eye = EYE;
        if (t < LIFT + 3.4) {
            boolean wide = t < LIFT + 1;
            double[] at = open ? wide ? s.beam() : s.rise() : null;
            if (at == null && open && wide) at = s.rise();
            if (at == null) return up(t, p, eye);
            double[] from = at.clone();
            if (wide && at == s.beam()) {
                from[1] += 0.25 * (t - 14);
                return View.at(from, aim(from, p.at(-1, 21.5, 0), 25), 74).outside();
            }
            Lifted l = lifted(t);
            double[] to = p.at(0, 2.6 + l.up() * 0.95, 0);
            return View.at(from, to, 78).outside();
        }
        if (t < 25.5) return open ? down(t, p, eye) : up(t, p, eye).faded(in(24, TAKEN, t), 0.25 * beam(t));
        if (t < 28.8) {
            double k = Ease.line(25.5, 28.8, t), pitch = mix(0.62, 0.50, soft(0, 1, k));
            double[] at = p.at(1.3, 1.15 + 0.1 * k, -3.6);
            return View.toward(at, p.way(-0.12 * Math.cos(pitch), Math.sin(pitch), Math.cos(pitch)), 96).faded(1 - soft(25.5, 26.1, t), 0);
        }
        if (t < SWAP) {
            boolean far = t < 37.4 && s.far() != null || s.near() == null;
            double[] at = far ? s.far() : s.near();
            if (at == null) at = p.at(1.3, 1.6, -3.6);
            double[] from = drift(at, p, t - (far ? 28.8 : 37.4));
            double[] to = {p.poolX(), p.water() + (far ? 15.5 : 15), p.poolZ()};
            return View.at(from, to, far ? 64 : 88).shaken(shudder(t) * 2.2).faded(soft(41.55, SWAP, t), 0);
        }
        if (t < 52) return within(t, p);
        if (t < 54.6) {
            double[] at = s.far() != null ? s.far() : s.near() != null ? s.near() : p.at(1.3, 1.6, -3.6);
            double kick = t > DROP ? Math.exp(-(t - DROP) * 3) : 0;
            return View.at(at, new double[]{p.poolX(), p.water() + 13.5, p.poolZ()}, at == s.far() ? 60 : 88).shaken(kick * 1.6);
        }
        if (t < SPLASH) return fall(t, p);
        return under(t, p, s == null ? 0 : s.under());
    }

    /** A long look slowly creeping in, so a still shot is never quite still. */
    private static double[] drift(double[] at, Place p, double seconds) {
        double k = 0.008 * seconds;
        return new double[]{mix(at[0], p.poolX(), k), at[1], mix(at[2], p.poolZ(), k)};
    }

    /** Never looks up steeper than {@code most} degrees, so the ground stays in the picture. */
    private static double[] aim(double[] from, double[] to, double most) {
        double flat = Math.hypot(to[0] - from[0], to[2] - from[2]);
        return new double[]{to[0], Math.min(to[1], from[1] + flat * Math.tan(Math.toRadians(most))), to[2]};
    }

    /** Shots 1 and 2: standing at the Nest. Their own view, until the ship draws it up. */
    private static View waiting(double t, Place p, double[] at, boolean open) {
        double[] flat = p.way(0.06, -0.10, 1);
        double k = soft(4.6, 9.2, t);
        if (k <= 0 || !open) return View.toward(at, flat, 0).looking().bars(soft(0, 1.4, t));
        Ship ship = ship(t, p, 250);
        double[] to = {ship.x() - at[0], ship.y() - 3 - at[1], ship.z() - at[2]};
        double a = View.toward(at, flat, 0).pitch(), b = View.toward(at, to, 0).pitch();
        double pitch = Math.toRadians(Math.max(mix(a, b, k), -80));
        return View.toward(at, p.way(0.06 * (1 - k), -Math.sin(pitch), Math.cos(pitch)), mix(70, 74, k));
    }

    /** With nowhere to stand outside: straight up into the light. */
    private static View up(double t, Place p, double eye) {
        double[] at = p.at(0.1, eye + Math.min(0.6, lifted(t).up() * 0.2), -1.2 * (1 - lifted(t).toNest()));
        return View.toward(at, p.way(0, Math.sin(1.3), Math.cos(1.3)), 74).roll(4 * Math.sin(t)).faded(0, 0.25 * beam(t));
    }

    /** The second half of shot 3: looking down as the valley falls away. */
    private static View down(double t, Place p, double eye) {
        double[] at = height(t, p, eye);
        double k = clamp((t - 19) / 5.3), a = 0.42 * Math.sin(t * 0.45) + 0.2;
        return View.toward(at, p.way(Math.sin(a) * 2.2, -mix(5.6, 7.4, k), Math.cos(a) * mix(3.6, 3.2, k)), mix(72, 80, k))
                .roll(Math.toDegrees(0.05 * Math.sin(t * 0.6))).faded(in(24, TAKEN, t), 0);
    }

    private static double[] height(double t, Place p, double eye) {
        double k = clamp((t - 19) / 5.3);
        return p.at(0.15 * Math.sin(t * 0.7), eye + mix(2.2, OVER_NEST - KEEL - 1.5, k * k * (1.9 - 0.9 * k)), -0.3);
    }

    /** Shot 6: dark water, your hands, and walls that rush away. The view turns down as the port opens. */
    private static View within(double t, Place p) {
        double x = t - SWAP;
        double pitch = mix(0.10, -1.18, soft(7.4, 9.2, x)), side = 0.18 * Math.sin(t * 0.35);
        View v = View.toward(new double[]{p.poolX(), p.water() - 1, p.poolZ()}, p.way(Math.sin(side) * Math.cos(pitch), Math.sin(pitch), Math.cos(side) * Math.cos(pitch)),
                mix(62, 98, soft(3.2, 8.6, x)));
        return v.roll(Math.toDegrees(0.10 * Math.sin(t * 0.5) * (1 - soft(7, 9, x)))).faded(1 - soft(0, 0.9, x), in(9.55, 10, x));
    }

    /** Shot 7 from inside the stone: the valley at first light, then the water. */
    private static View fall(double t, Place p) {
        double x = t - 54.6, k = Math.pow(clamp(x / 5.4), 2.7);
        double[] far = p.way(6 * (1 - k), 0, -10 * (1 - k));
        double[] at = {p.poolX() + far[0], mix(p.water() + 52, p.water() + 0.35, k), p.poolZ() + far[2]};
        double pitch = mix(-0.17, -1.05, soft(3, 5.1, x)), side = mix(-0.55, 0.20, soft(0, 3.6, x));
        return View.toward(at, p.way(Math.sin(side) * Math.cos(pitch), Math.sin(pitch), Math.cos(side) * Math.cos(pitch)), mix(76, 96, soft(2.4, 5.3, x)))
                .roll(Math.toDegrees(mix(0.16, -0.05, soft(0, 4, x)))).shaken(0.25 + 1.2 * k)
                .faded(0, Math.max(1 - soft(0, 0.7, x), in(5.22, 5.4, x)));
    }

    /** Which way shot 8 likes to look, from straight on. */
    static final double UNDER_SIDE = 0.2;

    /** Shot 8: down to the bed, and out. The view becomes the player's own as the stone falls away. */
    private static View under(double t, Place p, double turn) {
        double x = t - SPLASH, sink = out(0, 4, x);
        double[] at = {p.poolX(), mix(p.water() - 1, p.bed() + 0.55, sink), p.poolZ()};
        double pitch = mix(-0.55, 0.45, soft(0.6, 4.2, x)), side = turn + UNDER_SIDE + 0.25 * Math.sin(x * 0.4);
        double own = soft(CRACK + 0.4, FREE, t);
        return View.toward(at, p.way(Math.sin(side) * Math.cos(pitch), Math.sin(pitch), Math.cos(side) * Math.cos(pitch)), mix(84, 72, sink))
                .roll(Math.toDegrees(0.12 * Math.sin(x * 0.9) * Math.exp(-x * 0.3))).own(own)
                .bars(1 - soft(65.6, 67, t)).faded(0, 1 - out(0, 1.1, x));
    }
}

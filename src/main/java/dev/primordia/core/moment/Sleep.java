package dev.primordia.core.moment;

import static dev.primordia.core.moment.Ease.clamp;
import static dev.primordia.core.moment.Ease.mix;
import static dev.primordia.core.moment.Ease.soft;

/**
 * The long sleep: what a player who begins on land sees ({@code docs/land-opening.md}). They lie down in their Nest, the land
 * closes over them, a winter goes by, and they break out as something else. Everything in the scene is a function of the film
 * second here, so the server, the player and anyone watching agree on it. Its {@link Place} looks from the Nest toward what
 * the player should see first when they wake.
 */
public final class Sleep {
    private Sleep() {}

    /** The film seconds each part begins at. */
    public static final double BESIDE = 2.8, CLOSES = 7, WINTER = 17, INSIDE = 26, PUSH = 36, BREAKS = 44, END = 50;
    /** When the server gives the player their new body, unseen; and when the player has the controls again and can be hurt. */
    public static final double SWAP = 26.5, FREE = 46.5;
    /** How many pushes open the shell, and the fewest seconds between two of them. */
    public static final int PUSHES = 3;
    public static final double PUSH_GAP = 0.7;

    public static final Cut FULL = Cut.of(0, END);
    /** The roots, a hand that changes, one push, and the morning. */
    public static final Cut SHORT = Cut.of(13.2, 16, 31.6, 32.9, 42, FREE + 0.4, 48.6, 49.7);
    /** In the player's own eyes all through, for a Nest under a roof. */
    public static final Cut ENCLOSED = Cut.of(0, BESIDE + 3.2, INSIDE, END);

    public static Cut cut(boolean shortened, boolean open) { return shortened ? SHORT : open ? FULL : ENCLOSED; }

    // ---- the views ------------------------------------------------------------------------------------------------------

    /** Where the view stands while the land closes and the winter passes: beside the Nest, a little behind the sleeper. */
    private static final double SIDE = 3.1, BEHIND = -5.2, UP = 2.35;
    /** How far under the middle of the picture the Nest lies, in degrees, so the valley and its sky have the rest. */
    private static final double UNDER = 13.5;

    /** The one place the outside view stands, or null if there is none and the scene stays in the player's own eyes. {@code hand}: see {@link SleepStage}. */
    static double[] spot(Place p, Spots.Ground g, int hand) {
        return Spots.pick(p, g, SIDE * hand, BEHIND, UP, 1.5, p.at(0, 1.4, 0), p.at(0, 2.8, 0), p.at(-1.4, 1.2, 0), p.at(1.4, 1.2, 0));
    }

    /** Which way it looks from its spot: at the Nest, and a little past it. */
    static double[] looks(Place p, double[] spot, int hand) {
        double fx = p.x() - spot[0], fz = p.z() - spot[2], far = Math.max(0.1, Math.hypot(fx, fz)), side = 0.84 * hand;
        return new double[]{(fx * 6.49 - fz * side) / far, 0, (fz * 6.49 + fx * side) / far};
    }

    /**
     * @param stage what {@link SleepStage#find} found
     * @param eye  where the player's own eyes are
     * @param yaw  where the player looked when it began, in the game's degrees
     */
    public static View view(double t, Place p, SleepStage stage, double[] eye, double yaw, double pitch) {
        double[] spot = stage.spot();
        double dark = Math.max(soft(BESIDE - 0.4, BESIDE, t) * (1 - soft(BESIDE, BESIDE + 0.6, t)), soft(INSIDE - 0.5, INSIDE, t) * (1 - soft(INSIDE, INSIDE + 0.9, t)));
        double ahead = Math.toDegrees(Math.atan2(-p.way(0, 0, 1)[0], p.way(0, 0, 1)[2]));
        if (t < INSIDE && (t < BESIDE || spot == null)) {
            // Down to the rim, and over onto one side.
            double k = soft(0.2, BESIDE - 0.3, t);
            double[] rim = p.at(0, 0.62, -0.25);
            double turn = ((ahead - yaw) % 360 + 540) % 360 - 180;
            return new View(mix(eye[0], rim[0], k), mix(eye[1], rim[1], k), mix(eye[2], rim[2], k), yaw + turn * k, mix(pitch, -6, k), 24 * soft(1.2, BESIDE, t), 0, 0,
                    false, false, 0, soft(0, 1.5, t), spot == null ? soft(INSIDE - 0.5, INSIDE, t) : dark, 0);
        }
        if (t < INSIDE) {
            double far = Math.max(0.1, Math.hypot(p.x() - spot[0], p.z() - spot[2]));
            double[] to = looks(p, spot, stage.hand());
            double down = Math.toDegrees(Math.atan2(spot[1] - p.y() - 0.9, far)) - UNDER;
            View v = View.toward(spot, to, 62).outside().faded(dark, 0);
            return new View(v.x(), v.y(), v.z(), v.yaw(), down, 0, v.fov(), 0, false, true, 0.35 * step(t), 1, dark, 0);
        }
        double breath = Math.sin(t * 1.1) * (1 - soft(BREAKS, FREE, t));
        View v = new View(eye[0], eye[1] + 0.02 * breath, eye[2], ahead + breath, mix(9 + breath * 0.6, 0, soft(BREAKS, FREE, t)), 0, 70, 0, false, false,
                0.35 * step(t), 1, dark, 0);
        if (t < BREAKS) return v;
        return v.bars(1 - soft(45.3, FREE, t)).own(soft(45.6, FREE, t)).faded(0, 0.8 * (1 - soft(0, 0.9, t - BREAKS)));
    }

    // ---- the sky ------------------------------------------------------------------------------------------------------------

    private static final double DAY = 24000, DUSK = 14200;

    /** The time of day the player's sky shows, in the game's ticks, for a world at {@code real}. NaN when it is the world's own. */
    public static double hour(double t, double real) {
        if (t >= INSIDE) return Double.NaN;
        double now = ((real % DAY) + DAY) % DAY;
        double night = now >= 13500 && now <= 21700 ? now : now < 13500 ? DUSK : DUSK + DAY;
        double morning = DAY * (Math.floor(night / DAY) + 1) + 2600;
        double h = mix(now, night, soft(0.4, 5.4, t));
        return t < WINTER - 1 ? h : mix(h, morning, soft(WINTER - 1, WINTER + 0.8, t)) + 5200 * soft(WINTER, INSIDE, t);
    }

    /** How far the night is lit, 0 to 1, so the land still shows: starlight, more of it than the game's own nights have. */
    public static double starlight(double t) { return t >= INSIDE ? 0 : soft(2, 5.4, t) * (1 - soft(WINTER - 1, WINTER, t)); }

    /** The stars drawn out into circles, 0 to 1; and how far round they have gone, in radians. */
    public static double trails(double t) { return soft(CLOSES + 0.3, CLOSES + 2, t) * (1 - soft(WINTER - 1.6, WINTER - 0.5, t)); }

    public static double wheeled(double t) { return 0.075 * Math.max(0, t - CLOSES - 0.3); }

    // ---- the land -----------------------------------------------------------------------------------------------------------

    /** How far the grass has climbed, 0 to 1; the winter lays it down again. */
    public static double grass(double t) { return soft(CLOSES, 15, t) * (1 - soft(WINTER, WINTER + 2.2, t)); }

    /** How far the shell has grown over the sleeper, 0 to 1. */
    public static double grown(double t) { return clamp((t - CLOSES - 1) / 8.2); }

    /** How winter it is, 0 to 1: the sky and the air; and how deep the snow lies, in blocks. */
    public static double winter(double t) { return soft(WINTER - 0.7, WINTER + 1.4, t) * (1 - soft(24.2, INSIDE, t)); }

    public static double snow(double t) { return 0.42 * soft(WINTER, 19.6, t) * (1 - soft(23.6, INSIDE, t)); }

    /** The light that runs in the roots, 0 to 1: it comes with them, and beats. */
    public static double light(double t) {
        double on = soft(CLOSES + 1.5, 12, t) * (1 - 0.35 * winter(t)) * (1 - soft(BREAKS + 0.6, 48.5, t));
        return on * (0.72 + 0.28 * Math.pow(0.5 + 0.5 * Math.sin(t * 2.4), 2));
    }

    // ---- the giant that passes ------------------------------------------------------------------------------------------

    /** Its feet come down at these seconds, slowly. */
    public static final double[] STEPS = {18.4, 19.5, 20.6, 23.7};

    /** How hard the ground shakes now from its last step, 0 to 1. */
    private static double step(double t) {
        double k = 0;
        for (double s : STEPS) if (t >= s) k = Math.max(k, Math.exp(-(t - s) * 5));
        return k < 0.01 ? 0 : k;
    }

    /**
     * @param along how far it is past where it stops, in blocks; less than 0 while it comes
     * @param bows  how far its head is bent to the shell, 0 to 1
     * @param walks how fast it goes, 0 to 1
     */
    public record Giant(double along, double bows, double walks) {}

    /** The giant, or null while it isn't there. It comes, stops by the shell, and goes on; {@link SleepStage} says over what ground. */
    public static Giant giant(double t) {
        if (t < WINTER + 0.2 || t > INSIDE) return null;
        double comes = soft(WINTER - 1.5, 21, t), goes = soft(22.6, INSIDE + 2.5, t);
        double pace = 1 - soft(19.8, 21, t) + soft(22.6, 23.6, t);
        return new Giant(-15.4 * (1 - comes) + 24.2 * goes, soft(20.9, 21.7, t) * (1 - soft(22.3, 23.1, t)), pace);
    }

    // ---- inside ------------------------------------------------------------------------------------------------------------

    /** Whether the player sees the inside of the shell and not the world. */
    public static boolean inside(double t) { return t >= INSIDE && t < BREAKS; }

    /** Where the giant's shadow is on the wall, from -1 (left) to 1, or NaN. */
    public static double shadow(double t) { return t < INSIDE || t > 32.5 ? Double.NaN : mix(-1.3, 1.3, Ease.line(INSIDE, 32.5, t)); }

    /** How much of a hand is a hand no more, 0 to 1. The right one goes first. */
    public static double changed(boolean right, double t) { return right ? soft(28.4, 30.2, t) : soft(31.4, 33.6, t); }

    /** Heartbeats so far; they come faster and stronger. */
    public static int beats(double t) {
        double x = Math.max(0, Math.min(t, BREAKS) - INSIDE - 0.8);
        return (int) Math.floor(0.75 * x + 0.024 * x * x);
    }

    public static double beatLoudness(double t) { return mix(0.35, 1, Ease.line(INSIDE, 40, t)); }

    // ---- breaking out ----------------------------------------------------------------------------------------------------

    /** Whether a push does something now. */
    public static boolean canPush(double t) { return t >= PUSH && t < BREAKS; }

    /** How broken the shell is, 0 to {@link #PUSHES}, for a player who has pushed {@code pushes} times. Left alone, it breaks by itself. */
    public static int broken(double t, int pushes) {
        if (t >= BREAKS) return PUSHES;
        return Math.min(PUSHES - 1, Math.max(pushes, t < 40.5 ? 0 : t < 42 ? 1 : 2));
    }

    /** How far the shell's upper part has fallen open outward, in radians. */
    public static double lid(double t, int pushes) {
        if (t < PUSH) return 0;
        double x = t - BREAKS;
        return x < 0 ? 0.035 * broken(t, pushes) : mix(0.1, 2.05, clamp(x / 1.3) * clamp(x / 1.3));
    }

    /** How far what is left of the shell has gone back into the ground, 0 to 1. */
    public static double sunk(double t) { return Ease.in(46.4, 49.5, t); }

    public static boolean bodyShown(double t) { return t < 15.5 || t >= BREAKS; }

    /** How curled up the sleeper is, 0 (standing) to 1. */
    public static double curled(double t) { return soft(0.2, BESIDE - 0.3, t); }

    /** When the logo begins to put itself together ({@link Logo}). */
    public static final double TITLE = 45;

    /** How strongly the logo shows. */
    public static double title(double t) { return t < TITLE ? 0 : 1 - soft(48.7, 49.6, t); }
}

package dev.primordia.core.moment;

import static dev.primordia.core.moment.Ease.clamp;
import static dev.primordia.core.moment.Ease.mix;
import static dev.primordia.core.moment.Ease.soft;

/**
 * The ship before it takes anyone (docs/start-valley.md, "The day it watches"). While a player is still human it hangs in their
 * sky over one spot by the water. On a new world's first morning it is a star low beyond the valley; by noon it has come to hang over the spot
 * and its shadow crosses the shore; at dusk it comes down, its lights run along it, and it lights the ground where a Nest can stand until
 * morning. Worked out from the world's clock alone, so every player sees it in the same place. Pure.
 */
public final class Watch {
    private Watch() {}

    public static final int DAY = 24_000;
    /** The hours of its dusk: it starts down, its lights run along it, it hangs still, its light is on the ground. */
    public static final int DOWN = 11_800, LIT = 12_650, HANGS = 13_000, BEAM = 13_080;
    /** And of its morning: the light goes out and it starts up, and it is a star again. */
    public static final int OUT = 22_900, GONE = 23_900;
    /** When it is over its spot on the first day, a little before the sun is. */
    static final int OVER = 5_400;
    /** Where the first morning's star stands: blocks beyond the spot, and over it. How high it hangs by day. */
    static final double FAR = 620, LOW = 175, HIGH = 250;
    /** How high the middle of its hull hangs by night: where the ship's opening finds it. */
    public static final double HANG = Opening.OVER_NEST;

    /** @param ahead blocks beyond the spot, the way a new player looks; {@code up} blocks over it; {@code reveal} how far its lights have run along it */
    public record Stand(double ahead, double up, double reveal, double beam) {
        /** Part of the way to another: it never jumps, though the world's clock may. */
        public Stand toward(Stand o, double k) {
            return new Stand(mix(ahead, o.ahead, k), mix(up, o.up, k), mix(reveal, o.reveal, k), mix(beam, o.beam, k));
        }
    }

    private static double hour(double time) { return time - Math.floor(time / DAY) * DAY; }

    /** Where it is at a time on the world's clock, in ticks. */
    public static Stand stand(double time) {
        double h = hour(time), down = h < GONE && h >= DOWN ? soft(DOWN, HANGS, h) * (1 - soft(OUT, GONE, h)) : 0;
        double way = soft(DAY, DAY + OVER, time); // 0 on the first morning, 1 once it has come
        // On the first night, before that morning, it hasn't come down yet.
        if (time < DAY) down = 0;
        double up = mix(mix(LOW, HIGH, way), HANG, down);
        double lit = time < DAY ? 0 : 1.15 * soft(LIT, HANGS, h) * (1 - soft(OUT, OUT + 400, h));
        double beam = time < DAY ? 0 : soft(BEAM, BEAM + 30, h) * (1 - soft(OUT - 100, OUT, h));
        return new Stand(FAR * (1 - way), up, lit, beam);
    }

    /** Whether its light is on the ground. */
    public static boolean lights(double time) { return stand(time).beam > 0.5; }

    /** How much of the day is left before it comes down, 1 to 0; 0 while it is dark. The first night counts as part of the first day. */
    public static double dayLeft(double time) {
        double h = hour(time);
        if (time < DAY) return 1;
        return h >= HANGS ? 0 : 1 - h / HANGS * (time < 2 * DAY ? 0.9 : 1);
    }

    /** How strongly it shines as a star, 0 to 1: bright in the dark, a pale point by day, and nothing once it is near enough to be a ship. */
    public static double star(Stand s, double dark) { return (0.35 + 0.65 * clamp(dark)) * soft(60, 170, s.up); }

    /** How much of its hull is lost in the air between, 0 to 1. */
    public static double haze(double far) { return 0.90 * (1 - Math.exp(-far / 330)); }

    /** How long it shines up when it answers something, in seconds, and how much at a moment of that: two slow blinks. */
    public static final double ANSWERS = 2.6;

    public static double answer(double seconds) {
        if (seconds < 0 || seconds > ANSWERS) return 0;
        double s = Math.sin(seconds / ANSWERS * 2 * Math.PI);
        return s * s;
    }

    /** What is left of it {@code seconds} after a scene begins with a player it has watched: its light goes out and it is up and away. */
    public static final double LEAVES = 3;

    public static Stand leaving(Stand s, double seconds) {
        double k = Ease.in(0.4, LEAVES, seconds), out = 1 - soft(0, 0.5, seconds);
        return new Stand(s.ahead, s.up + 420 * k, s.reveal * (1 - soft(1.5, LEAVES, seconds)), s.beam * out);
    }

    // ---- its shadow --------------------------------------------------------------------------------------------------

    /** Its shadow's half length and half width on the ground. */
    public static final double SHADOW_LONG = 19, SHADOW_WIDE = 11;
    private static final double SEEN_LOW = 0.45;

    /**
     * Where its shadow falls: {blocks east of right under it, how dark 0 to 1}. The sun rises in the east, so the shadow comes in from the west
     * and goes out to the east, and it is only whole when the sun is high.
     */
    public static double[] shadow(double time, Stand s) {
        double angle = (hour(time) - 6000) / DAY * 2 * Math.PI;
        if (Math.abs(angle) > SEEN_LOW || time < DAY) return new double[]{0, 0};
        return new double[]{Math.tan(angle) * s.up, 0.50 * (1 - soft(SEEN_LOW * 0.6, SEEN_LOW, Math.abs(angle)))};
    }

    /** How dark the shadow is at a place, 0 to 1, from its middle along and across the ship. */
    public static double shade(double along, double across) {
        double a = along / SHADOW_LONG, b = across / SHADOW_WIDE;
        return 1 - soft(0.65, 1, Math.sqrt(a * a + b * b));
    }

    // ---- its light on the ground --------------------------------------------------------------------------------------

    /** How far from the spot its light reaches, and how far off nothing that hunts comes up while it is on. */
    public static final double LIGHT = 7, SAFE = 32;

    /** How bright the ground is this far from the middle, 0 to 1: an even pool with a brighter rim, then a glow that goes out. */
    public static double pool(double off) {
        if (off >= LIGHT) return 0;
        double rim = Math.exp(-(off - 2.5) * (off - 2.5) * 5) * 0.35;
        return Math.min(1, (off < 2.5 ? 0.6 : 0.6 * (1 - soft(2.5, LIGHT, off))) + rim);
    }
}

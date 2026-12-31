package dev.primordia.core.moment;

import dev.primordia.core.civ.act.GrandAct;

/**
 * The seconds of a grand act (docs/grand-acts.md, "What is seen"): the call at the side of whoever calls it, the strike over the place it
 * falls on, and the sign that stays there for as long as it is at work. Everyone keeps the controls. A strike's seconds go on under its sign.
 */
public final class ActBeats {
    private ActBeats() {}

    /** The call: the caller rears up and roars, and a line of light goes up from them, which goes out from the ground up. */
    public static final double CALL = 3, REARS = 0.5, SOUNDS = 0.9, POSE = 2;
    /** How far into the call the strike sets out. */
    public static final double SETS_OUT = 1.6;
    public static final double STRIKE = 6;
    /** How high the caller's line of light goes, in blocks. */
    public static final double LINE = 60;
    /** A sign that nobody has told of for so long begins to go. */
    public static final double GONE = 2.6;
    /** The second a sign shows from for whoever comes by after the strike. */
    public static final double LATER = 60;

    /** Stonefall: the stones, when the first lands, the time between two and how long one falls. */
    public static final int STONES = 14;
    public static final double FIRST = 1.2, BETWEEN = 0.25, FALLS = 1.1;
    /** Dark Sky: the lid is shut. */
    public static final double SHUT = 4;
    /** The seconds between two flashes as it shuts, and between two under its sign. */
    private static final double FLASHES = 0.55, RARE = 15;
    private static final int FORKS = 4;
    /** Golden Week: the wagons set out, and are in. */
    public static final double WAGONS = 1, IN = 6;

    /** Broken Gates: all of them burst at once, and what flew has faded. Dead Calm: the last of the wind has gone round the wall. */
    public static final double BURST = 0.8, CLEARED = 9, STILL = 2;
    /** Fat Purse: the first of four lands, the time between two, and the guards come out. */
    public static final double DROPS = 0.5, NEXT = 0.33, GUARDS = 1.8;
    /** Quiet Day: the bell's ring sets out, how fast it walks, and the doves come. Good Word: how fast a tune goes, how long one goes in, and how often one comes by later. */
    public static final double WALKS = 1, PACE = 6, DOVES = 2, TUNE = 8, SINGS = 5, AGAIN = 20;
    /** Hard Hulls: the plates have closed. They flicker for the last seconds. */
    public static final double CLOSED = 0.8, FLICKERS = 5;

    public static LightRing.Light light(GrandAct act) { return LightRing.Light.of(act.route); }

    public static double lands(int stone) { return FIRST + stone * BETWEEN; }

    /** The second the {@code i}th lightning strikes under a Dark Sky, from 0. */
    public static double flash(int i) { return i < FORKS ? SHUT + i * FLASHES : SHUT + (FORKS - 1) * FLASHES + (i - FORKS + 1) * RARE; }

    /** Which flash is seen at a second and how bright, or null. */
    public static double[] flashes(double t) {
        double last = flash(FORKS - 1);
        int i = t < last ? (int) Math.floor((t - SHUT) / FLASHES) : FORKS - 1 + (int) Math.floor((t - last) / RARE);
        if (i < 0) return null;
        double s = t - flash(i);
        return s < 0 || s > 0.3 ? null : new double[]{i, 1 - Ease.line(0.08, 0.3, s)};
    }

    private static double fades(GrandAct act) { return act == GrandAct.DARK_SKY || act == GrandAct.DEAD_CALM ? 8 : 2; }

    /** How much of an act is there, by the seconds since anyone told of it. The strike itself always plays to its end. */
    public static double stays(GrandAct act, double t, double untold) { return Math.max(1 - Ease.soft(STRIKE - 0.8, STRIKE, t), 1 - Ease.soft(GONE, GONE + fades(act), untold)); }

    public static boolean over(GrandAct act, double t, double untold) { return t >= STRIKE && untold >= GONE + fades(act); }

    /** From where to where the caller's line of light stands, 0 to 1 of its height. */
    public static double foot(double t) { return Ease.soft(2, CALL, t); }

    public static double head(double t) { return Ease.in(SOUNDS, 1.8, t); }

    /** How much the air over a city is darkened, 0 to 1, for whoever is under it. */
    public static double air(GrandAct act, double t, double stays) {
        return switch (act) {
            case STONEFALL -> 0.24 * Ease.soft(0, 1, t) * (1 - Ease.soft(STRIKE - 1.4, STRIKE, t));
            case DARK_SKY -> 0.33 * Ease.soft(0.5, SHUT, t) * stays;
            case DEAD_CALM -> 0.26 * Ease.soft(1, 3, t) * stays;
            default -> 0;
        };
    }

    /** How loud everything is, 0 to 1, for whoever is there: a Quiet Day's bell and a Dead Calm hush the rest for a moment. */
    public static double loud(GrandAct act, double t) {
        return switch (act) {
            case QUIET_DAY -> 1 - 0.67 * Ease.soft(0.8, 1.6, t) * (1 - Ease.soft(5, 9, t));
            case DEAD_CALM -> 1 - 0.75 * Ease.soft(0.5, 2, t) * (1 - Ease.soft(6, 14, t));
            default -> 1;
        };
    }
}

package dev.primordia.core.anim;

/**
 * What a foot does of its own while its leg takes it through a step. Degrees, + with the front up.
 *
 * @param sole   how the foot from heel to ball is tipped: down in front as the heel comes off, up as it reaches out to land
 * @param toes   how the toes are tipped, whatever the sole does: flat on the ground while they push off, hanging as they are carried forward
 * @param spread how far the toes are apart, 0 closed as they rest to 1 with the body's weight on them
 * @param curl   how far they are closed on themselves, 0 to 1
 * @param lift   how high the foot is over the ground, in blocks: what hangs from it goes no further down than that
 * @param tap    toes lifted and set down one after another by one that stands idle: 0 not, else how far through it is, to 1
 * @param time   seconds, for what is never quite still
 */
public record Tread(double sole, double toes, double spread, double curl, double lift, double tap, double time) {
    public static final Tread FLAT = new Tread(0, 0, 0, 0, 0, 0, 0);

    /** Off the ground there is nothing under a foot. */
    private static final double CLEAR = 9;
    /** How far the heel comes up before the toes leave the ground, how far the toes hang once they have, and how far the foot is tipped up to land. */
    private static final double PUSH = 34, HANG = 42, REACH = 15;
    /** The part of a stance at whose end the foot has all the weight on it, and that from which the heel comes up. */
    private static final double SET = 0.2, OFF = 0.58;
    /** Seconds from one tap of the toes to the next, and how long it takes. */
    private static final double EVERY = 7, LONG = 0.9;

    /**
     * @param phase   where the leg is in its cycle, and {@code duty} how much of the cycle its foot is down
     * @param walking 0 standing to 1 walking
     * @param free    0 on the ground to 1 in the air or the water
     * @param swim    0 to 1 swimming, whose strokes open the foot as it is drawn back and close it as it comes forward
     * @param grip    0 to 1, holding on to something or scraping at it
     * @param up      how high the step has the foot over the ground
     * @param awake   0 to 1 standing awake, when it may tap its toes
     * @param own     a number of this leg's own, so that not all tap at once
     */
    public static Tread of(double phase, double duty, double walking, double free, double swim, double grip, double up, double awake, double time, long own) {
        double p = FootCycle.wrap(phase), sole, toes, spread, curl;
        if (p < duty) {
            double s = p / duty, off = smooth((s - OFF) / (1 - OFF)), land = 1 - smooth(s / SET);
            sole = REACH * land - PUSH * off;
            toes = REACH * land;
            spread = (1 - land) * (1 - 0.6 * off);
            curl = 0;
        } else {
            double s = (p - duty) / (1 - duty), out = smooth((s - 0.55) / 0.45);
            sole = -PUSH * (1 - smooth(s / 0.6)) + REACH * out;
            toes = -HANG * smooth(s / 0.25) * (1 - smooth((s - 0.35) / 0.35)) + REACH * out;
            spread = 0.4 * (1 - smooth(s / 0.3));
            curl = Math.sin(Math.PI * Math.min(1, s / 0.75));
        }
        double on = walking * (1 - free);
        spread = spread * on + 0.35 * (1 - walking) * (1 - free);
        double stroke = Math.sin(2 * Math.PI * phase); // drawn back while it is over 0
        spread += swim * Math.max(0, stroke);
        curl = Math.max(curl * on, Math.max(grip, free * (1 - swim) * 0.7 + swim * 0.6 * Math.max(0, -stroke)));
        double tap = 0;
        if (awake > 0.99) {
            double t = time / EVERY + (own & 1023) / 1024.0, n = t - Math.floor(t);
            if (n < LONG / EVERY) tap = n * EVERY / LONG;
        }
        return new Tread(sole * on - 26 * free, toes * on - 30 * free, spread, curl, free > 0.3 || grip > 0.3 ? CLEAR : up * on, tap, time);
    }

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }
}

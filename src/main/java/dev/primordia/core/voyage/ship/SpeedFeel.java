package dev.primordia.core.voyage.ship;

/**
 * Speed you can feel (parts-and-flight.md 5b): how much wind runs past a ship, how far the view widens, how starlight bends in
 * the Deep and how the engines sound. All of it is worked out on each player's own game from what the ship already sends, so
 * the server does nothing for it. Pure, so the feel is tested.
 */
public final class SpeedFeel {
    private SpeedFeel() {}

    /** Streaks start at this share of top speed and are thickest at top speed. */
    public static final double WIND_FROM = 0.4;
    /** Starlight starts to bend at this share of top speed. */
    public static final double BEND_FROM = 0.6;
    /** The view never widens more than this, in degrees. */
    public static final double MOST_WIDER = 8;
    /** The ground is kicked up from this many blocks below the hull. */
    public static final double WASH = 6;
    /** How fast sound goes, in blocks a second, for a ship going by: slower than the real thing, so it is heard. */
    static final double SOUND = 90;

    /** How much wind runs past the hull, 0 to 1, at a share of top speed. A boost adds to it. */
    public static double wind(double speed, boolean boost) {
        return clamp(clamp((speed - WIND_FROM) / (1 - WIND_FROM)) * 0.85 + (boost ? 0.15 : 0));
    }

    /** How many degrees wider the view is, before the game's own "FOV effects" setting scales it. */
    public static double wider(double speed, boolean boost) {
        return MOST_WIDER * clamp(0.75 * clamp((speed - WIND_FROM) / (1 - WIND_FROM)) + (boost ? 0.25 : 0));
    }

    /** How much the stars bend, 0 to about 0.6: from 60% of top speed, more on a boost, and pulled hard ahead as a jump charges. */
    public static double bend(double speed, boolean boost, double spool) {
        return 0.35 * clamp((speed - BEND_FROM) / (1 - BEND_FROM)) + (boost ? 0.12 : 0) + 0.15 * clamp(spool) * clamp(spool);
    }

    /**
     * Where a star is seen from a ship going this hard, as the cosine of its angle to the nose: light from ahead bunches toward
     * it. The way light really does it, with {@code beta} for the share of its speed.
     */
    public static double seen(double cos, double beta) {
        double b = Math.max(0, Math.min(0.95, beta));
        return (cos + b) / (1 + b * cos);
    }

    /** How much bluer (above 1) or redder (below 1) a star at this cosine to the nose looks. */
    public static double shift(double cos, double beta) {
        double b = Math.max(0, Math.min(0.95, beta));
        return Math.sqrt(1 - b * b) / (1 - b * cos);
    }

    /** A star's colour moved toward blue or red by {@link #shift}, and brighter ahead. */
    public static int tint(int rgb, double shift) {
        double k = Math.max(-1, Math.min(1, (shift - 1) * 1.6));
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        if (k > 0) {
            r = mix(r, 150, k);
            g = mix(g, 200, k * 0.6);
            b = mix(b, 255, k);
        } else {
            r = mix(r, 255, -k);
            g = mix(g, 110, -k * 0.8);
            b = mix(b, 70, -k);
        }
        return r << 16 | g << 8 | b;
    }

    private static int mix(int a, int b, double k) {
        return (int) Math.round(a + (b - a) * clamp(k));
    }

    // ---- sound ------------------------------------------------------------------------------------------------

    /** How loud the idle hum is, 0 to 1: always there while someone flies it, quieter as the thrust layer takes over. */
    public static double idle(boolean flown, double throttle) {
        return flown ? 0.35 - 0.15 * clamp(Math.abs(throttle)) : 0.08;
    }

    /** How loud the thrust layer is. */
    public static double thrust(double throttle) {
        return 0.6 * clamp(Math.abs(throttle));
    }

    /** How high the thrust layer sounds, rising with the throttle and the speed. */
    public static double thrustPitch(double throttle, double speed) {
        return 0.6 + 0.5 * clamp(Math.abs(throttle)) + 0.25 * clamp(speed);
    }

    /** Ticks of steady burn before the engines start to fade for those aboard, and before they are silent. */
    public static final int FADE_FROM = 200, FADE_BY = 300;
    /** Ticks of rest that bring silent engines all the way back. */
    public static final int FADE_REST = 60;

    /** How long the engines have burned without a proper rest, a tick later: up while they burn, down five times as fast while they don't. */
    public static int droned(int ticks, boolean burning) {
        return burning ? Math.min(FADE_BY, ticks + 1) : Math.max(0, ticks - FADE_BY / FADE_REST);
    }

    /** How much of the engines those aboard still hear after a burn that long, 1 to 0, so a long flight doesn't drone on. */
    public static double heard(int droned) {
        return 1 - clamp((droned - FADE_FROM) / (double) (FADE_BY - FADE_FROM));
    }

    /** How loud the wind is, 0 to 1. In the Deep there is none, and from the cockpit the glass rattles near top speed. */
    public static double windSound(double speed, boolean air, boolean inside) {
        if (!air) return 0;
        double w = 0.75 * clamp((speed - 0.2) / 0.8);
        return inside ? Math.min(1, w * 1.25) : w;
    }

    /** How high the hull hums in the Deep: deeper the faster it goes. */
    public static double deepPitch(double speed) {
        return 0.8 - 0.3 * clamp(speed);
    }

    /** How high the spool sounds as a jump charges, 0 to 1. */
    public static double spoolPitch(double spool) {
        return 0.5 + 1.3 * clamp(spool);
    }

    /** What a ship going by sounds like to one who stands still: higher coming, lower going ({@code away} in blocks a second). */
    public static double passing(double away) {
        return Math.max(0.5, Math.min(2, SOUND / (SOUND + Math.max(-SOUND * 0.6, away))));
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}

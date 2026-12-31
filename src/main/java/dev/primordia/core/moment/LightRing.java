package dev.primordia.core.moment;

import dev.primordia.core.civ.rival.Bar;

/**
 * The ring of light that runs out over a town from the place where something was decided there (docs/city-moments.md). Whatever changes
 * with it, a banner's colour above all, changes as the ring passes. A banner's colour says whose the town is, the light's how it was won.
 *
 * @param x      its middle, and the height of the ground there
 * @param far    how far it runs, in blocks
 * @param starts the second of its moment it sets out at
 * @param lasts  how many seconds it runs
 * @param inward it closes in on its middle and takes the light with it, as only the Gloam's does
 */
public record LightRing(double x, double y, double z, double far, double starts, double lasts, boolean inward) {
    public LightRing(double x, double y, double z, double far, double starts, double lasts) { this(x, y, z, far, starts, lasts, false); }

    /** What it is made of. No moment uses the first three for anything but the way a city changed hands. */
    public enum Light {
        FORCE(0xFFC08A, 0xFF5A36), INFLUENCE(0xE4FFB0, 0x6EE85A), TRADE(0xCDEBFF, 0x4AA8FF),
        /** A tribe that becomes a city. */
        GOLD(0xFFF0B0, 0xFFC84A),
        /** A world that comes to life. Never green: that is Influence. */
        LIFE(0xFFFFFF, 0xFFF6D8),
        /** The Gloam's, the only one that runs inward. */
        GLOAM(0xFF3A6E, 0x4A1830);

        /** Its brightest and its body, RGB. */
        public final int hot, mid;

        Light(int hot, int mid) {
            this.hot = hot;
            this.mid = mid;
        }

        public boolean inward() { return this == GLOAM; }

        public static Light of(Bar way) {
            return switch (way) {
                case FORCE -> FORCE;
                case SWAY -> INFLUENCE;
                case TRADE -> TRADE;
            };
        }
    }

    /** The seconds its sound draws in for before it sets out. */
    public static final double LEADS = 0.5;

    /** How long one that far takes when nothing else says so: a village is crossed in 2 seconds, a great city in 4. */
    public static double seconds(double far) { return Math.clamp(far / 22, 2, 4); }

    /** How far out it is. It leaves quickly and slows a little; one that runs inward does the same from its edge. */
    public double radius(double t) {
        double u = Ease.line(starts, starts + lasts, t);
        double gone = far * u * (1.35 - 0.35 * u);
        return inward ? far - gone : gone;
    }

    /** How bright its front is, 0 to 1: it comes up at once and goes out as it arrives. */
    public double strength(double t) { return Ease.soft(starts, starts + 0.2, t) * (1 - Ease.soft(starts + lasts * 0.8, starts + lasts, t)); }

    /** Whether it has gone over a place. */
    public boolean passed(double px, double pz, double t) {
        if (t < starts) return false;
        double away = Math.hypot(px - x, pz - z);
        return t >= starts + lasts || (inward ? away <= far && away >= radius(t) : away <= radius(t));
    }

    public boolean over(double t) { return t >= starts + lasts; }
}

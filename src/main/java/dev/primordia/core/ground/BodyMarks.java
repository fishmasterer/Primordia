package dev.primordia.core.ground;

/**
 * What a body carries on it from where it has been: water, mud, snow and dust. Each client works it out for itself from the
 * ground and weather around the body, so nothing is sent or saved. All run from 0 to 1. Water washes the others off.
 */
public final class BodyMarks {
    /** Seconds from soaked to dry, in the open and in dry heat. */
    static final double DRY = 14, DRY_HOT = 6;
    static final double MUD_ON = 5, MUD_OFF = 90, SNOW_ON = 25, SNOW_OFF = 12, DUST_ON = 20, DUST_OFF = 60, WASH = 1.5;
    /** Rain wets a body only this far; the rest takes a swim. */
    static final double RAINED_ON = 0.65;

    private double wet, mud, snow, dust;

    public double wet() { return wet; }
    public double mud() { return mud; }
    public double snow() { return snow; }
    public double dust() { return dust; }
    public boolean clean() { return wet + mud + snow + dust < 0.02; }

    /** What the body stands in and under now. {@code walks}: it is on its feet and moving. */
    public record Around(boolean water, boolean rain, boolean snowfall, boolean mud, boolean snowCover, boolean sand, boolean hot, boolean walks) {
        public static final Around NOTHING = new Around(false, false, false, false, false, false, false, false);
    }

    public void step(Around a, double seconds) {
        if (a.water) wet = 1;
        else if (a.rain && wet < RAINED_ON) wet = Math.min(RAINED_ON, wet + seconds / 8);
        else if (!a.rain) wet = less(wet, seconds / (a.hot ? DRY_HOT : DRY));
        if (a.water) mud = less(mud, seconds / WASH);
        else if (a.mud) mud = a.walks ? Math.min(1, mud + seconds / MUD_ON) : mud;
        else mud = less(mud, seconds / (a.rain ? MUD_OFF / 3 : MUD_OFF));
        if (a.water) snow = less(snow, seconds / 0.5);
        else if (a.snowfall) snow = Math.min(1, snow + seconds / SNOW_ON);
        else snow = less(snow, seconds / (a.hot ? 3 : a.walks ? SNOW_OFF : SNOW_OFF * 3));
        if (a.water || a.rain) dust = less(dust, seconds / WASH);
        else if (a.sand && a.walks && wet < 0.1) dust = Math.min(1, dust + seconds / DUST_ON);
        else if (!a.sand) dust = less(dust, seconds / DUST_OFF);
    }

    private static double less(double v, double by) { return Math.max(0, v - by); }
}

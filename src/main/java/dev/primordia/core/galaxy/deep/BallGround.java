package dev.primordia.core.galaxy.deep;

import java.util.Arrays;

/**
 * A planet's land and sea as seen from space: how high each spot stands, in steps, and its colour. The same spot is the
 * same however finely the ball is cut, so a planet keeps its coasts as a ship comes nearer. Pure.
 */
public final class BallGround {
    /** One step of height, as a share of the ball's radius. */
    public static final double STEP = 0.0085;
    private static final int SAMPLES = 1500, PITS = 46;

    private final BallLook look;
    private final long seed;
    private final BallMap map;
    /** How near each city, as a cosine, a spot is that may be part of it. */
    private final double[] near;
    /** The height the sea stands at, and the height few spots are above. */
    private final double shore, top;
    /** Where {@link #thick} is above this there is cloud. */
    private final double sky;
    /** Craters: way, width as a cosine and as an angle. */
    private final double[][] pits;

    public BallGround(BallLook look, long seed) {
        this.look = look;
        this.seed = seed;
        map = look.map();
        near = new double[look.cities().size()];
        for (int i = 0; i < near.length; i++) near[i] = Math.cos(look.cities().get(i).size() * 1.6);
        double[] all = new double[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) { // spread evenly over the ball
            double y = 1 - 2 * (i + 0.5) / SAMPLES, r = Math.sqrt(1 - y * y), a = i * 2.399963229728653;
            all[i] = raw(Math.cos(a) * r, y, Math.sin(a) * r);
        }
        Arrays.sort(all);
        shore = map != null ? map.sea() / 255 : look.seaShare() <= 0 ? -1 : all[(int) Math.min(SAMPLES - 1, look.seaShare() * SAMPLES)];
        top = map != null ? map.top() / 255 : all[(int) (SAMPLES * 0.99)];
        if (look.cloud() > 0) {
            for (int i = 0; i < SAMPLES; i++) {
                double y = 1 - 2 * (i + 0.5) / SAMPLES, r = Math.sqrt(1 - y * y), a = i * 2.399963229728653;
                all[i] = thick(Math.cos(a) * r, y, Math.sin(a) * r);
            }
            Arrays.sort(all);
        }
        sky = all[(int) ((1 - Math.min(0.9, look.cloud())) * (SAMPLES - 1))];
        pits = new double[look.craters() && map == null ? PITS : 0][];
        for (int i = 0; i < pits.length; i++) {
            double y = 2 * Grain.unit(seed + 400 + i * 3L) - 1, a = 2 * Math.PI * Grain.unit(seed + 401 + i * 3L), r = Math.sqrt(1 - y * y), k = Grain.unit(seed + 402 + i * 3L);
            pits[i] = new double[]{Math.cos(a) * r, y, Math.sin(a) * r, 0.05 + 0.3 * k * k * k};
        }
    }

    /** How high the land stands: its real height where that is known, else made up. */
    private double raw(double x, double y, double z) {
        if (map != null) {
            double real = map.height(round(x, y, z), down(x, y, z)) / 255, pole = pole(y);
            // A map has no poles, only ends: there its narrowing rows run out into rolling land.
            return pole <= 0 ? real : real + (map.mean() / 255 + 0.5 * (Grain.hills(seed + 13, x * 5 + 11, y * 5 + 11, z * 5 + 11, 4) - 0.5) - real) * pole;
        }
        double wide = Grain.hills(seed, x * 1.7 + 11, y * 1.7 + 11, z * 1.7 + 11, 6);
        return wide + 0.16 * Grain.ridges(seed + 91, x * 2.1 + 7, y * 2.1 + 7, z * 2.1 + 7, 4) * Grain.clamp((wide - 0.42) * 5);
    }

    private static double pole(double y) {
        double k = Grain.clamp((Math.abs(y) - 0.955) / 0.035);
        return k * k * (3 - 2 * k);
    }

    /** How far round the map a spot is, 0 to 1. Its edges are frayed a little, so no straight line of the map's shows. */
    private double round(double x, double y, double z) {
        return Math.atan2(z, x) / (2 * Math.PI) + 0.5 + (Grain.value(seed + 21, x * 45 + 60, y * 45 + 60, z * 45 + 60) - 0.5) * 0.9 / BallMap.WIDE;
    }

    /** How far down it from the north. */
    private double down(double x, double y, double z) {
        return 0.5 - Math.asin(Math.max(-1, Math.min(1, y))) / Math.PI + (Grain.value(seed + 22, x * 45 + 60, y * 45 + 60, z * 45 + 60) - 0.5) * 0.9 / BallMap.TALL;
    }

    /**
     * One spot.
     *
     * @param height in steps
     * @param rise   the same unrounded, 0 at the shore or the lowest land to 1 on the peaks
     * @param shines whether it shines by itself, as lava does
     * @param lamps  the colour of the lit windows there at night, or -1 for none
     */
    public record Spot(int height, double rise, int rgb, boolean shines, int lamps) {
        Spot(int height, double rise, int rgb, boolean shines) {
            this(height, rise, rgb, shines, -1);
        }
    }

    /** The spot, with whatever city stands on it. */
    public Spot at(double[] n) {
        Spot s = bare(n);
        for (int i = 0; i < near.length; i++) {
            CityLight c = look.cities().get(i);
            double cos = n[0] * c.way()[0] + n[1] * c.way()[1] + n[2] * c.way()[2];
            if (cos < near[i] || s.height == 0) continue;
            // Thick in the middle, thinning out to single houses.
            double out = Math.acos(Math.min(1, cos)) / c.size(), odd = Grain.unit((long) Math.floor(n[0] * 90) * 73856093L ^ (long) Math.floor(n[1] * 90) * 19349663L ^ (long) Math.floor(n[2] * 90) * 83492791L);
            if (odd > 1.15 - 0.95 * out) continue;
            return new Spot(s.height + (out < 0.35 ? 1 : 0), s.rise, Grain.mix(s.rgb, odd > 0.4 ? 0xB9B2A8 : 0x8C8078, 0.75), false, Grain.mix(Grain.scale(c.who().rgb, 0.55 + 0.45 * Grain.clamp(1.2 - out)), 0xFFFFFF, out < 0.3 ? 0.35 : 0));
        }
        return s;
    }

    private Spot bare(double[] n) {
        double x = n[0], y = n[1], z = n[2], h = raw(x, y, z);
        double fine = Grain.value(seed + 17, x * 31 + 40, y * 31 + 40, z * 31 + 40);
        double cold = Math.abs(y) + (Grain.hills(seed + 5, x * 4 + 9, y * 4 + 9, z * 4 + 9, 3) - 0.5) * 0.35;
        boolean iced = look.ice() > 0 && cold > 1 - look.ice();
        if (h < shore) {
            if (iced) return new Spot(1, 0, Grain.scale(0xE6F2FA, 0.94 + 0.1 * fine), false);
            double deep = Grain.clamp((shore - h) / 0.16);
            if (look.molten()) // crusted over away from the shore, with cracks
                return new Spot(0, 0, Grain.mix(look.sea(), Grain.ridges(seed + 33, x * 6 + 3, y * 6 + 3, z * 6 + 3, 3) > 0.55 ? 0xFFE08A : 0x9C2C10, 0.2 + 0.5 * fine), true);
            return new Spot(0, 0, deep < 0.1 ? Grain.mix(look.sea(), 0xBFE8E8, 0.34) : deep < 0.32 ? Grain.mix(look.sea(), 0x9ADCE8, 0.12) : Grain.scale(look.sea(), deep < 0.7 ? 0.9 : 0.76), false);
        }
        double foot = Math.max(shore, map != null ? map.low() / 255 : 0.25), rise = Grain.clamp((h - foot) / Math.max(0.05, top - foot));
        int steps = map != null ? 1 + (int) (rise * 5.99) : look.craters() ? 1 + (int) (rise * 2.99) : 1 + (int) (rise * rise * 5.99);
        double patch = Grain.hills(seed + 57, x * 2.6 + 21, y * 2.6 + 21, z * 2.6 + 21, 4), dry = Math.abs(Math.abs(y) - 0.32);
        int kinds = look.grounds().size(), kind = patch < 0.47 ? 0 : patch < 0.58 ? 1 : 2;
        if (kinds > 3 && patch > 0.7 - 0.25 * Grain.clamp(1 - dry * 5) && patch < 0.47) kind = 3;
        int rgb = look.grounds().get(Math.min(kinds - 1, kind));
        if (kinds > 3 && rise > 0.55) rgb = look.grounds().get(3);
        // Its own ground, and higher land lighter, as on any map.
        if (map != null && pole(y) <= fine) rgb = Grain.scale(map.colour(round(x, y, z), down(x, y, z)), 0.62 + 0.55 * rise);
        double tone = 0.93 + 0.14 * fine;
        for (double[] p : pits) {
            double cos = p[0] * x + p[1] * y + p[2] * z;
            if (cos < Math.cos(p[3] * 1.3)) continue;
            double out = Math.acos(Math.min(1, cos)) / p[3];
            if (out < 0.8) {
                steps = p[3] > 0.09 && out < 0.16 ? 1 : 0;
                tone *= 0.76;
            } else if (out < 1.08) {
                steps += 1;
                tone *= 1.16;
            } else tone *= 1.05;
        }
        if (iced || look.ice() > 0 && steps >= 5) return new Spot(steps + 1, rise, Grain.scale(0xF2F8FC, 0.93 + 0.1 * fine), false);
        if (shore >= 0 && !look.molten() && h - shore < 0.012 && !look.craters()) rgb = Grain.mix(rgb, 0xE4D6A0, 0.55); // a beach
        return new Spot(steps, rise, Grain.scale(rgb, tone * (1 + 0.05 * (steps - 2))), false);
    }

    /** Whether there is cloud over a spot. */
    public boolean cloudy(double[] n) {
        return look.cloud() > 0 && thick(n[0], n[1], n[2]) > sky;
    }

    /** How thick the air is with cloud. It gathers in belts either side of the middle and is drawn out along them, as weather is. */
    private double thick(double x, double y, double z) {
        double belt = 0.05 * Math.cos(y * 9 + 2 * Grain.unit(seed + 71)), swirl = Grain.hills(seed + 63, x * 2 + 4, y * 3 + 4, z * 2 + 4, 3) * 1.8;
        return Grain.hills(seed + 77, x * 3.4 + swirl + 30, y * 8.5 + swirl + 30, z * 3.4 + 30, 5) + belt;
    }
}

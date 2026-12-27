package dev.primordia.core.air;

/**
 * The air of the home world: what colour the distance takes on and how thick it is, by the kind of land, the time of day and how low
 * a place lies. Drawn by {@code client/ground/Air}.
 */
public final class HomeAir {
    private HomeAir() {}

    /** Kinds of land, each with its colour by day, at sunrise and at sunset, how strongly it tints, how far one sees (1: as far as ever) and whether mist forms. */
    public enum Land {
        PLAINS(0xC4DCEB, 0xFFD9A0, 0xFFB080, 0.12, 1, true), SAVANNA(0xF0DFA8, 0xFFC46A, 0xFF9A58, 0.24, 0.92, false),
        DESERT(0xF3DDAE, 0xFFD0A0, 0xF08A5A, 0.38, 0.82, false), JUNGLE(0x9CC79A, 0xC8D8A0, 0xD8B888, 0.4, 0.72, true),
        SWAMP(0x8C9A70, 0xB0B088, 0xA88868, 0.45, 0.62, true), FOREST(0xB8D0B0, 0xF2DCA6, 0xE8A87C, 0.2, 0.9, true),
        SNOW(0xDCE8F2, 0xF4C8D8, 0xD0A8D0, 0.35, 0.8, false), MOUNTAIN(0xB4CCE4, 0xF8CFC0, 0xE8A0A0, 0.18, 1, true),
        BADLANDS(0xEFC49A, 0xFFB878, 0xE87850, 0.32, 0.88, false), OCEAN(0xA8CCE0, 0xFFD8B8, 0xFFA890, 0.18, 0.95, true);

        final int day, dawn, dusk;
        final double tint, sight;
        final boolean mist;

        Land(int day, int dawn, int dusk, double tint, double sight, boolean mist) {
            this.day = day;
            this.dawn = dawn;
            this.dusk = dusk;
            this.tint = tint;
            this.sight = sight;
            this.mist = mist;
        }
    }

    /**
     * @param r, g, b the colour the distance leans to, from 0 to 1
     * @param tint    how far it leans, from 0 to 1
     * @param sight   how far one sees, as a share of the view distance
     * @param haze    0: clear up to the end of the view, 1: the haze begins at one's feet
     */
    public record Air(double r, double g, double b, double tint, double sight, double haze) {
        public static final Air CLEAR = new Air(1, 1, 1, 0, 1, 0);

        /** This, moved a share {@code k} of the way to another. */
        public Air toward(Air o, double k) {
            return new Air(r + (o.r - r) * k, g + (o.g - g) * k, b + (o.b - b) * k, tint + (o.tint - tint) * k, sight + (o.sight - sight) * k, haze + (o.haze - haze) * k);
        }
    }

    private static final int MIST = 0xE4E8EA;

    /** 1 at {@code at}, falling to 0 {@code wide} ticks to either side, round the clock. */
    static double near(long time, long at, double wide) {
        double d = Math.abs(Math.floorMod(time - at + 12000, 24000) - 12000);
        double k = Math.max(0, 1 - d / wide);
        return k * k * (3 - 2 * k);
    }

    public static double dawn(long time) { return near(time, 23600, 2200); }

    public static double dusk(long time) { return near(time, 12400, 2000); }

    public static boolean night(long time) {
        long t = Math.floorMod(time, 24000);
        return t > 13200 && t < 22800;
    }

    /**
     * @param time  the time of day in ticks, 0 at sunrise
     * @param above how many blocks a place lies above the sea: mist fills what is low
     * @param rain  from 0 to 1; rain has the game's own grey air
     */
    public static Air of(Land land, long time, double above, double rain) {
        double dawn = dawn(time), dusk = dusk(time), noon = near(time, 6000, 5000);
        double mist = land.mist ? dawn * Math.max(0, Math.min(1, (30 - above) / 18)) : 0, dry = 1 - 0.8 * Math.max(0, Math.min(1, rain));
        double[] c = mix(mix(mix(rgb(land.day), rgb(land.dawn), dawn), rgb(land.dusk), dusk), rgb(MIST), mist * 0.6);
        double tint = land.tint + (0.5 - land.tint) * Math.max(dawn, dusk) * 0.9 + 0.15 * mist;
        if (night(time)) tint *= 0.4 + 0.6 * Math.max(dawn, dusk);
        // Heat lies over dry land at noon.
        double hot = land == Land.DESERT || land == Land.BADLANDS || land == Land.SAVANNA ? noon * 0.12 : 0;
        double sight = Math.max(0.4, land.sight - hot - 0.4 * mist), haze = Math.min(0.85, (1 - land.sight) * 1.3 + hot + 0.6 * mist + 0.2 * Math.max(dawn, dusk));
        return new Air(c[0], c[1], c[2], tint * dry, 1 - (1 - sight) * dry, haze * dry);
    }

    private static double[] rgb(int c) { return new double[]{(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0}; }

    private static double[] mix(double[] a, double[] b, double k) {
        return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }
}

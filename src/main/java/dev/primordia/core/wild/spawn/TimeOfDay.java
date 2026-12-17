package dev.primordia.core.wild.spawn;

import java.util.Locale;

/** The four parts of a Minecraft day, as spawn conditions and rhythms use them. */
public enum TimeOfDay {
    DAWN, DAY, DUSK, NIGHT;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** From a level's day time: dawn 23000 to 1000, day to 12000, dusk to 13500, night to 23000. */
    public static TimeOfDay of(long dayTime) {
        int t = (int) Math.floorMod(dayTime, 24000L);
        if (t >= 23000 || t < 1000) return DAWN;
        if (t < 12000) return DAY;
        if (t < 13500) return DUSK;
        return NIGHT;
    }
}

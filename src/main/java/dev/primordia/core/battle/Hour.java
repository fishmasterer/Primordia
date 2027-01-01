package dev.primordia.core.battle;

import dev.primordia.core.wild.spawn.Niche.Rhythm;

/** The hour a battle is fought at, and who is awake at it. */
public enum Hour {
    DAY, TWILIGHT, NIGHT;

    /** Ticks of a day at which the sun nears the ground, is gone, begins to come back and is up again. */
    private static final int DUSK = 11_500, DARK = 13_500, DAWN = 22_500, LIGHT = 500;

    /** The hour at a time of day, of 24,000 ticks from sunrise. */
    public static Hour at(long time) {
        int t = (int) Math.floorMod(time, 24_000L);
        return t >= DARK && t < DAWN ? NIGHT : t >= DUSK || t >= DAWN || t < LIGHT ? TWILIGHT : DAY;
    }

    /** How far out of its own hours one is: 0 in them, 1 when it should be asleep. Between day and night everyone is half awake. */
    public double off(Rhythm r) {
        return switch (r) {
            case DIURNAL -> this == DAY ? 0 : this == TWILIGHT ? 0.5 : 1;
            case NOCTURNAL -> this == NIGHT ? 0 : this == TWILIGHT ? 0.5 : 1;
            case CREPUSCULAR -> this == TWILIGHT ? 0 : 0.5;
            case RESTLESS -> 0;
        };
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}

package dev.primordia.core.companion;

/**
 * How a shot feels to whoever fires it, after the popular gun mods (TaCZ, MrCrayfish's Gun Mod,
 * Vic's Point Blank): a zoom while you aim, a kick of the view, and a flash. Looks only: none of it changes what
 * a shot does or where it goes.
 *
 * @param zoom how much closer the view comes while aiming
 * @param kick how far the view jumps up, degrees
 * @param settle how long it takes to come back, ticks
 * @param flash how wide the flash at the part is, blocks
 * @param tail the longest streak behind the bolt, blocks
 * @param colour its light
 */
public record ShotFeel(double zoom, double kick, int settle, double flash, double tail, int colour) {
    /** A shot may be held this long once it is ready; then it goes by itself, ticks. */
    public static final int HOLD_TICKS = 60;
    /** The flash shrinks away over this many ticks; it doesn't just vanish. */
    public static final double FLASH_TICKS = 2.5;

    private static final int STUN = 0x4AB8FF;

    public static ShotFeel of(Shot s) {
        return switch (s) {
            case RAIL -> new ShotFeel(2.0, 5.5, 12, 0.9, 5, 0xB8C4D0);
            case SPIT -> new ShotFeel(1.3, 1.0, 5, 0, 0, 0x9BE07A);
            case QUILLS -> new ShotFeel(1.25, 2.4, 7, 0, 0, 0xE8DCC0);
            case ACID -> new ShotFeel(1.2, 1.8, 7, 0, 0, 0xB6E04A);
            case STUN -> new ShotFeel(1.4, 1.5, 7, 0.6, 1.2, STUN);
            case SPARKS -> new ShotFeel(1.15, 3.0, 8, 0.7, 0.8, STUN);
            default -> new ShotFeel(1.5, 0.6, 4, 0.4, 3.5, 0xFF6A4A);
        };
    }

    /** How far up the view still is, degrees: there within a tick, then easing back. */
    public double kickAt(double ticks) {
        if (ticks < 0 || ticks >= settle) return 0;
        if (ticks < 1) return kick * ticks;
        double left = 1 - (ticks - 1) / (settle - 1);
        return kick * left * left;
    }

    /** What is left of the flash, 1 to 0. */
    public static double flashAt(double ticks) { return Math.max(0, 1 - ticks / FLASH_TICKS); }

    /** How long the streak is after flying {@code blocks}: never back past where it started. */
    public double tailAt(double blocks) { return Math.min(tail, Math.max(0.15, blocks)); }
}

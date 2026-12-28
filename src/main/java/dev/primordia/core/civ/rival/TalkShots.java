package dev.primordia.core.civ.rival;

import dev.primordia.core.tribe.CampShots;

/** Where the viewer stands while the player talks to somebody: over the player's shoulder, with whoever speaks at the right. */
public final class TalkShots {
    private TalkShots() {}

    private static final double FOV = 42, TALL = Math.tan(Math.toRadians(FOV / 2));
    /** How far right the speaker and how far left the player is, of half the picture's width. */
    public static final double SPEAKER = 0.36, PLAYER = -0.62;

    /**
     * @param you  where the player's body stands
     * @param size how much of its own size it is drawn at: somebody huge doesn't hide who they talk to, and somebody tiny can still be seen
     */
    public record Talk(CampShots.Shot shot, double[] you, double size) {}

    /**
     * @param feet  where the speaker stands
     * @param dir   the way from there to the viewer
     * @param tall  how tall the speaker is, {@code high} and {@code deep} how tall and how long the player is, all in blocks
     */
    public static Talk of(double[] feet, double[] dir, double tall, double high, double deep, double aspect) {
        double far = Math.max(1.3, tall / (0.62 * 2 * TALL)), eye = Math.max(0.75 * tall, 0.5), side = -SPEAKER * TALL * aspect * far;
        double near = far * 0.64, size = Math.min(Math.clamp(1, 0.2 * far / high, 0.34 * far / high), 1.1 * near / Math.max(deep, 0.1)), top = high * size;
        // Somebody small stands further from the viewer than they need to, so that they aren't under the picture's edge.
        double off = Math.clamp(Math.max(1.9 * top, (eye - 0.6 * top) / (0.8 * TALL)), 0.42 * far, near);
        double[] from = CampShots.spot(feet, dir, far, side), at = CampShots.spot(feet, dir, 0, side);
        from[1] += eye;
        at[1] += tall - 0.6 * TALL * far;
        return new Talk(new CampShots.Shot(from, at, FOV), CampShots.spot(feet, dir, far - off, side + PLAYER * TALL * aspect * off), size);
    }
}

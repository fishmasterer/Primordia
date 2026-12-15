package dev.primordia.core.look;

/**
 * What a creature's face is doing this frame, from the game: where the head looks relative to the body
 * (radians; yaw positive turns toward the creature's right), and a per-creature seed for quirk timers.
 */
public record FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy) {
    public static final FaceInput NONE = new FaceInput(0, 0, 0, false, false);
}

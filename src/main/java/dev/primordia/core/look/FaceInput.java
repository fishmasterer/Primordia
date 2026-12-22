package dev.primordia.core.look;

/**
 * What a creature's face is doing this frame, from the game: where the head looks relative to the body
 * (radians; yaw positive turns toward the creature's right), a per-creature seed for quirk timers, and an
 * expression the eyes hold when nothing else moves them.
 */
public record FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy, Quirks.Eye eyes) {
    public static final FaceInput NONE = new FaceInput(0, 0, 0, false, false);

    /** A face whose eyes show what the body is doing. */
    public FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy) {
        this(lookYaw, lookPitch, seed, downed, happy, null);
    }

    /** The same face with its eyes held in one expression between blinks (a speaker's mood), or null for none. */
    public FaceInput withEyes(Quirks.Eye eyes) {
        return new FaceInput(lookYaw, lookPitch, seed, downed, happy, eyes);
    }
}

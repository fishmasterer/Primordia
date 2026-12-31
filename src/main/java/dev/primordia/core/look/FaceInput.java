package dev.primordia.core.look;

/**
 * What a creature's face is doing this frame, from the game: where the head looks relative to the body
 * (radians; yaw positive turns toward the creature's right), a per-creature seed for quirk timers, and an
 * expression the eyes hold when nothing else moves them. In the dark the pupils are wide.
 *
 * @param watch what it may look at, seen from where its body stands (x to its right, y up, z ahead, in blocks), or null: it only looks
 *              about. Its eyes follow that while it is before the face and close ({@link LivingEye}).
 * @param holding whether it has something in its hand, which stays shut round it ({@link ArmGrip}).
 */
public record FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy, Quirks.Eye eyes, boolean dark, dev.primordia.core.anim.Vec3 watch, boolean holding) {
    public static final FaceInput NONE = new FaceInput(0, 0, 0, false, false);

    /** A face whose eyes show what the body is doing. */
    public FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy) {
        this(lookYaw, lookPitch, seed, downed, happy, null, false, null, false);
    }

    public FaceInput(double lookYaw, double lookPitch, long seed, boolean downed, boolean happy, Quirks.Eye eyes) {
        this(lookYaw, lookPitch, seed, downed, happy, eyes, false, null, false);
    }

    /** The same face in the dark, or in the light. */
    public FaceInput inDark(boolean dark) {
        return new FaceInput(lookYaw, lookPitch, seed, downed, happy, eyes, dark, watch, holding);
    }

    /** The same face with its eyes held in one expression between blinks (a speaker's mood), or null for none. */
    public FaceInput withEyes(Quirks.Eye eyes) {
        return new FaceInput(lookYaw, lookPitch, seed, downed, happy, eyes, dark, watch, holding);
    }

    /** The same face, with something near that its eyes may look at. */
    public FaceInput watching(dev.primordia.core.anim.Vec3 watch) {
        return new FaceInput(lookYaw, lookPitch, seed, downed, happy, eyes, dark, watch, holding);
    }

    /** The same creature with something in its hand, or with nothing. */
    public FaceInput holding(boolean holding) {
        return holding == this.holding ? this : new FaceInput(lookYaw, lookPitch, seed, downed, happy, eyes, dark, watch, holding);
    }
}

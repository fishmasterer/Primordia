package dev.primordia.core.anim;

/**
 * How a foot is held on its step: none of it for one that stands flat.
 *
 * @param pitch how far its toes point down, radians; below 0 they point up
 * @param yaw   how far it is turned from the way the body faces, radians, towards the body's left (+x)
 * @param clear how high the step has lifted it, in blocks: the room its toes have to point down in
 */
public record Tread(double pitch, double yaw, double clear) {
    public static final Tread FLAT = new Tread(0, 0, 0);

    /** The furthest toes point down as a foot leaves the ground, radians: at a walk, and what a run adds. */
    static final double WALK = Math.toRadians(26), RUN = Math.toRadians(16);
    /** The furthest a foot is turned from the way the body faces, radians. */
    static final double MAX_YAW = Math.toRadians(30);
}

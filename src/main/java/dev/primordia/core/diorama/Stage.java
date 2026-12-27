package dev.primordia.core.diorama;

import dev.primordia.core.anim.Vec3;

/** How the editor's stage is set up round a creature: how wide it is, where the horizon falls and where the shadow goes. */
public final class Stage {
    private Stage() {}

    /** How many blocks the slice reaches from its middle, for a creature {@code size} blocks across. */
    public static int radius(double size) {
        return (int) Math.max(5, Math.min(14, Math.round(size * 2.2)));
    }

    /** The horizon, but never so low that the slice, whose far edge is {@code edge} down the picture, hides the skyline standing on it. */
    public static double horizon(double height, double pitch, double edge) {
        return Math.max(-0.4 * height, Math.min(horizon(height, pitch), edge + 0.04 * height));
    }

    /** How far down a picture {@code height} tall the horizon is, for a viewer looking down by {@code pitch} degrees. */
    public static double horizon(double height, double pitch) {
        return height * Math.max(-0.4, Math.min(1.2, 0.30 - (pitch - 18) * 0.007));
    }

    /** How far over the sea floor a body with no legs hangs in the water, and how far it rises and sinks there, in blocks. */
    public static final double AFLOAT = 0.3, DRIFT = 0.04;

    /** How high over the sea floor it is at a moment. */
    public static double afloat(double time) { return AFLOAT + DRIFT * Math.sin(time * 1.1); }

    /** Which way the shadow's light comes from over the ground, for a viewer whose right and near sides are these ground directions. */
    public static Vec3 sun(Vec3 right, Vec3 toward) {
        Vec3 s = StageLight.SUN;
        return right.scale(s.x()).add(Vec3.UP.scale(s.y())).add(toward.scale(s.z())).normalize();
    }
}

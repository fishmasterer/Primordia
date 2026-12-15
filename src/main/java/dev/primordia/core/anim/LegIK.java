package dev.primordia.core.anim;

/** Analytic two-bone inverse kinematics (thigh + shin), the standard trick for planting feet on terrain. */
public final class LegIK {
    private LegIK() {}

    /**
     * Finds the knee position so that hip→knee has length {@code upper} and knee→foot has length
     * {@code lower}. If the target is out of reach, the leg stretches straight towards it (or folds as far
     * as it can when the target is too close).
     *
     * @param pole direction the knee should bend towards (e.g. forward for a bird, sideways for a spider)
     * @return the knee position; the foot ends at {@link #reachedFoot} for the same arguments
     */
    public static Vec3 solveKnee(Vec3 hip, Vec3 target, double upper, double lower, Vec3 pole) {
        Vec3 toTarget = target.sub(hip);
        Vec3 dir = toTarget.normalize();
        if (dir == Vec3.ZERO) dir = new Vec3(0, -1, 0);

        double minReach = Math.abs(upper - lower) + 1e-6;
        double maxReach = upper + lower - 1e-6;
        double d = Math.max(minReach, Math.min(maxReach, toTarget.length()));

        // Law of cosines for the angle at the hip.
        double cosHip = (upper * upper + d * d - lower * lower) / (2 * upper * d);
        cosHip = Math.max(-1, Math.min(1, cosHip));
        double sinHip = Math.sqrt(1 - cosHip * cosHip);

        // Bend direction: the pole with its component along the leg removed.
        Vec3 bend = pole.sub(dir.scale(pole.dot(dir))).normalize();
        if (bend == Vec3.ZERO) bend = anyPerpendicular(dir);

        return hip.add(dir.scale(upper * cosHip)).add(bend.scale(upper * sinHip));
    }

    /** Where the foot actually ends up (the target, clamped to the leg's reach). */
    public static Vec3 reachedFoot(Vec3 hip, Vec3 target, double upper, double lower) {
        Vec3 toTarget = target.sub(hip);
        double minReach = Math.abs(upper - lower) + 1e-6;
        double maxReach = upper + lower - 1e-6;
        double d = Math.max(minReach, Math.min(maxReach, toTarget.length()));
        Vec3 dir = toTarget.normalize();
        if (dir == Vec3.ZERO) dir = new Vec3(0, -1, 0);
        return hip.add(dir.scale(d));
    }

    private static Vec3 anyPerpendicular(Vec3 v) {
        Vec3 axis = Math.abs(v.y()) < 0.9 ? Vec3.UP : new Vec3(1, 0, 0);
        return v.cross(axis).normalize();
    }
}

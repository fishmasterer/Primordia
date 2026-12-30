package dev.thumbwise.core;

/** How far off a look is from a box: the angle, in degrees, to the nearest bit of it. */
public final class Aim {
    private Aim() {}

    /** @param distance to the box itself; @param x the point of it that was nearest to the line */
    public record Off(double angle, double distance, double x, double y, double z) {}

    /** @param eye where from; @param look which way, of length 1; @param box least x, y, z and most x, y, z. Null when it is behind. */
    public static Off off(double[] eye, double[] look, double[] box) {
        double[] p = new double[3];
        // The nearest point of the line to the middle, then the nearest of the box to that, and once more: near enough for a creature's box.
        double along = 0;
        for (int i = 0; i < 3; i++) along += ((box[i] + box[i + 3]) / 2 - eye[i]) * look[i];
        for (int n = 0; n < 4; n++) {
            double next = 0;
            for (int i = 0; i < 3; i++) {
                p[i] = Math.max(box[i], Math.min(box[i + 3], eye[i] + look[i] * Math.max(0, along)));
                next += (p[i] - eye[i]) * look[i];
            }
            along = next;
        }
        double far = 0, dot = 0, near = 0;
        for (int i = 0; i < 3; i++) {
            double d = p[i] - eye[i];
            far += d * d;
            dot += d * look[i];
            double n = Math.max(box[i], Math.min(box[i + 3], eye[i])) - eye[i];
            near += n * n;
        }
        far = Math.sqrt(far);
        if (far < 1e-6) return new Off(0, 0, p[0], p[1], p[2]);
        if (dot <= 0) return null;
        return new Off(Math.toDegrees(Math.acos(Math.min(1, dot / far))), Math.sqrt(near), p[0], p[1], p[2]);
    }

    /** Whether the look goes through the box. */
    public static boolean through(double[] eye, double[] look, double[] box, double reach) {
        double from = 0, to = reach;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(look[i]) < 1e-9) {
                if (eye[i] < box[i] || eye[i] > box[i + 3]) return false;
                continue;
            }
            double a = (box[i] - eye[i]) / look[i], b = (box[i + 3] - eye[i]) / look[i];
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        return from <= to;
    }
}

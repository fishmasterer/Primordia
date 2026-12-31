package dev.primordia.core.look;

import java.util.ArrayList;
import java.util.List;

/** A flat shape in the world as it lies on the screen, cut off where it comes nearer than the eye sees. */
public final class ScreenShape {
    private ScreenShape() {}

    /** Nothing nearer than this is kept, as a share of the way to the near plane: dividing by less would throw corners far off. */
    private static final float LEAST = 1e-4f;

    /**
     * The corners of a shape on the screen.
     *
     * @param corners each as x, y, z and w, as the projection leaves them
     * @return each as x, y and z from -1 to 1 where they are in the picture; empty when none of the shape is before the eye
     */
    public static List<float[]> of(List<float[]> corners) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < corners.size(); i++) {
            float[] a = corners.get(i), b = corners.get((i + 1) % corners.size());
            float da = a[2] + a[3] - LEAST, db = b[2] + b[3] - LEAST;
            if (da >= 0) out.add(flat(a));
            if (da >= 0 != db >= 0) {
                float t = da / (da - db);
                float[] c = new float[4];
                for (int k = 0; k < 4; k++) c[k] = a[k] + (b[k] - a[k]) * t;
                out.add(flat(c));
            }
        }
        return out.size() < 3 ? List.of() : out;
    }

    private static float[] flat(float[] c) {
        return new float[]{c[0] / c[3], c[1] / c[3], Math.max(-1, c[2] / c[3])};
    }
}

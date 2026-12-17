package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * The marks kin training puts on every kin (Fable's gameplay review, step 1): a crest on the head at tier 1 and war
 * paint stripes along the flanks at tier 2. Tier 3's larger build is a size change, not a box. Built from the posed
 * spine the same way {@link BodyMesher} builds the body, so the marks sit on its surface.
 */
public final class TrainingMarks {
    private TrainingMarks() {}

    /** The marks' boxes in rig space for kin trained to {@code kinTier}; empty for untrained kin. */
    public static List<OrientedBox> boxes(int kinTier, CreatureRig rig, CreatureRig.Pose pose) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        if (kinTier < 1 || n < 1) return out;
        // The crest: a ridge standing on the head section, in the accent colour.
        out.add(onSection(spine, rig, n - 1, n, (r, len) -> new double[]{0, 0.9 * r + 0.1 + 0.2 * r, 0, 0.03, 0.1 + 0.2 * r, len * 0.35},
                OrientedBox.Paint.ACCENT));
        if (kinTier >= 2) {
            // War paint: two pale stripes on each flank of every section between the head and the tail.
            int from = n > 2 ? 1 : 0, to = n > 2 ? n - 1 : n;
            for (int i = from; i < to; i++) {
                for (int side = -1; side <= 1; side += 2) {
                    for (int k = -1; k <= 1; k += 2) {
                        final int sd = side, kk = k;
                        out.add(onSection(spine, rig, i, n, (r, len) -> new double[]{sd * (r + 0.01), 0, kk * len * 0.3, 0.015, 0.6 * r, 0.05},
                                OrientedBox.Paint.WHITE));
                    }
                }
            }
        }
        return out;
    }

    /** Offsets and half sizes from a section's radius and half length: {x, y, z, hx, hy, hz} in the section's frame. */
    interface Shape {
        double[] of(double r, double halfLength);
    }

    static OrientedBox onSection(List<Vec3> spine, CreatureRig rig, int i, int n, Shape shape, OrientedBox.Paint paint) {
        double r = rig.radiusAt((i + 0.5) / n);
        Vec3 a = spine.get(i), b = spine.get(i + 1);
        OrientedBox section = OrientedBox.between(a, b, r, r * 0.9, Vec3.UP, paint);
        double[] s = shape.of(r, section.hz());
        Vec3 c = section.center().add(section.ax().scale(s[0])).add(section.ay().scale(s[1])).add(section.az().scale(s[2]));
        return new OrientedBox(c, section.ax(), section.ay(), section.az(), s[3], s[4], s[5], paint);
    }
}

package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * The marks kin training puts on every kin (Fable's gameplay review, step 1): a crest on the head at tier 1 and war
 * paint on the cheeks at tier 2. Tier 3's larger build is a size change, not a mark. The crest is a box built from the
 * posed spine; the paint lies flat on the sides of the head that is drawn, in pixels the size of the skin's own.
 */
public final class TrainingMarks {
    private TrainingMarks() {}

    /** The crest in rig space for kin trained to {@code kinTier}; empty for untrained kin. */
    public static List<OrientedBox> boxes(int kinTier, CreatureRig rig, CreatureRig.Pose pose) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        if (kinTier < 1 || n < 1) return out;
        // The crest: a ridge standing on the head section, in the accent colour.
        out.add(onSection(spine, rig, n - 1, n, (r, len) -> new double[]{0, 0.9 * r + 0.1 + 0.2 * r, 0, 0.03, 0.1 + 0.2 * r, len * 0.35},
                OrientedBox.Paint.ACCENT));
        return out;
    }

    /** Pale paint for a dark body, red earth for a pale one. */
    static final int BONE = 0xF2DFB0, OCHRE = 0xA23A24;
    private static final double PX = 1 / 16.0, LIFT = 0.006;

    /** One band of paint: only {@code face} of its box is drawn (see {@link OrientedBox#FACES}). */
    public record Band(OrientedBox box, int face) {}

    /** The colour of the paint on a body whose main colour is {@code base}, opaque. */
    public static int paint(int base) {
        double light = 0.299 * (base >> 16 & 255) + 0.587 * (base >> 8 & 255) + 0.114 * (base & 255);
        return 0xFF000000 | (light > 135 ? OCHRE : BONE);
    }

    /**
     * War paint for kin trained to {@code kinTier}: two bands across each cheek, the lower one shorter. Few and
     * solid, because the skin under them is busy.
     *
     * @param drawn the boxes the body is drawn with, of which the first {@code bodyBoxes} are the body itself
     */
    public static List<Band> warPaint(int kinTier, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        List<Band> out = new ArrayList<>();
        if (kinTier < 2 || bodyBoxes <= 0 || bodyBoxes > drawn.size() || pose.spine().size() < 2) return out;
        OrientedBox head = head(pose, drawn, bodyBoxes);
        if (head == null) return out;
        int wide = pixels(head.hz()), high = pixels(head.hy()), thick = Math.max(1, high / 7), y = (int) Math.round(high * 0.42);
        int longer = Math.max(2, (int) Math.round(wide * 0.6)), shorter = Math.max(1, (int) Math.round(wide * 0.35)), x = (wide - longer) / 2;
        band(out, head, x, longer, y, thick);
        band(out, head, x, shorter, y + 2 * thick, thick);
        return out;
    }

    private static int pixels(double half) { return Math.max(1, (int) Math.round(2 * half / PX)); }

    /** The head: the largest body box at the front end of the spine, so a coat before what it covers. */
    private static OrientedBox head(CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        OrientedBox best = null;
        for (int i = 0; i < bodyBoxes; i++) {
            OrientedBox b = drawn.get(i);
            if (BodyMesher.spineParam(pose.spine(), b.center()) >= 0.9 && (best == null || b.hx() * b.hy() * b.hz() > best.hx() * best.hy() * best.hz())) best = b;
        }
        return best;
    }

    /** A band on both sides of a box, {@code x} pixels back from its front edge and {@code y} down from its top. */
    private static void band(List<Band> out, OrientedBox b, int x, int w, int y, int h) {
        for (int side = -1; side <= 1; side += 2) {
            Vec3 c = b.center().add(b.ax().scale(side * (b.hx() + LIFT))).add(b.ay().scale(b.hy() - (y + h / 2.0) * PX)).add(b.az().scale(b.hz() - (x + w / 2.0) * PX));
            out.add(new Band(new OrientedBox(c, b.ax(), b.ay(), b.az(), 0, h * PX / 2, w * PX / 2, OrientedBox.Paint.WHITE), side > 0 ? 1 : 0));
        }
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

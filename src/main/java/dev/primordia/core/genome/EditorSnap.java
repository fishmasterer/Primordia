package dev.primordia.core.genome;

import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Snapping for a part being dragged over the body, after {@link EditorGeometry#moveTo} has put it under the
 * mouse. Along the spine a part clicks level with another part it should line up with, into the even gap
 * between parts of its own kind, or onto the middle of the body. Around the body it clicks to the angle of a
 * part of its own kind or to an eighth of a turn. The result names the guide it used so the screen can draw it.
 * Pure, so it is unit tested; the screen skips it while the free-placement key is held.
 */
public final class EditorSnap {
    private EditorSnap() {}

    /** How close along the spine (0..1) a part has to come to a guide to click onto it. */
    public static final double SEG_SNAP = 0.02;
    /** How close around the body, in degrees. */
    public static final double ANGLE_SNAP_DEG = 6;

    /** What a part snapped to. The order is the priority when two guides are equally near. */
    public enum Kind {
        /** Level with part {@code other} along the spine. */
        LEVEL,
        /** The even gap between (or past) parts of the same kind. */
        EVEN,
        /** The middle of the body. */
        MIDDLE,
        /** The same angle around the body as part {@code other}. */
        SAME_ANGLE,
        /** An eighth of a turn around the body. */
        ANGLE_STEP
    }

    /** @param other index of the part the guide comes from, or -1 */
    public record Guide(Kind kind, double value, int other) {}

    /** The placement after snapping, with the guide used along the spine and around it (null for none). */
    public record Result(PartPlacement placement, Guide along, Guide around) {
        public boolean snapped() { return along != null || around != null; }
    }

    /**
     * @param g     the draft; part {@code index} in it is the one being dragged and is ignored as a guide
     * @param moved where the drag has put that part
     */
    public static Result snap(Genome g, int index, PartPlacement moved, PartSlot slot, PartLookup parts) {
        if (slot.is(PartSlot.MOUTH)) return new Result(moved, null, null);
        // Eyes ride the face at a fixed place along the spine; only their height (the angle) snaps.
        Guide along = slot.is(PartSlot.EYES) ? null : nearest(alongGuides(g, index, slot, parts), moved.seg(), SEG_SNAP, false);
        // Legs always hang from the sides and centre-line parts stay on the centre line.
        boolean centred = !moved.mirror() && (moved.angleDeg() == 0 || moved.angleDeg() == 180);
        Guide around = slot.is(PartSlot.LEG) || centred ? null
                : nearest(aroundGuides(g, index, slot, parts, moved), moved.angleDeg(), ANGLE_SNAP_DEG, true);
        if (along == null && around == null) return new Result(moved, null, null);
        PartPlacement p = new PartPlacement(moved.partId(), along == null ? moved.seg() : along.value(),
                around == null ? moved.angleDeg() : around.value(), moved.offset(), moved.scale(), moved.mirror(), moved.shape());
        return new Result(p, along, around);
    }

    private static List<Guide> alongGuides(Genome g, int index, PartSlot slot, PartLookup parts) {
        List<Guide> out = new ArrayList<>();
        TreeSet<Double> sameKind = new TreeSet<>();
        for (int i = 0; i < g.parts().size(); i++) {
            if (i == index) continue;
            PartPlacement o = g.parts().get(i);
            PartSlot os = parts.get(o.partId()).map(d -> d.slot()).orElse(null);
            if (os == null || os.is(PartSlot.MOUTH)) continue;
            boolean same = os.is(slot);
            if (same) sameKind.add(o.seg());
            // Limbs line up with each other (wings over the shoulders, arms over the front legs); everything
            // else only with its own kind, or a busy body would catch the part everywhere.
            if (same || limb(slot) && limb(os)) out.add(new Guide(Kind.LEVEL, o.seg(), i));
        }
        List<Double> s = new ArrayList<>(sameKind);
        for (int i = 0; i + 1 < s.size(); i++) out.add(new Guide(Kind.EVEN, (s.get(i) + s.get(i + 1)) / 2, -1));
        if (s.size() >= 2) {
            // One more step past either end, at the spacing the row already has.
            double before = 2 * s.get(0) - s.get(1), after = 2 * s.get(s.size() - 1) - s.get(s.size() - 2);
            if (before >= 0) out.add(new Guide(Kind.EVEN, before, -1));
            if (after <= 1) out.add(new Guide(Kind.EVEN, after, -1));
        }
        out.add(new Guide(Kind.MIDDLE, 0.5, -1));
        return out;
    }

    private static List<Guide> aroundGuides(Genome g, int index, PartSlot slot, PartLookup parts, PartPlacement moved) {
        List<Guide> out = new ArrayList<>();
        // A mirrored part is kept on the right, so its guides are too; a single part can sit on either side.
        boolean rightOnly = moved.mirror();
        for (int i = 0; i < g.parts().size(); i++) {
            if (i == index) continue;
            PartPlacement o = g.parts().get(i);
            PartSlot os = parts.get(o.partId()).map(d -> d.slot()).orElse(null);
            if (os == null || !os.is(slot)) continue;
            double a = o.angleDeg();
            if (a == 0 || a == 180) continue;
            double right = a > 180 ? 360 - a : a;
            out.add(new Guide(Kind.SAME_ANGLE, right, i));
            if (!rightOnly) out.add(new Guide(Kind.SAME_ANGLE, 360 - right, i));
        }
        for (int a = 45; a < 360; a += 45) {
            if (a == 180 || rightOnly && a > 180) continue;
            out.add(new Guide(Kind.ANGLE_STEP, a, -1));
        }
        return out;
    }

    private static boolean limb(PartSlot s) {
        return s.is(PartSlot.LEG) || s.is(PartSlot.ARM) || s.is(PartSlot.WING);
    }

    /** The nearest guide within {@code tolerance}; equally near ones go to the earlier {@link Kind}. */
    private static Guide nearest(List<Guide> guides, double value, double tolerance, boolean degrees) {
        Guide best = null;
        double bestDist = tolerance;
        for (Guide c : guides) {
            double d = Math.abs(c.value() - value);
            if (degrees) d = Math.min(d, 360 - d);
            if (d > tolerance) continue;
            if (best == null || d < bestDist - 1e-9 || Math.abs(d - bestDist) <= 1e-9 && c.kind().ordinal() < best.kind().ordinal()) {
                best = c;
                bestDist = d;
            }
        }
        return best;
    }
}

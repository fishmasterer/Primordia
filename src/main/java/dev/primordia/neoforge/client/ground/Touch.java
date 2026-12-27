package dev.primordia.neoforge.client.ground;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.ground.BodyMarks;
import dev.primordia.core.ground.FootStamp;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/** What this client keeps of how one body meets the ground: its shadow, its feet and what it carries on it. Never saved or sent. */
final class Touch {
    /** The body's design, to know when its feet change. */
    private Genome genome;
    /** Each foot's kind and its length in blocks at scale 1, in the rig's order. */
    FootStamp.Kind[] kinds = {};
    double[] lengths = {};
    /** Which feet stood on the ground when last drawn, and whether that is known yet. */
    boolean[] planted = {};
    boolean known;

    /** How open the sky is over it, eased from 0 to 1, and what it goes toward. */
    double open = -1, wantOpen;
    final BodyMarks marks = new BodyMarks();
    /** The colour of the dust it walked in last. */
    int dust = 0xD8BE8A;
    /** The tick it was last drawn, and the last it was seen in the world. */
    long drawn = -100, seen;

    /** The shadow last made: rectangles (x0, z0, x1, z1, y, darkness), where the body was, and when. */
    float[] rects = new float[6 * 64];
    int count;
    double atX, atY, atZ;
    double made = -100;
    /** How strongly it is drawn now, less far away. */
    float fade;

    /** Its glow's colour, worked out for {@link #glowOf}. */
    Object glowOf;
    int glow;

    /** For a body that walks unseen: where it last left a print, and with which foot. */
    double printX = Double.NaN, printZ;
    boolean left;

    /** Looks up the feet of a new design. Their size is measured from the boxes round each foot. */
    void feet(Genome g, PartLookup parts, CreatureRig.Pose pose, List<OrientedBox> boxes) {
        if (g == genome) return;
        genome = g;
        known = false;
        List<FootStamp.Kind> found = kinds(g, parts);
        int n = pose.legs().size();
        kinds = new FootStamp.Kind[n];
        lengths = new double[n];
        planted = new boolean[n];
        for (int i = 0; i < n; i++) {
            kinds[i] = i < found.size() ? found.get(i) : FootStamp.Kind.PAW;
            lengths[i] = boxes == null ? pose.legs().get(i).leg().reach() * 0.3 : length(pose.legs().get(i), boxes);
        }
    }

    /** The feet of a body that hasn't been drawn yet, about as long as such a body's are. They are measured once it is. */
    void guessFeet(Genome g, PartLookup parts, double wide) {
        kinds = kinds(g, parts).toArray(FootStamp.Kind[]::new);
        lengths = new double[kinds.length];
        java.util.Arrays.fill(lengths, wide * 0.3);
        planted = new boolean[kinds.length];
    }

    private static List<FootStamp.Kind> kinds(Genome g, PartLookup parts) {
        List<FootStamp.Kind> out = new ArrayList<>();
        for (PartPlacement p : g.parts()) { // the order GaitPlanner numbers the legs in
            var def = parts.get(p.partId()).orElse(null);
            if (def == null || !def.slot().is(PartSlot.LEG)) continue;
            out.add(FootStamp.Kind.of(p.partId()));
            if (p.mirror()) out.add(FootStamp.Kind.of(p.partId()));
        }
        return out;
    }

    /** From the back to the front of what stands on the ground round a foot. */
    static double length(CreatureRig.LegPose leg, List<OrientedBox> boxes) {
        Vec3 f = leg.foot();
        double near = Math.max(0.12, leg.leg().reach() * 0.45), back = 0, front = 0;
        for (OrientedBox b : boxes) {
            Vec3 c = b.center();
            if (Math.abs(c.x() - f.x()) > near || Math.abs(c.z() - f.z()) > near || c.y() > f.y() + near * 0.5) continue;
            double half = Math.abs(b.ax().z()) * b.hx() + Math.abs(b.ay().z()) * b.hy() + Math.abs(b.az().z()) * b.hz();
            back = Math.min(back, c.z() - half - f.z());
            front = Math.max(front, c.z() + half - f.z());
        }
        double reach = leg.leg().reach();
        return front - back < 0.06 ? reach * 0.3 : Math.min(front - back, Math.max(0.2, reach * 0.8));
    }

    void rect(double x0, double z0, double x1, double z1, double y, double dark) {
        int i = count++ * 6;
        if (i + 6 > rects.length) rects = java.util.Arrays.copyOf(rects, rects.length * 2);
        rects[i] = (float) x0;
        rects[i + 1] = (float) z0;
        rects[i + 2] = (float) x1;
        rects[i + 3] = (float) z1;
        rects[i + 4] = (float) y;
        rects[i + 5] = (float) dark;
    }
}

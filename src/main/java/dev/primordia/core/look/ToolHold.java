package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a body has its tool, clear of its own head whatever shape that is (docs/kin-look.md). A hand leans the shaft to the side that is
 * free. Jaws have it crosswise before the snout, as a dog has a stick, and stand it up only to work with it. A chief without hands has the
 * staff upright at its shoulder. Found once for a body at rest; what follows from the pose is added when it is drawn. No game classes.
 */
public final class ToolHold {
    /** Where the grip of a tool is, and its three axes, in the rig's space. */
    public record Held(Vec3 at, Vec3[] lie) {}

    private enum How { HAND, JAWS, SHOULDER }

    /** How thick a tool's shaft and its head are to each side, and how long the head is, in sixteenths. */
    private static final double SHAFT = 1.1, HEAD = 4, HEAD_LONG = 8;
    private static final double STEP = 0.04, FURTHEST = 1.4;
    /** What it costs to touch something: much for a head, less for what sticks out of it or is worn. */
    private static final double SOLID = 1, LOOSE = 0.35, TOUCH = 12;

    private final How how;
    /** How far the grip is from where the hand or the jaw is, or from the spine for a staff at the shoulder. */
    private final Vec3 off;
    /** The way the shaft goes: to the side, up and ahead. */
    private final Vec3 shaft;
    private final double seg;
    /** How much of the tool is in the body all the same, 0 to 1. */
    private final double inside;

    private ToolHold(How how, Vec3 off, Vec3 shaft, double seg, double inside) {
        this.how = how;
        this.off = off;
        this.shaft = shaft;
        this.seg = seg;
        this.inside = inside;
    }

    public double inside() { return inside; }

    /** A box of the body, and what it costs to touch it. */
    private record Solid(OrientedBox box, Vec3[] measures, double reach, double cost) {}

    private record Body(List<Solid> all, double lo, double hi, double px) {
        /** How much of a tool is in the body, 0 to 1. {@code from} is how near its grip nothing counts, as that is in the hand. */
        double inside(Vec3 grip, Vec3 up, double from) {
            double in = 0;
            int n = 0;
            for (double y = lo; y <= hi; y += 1) {
                n++;
                if (Math.abs(y) < from) continue;
                Vec3 p = grip.add(up.scale(y * px));
                double thick = (y > hi - HEAD_LONG ? HEAD : SHAFT) * px, worst = 0;
                for (Solid s : all) if (s.cost > worst && touches(s, p, thick)) worst = s.cost;
                in += worst;
            }
            return in / n;
        }
    }

    private static boolean touches(Solid s, Vec3 p, double by) {
        double x = p.x() - s.box.center().x(), y = p.y() - s.box.center().y(), z = p.z() - s.box.center().z(), far = s.reach + by;
        if (x * x + y * y + z * z > far * far) return false;
        Vec3 d = new Vec3(x, y, z);
        return Math.abs(d.dot(s.measures[0])) < s.box.hx() + by && Math.abs(d.dot(s.measures[1])) < s.box.hy() + by && Math.abs(d.dot(s.measures[2])) < s.box.hz() + by;
    }

    /** How a body has this tool. {@code look} may be null, for one without art. */
    public static ToolHold of(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, String tool) {
        CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
        CreatureRig.Pose pose = rig.pose(still, CreatureRig.FLAT);
        BodyMesher.Built built = BodyMesher.built(g, parts, rig, pose, still, 0, look, FaceInput.NONE);
        BodyMesher.Hold hold = BodyMesher.holdPoint(g, parts, rig, pose, still, 0);
        if (built.mesh() != null) hold = Grasp.of(g, parts, rig, pose, still, 0, look, built.mesh()).hold(hold);
        List<Solid> all = new ArrayList<>();
        for (int i = 0; i < built.boxes().size(); i++) {
            int owner = i < built.owners().size() ? built.owners().get(i) : -1;
            PartPlacement p = owner < 0 || owner >= g.parts().size() ? null : g.parts().get(owner);
            PartSlot slot = p == null ? null : parts.get(p.partId()).map(d -> d.slot()).orElse(null);
            if (slot != null && slot.is(PartSlot.ARM)) continue; // the hand itself
            OrientedBox b = built.boxes().get(i);
            boolean loose = p != null && !slot.is(PartSlot.MOUTH) && !slot.is(PartSlot.EYES) && !slot.is(PartSlot.LEG);
            all.add(new Solid(b, b.measures(), Math.sqrt(b.hx() * b.hx() + b.hy() * b.hy() + b.hz() * b.hz()), loose ? LOOSE : SOLID));
        }
        double[] ends = ends(tool);
        Body body = new Body(all, ends[0], ends[1], KinWear.toolSize(g.maxRadius()) / 16);
        if (!hold.inMouth()) return hand(body, hold);
        return tool.equals("tribe_chief_staff") ? shoulder(body, pose, g, rig) : jaws(body, hold, g.maxRadius());
    }

    /** Its lower and its upper end from the grip, in sixteenths. */
    private static double[] ends(String tool) {
        boolean small = tool.equals("tribe_mallet") || tool.equals("tribe_axe") || tool.equals("tribe_club") || tool.equals("giant_club") || tool.equals("giant_axe") || !KinWear.SCULPTED.contains(tool);
        return new double[]{(small ? -2 : -8) - KinWear.GRIP.y(), (small ? 18 : 25) - KinWear.GRIP.y()};
    }

    /** About the room a tool takes up: its shaft and its head. */
    static List<OrientedBox> boxes(Held held, String tool, double size) {
        double[] ends = ends(tool);
        return List.of(box(held, ends[0], ends[1] - HEAD_LONG, SHAFT, size / 16), box(held, ends[1] - HEAD_LONG, ends[1], HEAD, size / 16));
    }

    private static OrientedBox box(Held held, double from, double to, double thick, double px) {
        return new OrientedBox(held.at.add(held.lie[1].scale((from + to) / 2 * px)), held.lie[0], held.lie[1], held.lie[2], thick * px, (to - from) / 2 * px, thick * px, OrientedBox.Paint.BASE);
    }

    private static ToolHold hand(Body body, BodyMesher.Hold hold) {
        ToolHold best = null;
        double least = Double.POSITIVE_INFINITY;
        for (double side : new double[]{0.3, -0.3, 0.6, -0.6, 1, -1, 1.6, -1.6, 2.6, -2.6}) for (double ahead : new double[]{0.4, 0.9, 0, 1.6, -0.4}) {
            Vec3 shaft = new Vec3(side, 0.85, ahead);
            double in = body.inside(hold.at(), axes(hold.forward(), shaft)[1], 3), cost = TOUCH * in + 0.06 * Math.abs(Math.abs(side) - 0.3) + 0.06 * Math.abs(ahead - 0.4);
            if (cost >= least) continue;
            least = cost;
            best = new ToolHold(How.HAND, Vec3.ZERO, shaft, 0, in);
        }
        return best;
    }

    /** Before the mouth, as near as the snout lets it. */
    private static ToolHold jaws(Body body, BodyMesher.Hold hold, double thick) {
        ToolHold best = null;
        double least = Double.POSITIVE_INFINITY;
        for (double up : new double[]{0.25, 0.5, 0}) for (double down : new double[]{0, 0.15, -0.15, 0.3, 0.45}) for (double far = -0.4; far < FURTHEST; far += STEP) {
            Vec3 shaft = new Vec3(1, up, 0.15), off = new Vec3(0, -down * thick, far);
            double cost = 0.5 * (far + 0.4) + 0.1 * Math.abs(up - 0.25) + 1.5 * thick * Math.abs(down);
            if (cost >= least) break;
            double in = body.inside(place(hold, off), axes(hold.forward(), shaft)[1], 0);
            cost += TOUCH * in;
            if (cost >= least) continue;
            least = cost;
            best = new ToolHold(How.JAWS, off, shaft, 0, in);
        }
        return best;
    }

    /** Upright beside the body, on the side and at the place where it is nearest to it. */
    private static ToolHold shoulder(Body body, CreatureRig.Pose pose, Genome g, CreatureRig rig) {
        ToolHold best = null;
        double least = Double.POSITIVE_INFINITY;
        for (double seg : new double[]{0.68, 0.6, 0.52, 0.76, 0.44}) for (double lean : new double[]{0.06, 0.2, 0.35, 0.5}) {
            Vec3 on = new BodyMesher.Spine(pose.spine()).pointAt(seg), shaft = new Vec3(-lean, 1, 0.08);
            double up = Math.max(0, 0.05 - body.lo * body.px - on.y());
            for (double out = 0.6 * rig.radiusAt(seg); out < 3 * g.maxRadius() + FURTHEST; out += STEP) {
                Vec3 off = new Vec3(-out, up, 0);
                double cost = 0.5 * out + 0.4 * lean + 0.8 * Math.abs(seg - 0.68);
                if (cost >= least) break;
                double in = body.inside(on.add(off), shaft.normalize(), 0);
                cost += TOUCH * in;
                if (cost >= least) continue;
                least = cost;
                best = new ToolHold(How.SHOULDER, off, shaft, seg, in);
            }
        }
        return best;
    }

    /** Where the tool is now. {@code motion} may be null, for a body at rest. */
    public Held now(BodyMesher.Hold hold, CreatureRig.Pose pose, CreatureRig.Motion motion) {
        if (how == How.SHOULDER) return new Held(new BodyMesher.Spine(pose.spine()).pointAt(seg).add(off), KinWear.stood(shaft.normalize(), new Vec3(0, 0, 1)));
        double tipped = motion == null ? 0 : motion.life().fight(FightPose.Ch.TOOL), aim = motion == null || hold.inMouth() ? 0 : motion.life().fight(FightPose.Ch.AIM);
        Vec3 along = hold.forward(), to = shaft;
        if (aim > 0) {
            Vec3 mixed = along.normalize().scale(1 - aim).add(new Vec3(0, 0, aim));
            along = mixed.length() < 1e-3 ? new Vec3(0, 0, 1) : mixed;
        }
        if (how == How.JAWS) { // to work it is stood up, or tipping it over would only roll it
            double work = Math.min(1, 3 * Math.abs(tipped));
            to = shaft.normalize().scale(1 - work).add(KinWear.LEANS.normalize().scale(work));
        }
        Vec3[] lie = axes(along, to);
        if (tipped != 0) {
            Vec3 flat = new Vec3(along.x(), 0, along.z()), right = flat.length() < 1e-3 ? new Vec3(1, 0, 0) : Vec3.UP.cross(flat).normalize();
            for (int i = 0; i < 3; i++) lie[i] = BodyMesher.rotate(lie[i], right, tipped);
        }
        return new Held(place(hold, off), lie);
    }

    private static Vec3 place(BodyMesher.Hold hold, Vec3 off) {
        Vec3[] f = KinWear.frame(hold.forward());
        return hold.at().add(f[0].scale(off.x())).add(f[1].scale(off.y())).add(f[2].scale(off.z()));
    }

    private static Vec3[] axes(Vec3 along, Vec3 shaft) {
        Vec3[] f = KinWear.frame(along);
        return KinWear.stood(f[0].scale(shaft.x()).add(f[1].scale(shaft.y())).add(f[2].scale(shaft.z())).normalize(), f[2]);
    }
}

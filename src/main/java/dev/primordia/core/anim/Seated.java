package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * A body sitting on a seat, for whoever rides in a vehicle. Any body sits the same way: on its rump, its back raised and its head
 * level, its hind legs over the front of the seat with the knees bent. The rest of its legs stand on the seat before it where they
 * reach, and else are held up to its chest. A body with no legs rears up from its coil.
 *
 * <p>The pose stands in the creature's own space as {@link CreatureRig}'s do, but its origin is the middle of the seat: y 0 is what
 * it sits on. Pure.
 */
public final class Seated {
    private Seated() {}

    /** How steeply a back is raised at the least, radians. A body that stands more upright than that stays so. */
    static final double RAISED = Math.toRadians(64), COILED = Math.toRadians(40);
    /** How far a tail lifts off the seat, radians. */
    private static final double TAIL = Math.toRadians(28);
    /** Of its radius, how far the drawn body reaches under its spine. */
    private static final double UNDER = 0.9;
    /** Legs this near the hindmost along the spine hang over the edge with them. */
    private static final double HIND = 0.12;
    /** The least a body is shrunk to fit, whatever its seat. */
    static final double LEAST = 0.35;
    /** How far before the middle of its seat a body may reach, in blocks: into the back of the one ahead no further than this. */
    private static final double AHEAD = 1.05;

    /**
     * A seat, in blocks.
     *
     * @param edge  how far the front edge is from its middle
     * @param floor how far under it the floor is
     * @param room  how high whoever sits on it may be: a cabin has a roof
     * @param wide  how wide they may be, beside the next one
     */
    public record Seat(double edge, double floor, double room, double wide) {}

    /** A body as it sits, and how big it is drawn, as a share of its size: less than 1 where the seat has no room for it all. */
    public record Sitting(CreatureRig.Pose pose, double size) {}

    /** What moves in a seated body: its breath and its face. It walks, flies and swims no more than the seat does. */
    public static CreatureRig.Motion still(CreatureRig.Motion m) {
        return new CreatureRig.Motion(0, m.timeSeconds(), 0, 0).withLife(m.life());
    }

    /** @param scale how many blocks one of the body's own is, before it is made to fit */
    public static Sitting sit(CreatureRig rig, CreatureRig.Motion motion, Seat seat, double scale) {
        CreatureRig.Pose stands = rig.pose(new CreatureRig.Motion(0, motion.timeSeconds(), 0, 0), CreatureRig.FLAT);
        List<Vec3> spine = raised(rig, stands);
        double top = 0, wide = 0, far = 0.1, reach = rig.plan().legs().stream().mapToDouble(l -> l.leg().reach()).max().orElse(0);
        for (int i = 0; i < spine.size(); i++) {
            double r = rig.radiusAt(i / (double) (spine.size() - 1));
            top = Math.max(top, spine.get(i).y() + 1.2 * r);
            wide = Math.max(wide, 1.8 * r + 0.7 * reach); // its legs stand out on both sides, the more the longer they are
            far = Math.max(far, spine.get(i).z() + r);
        }
        double size = Math.max(LEAST, Math.min(1, Math.min(AHEAD / (far * scale), Math.min(seat.room() / (top * scale), seat.wide() / (wide * scale)))));
        double k = 1 / (scale * size); // from blocks to the body's own
        // A slim one sits back in the seat, against what is behind it.
        double back = Math.max(0, seat.edge() * k - rig.radiusAt(rump(rig, spine.size() - 1) / (double) (spine.size() - 1)));
        spine = spine.stream().map(p -> p.add(new Vec3(0, 0, -back))).toList();
        return new Sitting(new CreatureRig.Pose(spine, legs(rig, stands, spine, seat.edge() * k, seat.floor() * k), spine.get(rump(rig, spine.size() - 1)).y()), size);
    }

    /**
     * How far over the seat a body as it is drawn begins, in its own space: some are slimmer behind than their spine says, and a coat
     * hangs down beside them. What is drawn goes down by this. Only what goes across its middle counts, so a fringe doesn't hold it up.
     *
     * @param body how many of the boxes, from the first, are the torso's, or less than 1 where that isn't known
     */
    public static double over(List<OrientedBox> boxes, int body, double edge) {
        double low = Double.MAX_VALUE;
        for (int i = 0; i < Math.min(body, boxes.size()); i++) {
            OrientedBox b = boxes.get(i);
            double left = 0, right = 0, under = Double.MAX_VALUE;
            for (int c = 0; c < 8; c++) {
                Vec3 at = b.corner(c);
                left = Math.min(left, at.x());
                right = Math.max(right, at.x());
                if (Math.abs(at.z()) < edge) under = Math.min(under, at.y());
            }
            if (left < -1e-3 && right > 1e-3) low = Math.min(low, under);
        }
        return low == Double.MAX_VALUE ? 0 : Math.max(-0.15, Math.min(0.4, low));
    }

    /** Where along the spine it sits: at its hindmost legs, or a third of the way along with none. */
    private static int rump(CreatureRig rig, int links) {
        double at = hind(rig);
        return (int) Math.max(1, Math.min(links / 2, Math.round((at < 0 ? 0.3 : at) * links)));
    }

    /** Where the hindmost legs join the spine, or -1 with none. */
    private static double hind(CreatureRig rig) {
        return rig.plan().legs().stream().mapToDouble(l -> l.leg().seg()).min().orElse(-1);
    }

    private static double pitch(Vec3 a, Vec3 b) {
        return Math.atan2(b.y() - a.y(), b.z() - a.z());
    }

    /** The spine with the back raised about the rump, bent back level toward the head, and the tail off the seat. */
    private static List<Vec3> raised(CreatureRig rig, CreatureRig.Pose stands) {
        List<Vec3> was = stands.spine();
        int n = was.size() - 1, rump = rump(rig, n);
        double back = pitch(was.get(rump), was.get(Math.max(rump + 1, (int) Math.round(0.75 * n))));
        double up = Math.max(0, (rig.plan().legs().isEmpty() ? COILED : RAISED) - back);
        Vec3[] at = new Vec3[n + 1];
        at[rump] = new Vec3(was.get(rump).x(), 0, 0);
        for (int i = rump; i < n; i++) {
            double s = (i + 0.5) / n;
            at[i + 1] = at[i].add(turned(was.get(i + 1).sub(was.get(i)), up * Math.max(0, Math.min(1, (0.95 - s) / 0.3))));
        }
        for (int i = rump; i > 0; i--) {
            // However the tail hung, it goes back and a little up.
            Vec3 link = was.get(i).sub(was.get(i - 1));
            at[i - 1] = at[i].sub(turned(link, -TAIL - Math.atan2(link.y(), link.z())));
        }
        double low = Double.MAX_VALUE;
        for (int i = 0; i <= n; i++) low = Math.min(low, at[i].y() - UNDER * rig.radiusAt(i / (double) n));
        List<Vec3> out = new ArrayList<>();
        for (Vec3 p : at) out.add(p.add(new Vec3(0, -low, 0)));
        return out;
    }

    /** Turned nose up by this much. */
    private static Vec3 turned(Vec3 v, double by) {
        double c = Math.cos(by), s = Math.sin(by);
        return new Vec3(v.x(), v.y() * c + v.z() * s, v.z() * c - v.y() * s);
    }

    private static List<CreatureRig.LegPose> legs(CreatureRig rig, CreatureRig.Pose stands, List<Vec3> spine, double edge, double floor) {
        BodyMesher.Spine line = new BodyMesher.Spine(spine);
        double hind = hind(rig);
        List<CreatureRig.LegPose> out = new ArrayList<>();
        for (CreatureRig.LegPose was : stands.legs()) {
            GaitPlanner.Leg leg = was.leg();
            double r = rig.radiusAt(leg.seg()), reach = leg.reach(), bone = CreatureRig.BONE_FRACTION * reach;
            Vec3 on = line.pointAt(leg.seg()), along = line.tangentAt(leg.seg());
            double lie = Math.atan2(along.y(), along.z());
            // Out of the side of the belly, which a raised back turns to the front.
            Vec3 hip = on.add(new Vec3(leg.side() * r * 0.8, -r * CreatureRig.HIP_DROP * Math.cos(lie), r * CreatureRig.HIP_DROP * Math.sin(lie)));
            double thick = Math.min(0.09, 0.15 * reach);
            Vec3 foot, pole = new Vec3(0.25 * leg.side(), 1, 0.6);
            boolean stood = false;
            if (leg.seg() <= hind + HIND) {
                hip = new Vec3(hip.x(), Math.max(hip.y(), thick), hip.z());
                double x = hip.x() + leg.side() * 0.08 * reach;
                if (hip.z() + bone > edge) foot = new Vec3(x, Math.max(hip.y() - 0.9 * bone, -floor), hip.z() + 1.05 * bone);
                else foot = new Vec3(x, thick, hip.z() + 1.85 * bone); // too short to reach the edge: straight out before it
            } else {
                double before = Math.max(hip.z() + 0.1 * reach, 0.15 * edge);
                stood = hip.y() < 1.95 * bone && hip.y() > 0.6 * bone && before < edge;
                foot = stood ? new Vec3(hip.x() + leg.side() * 0.05 * reach, 0, before)
                        : new Vec3(hip.x() - leg.side() * 0.1 * reach, Math.max(hip.y() - 0.75 * bone, thick), hip.z() + 0.75 * bone);
                pole = stood ? CreatureRig.poleFor(leg) : new Vec3(0.5 * leg.side(), -0.6, 0.2);
            }
            out.add(new CreatureRig.LegPose(leg, on, hip, LegIK.solveKnee(hip, foot, bone, bone, pole), LegIK.reachedFoot(hip, foot, bone, bone), stood));
        }
        return out;
    }
}

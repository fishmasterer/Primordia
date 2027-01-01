package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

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
    public static final double LEAST = 0.35;
    /** How far before the middle of a plain seat a body may reach, in blocks: into the back of the one ahead no further than this. */
    public static final double AHEAD = 1.05;

    /**
     * A seat, in blocks.
     *
     * @param edge  how far the front edge is from its middle
     * @param floor how far under it the floor is
     * @param room  how high whoever sits on it may be: a cabin has a roof
     * @param wide  how wide they may be, beside the next one
     * @param ahead how far before its middle they may reach
     */
    public record Seat(double edge, double floor, double room, double wide, double ahead) {
        /** A seat one cell big. */
        public Seat(double edge, double floor, double room, double wide) {
            this(edge, floor, room, wide, AHEAD);
        }
    }

    /**
     * What a body does on its seat.
     *
     * @param holds whether it is the one that steers, with its hands on the controls
     * @param turn  how hard it turns, -1 (left) to 1 (right): all aboard lean into it, and the controls go round
     * @param brace how far it ducks from a blow, 0 to 1
     * @param cheer how high its front limbs are thrown up, 0 to 1
     */
    public record Ride(boolean holds, double turn, double brace, double cheer) {
        public static final Ride REST = new Ride(false, 0, 0, 0);
    }

    /**
     * The bar a body steers with, in its own space: whoever drives, it stands where their limbs reach it.
     *
     * @param at   its middle
     * @param half how far its ends are from there
     * @param foot where its post stands on the floor
     * @param turn how far it is turned to the right, radians
     */
    public record Helm(Vec3 at, double half, Vec3 foot, double turn) {
        /** Where one end is: 1 the right one, -1 the left. */
        public Vec3 end(int side) {
            return at.add(new Vec3(side * half * Math.cos(turn), 0, -side * half * Math.sin(turn)));
        }
    }

    /** How far the bar goes round and a body leans at the hardest turn, radians. */
    private static final double ROUND = Math.toRadians(40), LEANS = Math.toRadians(14);
    /** How far a raised back goes down to brace itself, radians. */
    private static final double DUCKS = Math.toRadians(26);

    /**
     * A body as it sits, and how big it is drawn, as a share of its size: less than 1 where the seat has no room for it all.
     *
     * @param helm what it steers with, or null for one that doesn't
     */
    public record Sitting(CreatureRig.Pose pose, double size, Helm helm) {}

    /** What moves in a seated body: its breath and its face. It walks, flies and swims no more than the seat does. */
    public static CreatureRig.Motion still(CreatureRig.Motion m) {
        return new CreatureRig.Motion(0, m.timeSeconds(), 0, 0).withLife(m.life());
    }

    /** The same for one with arms, which reach for the controls, go round with them and are thrown up in a cheer. */
    public static CreatureRig.Motion still(CreatureRig.Motion m, Ride ride) {
        CreatureRig.Motion still = still(m);
        if (!ride.holds() && ride.cheer() == 0) return still;
        double up = ride.cheer(), on = ride.holds() ? 1 - up : 0;
        return still.withLife(m.life().fighting(FightPose.of(FightPose.Ch.ARMS, 1.15 * on + 2.1 * up, FightPose.Ch.ELBOW, -0.8 * on - 0.9 * up,
                FightPose.Ch.SWAY, 0.4 * on * ride.turn(), FightPose.Ch.WIDE, 0.25 * up), m.life().kit()));
    }

    /** Whether a body has arms to steer with; one without does it with its front legs. */
    public static boolean armed(Genome g, PartLookup parts) {
        return g.parts().stream().anyMatch(p -> parts.get(p.partId()).map(d -> d.slot().is(PartSlot.ARM)).orElse(false));
    }

    /** @param scale how many blocks one of the body's own is, before it is made to fit */
    public static Sitting sit(CreatureRig rig, CreatureRig.Motion motion, Seat seat, double scale) {
        return sit(rig, motion, seat, scale, Ride.REST, null, null);
    }

    /**
     * How big a body sits on a seat, as a share of its size: 1 where the seat holds all of it, never under {@link #LEAST}. It is the
     * size {@link #sit} draws it at, so who looks hunched is who is cramped ({@code core.craft.CraftRules}).
     */
    public static double share(CreatureRig rig, Seat seat, double scale) {
        return share(rig, raised(rig, rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT), 0), seat, scale);
    }

    private static double share(CreatureRig rig, List<Vec3> spine, Seat seat, double scale) {
        double top = 0, wide = 0, far = 0.1, reach = rig.plan().legs().stream().mapToDouble(l -> l.leg().reach()).max().orElse(0);
        for (int i = 0; i < spine.size(); i++) {
            double r = rig.radiusAt(i / (double) (spine.size() - 1));
            top = Math.max(top, spine.get(i).y() + 1.2 * r);
            wide = Math.max(wide, 1.8 * r + 0.7 * reach); // its legs stand out on both sides, the more the longer they are
            far = Math.max(far, spine.get(i).z() + r);
        }
        return Math.max(LEAST, Math.min(1, Math.min(seat.ahead() / (far * scale), Math.min(seat.room() / (top * scale), seat.wide() / (wide * scale)))));
    }

    /** As above, doing what {@code ride} says. The body's parts are asked only where it steers. */
    public static Sitting sit(CreatureRig rig, CreatureRig.Motion motion, Seat seat, double scale, Ride ride, Genome g, PartLookup parts) {
        CreatureRig.Pose stands = rig.pose(new CreatureRig.Motion(0, motion.timeSeconds(), 0, 0), CreatureRig.FLAT);
        List<Vec3> spine = raised(rig, stands, 0); // it is as big as it is at rest, whatever it does
        double size = share(rig, spine, seat, scale);
        double k = 1 / (scale * size); // from blocks to the body's own
        // A slim one sits back in the seat, against what is behind it.
        double back = Math.max(0, seat.edge() * k - rig.radiusAt(rump(rig, spine.size() - 1) / (double) (spine.size() - 1)));
        List<Vec3> rest = spine.stream().map(p -> p.add(new Vec3(0, 0, -back))).toList();
        if (ride.brace() > 0) spine = raised(rig, stands, DUCKS * ride.brace());
        double base = spine.get(rump(rig, spine.size() - 1)).y(), lean = Math.tan(LEANS * ride.turn());
        spine = spine.stream().map(p -> p.add(new Vec3(lean * Math.max(0, p.y() - base), 0, -back))).toList();
        double edge = seat.edge() * k, floor = seat.floor() * k;
        List<CreatureRig.LegPose> legs = legs(rig, stands, spine, edge, floor, ride.cheer());
        Helm helm = null;
        if (ride.holds()) {
            boolean armed = armed(g, parts);
            List<CreatureRig.LegPose> at = legs(rig, stands, rest, edge, floor, 0); // the bar stays where it is, however the body leans
            helm = helm(rig, rest, at, edge, floor, seat.ahead() * k, ride.turn(), armed ? BodyMesher.holdPoint(g, parts, rig, new CreatureRig.Pose(rest, at, base),
                    still(motion, new Ride(true, 0, 0, 0)), 0).at() : null);
            if (!armed) legs = held(rig, legs, helm, ride.cheer());
        }
        return new Sitting(new CreatureRig.Pose(spine, legs, base), size, helm);
    }

    /** Which legs would hold the controls: the front pair, where they aren't the ones it sits on. */
    private static boolean front(CreatureRig rig, GaitPlanner.Leg leg) {
        double first = rig.plan().legs().stream().mapToDouble(l -> l.leg().seg()).max().orElse(0);
        return leg.seg() > hind(rig) + HIND && leg.seg() > first - 0.02;
    }

    private static Helm helm(CreatureRig rig, List<Vec3> spine, List<CreatureRig.LegPose> legs, double edge, double floor, double far, double turn, Vec3 hand) {
        Vec3 at = null;
        double half = 0;
        if (hand != null) {
            at = new Vec3(0, hand.y(), hand.z());
            half = Math.abs(hand.x());
        } else for (CreatureRig.LegPose l : legs) {
            if (!front(rig, l.leg())) continue;
            double bone = CreatureRig.BONE_FRACTION * l.leg().reach();
            at = new Vec3(0, Math.max(l.hip().y() - 0.35 * bone, 0.5 * bone), l.hip().z() + 1.35 * bone);
            half = Math.abs(l.hip().x());
        }
        double chest = spine.get((int) Math.round(0.7 * (spine.size() - 1))).y();
        if (at == null) at = new Vec3(0, 0.75 * chest, spine.stream().mapToDouble(Vec3::z).max().orElse(0) + rig.radiusAt(0.7) + 0.1 * edge); // it leans on it with its chest
        half = Math.max(half, 0.35 * edge);
        at = new Vec3(0, at.y(), Math.min(at.z(), far));
        return new Helm(at, half * 1.25, new Vec3(0, -floor, Math.max(at.z(), edge) + 0.25 * edge), ROUND * turn);
    }

    /** The legs with the front ones on the controls, or on the way up from there. */
    private static List<CreatureRig.LegPose> held(CreatureRig rig, List<CreatureRig.LegPose> legs, Helm helm, double cheer) {
        return legs.stream().map(l -> !front(rig, l.leg()) ? l
                : reaching(l, helm.end(l.leg().side() < 0 ? -1 : 1).scale(1 - cheer).add(l.foot().scale(cheer)))).toList();
    }

    private static CreatureRig.LegPose reaching(CreatureRig.LegPose l, Vec3 to) {
        double bone = CreatureRig.BONE_FRACTION * l.leg().reach();
        return new CreatureRig.LegPose(l.leg(), l.shoulder(), l.hip(), LegIK.solveKnee(l.hip(), to, bone, bone, new Vec3(0.5 * l.leg().side(), -0.6, 0.2)),
                LegIK.reachedFoot(l.hip(), to, bone, bone), false);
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
    private static List<Vec3> raised(CreatureRig rig, CreatureRig.Pose stands, double duck) {
        List<Vec3> was = stands.spine();
        int n = was.size() - 1, rump = rump(rig, n);
        double back = pitch(was.get(rump), was.get(Math.max(rump + 1, (int) Math.round(0.75 * n))));
        double up = Math.max(0, (rig.plan().legs().isEmpty() ? COILED : RAISED) - back) - duck;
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

    private static List<CreatureRig.LegPose> legs(CreatureRig rig, CreatureRig.Pose stands, List<Vec3> spine, double edge, double floor, double cheer) {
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
            if (cheer > 0 && front(rig, leg)) {
                foot = foot.scale(1 - cheer).add(hip.add(new Vec3(0.5 * leg.side() * bone, 1.6 * bone, 0.7 * bone)).scale(cheer));
                pole = new Vec3(0.5 * leg.side(), -0.6, 0.2);
                stood = false;
            }
            out.add(new CreatureRig.LegPose(leg, on, hip, LegIK.solveKnee(hip, foot, bone, bone, pole), LegIK.reachedFoot(hip, foot, bone, bone), stood));
        }
        return out;
    }
}

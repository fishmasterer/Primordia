package dev.primordia.core.look;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What worn armour hangs on in one pose of a body ({@link Barding}): which of its boxes are its head, chest, hips and limbs, and a
 * frame that moves with each. The frames come in the same order in every pose, so a plate keeps to the one it was cut for.
 *
 * @param frames the head's, the chest's and the hips', then four for each limb: haunch, thigh, shin and foot. Null where there is none.
 */
public record WearPoints(int[] head, int[] chest, int[] hips, List<Limb> limbs, List<CreatureLook.Frame> frames) {
    public static final int HEAD = 0, CHEST = 1, HIPS = 2, LIMBS = 3, HAUNCH = 0, THIGH = 1, SHIN = 2, FOOT = 3;

    /** A leg's boxes: each {from, to} of the mesh's. {@code side} is 1 for the right, {@code seg} how far along the spine it grows. */
    public record Limb(int side, double seg, int[][] bones) {}

    static Limb limb(PartArt art, int from, int to, CreatureRig.LegPose leg) {
        int thigh = count(art, "ik_upper"), shin = count(art, "ik_lower"), foot = art == null ? 0 : art.geo().bones().stream().filter(FootMotion::onFoot).mapToInt(b -> b.cubes().size()).sum();
        int[][] bones = thigh == 0 || shin == 0 || foot == 0 || thigh + shin + foot > to - from
                ? to - from == 4 ? new int[][]{{from, from}, {from + 1, from + 2}, {from + 2, from + 3}, {from + 3, to}} : new int[][]{{from, from}, {from, from}, {from, from}, {from, from}} // BodyMesher.plainLeg
                : new int[][]{{from + thigh + shin, to - foot}, {from, from + thigh}, {from + thigh, from + thigh + shin}, {to - foot, to}};
        return new Limb(leg.leg().side() < 0 ? -1 : 1, leg.leg().seg(), bones);
    }

    private static int count(PartArt art, String bone) {
        return art == null ? 0 : art.geo().bone(bone).map(b -> b.cubes().size()).orElse(0);
    }

    static WearPoints of(List<OrientedBox> boxes, CreatureLook.Frame head, int headFrom, int headTo, int[] chest, int[] hips, List<Limb> limbs) {
        List<CreatureLook.Frame> frames = new ArrayList<>(LIMBS + 4 * limbs.size());
        frames.add(head);
        frames.add(frame(boxes, chest));
        frames.add(frame(boxes, hips));
        for (Limb l : limbs) for (int[] bone : l.bones()) frames.add(frame(boxes, bone));
        return new WearPoints(new int[]{headFrom, headTo}, chest, hips, limbs, Collections.unmodifiableList(frames));
    }

    /** The frame of the biggest of some boxes: it is the same one in every pose. */
    private static CreatureLook.Frame frame(List<OrientedBox> boxes, int[] range) {
        OrientedBox b = biggest(boxes.subList(range[0], range[1]));
        return b == null ? null : new CreatureLook.Frame(b.center(), b.ax(), b.ay(), b.az());
    }

    static OrientedBox biggest(List<OrientedBox> boxes) {
        OrientedBox best = null;
        double most = 0;
        for (OrientedBox b : boxes) {
            double size = volume(b);
            if (size > most * 1.02) { // of two alike always the first
                most = size;
                best = b;
            }
        }
        return best;
    }

    static double volume(OrientedBox b) { return b.hx() * b.hy() * b.hz(); }

    /** A point of a frame's own in the pose, in blocks along its axes. */
    static Vec3 at(CreatureLook.Frame f, Vec3 p) { return f.o().add(turn(f, p)); }

    static Vec3 turn(CreatureLook.Frame f, Vec3 d) { return f.x().scale(d.x()).add(f.y().scale(d.y())).add(f.z().scale(d.z())); }

    static Vec3 local(CreatureLook.Frame f, Vec3 d) { return new Vec3(d.dot(f.x()), d.dot(f.y()), d.dot(f.z())); }
}

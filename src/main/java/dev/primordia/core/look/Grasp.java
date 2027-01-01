package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.List;

/**
 * Where a body has its hands, its jaws and its flank in the pose it is drawn in, so that what it holds is in them and not near them
 * (docs/holding.md). Read off the drawn mesh: a sculpted body has its shoulders and its muzzle elsewhere than its rig. Where in a hand
 * the grip is comes from the arm's own model. No game classes.
 *
 * @param right its first arm's right hand, or null
 * @param left  that arm's other hand, or null
 * @param jaws  between its jaws, or before its head for a body without a mouth
 * @param flank against its left side, for what neither hand nor jaw is free for
 */
public record Grasp(Spot right, Spot left, Spot jaws, Spot flank) {
    /**
     * One place to hold something.
     *
     * @param at    the middle of the grip: in the fist, or between the lips
     * @param along the way the forearm or the muzzle points
     * @param palm  out of the palm; down from the jaws; off the flank
     * @param out   across it, to the side it is on; to the right of the jaws; ahead along a flank
     * @param room  how far the fingers or lips go on past {@code at}
     * @param haft  the way a handle in it goes, out past the thumb, if there is one: as long as the hand is closed round it, 0 to 1
     * @param floats what it has hangs in the air, {@code room} away from {@code at} the way {@code palm} goes: before its palm, or before its fingers at work
     * @param tips  {@code at} is where the two tips of a pincer meet
     */
    public record Spot(Vec3 at, Vec3 along, Vec3 palm, Vec3 out, double room, Vec3 haft, boolean floats, boolean tips) {
        Spot(Vec3 at, Vec3 along, Vec3 palm, Vec3 out, double room, Vec3 haft) { this(at, along, palm, out, room, haft, false, false); }

        /** Where the grip of a thing is, for what knows nothing of floating. */
        public Vec3 grip() { return floats ? at.add(palm.scale(room + 2 * PX)) : at; }
    }

    /** Whether what this arm holds floats before its open hand: its model says so by a bone {@code float}, on the palm. */
    static boolean floats(PartArt art) { return art != null && art.geo().bone("float").isPresent(); }

    private static final double PX = CreatureLook.PX;

    /** Whether this arm ends in two jaws, one over the other. */
    static boolean pincer(GeoModel geo) {
        GeoModel.Bone over = geo.bone("grip_0_0").orElse(null), under = geo.bone("grip_1_0").orElse(null);
        return over != null && under != null && over.pivot().z() - under.pivot().z() > 2;
    }

    /** How far a pincer has something between its tips now, and not in its fist: 0 to 1. */
    static double pinch(PartArt art, CreatureRig.Motion motion, int side) {
        return art == null || motion == null || !pincer(art.geo()) ? 0 : Math.max(0, Math.min(1, motion.life().fight(side == 0 ? FightPose.Ch.PINCH : FightPose.Ch.PINCH_LEFT)));
    }

    /** The hand that holds what is in the main hand, or null for a body that takes it in its jaws. */
    public Spot hand() { return right; }

    /** Its hand as {@link ToolHold} asks for it, or {@code plain} for a body without. */
    public BodyMesher.Hold hold(BodyMesher.Hold plain) {
        return right == null || plain.inMouth() ? plain : new BodyMesher.Hold(right.grip(), right.along, false);
    }

    /** The same on a body whose neck turns its head aside: a tool in its mouth goes with the head. */
    public BodyMesher.Hold hold(BodyMesher.Hold plain, CreatureRig rig) {
        return plain.inMouth() && rig.neck() != null ? new BodyMesher.Hold(jaws.at.add(jaws.along.scale(jaws.room)), jaws.along, true) : hold(plain);
    }

    /** Where {@link ToolHold} has a tool in this pose, for pictures and checks of a body that isn't being drawn. */
    public static BodyMesher.Hold hold(Genome g, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, double attack, CreatureLook look) {
        BodyMesher.Hold plain = BodyMesher.holdPoint(g, parts, rig, pose, motion, attack);
        return look == null || plain.inMouth() ? plain : of(g, parts, rig, pose, motion, attack, look, look.mesh(parts, rig, pose, motion, attack, FaceInput.NONE)).hold(plain);
    }

    /** What a drawn body can hold things with; {@code mesh} is of this same pose. */
    public static Grasp of(Genome g, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, double attack, CreatureLook look, CreatureLook.Mesh mesh) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        Spot right = null, left = null;
        List<PartPlacement> on = g.parts();
        for (int i = 0; i < on.size(); i++) {
            PartPlacement p = on.get(i);
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || !def.slot().is(PartSlot.ARM) || right != null) continue;
            List<CreatureLook.Mount> at = mesh.mounts().get(i);
            for (int k = 0; k < p.instances(); k++) {
                Spot s = hand(spine, rig, p, def, k, motion, attack, look, known(look, p.partId(), id -> look.art(id) == null ? new double[]{2, 1, 2} : fist(look.art(id).geo())), at == null || k >= at.size() ? null : at.get(k));
                boolean first = k == 0 != (p.mirror() && p.angleDeg() > 180); // the right one, as in Minecraft
                if (first) right = s;
                else left = s;
            }
        }
        double[] m = known(look, "lips", k -> lips(look, mesh));
        CreatureLook.Frame h = mesh.head();
        Spot jaws = new Spot(h.o().add(h.x().scale(m[0])).add(h.y().scale(m[1])).add(h.z().scale(m[2])), h.z(), h.y().scale(-1), h.x(), m[3], Vec3.ZERO);
        double seg = 0.6;
        Vec3 fwd = spine.tangentAt(seg).flatDir(), side = new Vec3(-fwd.z(), 0, fwd.x());
        Vec3 across = side.x() > 0 ? side.scale(-1) : side;
        Vec3 from = spine.pointAt(seg);
        return new Grasp(right, left, jaws, new Spot(from.add(across.scale(known(look, "flank", k -> flank(mesh, from, across, rig.radiusAt(seg)))[0])), Vec3.UP, across, fwd, 0, Vec3.ZERO));
    }

    private static Spot hand(BodyMesher.Spine spine, CreatureRig rig, PartPlacement p, PartDefinition def, int side, CreatureRig.Motion motion, double attack, CreatureLook look, double[] fist, CreatureLook.Mount mount) {
        double seg = rig.armSeg(p.seg()), angle = side == 0 ? p.angleDeg() : 360 - p.angleDeg();
        Vec3 fwd = spine.tangentAt(seg), radial = BodyMesher.radialDir(fwd, angle);
        boolean sculpted = mount != null && mount.hold() == CreatureLook.Hold.SOCKET;
        Vec3 shoulder = sculpted ? mount.drawn() : spine.pointAt(seg).add(radial.scale(rig.radiusAt(seg) - 1.5 * PX)).add(p.offset());
        if (mount != null && !sculpted) shoulder = mount.drawn().sub(radial.scale(1.5 * PX)).add(p.offset());
        BodyMesher.ArmJoints j = BodyMesher.armJoints(shoulder, fwd, radial, def.reach() * p.reachScale(), motion, attack, side, p.shape().bend());
        boolean floats = floats(look.art(p.partId()));
        ArmStance.Held held = ArmStance.carried(look.stanceOf(p.partId()), j, radial, p.shape().bend(), motion, attack, side, floats);
        j = held.joints();
        Vec3 along = held.handDir(), palm = BodyMesher.rotate(along, held.handLateral(), -Math.PI / 2);
        Vec3 out = palm.cross(along).normalize();
        if (out.dot(radial) < 0) out = out.scale(-1);
        if (floats) {
            GeoModel geo = look.art(p.partId()).geo();
            Vec3 on = geo.bone("float").orElseThrow().pivot(), from = geo.bone("hand").orElseThrow().pivot();
            double bob = motion == null ? 0 : 0.6 * Math.sin(2 * Math.PI * motion.timeSeconds() / 3 + side * 2);
            double own = motion == null ? 0 : Math.max(0, Math.min(1, motion.life().fight(FightPose.Ch.OWN))); // at work it goes before the fingers, and neither into the ground nor overhead
            Vec3 before = new Vec3(along.x(), Math.max(0.15, Math.min(0.4, along.y())), along.z()).normalize(), way = palm.scale(1 - own).add(before.scale(own)).normalize();
            Vec3 rest = along.scale(from.y() - on.y()).add(palm.scale(from.z() - on.z())), ahead = before.scale(FINGERS);
            return new Spot(j.wrist().add(rest.scale(1 - own).add(ahead.scale(own)).scale(PX)), along, way, out, (1.6 + bob) * PX, Vec3.ZERO, true, false);
        }
        double haft = motion == null ? 0 : motion.life().fight(side == 0 ? FightPose.Ch.HAFT : FightPose.Ch.HAFT_LEFT), pinch = pinch(look.art(p.partId()), motion, side), at = fist[0], off = fist[1], slide = 0;
        Vec3 thumb = Vec3.ZERO;
        haft *= 1 - pinch;
        if (pinch > 0) {
            double[] tips = known(look, "tips " + p.partId(), k -> Fist.tips(look.art(p.partId())));
            at += (tips[0] - at) * pinch;
            off += (tips[1] - off) * pinch;
        }
        if (haft != 0) {
            PartArt art = look.art(p.partId());
            Fist round = art == null ? new Fist(at, 0, java.util.Map.of()) : fist(look, art);
            palm = thumbUp(palm, along, radial, haft);
            thumb = thumbUp(out.scale(-1), along, radial, haft).scale(Math.abs(haft));
            if (art != null && haft > 0) slide = Math.max(0, broad(art.geo()) - PALM);
            at += (round.along() - at) * Math.abs(haft);
            off += (round.palm() - off) * Math.abs(haft);
        }
        return new Spot(j.wrist().add(along.scale(at * PX)).add(palm.scale(off * PX)).add(thumb.scale(slide * PX)), along, palm, out, fist[2] * PX, thumb, false, pinch > 0.5);
    }

    /** How far past the wrist a thing floats that an open hand works with, in the model's pixels. */
    private static final double FINGERS = 6;

    /** How broad an ordinary palm is, in the model's pixels. Across a broader one a handle is held nearer the thumb, or the hand would hide the tool. */
    private static final double PALM = 4;

    private static double broad(GeoModel geo) {
        return geo.bone("hand").stream().flatMap(b -> b.cubes().stream()).mapToDouble(c -> c.size().x()).max().orElse(0);
    }

    /**
     * How the main arm brings something small to the mouth of a body that holds itself like {@code body}: {@link FightPose.Ch#ARM}, {@code OUT},
     * {@code BEND} and {@code IN}, and how far the head comes down to meet it. Found once for each look; null for a body without arms.
     */
    public static double[] toMouth(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, FightPose body) {
        double[] found = known(look, "to the mouth", k -> {
            double[] best = null;
            double least = 1e9;
            for (double head = 0; head < 0.7; head += 0.15) {
                double[] v = {0.4, 0, 0.8, 0.4};
                FightPose at = body.with(FightPose.Ch.OWN, 1).with(FightPose.Ch.GRIP, 1).with(FightPose.Ch.HAFT, 1).with(FightPose.Ch.PINCH, 1).plus(FightPose.Ch.HEAD, head);
                CreatureRig.Motion m = as(at);
                CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look.lift());
                CreatureLook.Mesh mesh = look.mesh(parts, rig, pose, m, 0, FaceInput.NONE);
                Grasp grasp = of(g, parts, rig, pose, m, 0, look, mesh);
                if (grasp.right == null) return new double[0];
                BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
                int i = 0;
                while (!parts.get(g.parts().get(i).partId()).map(d -> d.slot().is(PartSlot.ARM)).orElse(false)) i++;
                PartPlacement p = g.parts().get(i);
                PartDefinition def = parts.get(p.partId()).orElseThrow();
                int side = p.mirror() && p.angleDeg() > 180 ? 1 : 0;
                List<CreatureLook.Mount> on = mesh.mounts().get(i);
                CreatureLook.Mount mount = on == null || side >= on.size() ? null : on.get(side);
                double[] fist = look.art(p.partId()) == null ? new double[]{2, 1, 2} : fist(look.art(p.partId()).geo());
                double radius = g.maxRadius(), thick = ItemHold.size(ItemHold.Kind.SMALL, radius);
                Vec3 to = grasp.jaws.at.add(grasp.jaws.along.scale(grasp.jaws.room + 0.05 * thick)).add(grasp.jaws.palm.scale(0.1 * thick));
                java.util.function.ToDoubleFunction<double[]> off = x -> {
                    CreatureRig.Motion now = as(at.with(FightPose.Ch.ARM, x[0]).with(FightPose.Ch.OUT, x[1]).with(FightPose.Ch.BEND, x[2]).with(FightPose.Ch.IN, x[3]));
                    Vec3 food = ItemHold.of(ItemHold.Kind.SMALL, hand(spine, rig, p, def, side, now, 0, look, fist, mount), ItemHold.Where.HAND, radius, 0, 0).point(8, 8, 8);
                    return food.sub(to).length() + 0.004 * (x[1] * x[1] + x[3] * x[3]);
                };
                double was = off.applyAsDouble(v);
                double[][] ends = {{-0.8, 2.9}, {-0.6, 0.6}, {-1.2, 1.5}, {-0.3, 1.5}};
                for (double step = 0.4; step > 0.01; step *= 0.6) for (int round = 0; round < 4; round++) for (int c = 0; c < 4; c++) for (int way = -1; way <= 1; way += 2) {
                    double[] x = v.clone();
                    x[c] = Math.max(ends[c][0], Math.min(ends[c][1], x[c] + way * step));
                    double d = off.applyAsDouble(x);
                    if (d < was) {
                        was = d;
                        v = x;
                    }
                }
                if (was + 0.02 * head < least) {
                    least = was + 0.02 * head;
                    best = new double[]{v[0], v[1], v[2], v[3], head};
                }
            }
            return best;
        });
        return found.length == 0 ? null : found;
    }

    private static CreatureRig.Motion as(FightPose p) {
        CreatureRig.Motion m = new CreatureRig.Motion(0, 0, 0, 0);
        return m.withLife(m.life().fighting(p, null));
    }

    /**
     * Where the fist of an arm's model is, in its pixels: how far past the wrist, how far out of the palm, and how far the fingers go on from
     * there. The fingers (bones {@code grip_*}) begin there; an arm with none holds with the whole of its hand.
     */
    static double[] fist(GeoModel geo) {
        GeoModel.Bone hand = geo.bone("hand").orElse(null);
        if (hand == null) return new double[]{2, 1, 2};
        double wrist = hand.pivot().y(), knuckles = 0, end = wrist, front = 0;
        int n = 0;
        for (GeoModel.Bone b : geo.bones()) {
            if (!geo.under(b, "hand")) continue;
            for (GeoModel.Cube c : b.cubes()) end = Math.min(end, c.origin().y());
            if (b.name().matches("grip_[0-8]_0")) {
                knuckles += b.pivot().y();
                n++;
            }
        }
        double tip = Math.max(1, Math.min(7, wrist - end));
        GeoModel.Bone ball = geo.bone("grip_8_0").orElse(null), coil = geo.bone("grip_0_5").isPresent() ? geo.bone("grip_0_3").orElse(null) : null;
        if (ball != null) return new double[]{wrist - ball.pivot().y(), 0, 3}; // between two prongs, where their charge is
        if (coil != null) return new double[]{wrist - coil.pivot().y(), 2, 2}; // in the coil of a tentacle
        GeoModel.Bone over = geo.bone("grip_0_0").orElse(null), under = geo.bone("grip_1_0").orElse(null);
        if (pincer(geo)) // between the two jaws
            return new double[]{wrist - over.pivot().y() + 3, -(over.pivot().z() + under.pivot().z()) / 2, tip};
        double at = n > 0 ? wrist - knuckles / n : 0.6 * (wrist - end);
        at = Math.max(1, Math.min(at, 7)); // a sickle's edge begins at the wrist: it is held there, not out along the blade
        for (GeoModel.Cube c : hand.cubes()) if (c.origin().y() - 0.5 <= wrist - at + 1) front = Math.min(front, c.origin().z());
        return new double[]{at, Math.min(3.5, -front) + 0.4, n == 1 ? 2 : Math.max(1, Math.min(7, wrist - at - end))};
    }

    /** A direction of a hand turned with it about the forearm, from palm down to palm inward, as a hand takes a handle. */
    static Vec3 thumbUp(Vec3 v, Vec3 along, Vec3 radial, double haft) {
        return BodyMesher.rotate(v, along, (radial.x() < 0 ? 1 : -1) * Math.toRadians(85) * Math.max(0, haft));
    }

    /** How the hand of this arm closes round a handle. */
    static Fist fist(CreatureLook look, PartArt art) {
        return FISTS.computeIfAbsent(look, l -> new java.util.concurrent.ConcurrentHashMap<>()).computeIfAbsent(art.partId(), id -> Fist.of(art));
    }

    private static final java.util.Map<CreatureLook, java.util.Map<String, Fist>> FISTS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * What is found once for each look, in the first pose it is drawn in: the fist of each arm by its id, the lips and the flank. By the look
     * itself and not by its models, whose hash is that of every cube.
     */
    private static final java.util.Map<CreatureLook, java.util.Map<String, double[]>> KNOWN = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static double[] known(CreatureLook look, String what, java.util.function.Function<String, double[]> find) {
        var of = KNOWN.computeIfAbsent(look, l -> new java.util.concurrent.ConcurrentHashMap<>());
        double[] is = of.get(what);
        if (is != null) return is;
        is = find.apply(what); // not inside the map's own computeIfAbsent: finding the one may ask for another
        double[] was = of.putIfAbsent(what, is);
        return was == null ? is : was;
    }

    /** Where the lips are on the head: to the side, up, ahead, and how much muzzle there is behind them. */
    private static double[] lips(CreatureLook look, CreatureLook.Mesh mesh) {
        CreatureLook.Frame h = mesh.head();
        int mouth = -1;
        for (var e : mesh.mounts().entrySet()) if (e.getValue().size() == 1 && e.getValue().getFirst().hold() == CreatureLook.Hold.SOCKET && mesh.owners().contains(e.getKey()) && mouthish(look, e.getKey())) mouth = e.getKey();
        double line = -0.3 * mesh.headHalfH(), ahead = -1e9;
        if (mouth >= 0) line = mesh.mounts().get(mouth).getFirst().drawn().sub(h.o()).dot(h.y());
        // The furthest thing ahead that is on the line between the jaws, near the middle.
        for (int i = 0; i < mesh.boxes().size(); i++) {
            if (mouth >= 0 ? i >= mesh.owners().size() || mesh.owners().get(i) != mouth : i < mesh.headFrom() || i >= mesh.headTo()) continue;
            OrientedBox b = mesh.boxes().get(i);
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (int k = 0; k < 8; k++) {
                Vec3 q = b.corner(k).sub(h.o());
                double[] v = {q.dot(h.x()), q.dot(h.y()), q.dot(h.z())};
                for (int a = 0; a < 3; a++) {
                    lo[a] = Math.min(lo[a], v[a]);
                    hi[a] = Math.max(hi[a], v[a]);
                }
            }
            if (lo[0] > PX || hi[0] < -PX || lo[1] > line + 2 * PX || hi[1] < line - 2 * PX) continue;
            ahead = Math.max(ahead, hi[2]);
        }
        if (ahead < -1e8) ahead = mesh.headHalfL();
        return new double[]{0, line, ahead - 1.6 * PX, 1.6 * PX};
    }

    private static boolean mouthish(CreatureLook look, int placement) {
        return look.genome().parts().get(placement).partId().contains("mouth") || look.genome().parts().get(placement).partId().matches(".*(beak|jaws|maw|tusks|grinder).*");
    }

    /** How far the hide is from the spine at the flank. */
    private static double[] flank(CreatureLook.Mesh mesh, Vec3 from, Vec3 side, double least) {
        double far = least;
        for (OrientedBox b : mesh.boxes().subList(0, Math.min(mesh.bodyBoxes(), mesh.boxes().size()))) {
            Vec3[] m = b.measures();
            for (double out = far; out < 3 * least + 0.2; out += PX) {
                Vec3 d = from.add(side.scale(out)).sub(b.center());
                if (Math.abs(d.dot(m[0])) < b.hx() && Math.abs(d.dot(m[1])) < b.hy() && Math.abs(d.dot(m[2])) < b.hz()) far = out + PX;
            }
        }
        return new double[]{far};
    }
}

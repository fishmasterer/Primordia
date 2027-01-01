package dev.primordia.core.anim;

import dev.primordia.core.anim.OrientedBox.Paint;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a genome and its current pose into boxes: a segmented body, jointed legs, and one simple blocky
 * shape per part slot. Shapes follow the slot (mouth, eyes, wing...) so new parts from datapacks get a
 * sensible look without any model files; per-part shapes can be added later as an optional JSON field.
 */
public final class BodyMesher {
    private BodyMesher() {}

    public static List<OrientedBox> build(Genome genome, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose) {
        return build(genome, parts, rig, pose, null, 0);
    }

    /**
     * @param motion the motion the pose came from (drives arm swing and idle sway); null for a still pose
     * @param attack attack or mining swing progress, 0..1 (0 = not swinging)
     */
    public static List<OrientedBox> build(Genome genome, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose,
                                          CreatureRig.Motion motion, double attack) {
        List<OrientedBox> out = new ArrayList<>();
        Spine spine = new Spine(pose.spine());

        // Body: one box per spine section, as thick as the body radius there.
        int n = pose.spine().size() - 1;
        for (int i = 0; i < n; i++) {
            double s = (i + 0.5) / n;
            double r = rig.radiusAt(s);
            Vec3 a = pose.spine().get(i), b = pose.spine().get(i + 1);
            Vec3 dir = b.sub(a).normalize();
            // Overlap sections slightly so bends don't open gaps.
            out.add(OrientedBox.between(a.sub(dir.scale(r * 0.25)), b.add(dir.scale(r * 0.25)), r, r * 0.9, Vec3.UP, Paint.BASE));
        }

        // Legs: shoulder link, thigh, shin and a foot pad.
        for (CreatureRig.LegPose leg : pose.legs()) plainLeg(out, leg, spine);

        // Every other part: a slot-specific shape at its attachment point.
        for (PartPlacement p : genome.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || def.slot().is(PartSlot.LEG)) continue;
            addPart(out, def, p, p.angleDeg(), spine, rig, motion, attack, 0, null);
            if (p.mirror()) addPart(out, def, p, 360 - p.angleDeg(), spine, rig, motion, attack, 1, null);
        }
        return out;
    }

    /**
     * The Tidepool look: the fur body kit and hand-built parts from {@code look}, with slot shapes for parts that
     * have no art yet. Boxes from the look carry a {@link dev.primordia.core.look.Skin}; the rest don't.
     */
    public static List<OrientedBox> build(Genome genome, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose,
                                          CreatureRig.Motion motion, double attack,
                                          dev.primordia.core.look.CreatureLook look, dev.primordia.core.look.FaceInput face) {
        return built(genome, parts, rig, pose, motion, attack, look, face).boxes();
    }

    /**
     * A creature's boxes with whose each one is: a placement's index, or -1 for the body. {@code mesh} is the look's own,
     * or null when there is none and every part is a slot shape.
     */
    public record Built(List<OrientedBox> boxes, List<Integer> owners, dev.primordia.core.look.CreatureLook.Mesh mesh) {}

    /** As {@link #build}, for the editor, which has to know what is under the mouse. */
    public static Built built(Genome genome, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose,
                              CreatureRig.Motion motion, double attack,
                              dev.primordia.core.look.CreatureLook look, dev.primordia.core.look.FaceInput face) {
        if (look == null) {
            List<OrientedBox> plain = build(genome, parts, rig, pose, motion, attack);
            return new Built(plain, java.util.Collections.nCopies(plain.size(), -1), null);
        }
        var mesh = look.mesh(parts, rig, pose, motion, attack, face);
        List<OrientedBox> out = new ArrayList<>(mesh.boxes());
        List<Integer> owners = new ArrayList<>(mesh.owners());
        Spine spine = new Spine(pose.spine());
        List<PartPlacement> placements = genome.parts();
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || def.slot().is(PartSlot.LEG) || mesh.drawnPlacements().contains(i)) continue;
            addPart(out, def, p, p.angleDeg(), spine, rig, motion, attack, 0, mesh);
            if (p.mirror()) addPart(out, def, p, 360 - p.angleDeg(), spine, rig, motion, attack, 1, mesh);
            while (owners.size() < out.size()) owners.add(i);
        }
        return new Built(out, owners, mesh);
    }

    /** A leg without hand-built art: shoulder link, thigh, shin and a foot pad. */
    public static void plainLeg(List<OrientedBox> out, CreatureRig.LegPose leg, Spine spine) {
        double w = Math.max(0.05, 0.09 * leg.leg().reach());
        Vec3 forward = spine.tangentAt(leg.leg().seg());
        out.add(OrientedBox.between(leg.shoulder(), leg.hip(), w * 1.2, w * 1.2, Vec3.UP, Paint.BASE));
        out.add(OrientedBox.between(leg.hip(), leg.knee(), w, w, forward, Paint.ACCENT));
        out.add(OrientedBox.between(leg.knee(), leg.foot(), w * 0.8, w * 0.8, forward, Paint.ACCENT));
        Vec3 foot = leg.foot();
        Vec3 flatForward = forward.flatDir();
        out.add(box(foot.add(new Vec3(0, w * 0.4, 0)), flatForward, Vec3.UP, w * 1.3, w * 0.4, w * 1.8, Paint.DETAIL));
    }

    /** Where a worn armour piece sits on a creature body. */
    public enum ArmourSlot { HEAD, CHEST, LEGS, FEET }

    /** An armour plate: a slightly larger copy of a body or leg box. */
    public record ArmourPlate(OrientedBox box, ArmourSlot slot) {}

    /** Plates stand this far (blocks, before scaling) off the body. */
    static final double ARMOUR_PAD = 0.035;

    /**
     * Armour plates for a posed body. The head end of the body takes the helmet, the middle the chestplate,
     * thighs the leggings and shins and feet the boots. A legless body wears leggings on its rear half and has
     * nowhere to show boots (they still protect).
     */
    public static List<ArmourPlate> armour(CreatureRig rig, CreatureRig.Pose pose) {
        List<ArmourPlate> out = new ArrayList<>();
        int n = pose.spine().size() - 1;
        boolean legless = pose.legs().isEmpty();
        for (int i = 0; i < n; i++) {
            double s = (i + 0.5) / n;
            ArmourSlot slot = i == n - 1 || s >= 0.78 ? ArmourSlot.HEAD : s >= 0.3 ? ArmourSlot.CHEST
                    : legless ? ArmourSlot.LEGS : ArmourSlot.CHEST;
            double r = rig.radiusAt(s);
            Vec3 a = pose.spine().get(i), b = pose.spine().get(i + 1);
            Vec3 dir = b.sub(a).normalize();
            OrientedBox body = OrientedBox.between(a.sub(dir.scale(r * 0.2)), b.add(dir.scale(r * 0.2)), r, r * 0.9, Vec3.UP, Paint.BASE);
            out.add(new ArmourPlate(inflate(body, ARMOUR_PAD), slot));
        }
        for (CreatureRig.LegPose leg : pose.legs()) {
            double w = Math.max(0.05, 0.09 * leg.leg().reach());
            Vec3 forward = new BodyMesher.Spine(pose.spine()).tangentAt(leg.leg().seg());
            out.add(new ArmourPlate(inflate(OrientedBox.between(leg.hip(), leg.knee(), w, w, forward, Paint.ACCENT), ARMOUR_PAD * 0.7), ArmourSlot.LEGS));
            Vec3 mid = leg.knee().add(leg.foot()).scale(0.5);
            out.add(new ArmourPlate(inflate(OrientedBox.between(mid, leg.foot(), w * 0.8, w * 0.8, forward, Paint.ACCENT), ARMOUR_PAD * 0.7), ArmourSlot.FEET));
            Vec3 flatForward = forward.flatDir();
            out.add(new ArmourPlate(inflate(box(leg.foot().add(new Vec3(0, w * 0.4, 0)), flatForward, Vec3.UP, w * 1.3, w * 0.4, w * 1.8, Paint.DETAIL),
                    ARMOUR_PAD * 0.5), ArmourSlot.FEET));
        }
        return out;
    }

    /**
     * Armour plates that wrap the boxes actually drawn (0.25.6): each body-kit box (the first {@code bodyBoxes} of
     * {@code drawn}: spine pieces, neck, head and coats) gets a plate a little larger than itself, and so does every
     * leg box, so the armour follows the body's real shape instead of a rough tube. Falls back to
     * {@link #armour(CreatureRig, CreatureRig.Pose)} when the body kit isn't known.
     */
    public static List<ArmourPlate> armour(CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> drawn, int bodyBoxes) {
        if (drawn == null || bodyBoxes <= 0 || bodyBoxes > drawn.size() || pose.spine().size() < 2) return armour(rig, pose);
        List<ArmourPlate> out = new ArrayList<>();
        boolean legless = pose.legs().isEmpty();
        List<Vec3> spine = pose.spine();
        for (int i = 0; i < bodyBoxes; i++) {
            OrientedBox b = drawn.get(i);
            if (hiddenUnder(b, drawn, bodyBoxes)) continue; // a coat covers it: plate the coat instead
            double s = spineParam(spine, b.center());
            ArmourSlot slot;
            if (s >= 0.9) slot = ArmourSlot.HEAD;
            else if (s >= 0.3) slot = ArmourSlot.CHEST;
            else if (legless) slot = ArmourSlot.LEGS;
            else if (s <= 0.001) continue; // the tail past the hips wears nothing
            else slot = ArmourSlot.CHEST;
            out.add(new ArmourPlate(inflate(b, ARMOUR_PAD), slot));
        }
        for (int i = bodyBoxes; i < drawn.size(); i++) {
            OrientedBox b = drawn.get(i);
            double size = Math.max(b.hx(), Math.max(b.hy(), b.hz()));
            if (size < 0.03) continue;
            ArmourSlot best = null;
            double bestD = Double.MAX_VALUE;
            for (CreatureRig.LegPose leg : pose.legs()) {
                double thigh = segmentDistance(b.center(), leg.hip(), leg.knee());
                double shin = Math.min(segmentDistance(b.center(), leg.knee(), leg.foot()), b.center().distanceTo(leg.foot()));
                if (thigh < bestD) { bestD = thigh; best = ArmourSlot.LEGS; }
                if (shin < bestD) { bestD = shin; best = ArmourSlot.FEET; }
            }
            if (best != null && bestD <= Math.max(0.06, size * 0.75)) out.add(new ArmourPlate(inflate(b, ARMOUR_PAD * 0.7), best));
        }
        return out;
    }

    /** True if another body-kit box sits at the same place and is at least as big in every direction (a coat). */
    static boolean hiddenUnder(OrientedBox b, List<OrientedBox> drawn, int bodyBoxes) {
        for (int j = 0; j < bodyBoxes; j++) {
            OrientedBox o = drawn.get(j);
            if (o == b || o.center().distanceTo(b.center()) > 0.04) continue;
            double ob = o.hx() + o.hy() + o.hz(), bb = b.hx() + b.hy() + b.hz();
            if (ob > bb + 1e-6 || (ob == bb && j > drawn.indexOf(b))) return true;
        }
        return false;
    }

    /** Where along the spine (0 = tail end, 1 = head end) the point lies closest, by polyline length. */
    public static double spineParam(List<Vec3> spine, Vec3 p) {
        double total = 0, bestAt = 0, bestD = Double.MAX_VALUE, run = 0;
        for (int i = 0; i + 1 < spine.size(); i++) total += spine.get(i).distanceTo(spine.get(i + 1));
        if (total <= 1e-9) return 0.5;
        for (int i = 0; i + 1 < spine.size(); i++) {
            Vec3 a = spine.get(i), ab = spine.get(i + 1).sub(a);
            double len = ab.length();
            double t = len <= 1e-9 ? 0 : Math.max(0, Math.min(1, p.sub(a).dot(ab) / (len * len)));
            double d = p.distanceTo(a.add(ab.scale(t)));
            if (d < bestD) { bestD = d; bestAt = run + t * len; }
            run += len;
        }
        return bestAt / total;
    }

    static double segmentDistance(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.sub(a);
        double l2 = ab.dot(ab);
        double t = l2 <= 1e-12 ? 0 : Math.max(0, Math.min(1, p.sub(a).dot(ab) / l2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    static OrientedBox inflate(OrientedBox b, double pad) {
        return new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + pad, b.hy() + pad, b.hz() + pad * 0.5, b.paint());
    }

    private static void addPart(List<OrientedBox> out, PartDefinition def, PartPlacement p, double angleDeg,
                                Spine spine, CreatureRig rig, CreatureRig.Motion motion, double attack, int side,
                                dev.primordia.core.look.CreatureLook.Mesh look) {
        double seg = clamp01(p.seg());
        Vec3 at = spine.pointAt(seg);
        Vec3 fwd = spine.tangentAt(seg);
        double r = rig.radiusAt(seg);
        Vec3 radial = radialDir(fwd, angleDeg);
        Vec3 surface = at.add(radial.scale(r)).add(p.offset());
        double reach = def.reach() * p.scale();
        double k = p.scale();

        switch (def.slot().kind()) {
            case MOUTH -> {
                // Snout sticking forward from the head end, with a darker lower jaw.
                Vec3 base = at.add(fwd.scale(r * 0.6));
                if (look != null && seg >= 0.8) {
                    // On the kit's big head: from the lower front face.
                    fwd = look.head().z();
                    base = look.head().o().add(fwd.scale(look.headHalfL() * 0.6)).sub(look.head().y().scale(look.headHalfH() * 0.3));
                    r = Math.max(look.headHalfW(), look.headHalfH());
                }
                Vec3 tip = base.add(fwd.scale(Math.max(reach, 0.12)));
                out.add(OrientedBox.between(base, tip, r * 0.75, r * 0.4, Vec3.UP, Paint.ACCENT));
                Vec3 down = new Vec3(0, -r * 0.45, 0);
                out.add(OrientedBox.between(base.add(down), tip.add(down).sub(fwd.scale(reach * 0.15)),
                        r * 0.65, r * 0.18, Vec3.UP, Paint.DETAIL));
            }
            case EYES -> {
                // Eye white with a pupil looking forward.
                double e = 0.07 * k;
                Vec3 c = surface.add(radial.scale(e * 0.4));
                out.add(box(c, fwd, radial, e, e, e, Paint.WHITE));
                out.add(box(c.add(fwd.scale(e * 0.75)).add(radial.scale(e * 0.25)), fwd, radial, e * 0.5, e * 0.55, e * 0.35, Paint.DETAIL));
            }
            case DETAIL -> {
                // A row of three spikes standing out of the body.
                for (int i = -1; i <= 1; i++) {
                    double s = clamp01(seg + i * 0.08);
                    Vec3 base = spine.pointAt(s).add(radialDir(spine.tangentAt(s), angleDeg).scale(rig.radiusAt(s) * 0.8));
                    double h = reach * (i == 0 ? 1.0 : 0.7);
                    out.add(OrientedBox.between(base, base.add(radialDir(spine.tangentAt(s), angleDeg).scale(h)),
                            0.04 * k + 0.02, 0.06 * k + 0.02, fwd, Paint.ACCENT));
                }
            }
            case WING -> {
                // A thin membrane reaching out sideways and slightly back, with a bony leading edge.
                // In the air the wings beat; gliding holds them out flat and level.
                double lift = 0.15;
                if (motion != null) {
                    double flap = motion.airborne() * (1 - motion.glide());
                    lift = lift * (1 - motion.glide()) + 0.7 * Math.sin(2 * Math.PI * 3 * motion.timeSeconds()) * flap;
                }
                Vec3 out1 = surface.add(radial.scale(reach)).add(fwd.scale(-reach * 0.2)).add(new Vec3(0, reach * lift, 0));
                out.add(OrientedBox.between(surface, out1, 0.02, reach * 0.35, fwd, Paint.ACCENT));
                out.add(OrientedBox.between(surface.add(fwd.scale(reach * 0.33)), out1.add(fwd.scale(reach * 0.3)),
                        0.035, 0.035, Vec3.UP, Paint.DETAIL));
            }
            case FIN -> {
                // Tail fin at the back (or a dorsal fin elsewhere): a flat vertical blade.
                boolean tail = seg <= 0.1;
                Vec3 base = tail ? at.sub(fwd.scale(r * 0.5)) : surface;
                Vec3 tip = tail ? base.sub(fwd.scale(reach)) : base.add(radial.scale(reach));
                out.add(OrientedBox.between(base, tip, 0.025, reach * 0.45, tail ? Vec3.UP : fwd, Paint.ACCENT));
            }
            case ARM -> addArm(out, ArmShape.of(def.id()), surface, fwd, radial, reach, motion, attack, side);
            case BODY -> {
                // Armour plate or hump lying on the body surface.
                out.add(box(surface, fwd, radial, r * 0.7 * k, 0.05 * k + 0.03, r * 0.9 * k, Paint.DETAIL));
            }
            case LEG -> { /* drawn from the pose above */ }
        }
    }

    /** How an arm part ends: digging claws, a crab-like pincer, or a grasping hand. */
    public enum ArmShape {
        CLAW, PINCER, GRASPER;

        public static ArmShape of(String partId) {
            if (partId.contains("pincer")) return PINCER;
            if (partId.contains("claw")) return CLAW;
            return GRASPER;
        }
    }

    /** Arm swing: radians forward and back at full walking speed, and the idle sway when standing. */
    static final double WALK_SWING = 0.55, IDLE_SWAY = 0.1;

    /** How far fingers shut on what is in them: not to a fist, which would be through it. */
    static final double HELD = 0.8;

    /** The jointed angles of one arm at a moment: shoulder pitch (forward is positive), elbow bend, and grip (0 open, 1 closed). */
    public record ArmAngles(double shoulder, double elbow, double grip) {}

    /**
     * Arms swing opposite to their side's front leg while walking, sway gently when still, and reach forward
     * and snap shut on an attack or while mining.
     */
    public static ArmAngles armAngles(CreatureRig.Motion m, double attack, int side) {
        double shoulder = 0, elbow = 0.5, grip = 0.25;
        if (m != null) attack *= 1 - Math.min(1, m.life().fight(FightPose.Ch.OWN));
        if (m != null) {
            double phase = 2 * Math.PI * m.cyclePhase() + side * Math.PI;
            shoulder += WALK_SWING * Math.sin(phase) * m.moving();
            elbow += 0.25 * Math.max(0, Math.cos(phase)) * m.moving();
            shoulder += IDLE_SWAY * Math.sin(2 * Math.PI * 0.3 * m.timeSeconds() + side * 1.3) * (1 - m.moving());
            grip += 0.15 * Math.sin(2 * Math.PI * 0.2 * m.timeSeconds() + side) * (1 - m.moving());
        }
        if (attack > 0) {
            double reachOut = Math.sin(Math.min(1, attack) * Math.PI);
            shoulder += 1.3 * reachOut;
            elbow -= 0.4 * reachOut;
            grip = attack < 0.5 ? grip * (1 - attack * 2) : Math.min(1, (attack - 0.5) * 3); // open, then snap shut
        }
        // Round something it holds the fingers stay shut, whatever the arm does.
        double held = m == null ? 0 : m.life().fight(side == 0 ? FightPose.Ch.GRIP : FightPose.Ch.GRIP_LEFT);
        if (held > 0) grip += (HELD - grip) * Math.min(1, held);
        return new ArmAngles(shoulder, Math.max(0, elbow), Math.max(0, Math.min(1, grip)));
    }

    /** Rotates {@code v} about the unit {@code axis} by {@code angle} radians (right-hand rule). */
    public static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    /** Where an arm's joints are at a moment. */
    public record ArmJoints(Vec3 shoulder, Vec3 elbow, Vec3 wrist, Vec3 foreDir, Vec3 lateral, ArmAngles angles) {}

    public static ArmJoints armJoints(Vec3 shoulder, Vec3 fwd, Vec3 radial, double reach, CreatureRig.Motion motion, double attack, int side) {
        return armJoints(shoulder, fwd, radial, reach, motion, attack, side, 0);
    }

    /** As above; {@code bend} (-1..1, the arm's Bend slider) opens the elbow (negative) or folds it further. */
    public static ArmJoints armJoints(Vec3 shoulder, Vec3 fwd, Vec3 radial, double reach, CreatureRig.Motion motion, double attack, int side, double bend) {
        FightPose fight = motion == null ? FightPose.NONE : motion.life().fight();
        ArmAngles a = armAngles(motion, attack, side);
        double right = radial.x() < 0 ? 1 : -1;
        Vec3 down = new Vec3(0, -1, 0);
        // Pitch axis: swinging about it moves the arm forward (+fwd) and back.
        Vec3 lateral = down.cross(fwd).normalize();
        if (lateral.length() < 1e-6) lateral = new Vec3(1, 0, 0);
        boolean main = radial.x() >= 0; // each arm has its own part in what the body does
        double swing = fight.get(main ? FightPose.Ch.ARM : FightPose.Ch.ARM_LEFT), out = fight.get(main ? FightPose.Ch.OUT : FightPose.Ch.OUT_LEFT),
                fold = fight.get(main ? FightPose.Ch.BEND : FightPose.Ch.BEND_LEFT), in = fight.get(main ? FightPose.Ch.IN : FightPose.Ch.IN_LEFT);
        Vec3 hangs = radial.scale(0.45 + fight.get(FightPose.Ch.WIDE) + out).add(down.scale(0.9)).normalize();
        Vec3 upperDir = rotate(hangs, lateral, a.shoulder() + swing + fight.get(FightPose.Ch.ARMS) + right * fight.get(FightPose.Ch.SWAY));
        Vec3 elbow = shoulder.add(upperDir.scale(reach * 0.5));
        Vec3 foreDir = rotate(upperDir, lateral, Math.max(0.05, 0.9 + a.elbow() + 0.8 * bend + fold + fight.get(FightPose.Ch.ELBOW)));
        if (in != 0) { // about the upper arm, as a shoulder turns
            double by = lateral.dot(radial) < 0 ? in : -in;
            foreDir = rotate(foreDir, upperDir, by);
            lateral = rotate(lateral, upperDir, by);
        }
        Vec3 wrist = elbow.add(foreDir.scale(reach * 0.45));
        return new ArmJoints(shoulder, elbow, wrist, foreDir, lateral, a);
    }

    /** Where a held item sits and which way it points. */
    public record Hold(Vec3 at, Vec3 forward, boolean inMouth) {}

    /**
     * The body's "hand" for held items: the wrist of its first arm (the right one if mirrored), or the tip of the
     * mouth for armless bodies, or the head end of the body if it has neither.
     */
    public static Hold holdPoint(Genome genome, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose,
                                 CreatureRig.Motion motion, double attack) {
        Spine spine = new Spine(pose.spine());
        PartPlacement mouth = null;
        for (PartPlacement p : genome.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            if (def.slot().is(PartSlot.ARM)) {
                double seg = rig.armSeg(p.seg());
                // Use the right-hand copy when mirrored, so items sit in the right "hand" like vanilla.
                double angle = p.mirror() && p.angleDeg() > 180 ? 360 - p.angleDeg() : p.angleDeg();
                Vec3 fwd = spine.tangentAt(seg);
                Vec3 radial = radialDir(fwd, angle);
                Vec3 surface = spine.pointAt(seg).add(radial.scale(rig.radiusAt(seg))).add(p.offset());
                ArmJoints j = armJoints(surface, fwd, radial, def.reach() * p.reachScale(), motion, attack, 0, p.shape().bend());
                return new Hold(j.wrist().add(j.foreDir().scale(0.05)), j.foreDir(), false);
            }
            if (def.slot().is(PartSlot.MOUTH) && mouth == null) mouth = p;
        }
        Vec3 head = spine.pointAt(1), fwd = spine.tangentAt(1);
        double r = rig.radiusAt(1);
        double reach = mouth == null ? 0 : parts.get(mouth.partId()).map(PartDefinition::reach).orElse(0.2) * mouth.scale();
        return new Hold(head.add(fwd.scale(r * 0.6 + Math.max(reach, 0.12))).add(new Vec3(0, -r * 0.25, 0)), fwd, true);
    }

    private static void addArm(List<OrientedBox> out, ArmShape shape, Vec3 shoulderPt, Vec3 fwd, Vec3 radial, double reach,
                               CreatureRig.Motion motion, double attack, int side) {
        ArmJoints j = armJoints(shoulderPt, fwd, radial, reach, motion, attack, side);
        ArmAngles a = j.angles();
        Vec3 shoulder = j.shoulder(), elbow = j.elbow(), wrist = j.wrist(), foreDir = j.foreDir(), lateral = j.lateral();
        double w = Math.max(0.04, 0.08 * reach);
        out.add(OrientedBox.between(shoulder, elbow, w, w, fwd, Paint.ACCENT));
        out.add(OrientedBox.between(elbow, wrist, w * 0.8, w * 0.8, fwd, Paint.ACCENT));
        Vec3 up = foreDir.cross(lateral).normalize(); // "back of the hand"
        if (up.dot(Vec3.UP) < 0) up = up.scale(-1);
        Vec3 sideways = lateral;
        double grip = a.grip();
        switch (shape) {
            case CLAW -> {
                // A small paw with three hooked claws that curl as the grip closes.
                out.add(OrientedBox.between(wrist.sub(foreDir.scale(w * 0.3)), wrist.add(foreDir.scale(w * 1.2)), w * 1.25, w * 0.7, up, Paint.BASE));
                Vec3 paw = wrist.add(foreDir.scale(w * 1.1));
                for (int i = -1; i <= 1; i++) {
                    Vec3 base = paw.add(sideways.scale(i * w * 0.8));
                    Vec3 dir1 = rotate(foreDir, sideways, -0.2 - 0.5 * grip);
                    Vec3 mid = base.add(dir1.scale(reach * 0.16));
                    Vec3 dir2 = rotate(foreDir, sideways, -1.0 - 0.8 * grip);
                    Vec3 tip = mid.add(dir2.scale(reach * 0.12));
                    out.add(OrientedBox.between(base, mid, w * 0.28, w * 0.32, up, Paint.DETAIL));
                    out.add(OrientedBox.between(mid, tip, w * 0.2, w * 0.24, up, Paint.WHITE));
                }
            }
            case PINCER -> {
                // A broad claw with a fixed lower blade and a hinged upper one.
                Vec3 palmEnd = wrist.add(foreDir.scale(reach * 0.22));
                out.add(OrientedBox.between(wrist, palmEnd, w * 1.5, w * 1.2, up, Paint.DETAIL));
                double open = 0.55 * (1 - grip);
                Vec3 upperTip = palmEnd.add(rotate(foreDir, sideways, open).scale(reach * 0.3));
                Vec3 lowerTip = palmEnd.add(rotate(foreDir, sideways, -0.12).scale(reach * 0.26));
                out.add(OrientedBox.between(palmEnd.add(up.scale(w * 0.5)), upperTip, w * 0.6, w * 0.45, up, Paint.DETAIL));
                out.add(OrientedBox.between(palmEnd.sub(up.scale(w * 0.5)), lowerTip, w * 0.6, w * 0.45, up, Paint.DETAIL));
            }
            case GRASPER -> {
                // A palm with three fingers and a thumb that close into a fist.
                Vec3 palmEnd = wrist.add(foreDir.scale(w * 1.6));
                out.add(OrientedBox.between(wrist, palmEnd, w * 1.1, w * 0.5, up, Paint.ACCENT));
                for (int i = -1; i <= 1; i++) {
                    Vec3 base = palmEnd.add(sideways.scale(i * w * 0.7));
                    Vec3 dir = rotate(foreDir, sideways, -0.3 - 1.4 * grip);
                    out.add(OrientedBox.between(base, base.add(dir.scale(reach * 0.14)), w * 0.22, w * 0.22, up, Paint.ACCENT));
                }
                Vec3 thumbBase = wrist.add(foreDir.scale(w * 0.6)).add(sideways.scale(-w * 1.1));
                Vec3 thumbDir = rotate(foreDir.add(sideways.scale(-0.6)).normalize(), sideways, -0.5 - grip);
                out.add(OrientedBox.between(thumbBase, thumbBase.add(thumbDir.scale(reach * 0.1)), w * 0.24, w * 0.24, up, Paint.ACCENT));
            }
        }
    }

    /** Direction around the spine: 0 = up, 90 = the creature's right (+x), 180 = down, 270 = left. */
    public static Vec3 radialDir(Vec3 forward, double angleDeg) {
        Vec3 up = forward.upAcross();
        Vec3 right = up.cross(forward).normalize(); // up x forward = +x when forward = +z
        double a = Math.toRadians(angleDeg);
        return up.scale(Math.cos(a)).add(right.scale(Math.sin(a))).normalize();
    }

    /** A box centred at {@code c}, its z axis along {@code z}, its y axis as close to {@code upHint} as possible. */
    private static OrientedBox box(Vec3 c, Vec3 z, Vec3 upHint, double hx, double hy, double hz, Paint paint) {
        Vec3 az = z.normalize() == Vec3.ZERO ? new Vec3(0, 0, 1) : z.normalize();
        OrientedBox.Frame f = OrientedBox.frame(az, upHint);
        return new OrientedBox(c, f.x(), f.y(), az, hx, hy, hz, paint);
    }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }

    /** The posed spine as a polyline indexed by s in [0, 1], tail to head. */
    public static final class Spine {
        private final List<Vec3> pts;

        public Spine(List<Vec3> pts) { this.pts = pts; }

        public Vec3 pointAt(double s) {
            double f = clamp01(s) * (pts.size() - 1);
            int i = Math.min((int) Math.floor(f), pts.size() - 2);
            double t = f - i;
            return pts.get(i).scale(1 - t).add(pts.get(i + 1).scale(t));
        }

        public Vec3 tangentAt(double s) {
            double f = clamp01(s) * (pts.size() - 1);
            int i = Math.min((int) Math.floor(f), pts.size() - 2);
            return pts.get(i + 1).sub(pts.get(i)).normalize();
        }
    }
}

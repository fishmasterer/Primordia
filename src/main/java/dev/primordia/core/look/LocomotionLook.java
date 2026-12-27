package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Soar;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Tidepool look for the parts that move a creature: legs, wings, fins and tail tips. Each is a hand-built
 * model (see tools/art/make_locomotion.py) posed by bone, with a short procedural clip on top of the gait:
 *
 * <ul>
 *   <li>Legs follow the IK chain. Each ik_* bone's first cube stretches to the solved bone; the bone's other
 *       cubes (plates, knobs, tufts, toes, webbing) ride along at their place on it, at their own pixel size.</li>
 *   <li>Wings fold flat along the side on the ground, beat in the air (the outer half lagging the inner half),
 *       and hold out level in a glide. Small wings (under 10 px) tuck in and flutter fast instead.</li>
 *   <li>Surface fins sway (a sail with a fin_tip bone) or paddle (a fin without one), harder while swimming.</li>
 *   <li>Parts with a tail_end bone sit on the tail tip facing backwards and lag the tail's wag; a club winds up
 *       and slams on an attack, a tail fin sways a beat behind the tail.</li>
 * </ul>
 *
 * Angles below are degrees about the model's axes (X, then Y, then Z, as in Bedrock): +Z raises a wing tip,
 * +X tips a part's top toward the back, +Y turns +X toward -Z (forward).
 */
final class LocomotionLook {
    private LocomotionLook() {}

    static final double PX = CreatureLook.PX;

    /** Whether a part mounts on the tail tip. */
    static boolean tailEnd(PartArt art) {
        return art != null && art.geo().bone("tail_end").isPresent();
    }

    /** Wings narrower than this many pixels count as stubs: they tuck in and flutter rather than fold and beat. */
    static final double STUB_SPAN = 10;

    // ------------------------------------------------------------------------------------- wings, fins, tails

    /**
     * Poses every wing, fin and tail-end part of the genome and marks their placements drawn.
     *
     * @param tailTip a frame at the end of the tail, z pointing back along it
     */
    static void attach(CreatureLook look, List<OrientedBox> out, PartLookup parts, BodyMesher.Spine spine,
                       CreatureLook.Frame tailTip, CreatureRig.Motion motion, double attack, Set<Integer> drawn,
                       List<Integer> owners, Map<Integer, List<CreatureLook.Mount>> mounts) {
        double t = motion == null ? 0 : motion.timeSeconds();
        double moving = motion == null ? 0 : motion.moving();
        double swim = motion == null ? 0 : motion.swim();
        double air = motion == null ? 0 : motion.airborne();
        double glide = motion == null ? 0 : motion.glide();
        double cycle = motion == null ? 0 : motion.cyclePhase();
        double bend = motion == null ? 0 : motion.bend();
        dev.primordia.core.anim.Life life = motion == null ? dev.primordia.core.anim.Life.NONE : motion.life();
        // What sits on a tail moves only while the tail does (CreatureLook.mesh): never on a body that sits or lies down.
        double calm = (1 - life.rest()) * (1 - life.actHold(dev.primordia.core.anim.Personality.Act.SIT));
        double wags = Math.max(Quirks.wag(look.seed() ^ life.seed(), t, life.happy()), swim) * calm;
        List<PartPlacement> placements = look.genome().parts();
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = look.art(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if (tailEnd(art)) {
                Map<String, Vec3> pose = new HashMap<>();
                // Follow-through: the tip trails the tail's wag by a beat, and swings wider while swimming.
                double lagWag = 14 * wags * Math.sin(2 * Math.PI * 0.5 * t - 1.3) * (1 - moving)
                        + 12 * Math.sin(2 * Math.PI * cycle - 1.3) * moving;
                lagWag *= 1 + swim;
                double slam = 0;
                if (attack > 0) slam = attack < 0.35 ? 40 * attack / 0.35 : attack < 0.55 ? 40 - 75 * (attack - 0.35) / 0.2 : -35 * (1 - (attack - 0.55) / 0.45);
                pose.put("tail_end", new Vec3(slam, lagWag - 25 * bend, 0));
                double fanSway = (8 * Math.max(moving, wags) + 14 * swim) * calm * Math.sin(2 * Math.PI * (0.5 + 0.7 * swim) * t - 2.4);
                pose.put("fin", new Vec3(0, fanSway, 0));
                if (motion != null) TroopMotion.whip(pose, art, motion.life().fight());
                pose(out, look, art, CreatureLook.turned(tailTip, p.shape()), pose, size(p.scale()) * look.size(p.partId(), true), CreatureLook.stretch(p.shape(), def.slot(), true));
                mounts.put(i, List.of(new CreatureLook.Mount(CreatureLook.Hold.FIXED, tailTip, 1, 1, tailTip.o())));
                CreatureLook.own(owners, out, i);
                drawn.add(i);
            } else if (def.slot().is(PartSlot.WING)) {
                double span = span(art);
                int sides = p.mirror() ? 2 : 1;
                for (int k = 0; k < sides; k++) {
                    double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg();
                    pose(out, look, art, CreatureLook.turned(wingSocket(look, spine, p.seg(), angle), k == 0 ? p.shape() : p.shape().mirrored()),
                            wingPose(span, t, moving, air, glide, cycle, k, motion == null ? 0 : motion.touchdown(), motion == null ? 0 : motion.descend(), motion == null ? Soar.NONE : motion.soar()), size(p.scale()) * PartTiers.lookScale(p.partId(), true), CreatureLook.stretch(p.shape(), def.slot(), false));
                    CreatureLook.Frame f = look.surface(spine, p.seg(), angle);
                    mounts.computeIfAbsent(i, q -> new java.util.ArrayList<>()).add(new CreatureLook.Mount(CreatureLook.Hold.SURFACE, f, k == 0 ? 1 : -1, 1, f.o()));
                }
                CreatureLook.own(owners, out, i);
                drawn.add(i);
            } else if (def.slot().is(PartSlot.FIN)) {
                boolean sail = art.geo().bone("fin_tip").isPresent();
                int sides = p.mirror() ? 2 : 1;
                for (int k = 0; k < sides; k++) {
                    double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg();
                    Map<String, Vec3> pose = new HashMap<>();
                    if (sail) {
                        double w = 2 * Math.PI * (0.4 + 0.5 * moving + 0.8 * swim);
                        double amp = 4 * calm + 2 * moving + 7 * swim;
                        double lean = -30 * bend;
                        pose.put("fin", new Vec3(0, 0, amp * Math.sin(w * t) + lean));
                        pose.put("fin_tip", new Vec3(0, 0, 1.6 * amp * Math.sin(w * t - 0.9) + 0.6 * lean));
                    } else {
                        double w = 2 * Math.PI * (0.6 + 0.9 * moving + 1.6 * swim);
                        double amp = 8 * calm + 8 * moving + 22 * swim;
                        pose.put("fin", new Vec3(amp * Math.sin(w * t + k * Math.PI * swim), 0, 6 * Math.sin(w * t - 0.8)));
                    }
                    pose(out, look, art, CreatureLook.turned(look.surface(spine, p.seg(), angle), k == 0 ? p.shape() : p.shape().mirrored()),
                            pose, size(p.scale()) * PartTiers.lookScale(p.partId(), true), CreatureLook.stretch(p.shape(), def.slot(), false));
                    CreatureLook.Frame f = look.surface(spine, p.seg(), angle);
                    mounts.computeIfAbsent(i, q -> new java.util.ArrayList<>()).add(new CreatureLook.Mount(CreatureLook.Hold.SURFACE, f, k == 0 ? 1 : -1, 1, f.o()));
                }
                CreatureLook.own(owners, out, i);
                drawn.add(i);
            }
        }
    }

    /** How far the model reaches out along +X, in pixels. */
    static double span(PartArt art) {
        double max = 0;
        for (GeoModel.Bone b : art.geo().bones()) for (GeoModel.Cube c : b.cubes()) max = Math.max(max, c.origin().x() + c.size().x());
        return max;
    }

    /** A wing's shoulder: on the body surface, +X out to the side, +Y up, -Z toward the head. */
    static CreatureLook.Frame wingSocket(CreatureLook look, BodyMesher.Spine spine, double seg, double angle) {
        CreatureLook.Frame surface = look.surface(spine, seg, angle);
        Vec3 fwd = spine.tangentAt(seg);
        Vec3 up = fwd.upAcross();
        Vec3 right = up.cross(fwd).normalize();
        double side = Math.sin(Math.toRadians(angle)) >= 0 ? 1 : -1;
        Vec3 out = right.scale(side);
        return new CreatureLook.Frame(surface.o().add(out.scale(0.5 * PX)), out, up, fwd);
    }

    /**
     * A wing's bone angles. Folded on the ground (membrane hanging flat against the side, the arm along the
     * back), beating in the air with the hand a beat behind the arm, and held level with a slow rock in a glide.
     */
    static Map<String, Vec3> wingPose(double span, double t, double moving, double air, double glide, double cycle, int side) {
        return wingPose(span, t, moving, air, glide, cycle, side, 0, 0, Soar.NONE);
    }

    /**
     * As above, with landing: coming down the strokes deepen and slow into a backpedal, and on touchdown the
     * wings flare up and out, then fold. In a glide the wings do as {@code soar} says.
     */
    static Map<String, Vec3> wingPose(double span, double t, double moving, double air, double glide, double cycle, int side,
                                      double touchdown, double descend, Soar soar) {
        boolean stub = span < STUB_SPAN;
        double spread = smooth(Math.min(1, air * 1.5));
        double beat = spread * (1 - glide), hold = spread * glide;
        Vec3 armFold = stub ? new Vec3(0, -30, -25) : new Vec3(82, -80, -6);
        Vec3 handFold = stub ? new Vec3(0, -10, -10) : new Vec3(0, -6, 0);
        // A slow breath and a rustle with each step while folded.
        double rustle = 2 * Math.sin(2 * Math.PI * 0.25 * t + side) + 3 * moving * Math.sin(2 * Math.PI * 2 * cycle);
        armFold = armFold.add(new Vec3(0, 0, rustle));
        double ph = stub ? 2 * Math.PI * 7 * t : CreatureRig.flapAngle(t);
        // Coming down, the strokes sweep forward (a backpedal that brakes).
        Vec3 armBeat = new Vec3(0, -6 + 8 * Math.cos(ph) + 18 * descend, (stub ? 5 : 10) + (stub ? 35 : 42) * Math.sin(ph));
        Vec3 handBeat = new Vec3(0, 0, (stub ? 10 : 28) * Math.sin(ph - 0.9));
        // Spread: a shallow V, the tips a little up and back, bent further up by what they bear. A wingbeat goes down with its front
        // edge first and comes up open; in a dive the wings sweep back and only the tips tremble.
        double tuck = soar.tuck(), sway = 2 * Math.PI * 0.45 * t;
        double shiver = 1.6 * tuck * Math.sin(2 * Math.PI * 6 * t + side);
        Vec3 armGlide = new Vec3(5 + 0.35 * soar.hand() * -1, -6 - 40 * tuck + 0.12 * soar.arm(), 9 + 1.5 * Math.sin(sway) + 7 * soar.load() - 9 * tuck + soar.arm());
        Vec3 handGlide = new Vec3(0, -8 - 30 * tuck, 5 + 2 * Math.sin(sway - 0.9) + 14 * soar.load() - 4 * tuck + shiver + soar.hand());
        // Coming in to land they stand up against the air.
        armGlide = armGlide.add(new Vec3(16, 8, 12).scale(descend));
        Vec3 arm = armFold.scale(1 - spread).add(armBeat.scale(beat)).add(armGlide.scale(hold));
        Vec3 hand = handFold.scale(1 - spread).add(handBeat.scale(beat)).add(handGlide.scale(hold));
        double flare = CreatureRig.touchdownFlare(touchdown) * (1 - spread);
        if (flare > 0) {
            // Touchdown: the wings open up and back over the body, then settle into the fold.
            arm = arm.add(new Vec3(-60, 60, 55).scale(flare));
            hand = hand.add(new Vec3(0, 0, 20).scale(flare));
        }
        Map<String, Vec3> pose = new HashMap<>();
        pose.put("wing_arm", arm);
        pose.put("wing_hand", hand);
        return pose;
    }

    // ------------------------------------------------------------------------------------- bone posing

    /** A rigid transform in model pixels: p -> a*p.x + b*p.y + c*p.z + t. */
    record Xf(Vec3 a, Vec3 b, Vec3 c, Vec3 t) {
        static final Xf ID = new Xf(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), Vec3.ZERO);

        Vec3 dir(Vec3 v) { return a.scale(v.x()).add(b.scale(v.y())).add(c.scale(v.z())); }

        Vec3 apply(Vec3 p) { return dir(p).add(t); }

        Xf then(Xf inner) { return new Xf(dir(inner.a), dir(inner.b), dir(inner.c), apply(inner.t)); }

        /** A turn by Euler degrees about a pivot. */
        static Xf turn(Vec3 deg, Vec3 pivot) {
            Vec3 a = CreatureLook.turn(new Vec3(1, 0, 0), deg), b = CreatureLook.turn(new Vec3(0, 1, 0), deg),
                    c = CreatureLook.turn(new Vec3(0, 0, 1), deg);
            Xf r = new Xf(a, b, c, Vec3.ZERO);
            return new Xf(a, b, c, pivot.sub(r.dir(pivot)));
        }
    }

    /**
     * The editor's size slider (0.5 to 1.5) for wings, fins and tail tips, snapped to quarter steps so texels stay
     * an even 4, 3 or 5 screen pixels wide at the usual 4x GUI scale instead of smearing at odd sizes.
     */
    static double size(double scale) {
        return Math.max(0.5, Math.min(1.5, Math.round(scale * 4) / 4.0));
    }

    /**
     * Places every cube of a part on a socket frame, each bone turned by its rest rotation plus {@code anim}, the
     * whole part scaled by {@code k} about the socket.
     */
    static void pose(List<OrientedBox> out, CreatureLook look, PartArt art, CreatureLook.Frame socket, Map<String, Vec3> anim, double k) {
        pose(out, look, art, socket, anim, k, new Vec3(1, 1, 1));
    }

    /** As above, stretched per model axis by {@code st} (the part's Length and Width) on top of the uniform {@code k}. */
    static void pose(List<OrientedBox> out, CreatureLook look, PartArt art, CreatureLook.Frame socket, Map<String, Vec3> anim, double k, Vec3 st) {
        int[] at = CreatureLook.sheetOrWarn(look, art.partId());
        if (at == null) return;
        boolean lit = art.glow() != null;
        Map<String, Xf> bones = new HashMap<>();
        for (GeoModel.Bone b : art.geo().bones()) {
            Xf parent = b.parent() == null ? Xf.ID : bones.getOrDefault(b.parent(), Xf.ID);
            Vec3 deg = b.rotation().add(anim.getOrDefault(b.name(), Vec3.ZERO));
            Xf xf = deg.length() < 1e-9 ? parent : parent.then(Xf.turn(deg, b.pivot()));
            bones.put(b.name(), xf);
            for (GeoModel.Cube c : b.cubes()) {
                Xf cx = c.rotation().length() < 1e-9 ? xf : xf.then(Xf.turn(c.rotation(), c.pivot()));
                Vec3 c0 = cx.apply(c.centre()).scale(k);
                Vec3 mc = new Vec3(c0.x() * st.x(), c0.y() * st.y(), c0.z() * st.z());
                Vec3 ex = cx.dir(new Vec3(1, 0, 0)), ey = cx.dir(new Vec3(0, 1, 0)), en = cx.dir(new Vec3(0, 0, -1));
                double inf = c.inflate() * PX * k;
                Skin skin = Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), lit);
                out.add(OrientedBox.skinned(socket.at(mc.x(), mc.y(), mc.z()), dir(socket, ex), dir(socket, ey), dir(socket, en),
                        half(c.size().x(), k * CreatureLook.axisScale(ex, st)) + inf, half(c.size().y(), k * CreatureLook.axisScale(ey, st)) + inf,
                        half(c.size().z(), k * CreatureLook.axisScale(en, st)) + inf, skin));
            }
        }
    }

    private static Vec3 dir(CreatureLook.Frame f, Vec3 v) {
        return f.x().scale(v.x()).add(f.y().scale(v.y())).add(f.z().scale(-v.z()));
    }

    // ------------------------------------------------------------------------------------- legs

    /**
     * A leg from its ik_upper, ik_lower and ik_foot bones. Each bone's first cube keeps its pixel width and depth
     * (times the part's scale) and stretches its height to the solved bone; the foot sits flat on the ground.
     * Further cubes on a bone keep their size and ride at the same fraction of the bone's length.
     */
    static void leg(List<OrientedBox> out, PartArt art, int[] at, CreatureRig.LegPose leg, BodyMesher.Spine spine, double k) {
        leg(out, art, at, leg, spine, k, 1);
    }

    /** As above, with the bones {@code thick} times as thick (the leg's Width slider); the foot keeps its size. */
    static void leg(List<OrientedBox> out, PartArt art, int[] at, CreatureRig.LegPose leg, BodyMesher.Spine spine, double k, double thick) {
        GeoModel.Bone upper = art.geo().bone("ik_upper").orElse(null);
        GeoModel.Bone lower = art.geo().bone("ik_lower").orElse(null);
        GeoModel.Bone foot = art.geo().bone("ik_foot").orElse(null);
        if (upper == null || lower == null || foot == null || upper.cubes().isEmpty() || lower.cubes().isEmpty() || foot.cubes().isEmpty()) {
            BodyMesher.plainLeg(out, leg, spine);
            return;
        }
        int side = leg.leg().side() >= 0 ? 1 : -1;
        Vec3 fwd = spine.tangentAt(leg.leg().seg());
        Vec3 flat = fwd.flatDir();
        double s = Math.max(0.6, k);
        GeoModel.Cube sole = foot.cubes().get(0);
        double footH = sole.size().y() * PX * s;
        // The shin ends high enough that its tilted corners never dip below the sole (thick shins on thin feet).
        GeoModel.Cube shin = lower.cubes().get(0);
        Vec3 ankle = leg.foot().add(new Vec3(0, Math.max(footH, (shin.size().z() / 2 + 0.5) * PX * s), 0));
        // The thigh starts 2 px up inside the body so the joint never shows a gap.
        bone(out, at, upper, leg.hip().add(new Vec3(0, 2 * PX, 0)), leg.knee(), flat, side, s * thick);
        bone(out, at, lower, leg.knee(), ankle, flat, side, s * thick);
        // The foot: model space with the sole's bottom on the ground under the ankle.
        Vec3 outward = Vec3.UP.cross(flat).normalize().scale(side);
        double bottom = sole.origin().y();
        // In a glide the foot swings back about its ankle, toes last.
        double swing = Math.toRadians(140) * leg.trail(), cs = Math.cos(swing), sn = Math.sin(swing);
        Vec3 toes = flat.scale(cs).sub(Vec3.UP.scale(sn)), top = Vec3.UP.scale(cs).add(flat.scale(sn));
        Vec3 heel = ankle.sub(top.scale(ankle.y() - leg.foot().y()));
        for (GeoModel.Cube c : foot.cubes()) {
            Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
            Vec3 mc = c.centre();
            if (c.rotation().length() > 1e-9) {
                Xf r = Xf.turn(c.rotation(), c.pivot());
                mc = r.apply(mc);
                ex = r.dir(ex);
                ey = r.dir(ey);
                en = r.dir(en);
            }
            Vec3 centre = heel.add(outward.scale(mc.x() * PX * s)).add(top.scale((mc.y() - bottom) * PX * s)).add(toes.scale(-mc.z() * PX * s));
            out.add(OrientedBox.skinned(centre, map(ex, outward, top, toes), map(ey, outward, top, toes), map(en, outward, top, toes),
                    half(c.size().x(), s), half(c.size().y(), s), half(c.size().z(), s),
                    Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false)));
        }
    }

    private static Vec3 map(Vec3 v, Vec3 outward, Vec3 top, Vec3 toes) {
        return outward.scale(v.x()).add(top.scale(v.y())).add(toes.scale(-v.z()));
    }

    /** One IK bone: its first cube stretched from top to bottom, the rest placed along it. */
    private static void bone(List<OrientedBox> out, int[] at, GeoModel.Bone bone, Vec3 top, Vec3 bottom, Vec3 flatFwd, int side, double s) {
        Vec3 d = top.sub(bottom);
        double len = d.length();
        if (len < 1e-6) return;
        Vec3 ay = d.scale(1 / len);
        Vec3 az = flatFwd.sub(ay.scale(flatFwd.dot(ay)));
        az = az.length() < 1e-6 ? new Vec3(0, 0, 1) : az.normalize();
        Vec3 ax = ay.cross(az).normalize().scale(side);
        GeoModel.Cube main = bone.cubes().get(0);
        double w = main.size().x() * PX * s, dep = main.size().z() * PX * s;
        out.add(OrientedBox.skinned(top.add(bottom).scale(0.5), ax, ay, az, w / 2, len / 2 + 0.5 * PX, dep / 2,
                Skin.box(at[0] + main.u(), at[1] + main.v(), main.px().x(), main.px().y(), main.px().z(), false)));
        double topY = main.origin().y() + main.size().y(), nominal = Math.max(1, main.size().y());
        for (int i = 1; i < bone.cubes().size(); i++) {
            GeoModel.Cube c = bone.cubes().get(i);
            Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
            Vec3 mc = c.centre();
            if (c.rotation().length() > 1e-9) {
                Xf r = Xf.turn(c.rotation(), c.pivot());
                mc = r.apply(mc);
                ex = r.dir(ex);
                ey = r.dir(ey);
                en = r.dir(en);
            }
            double f = (topY - mc.y()) / nominal; // 0 at the joint above, 1 at the joint below
            Vec3 centre = top.add(bottom.sub(top).scale(f)).add(ax.scale(mc.x() * PX * s)).add(az.scale(-mc.z() * PX * s));
            out.add(OrientedBox.skinned(centre, bmap(ex, ax, ay, az), bmap(ey, ax, ay, az), bmap(en, ax, ay, az),
                    half(c.size().x(), s), half(c.size().y(), s), half(c.size().z(), s),
                    Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false)));
        }
    }

    private static Vec3 bmap(Vec3 v, Vec3 ax, Vec3 ay, Vec3 az) {
        return ax.scale(v.x()).add(ay.scale(v.y())).add(az.scale(-v.z()));
    }

    /**
     * Half a cube's size in blocks. A plane (zero size) gets a hair of thickness, so its two faces sit apart and
     * the one facing the viewer wins instead of the two flickering (they are lit from opposite sides).
     */
    static double half(double sizePx, double scale) {
        return sizePx < 1e-9 ? PLANE_HALF : sizePx * PX * scale / 2;
    }

    static final double PLANE_HALF = 0.04 * PX;

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }
}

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
import java.util.ArrayList;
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
 *   <li>Wings have a shoulder, an elbow, a wrist, and fingers with skin between them or fans of long feathers. They fold in three along the
 *       side on the ground, beat in the air from the shoulder out to the tip, half closed on the way up, and hold out level in a glide. Small
 *       wings (under 12 px) tuck in and flutter fast instead.</li>
 *   <li>Surface fins sway (a sail) or paddle (any other), harder while swimming, and their rays and lengths move after them ({@link FinMotion}).</li>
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
    static final double STUB_SPAN = 12;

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
        double onLand = (1 - air) * (1 - swim);
        Vec3 back = new Vec3(0, 0, -0.3).sub(spine.tangentAt(0)).flatDir(); // the way the tail points, or straight back for one that hangs down
        List<PartPlacement> placements = look.genome().parts();
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = look.art(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if (look.leftOut(i)) { drawn.add(i); continue; }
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
                FinMotion.add(pose, art, t, 2 * Math.PI * (0.5 + 0.7 * swim) * t - 2.4, Math.max(moving, wags * 0.5), swim, calm);
                MobPieces.tail(pose, p.partId(), t, moving, wags, calm, attack, cycle);
                if (motion != null) TroopMotion.whip(pose, art, motion.life().fight());
                int from = out.size();
                pose(out, look, art, CreatureLook.turned(tailTip, p.shape()), pose, size(p.scale()) * look.size(p.partId(), true), CreatureLook.stretch(p.shape(), def.slot(), true));
                offGround(out, from, tailTip.o(), back, onLand);
                mounts.put(i, List.of(new CreatureLook.Mount(CreatureLook.Hold.FIXED, tailTip, 1, 1, tailTip.o())));
                CreatureLook.own(owners, out, i);
                drawn.add(i);
            } else if (def.slot().is(PartSlot.WING)) {
                double span = span(art);
                int sides = p.mirror() ? 2 : 1;
                for (int k = 0; k < sides; k++) {
                    double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg();
                    int from = out.size();
                    CreatureLook.Frame shoulder = wingSocket(look, spine, p.seg(), angle);
                    pose(out, look, art, CreatureLook.turned(shoulder, k == 0 ? p.shape() : p.shape().mirrored()),
                            art.geo().bone("wing_hind").isPresent() ? bladePose(t, moving, air, glide, cycle, k, motion == null ? 0 : motion.touchdown(), motion == null ? 0 : motion.descend(), motion == null ? Soar.NONE : motion.soar()) : wingPose(span, t, moving, air, glide, cycle, k, motion == null ? 0 : motion.touchdown(), motion == null ? 0 : motion.descend(), motion == null ? Soar.NONE : motion.soar(), motion == null ? dev.primordia.core.anim.Flow.NONE : motion.flow()), size(p.scale()) * PartTiers.lookScale(p.partId(), true), CreatureLook.stretch(p.shape(), def.slot(), false));
                    offGround(out, from, shoulder.o(), back, onLand);
                    CreatureLook.Frame f = look.surface(spine, p.seg(), angle);
                    mounts.computeIfAbsent(i, q -> new java.util.ArrayList<>()).add(new CreatureLook.Mount(CreatureLook.Hold.SURFACE, f, k == 0 ? 1 : -1, 1, f.o()));
                }
                CreatureLook.own(owners, out, i);
                drawn.add(i);
            } else if (def.slot().is(PartSlot.FIN)) {
                boolean sail = art.geo().bone("fin_tip").isPresent() || FinMotion.sail(art);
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
                        FinMotion.add(pose, art, t, w * t, moving, swim, calm);
                    } else {
                        double w = 2 * Math.PI * (0.6 + 0.9 * moving + 1.6 * swim);
                        double amp = 8 * calm + 8 * moving + 22 * swim;
                        pose.put("fin", new Vec3(amp * Math.sin(w * t + k * Math.PI * swim), 0, 6 * Math.sin(w * t - 0.8)));
                        FinMotion.add(pose, art, t, w * t + k * Math.PI * swim, moving, swim, calm);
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

    /** How high above the ground the lowest corner of a tail end or a folded wing is kept, blocks. */
    private static final double CLEAR = 0.02;

    /**
     * Lifts the far end of a part that would hang into the ground: everything from {@code from} on turns up and back about {@code root}, just as far
     * as its lowest corner needs. A long fan on a low tail lies along the ground, and the tips of great wings ride up as their owner crouches.
     *
     * @param back  level, away from the head
     * @param share 1 on land, 0 in the air and in water, where there is no ground to keep off
     */
    static void offGround(List<OrientedBox> out, int from, Vec3 root, Vec3 back, double share) {
        if (share <= 0) return;
        double deep = CLEAR - root.y(), turn = 0;
        for (int i = from; i < out.size(); i++) for (int c = 0; c < 8; c++) {
            Vec3 d = out.get(i).corner(c).sub(root);
            double far = d.dot(back), r = Math.hypot(far, d.y());
            if (d.y() >= deep || r <= Math.abs(deep) || far < 0.6 * d.y()) continue; // clear of it, out of reach of any turn, or in front of the root
            turn = Math.max(turn, Math.asin(deep / r) - Math.atan2(d.y(), far));
        }
        if (turn <= 0) return;
        double cos = Math.cos(turn * share), sin = Math.sin(turn * share);
        for (int i = from; i < out.size(); i++) {
            OrientedBox b = out.get(i);
            out.set(i, new OrientedBox(root.add(raised(b.center().sub(root), back, cos, sin)), raised(b.ax(), back, cos, sin), raised(b.ay(), back, cos, sin),
                    raised(b.az(), back, cos, sin), b.hx(), b.hy(), b.hz(), b.paint(), b.skin()));
        }
    }

    private static Vec3 raised(Vec3 v, Vec3 back, double cos, double sin) {
        double far = v.dot(back);
        return v.add(back.scale(far * (cos - 1) - v.y() * sin)).add(new Vec3(0, far * sin + v.y() * (cos - 1), 0));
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

    /** As below, neither landing nor soaring. */
    static Map<String, Vec3> wingPose(double span, double t, double moving, double air, double glide, double cycle, int side) {
        return wingPose(span, t, moving, air, glide, cycle, side, 0, 0, Soar.NONE);
    }

    /**
     * A joint past the shoulder.
     *
     * @param fold  how far it turns to fold a spread wing, degrees in the wing's own plane (+ toward its front)
     * @param group 0 the elbow, 1 the wrist, 2 what is on the hand: they open and beat one after another
     * @param lifts how much of the group's bend up and down it takes: the outer feathers bend the most
     * @param apart how far it leans out of the fold, degrees, so that folded fingers lie beside each other like a fan and not in each other
     */
    private record Joint(String bone, double fold, int group, double lifts, double apart) {}

    /** The elbow closes forward, the wrist back over it, and the fingers and feathers come together along the hand. The shoulder swings the whole wing back. */
    private static final Joint[] JOINTS = {new Joint("wing_fore", 130, 0, 1, 0), new Joint("wing_hand", -121, 1, 1, 0),
            new Joint("wing_tip", 16, 2, 1, 0), new Joint("wing_finger_2", 33, 2, 0, 4), new Joint("wing_finger_3", 49, 2, 0, 8),
            new Joint("wing_rib", 44, 1, 0, 3), new Joint("wing_tuft", 78, 2, 0, 0), new Joint("wing_fan_1", -47, 2, 0, 0), new Joint("wing_fan_2", -51, 2, 0, 0),
            new Joint("wing_quill_1", 58, 2, 0.2, 0), new Joint("wing_quill_2", 47, 2, 0.4, 0), new Joint("wing_quill_3", 35, 2, 0.6, 0),
            new Joint("wing_quill_4", 22, 2, 0.8, 0), new Joint("wing_quill_5", 8, 2, 1, 0)};

    /** How far past their rest the elbow and the wrist open in a glide, of their whole fold. */
    private static final double REACH = 0.2;

    /**
     * A wing's bone angles. Folded on the ground (in three along the side, the skin or feathers closed), beating in the air with every joint a
     * little behind the one before it, and held level with a slow rock in a glide, where it does as {@code soar} says. Coming down the strokes
     * deepen and slow into a backpedal, and on touchdown the wings flare up and out, then fold. A bone the art hasn't got is left out.
     */
    static Map<String, Vec3> wingPose(double span, double t, double moving, double air, double glide, double cycle, int side,
                                      double touchdown, double descend, Soar soar) {
        return wingPose(span, t, moving, air, glide, cycle, side, touchdown, descend, soar, dev.primordia.core.anim.Flow.NONE);
    }

    /** @param flow what a run, a landing and the water do to the wings: folded they bounce loose at each footfall, on a skid they row against the air */
    static Map<String, Vec3> wingPose(double span, double t, double moving, double air, double glide, double cycle, int side,
                                      double touchdown, double descend, Soar soar, dev.primordia.core.anim.Flow flow) {
        boolean stub = span < STUB_SPAN;
        double open = Math.min(1, air * 1.5), spread = smooth(open);
        double beat = spread * (1 - glide), hold = spread * glide, tuck = soar.tuck();
        // Folded: a slow breath, and a rustle with each step.
        double rustle = 2 * Math.sin(2 * Math.PI * 0.25 * t + side) + 3 * moving * Math.sin(2 * Math.PI * 2 * cycle);
        double run = flow.run() * moving, beats = 2 * Math.PI * (2 - flow.gallop()) * cycle;
        rustle += 7 * run * Math.sin(beats - 1) + 38 * flow.wing();
        double loose = Math.max(0, Math.min(0.3, 0.05 * run * (1 + Math.sin(beats - 1.7)) + 0.35 * flow.wing()));
        Vec3 folded = stub ? new Vec3(50, -62, -14 + rustle) : new Vec3(80, -72, -4 + rustle);

        // Beating: each joint follows the one before it, and the wing half closes on its way up and opens to press down.
        double ph = stub ? 2 * Math.PI * 7 * t : CreatureRig.flapAngle(t), rise = Math.max(0, Math.cos(ph - 0.3));
        Vec3 beating = new Vec3(6 * Math.cos(ph), -4 + 6 * Math.cos(ph) + 18 * descend, (stub ? 5 : 8) + (stub ? 32 : 36) * Math.sin(ph));
        double[] bend = {(stub ? 8 : 16) * Math.sin(ph - 0.8), (stub ? 8 : 20) * Math.sin(ph - 1.3), 13 * Math.sin(ph - 1.8)};

        // Spread: level with the ground, straight out to the sides, the tips a little up and bent further up by what they bear. In a dive the wings half fold and only the tips tremble.
        double sway = 2 * Math.PI * 0.45 * t, shiver = 1.6 * tuck * Math.sin(2 * Math.PI * 6 * t + side);
        Vec3 held = new Vec3(1 - 0.35 * soar.hand() + 16 * descend, 0.12 * soar.arm() + 8 * descend, 2 + 1.5 * Math.sin(sway) + 5 * soar.load() - 2 * tuck + soar.arm() + 12 * descend);
        double[] rest = {0.5 + 1.2 * Math.sin(sway - 0.5) + 6 * soar.load() + soar.fore(), 1 + 1.5 * Math.sin(sway - 0.9) + 8 * soar.load() - tuck + soar.hand(),
                2 + 1.5 * Math.sin(sway - 1.3) + 8 * soar.load() + shiver + soar.tip()};

        // On a skid they are thrown up and forward to catch the air, pulled back by it, and thrown again; elbow, wrist and tips come after.
        if (flow.skid() > 0) {
            double row = 2 * Math.PI * 1.3 * t, w = flow.skid();
            held = held.add(new Vec3(26 + 10 * Math.sin(row + 0.6), 20 + 18 * Math.sin(row), 24 + 20 * Math.sin(row + 0.4)).scale(w));
            for (int j = 0; j < 3; j++) rest[j] += w * (6 + (12 + 3 * j) * Math.sin(row - 0.5 - 0.6 * j) + 2 * Math.sin(2 * Math.PI * 8 * t + j + side));
        }
        double flare = CreatureRig.touchdownFlare(touchdown) * (1 - spread);
        // How far each joint is closed. On its way out of the fold the shoulder goes first, then the elbow, then the hand.
        double flying = beat * (stub ? 0.15 : 0.3) * rise + hold * (0.42 * tuck + 0.34 * soar.flex());
        double[] closed = new double[3];
        for (int j = 0; j < 3; j++) closed[j] = Math.min(1, (1 - smooth(open * 1.4 - 0.2 * j)) * (1 - 0.8 * flare) * (1 - loose * (1 + 0.4 * j)) + flying);

        // Spread in a glide the elbow and the wrist open further than they rest, so that the arm reaches out nearly straight.
        double reach = REACH * hold * (1 - tuck) * (1 - soar.flex()) * (1 - descend);
        closed[0] -= reach;
        closed[1] -= reach;

        Map<String, Vec3> pose = new HashMap<>();
        // Touchdown: the wings open up and back over the body, then settle into the fold.
        pose.put("wing_arm", folded.scale(1 - spread).add(beating.scale(beat)).add(held.scale(hold)).add(new Vec3(-60, 55, 50).scale(flare)).add(new Vec3(0, -72 * flying, 0)));
        for (Joint n : JOINTS) {
            int j = n.group;
            pose.put(n.bone, new Vec3(0, n.fold * closed[j], n.lifts * (bend[j] * beat + rest[j] * hold) + n.apart * closed[j]));
        }
        return pose;
    }

    /**
     * An insect's two pairs of blades, which have no joint past the shoulder. On the ground they lie back over the body, one pair on the other,
     * and quiver now and then. In the air they whirr, the hind pair half a beat behind the front one, and in a glide they are held out and tremble.
     */
    static Map<String, Vec3> bladePose(double t, double moving, double air, double glide, double cycle, int side, double touchdown, double descend, Soar soar) {
        double spread = smooth(Math.min(1, air * 1.5)), flare = CreatureRig.touchdownFlare(touchdown) * (1 - spread);
        double itch = Math.max(0, Math.sin(2 * Math.PI * 0.13 * t) - 0.86) / 0.14; // a short shiver every eight seconds
        double quiver = 3 * itch * Math.sin(2 * Math.PI * 8 * t + side) + 2 * moving * Math.sin(4 * Math.PI * cycle);
        double whirr = 2 * Math.PI * BLADE_BEATS * t, shake = 1.5 * Math.sin(2 * Math.PI * 5 * t + side);
        Map<String, Vec3> pose = new HashMap<>();
        for (int i = 0; i < 2; i++) {
            double ph = whirr - Math.PI * i, back = i == 0 ? 1 : -1;
            Vec3 lying = new Vec3(0, i == 0 ? -94 : -74, 16 - 5 * i + quiver);
            Vec3 beating = new Vec3(14 * Math.cos(ph), 5 * back * Math.cos(ph), 10 + 34 * Math.sin(ph));
            Vec3 held = new Vec3(14 * descend, 4 * back - 22 * soar.tuck(), 7 + 3 * i + shake + 5 * soar.load() + soar.arm() + 14 * descend);
            pose.put(i == 0 ? "wing_arm" : "wing_hind", lying.scale(1 - spread).add(beating.scale(spread * (1 - glide))).add(held.scale(spread * glide)).add(new Vec3(-10, 50, 34).scale(flare)));
        }
        return pose;
    }

    /** Beats a second of an insect's blades. */
    static final double BLADE_BEATS = 8;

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
            if (!b.held().isEmpty()) {
                skin(out, at, b, bones, socket, k, st, lit);
                continue;
            }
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

    /** A piece of skin, pulled along by the three bones that hold its corners, which come before it in the model. */
    private static void skin(List<OrientedBox> out, int[] at, GeoModel.Bone b, Map<String, Xf> bones, CreatureLook.Frame socket, double k, Vec3 st, boolean lit) {
        Vec3 r0 = b.held().get(0).at(), ru = b.held().get(1).at().sub(r0), rv = b.held().get(2).at().sub(r0);
        Vec3[] to = new Vec3[3];
        for (int i = 0; i < 3; i++) {
            GeoModel.Corner h = b.held().get(i);
            Vec3 p = bones.getOrDefault(h.bone(), Xf.ID).apply(h.at()).scale(k);
            to[i] = new Vec3(p.x() * st.x(), p.y() * st.y(), p.z() * st.z());
        }
        Vec3 u = to[1].sub(to[0]), v = to[2].sub(to[0]);
        double all = ru.x() * rv.z() - ru.z() * rv.x();
        // Where a step along the resting model's x, and along its z, goes now.
        Vec3 ax = u.scale(rv.z() / all).sub(v.scale(ru.z() / all)), az = v.scale(ru.x() / all).sub(u.scale(rv.x() / all));
        Vec3 up = az.cross(ax);
        if (up.length() < 0.02 * k * k) return; // folded to a line
        up = up.normalize();
        for (GeoModel.Cube c : b.cubes()) {
            Vec3 d = c.centre().sub(r0), mc = to[0].add(ax.scale(d.x())).add(az.scale(d.z()));
            out.add(OrientedBox.skinned(socket.at(mc.x(), mc.y(), mc.z()), dir(socket, ax), dir(socket, up), dir(socket, az.scale(-1)),
                    c.size().x() * PX / 2, PLANE_HALF, c.size().z() * PX / 2, Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), lit)));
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

    static void leg(List<OrientedBox> out, PartArt art, int[] at, CreatureRig.LegPose leg, BodyMesher.Spine spine, double k, double thick) {
        leg(out, art, at, leg, spine, k, thick, 1, 1, 0, spine.tangentAt(leg.leg().seg()).flatDir());
    }

    /**
     * As above, with the bones {@code thick} times as thick (the leg's Width slider); the foot keeps its size. {@code stout} is how
     * much thicker thigh and shin are made for the body they carry: the haunch is sized to it already, and the foot grows a third as much,
     * and is drawn {@code small} of its size, with its toes held together by {@code fold}. Knee and foot point {@code flat}.
     */
    static void leg(List<OrientedBox> out, PartArt art, int[] at, CreatureRig.LegPose leg, BodyMesher.Spine spine, double k, double thick, double stout, double small, double fold, Vec3 flat) {
        GeoModel.Bone upper = art.geo().bone("ik_upper").orElse(null);
        GeoModel.Bone lower = art.geo().bone("ik_lower").orElse(null);
        GeoModel.Bone foot = art.geo().bone("ik_foot").orElse(null);
        if (upper == null || lower == null || foot == null || upper.cubes().isEmpty() || lower.cubes().isEmpty() || foot.cubes().isEmpty()) {
            BodyMesher.plainLeg(out, leg, spine);
            return;
        }
        int side = leg.leg().side() >= 0 ? 1 : -1;
        double bones = Math.max(0.3, k), s = bones * (2 + stout) / 3 * small;
        GeoModel.Cube sole = foot.cubes().get(0);
        double footH = sole.size().y() * PX * s;
        // The shin ends high enough that its tilted corners never dip below the sole (thick shins on thin feet).
        GeoModel.Cube shin = lower.cubes().get(0);
        double ankleH = Math.max(footH, (shin.size().z() / 2 + 0.5) * PX * bones * stout), bottom = sole.origin().y();
        // What the foot does of its own takes the ankle with it: the heel comes up over the ball of the foot.
        Vec3 outward = Vec3.UP.cross(flat).normalize().scale(side);
        List<GeoModel.Bone> pieces = art.geo().bones().stream().filter(FootMotion::onFoot).toList();
        boolean still = fold <= 0 && leg.tread() == dev.primordia.core.anim.Tread.FLAT || leg.trail() >= 1;
        java.util.Map<String, FootMotion.Turn> tread = still ? java.util.Map.of() : FootMotion.pose(pieces, leg.tread(), PX * s, bottom, fold);
        Vec3 stood = new Vec3(0, bottom + ankleH / (PX * s), 0), up = tread.getOrDefault("ik_foot", FootMotion.Turn.NONE).at(stood).sub(stood).scale(PX * s);
        Vec3 raised = map(up, outward, Vec3.UP, flat).scale(1 - leg.trail()), ankle = leg.foot().add(new Vec3(0, ankleH, 0)).add(raised);
        boolean held = leg.knee().y() < leg.foot().y() + footH; // a foot held up over its knee stands on nothing: raised, it would only go up and up
        for (int i = 0; i < 3 && stout > 1 && !held; i++) { // nor the knuckles and spurs of one made thicker: raised, it tilts more, so again
            List<OrientedBox> tried = new ArrayList<>();
            bone(tried, at, lower, leg.knee(), ankle, flat, side, bones * thick * stout);
            double low = leg.foot().y();
            for (OrientedBox b : tried) low = Math.min(low, b.center().y() - Math.abs(b.ax().y()) * b.hx() - Math.abs(b.ay().y()) * b.hy() - Math.abs(b.az().y()) * b.hz());
            ankle = ankle.add(new Vec3(0, leg.foot().y() - low, 0));
        }
        // The thigh starts 2 px up inside the body so the joint never shows a gap.
        bone(out, at, upper, leg.hip().add(new Vec3(0, 2 * PX, 0)), leg.knee(), flat, side, bones * thick * thigh(upper, art.geo().bone("ik_haunch").orElse(null), stout));
        bone(out, at, lower, leg.knee(), ankle, flat, side, bones * thick * stout);
        art.geo().bone("ik_haunch").ifPresent(haunch -> haunch(out, at, haunch, leg, spine.tangentAt(leg.leg().seg()).flatDir(), side, bones * thick));
        // The foot: model space with the sole's bottom on the ground under the ankle.
        // In a glide the foot swings back about its ankle, toes last.
        double swing = Math.toRadians(140) * leg.trail(), cs = Math.cos(swing), sn = Math.sin(swing);
        Vec3 toes = flat.scale(cs).sub(Vec3.UP.scale(sn)), top = Vec3.UP.scale(cs).add(flat.scale(sn));
        ankle = ankle.sub(raised);
        Vec3 heel = ankle.sub(top.scale(ankle.y() - leg.foot().y()));
        for (GeoModel.Bone piece : pieces) for (GeoModel.Cube c : piece.cubes()) {
            Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
            Vec3 mc = c.centre();
            if (c.rotation().length() > 1e-9) {
                Xf r = Xf.turn(c.rotation(), c.pivot());
                mc = r.apply(mc);
                ex = r.dir(ex);
                ey = r.dir(ey);
                en = r.dir(en);
            }
            FootMotion.Turn own = tread.get(piece.name());
            if (own != null) {
                mc = own.at(mc);
                ex = own.dir(ex);
                ey = own.dir(ey);
                en = own.dir(en);
            }
            Vec3 centre = heel.add(outward.scale(mc.x() * PX * s)).add(top.scale((mc.y() - bottom) * PX * s)).add(toes.scale(-mc.z() * PX * s));
            out.add(OrientedBox.skinned(centre, map(ex, outward, top, toes), map(ey, outward, top, toes), map(en, outward, top, toes),
                    half(c.size().x(), s) + c.inflate() * PX * s, half(c.size().y(), s) + c.inflate() * PX * s, half(c.size().z(), s) + c.inflate() * PX * s,
                    Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false)));
        }
    }

    /** How much thicker a thigh is made when its shin grows {@code stout} times as thick: never so much that it bursts out of its haunch. */
    private static double thigh(GeoModel.Bone upper, GeoModel.Bone haunch, double stout) {
        if (haunch == null || haunch.cubes().isEmpty()) return Math.sqrt(stout);
        Vec3 u = upper.cubes().get(0).size(), h = haunch.cubes().get(0).size();
        return Math.max(1, Math.min(stout, THIGH_IN * Math.min(h.x() / Math.max(1, u.x()), h.z() / Math.max(1, u.z()))));
    }

    /** The most of its haunch's thickness that a thigh takes up. */
    private static final double THIGH_IN = 0.95;

    private static Vec3 map(Vec3 v, Vec3 outward, Vec3 top, Vec3 toes) {
        return outward.scale(v.x()).add(top.scale(v.y())).add(toes.scale(-v.z()));
    }

    /** How much of a thigh's swing its haunch takes part in: the rest of the way it stays with the flank it is grown on. */
    private static final double HAUNCH_SWING = 0.35;

    /** The shoulder or haunch at the top of a leg: placed about the hip, nearly level with the body while the thigh swings under it. */
    private static void haunch(List<OrientedBox> out, int[] at, GeoModel.Bone bone, CreatureRig.LegPose leg, Vec3 flatFwd, int side, double s) {
        Vec3 thigh = leg.hip().sub(leg.knee());
        if (thigh.length() < 1e-6) return;
        Vec3 ay = Vec3.UP.scale(1 - HAUNCH_SWING).add(thigh.normalize().scale(HAUNCH_SWING)).normalize();
        Vec3 az = flatFwd.sub(ay.scale(flatFwd.dot(ay))).normalize(), ax = ay.cross(az).normalize().scale(side);
        for (GeoModel.Cube c : bone.cubes()) {
            riding(out, at, c, leg.hip().add(ay.scale(centreOf(c).y() * PX * s)), ax, ay, az, s);
        }
    }

    static Vec3 centreOf(GeoModel.Cube c) {
        Vec3 mc = c.centre();
        return c.rotation().length() > 1e-9 ? Xf.turn(c.rotation(), c.pivot()).apply(mc) : mc;
    }

    /** A cube at its own size on a limb whose axes are given; {@code on} is the point of the limb's line it is level with. */
    private static void riding(List<OrientedBox> out, int[] at, GeoModel.Cube c, Vec3 on, Vec3 ax, Vec3 ay, Vec3 az, double s) {
        Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1), mc = centreOf(c);
        if (c.rotation().length() > 1e-9) {
            Xf r = Xf.turn(c.rotation(), c.pivot());
            ex = r.dir(ex);
            ey = r.dir(ey);
            en = r.dir(en);
        }
        Vec3 centre = on.add(ax.scale(mc.x() * PX * s)).add(az.scale(-mc.z() * PX * s));
        out.add(OrientedBox.skinned(centre, bmap(ex, ax, ay, az), bmap(ey, ax, ay, az), bmap(en, ax, ay, az),
                half(c.size().x(), s) + c.inflate() * PX * s, half(c.size().y(), s) + c.inflate() * PX * s, half(c.size().z(), s) + c.inflate() * PX * s,
                Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false)));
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
        double w = (main.size().x() + 2 * main.inflate()) * PX * s, dep = (main.size().z() + 2 * main.inflate()) * PX * s;
        out.add(OrientedBox.skinned(top.add(bottom).scale(0.5), ax, ay, az, w / 2, len / 2 + 0.5 * PX, dep / 2,
                Skin.box(at[0] + main.u(), at[1] + main.v(), main.px().x(), main.px().y(), main.px().z(), false)));
        double topY = main.origin().y() + main.size().y(), nominal = Math.max(1, main.size().y());
        for (int i = 1; i < bone.cubes().size(); i++) {
            GeoModel.Cube c = bone.cubes().get(i);
            double f = (topY - centreOf(c).y()) / nominal; // 0 at the joint above, 1 at the joint below
            riding(out, at, c, top.add(bottom.sub(top).scale(f)), ax, ay, az, s);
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

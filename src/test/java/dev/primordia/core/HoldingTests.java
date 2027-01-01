package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Clip;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.HandMoves;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Grasp;
import dev.primordia.core.look.ItemHold;
import dev.primordia.core.part.PartLookup;

/** What a body holds is in its hand or its jaws, whatever its shape and whatever it is doing (docs/holding.md). */
public final class HoldingTests {
    private static final PartLookup PARTS = RealParts.PARTS;
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    /** How far a point is from the nearest thing drawn of it. */
    private static double off(Vec3 p, BodyMesher.Built built) {
        double least = 1e9;
        for (OrientedBox b : built.boxes()) {
            Vec3 d = p.sub(b.center());
            Vec3[] m = b.measures();
            double x = Math.max(0, Math.abs(d.dot(m[0])) - b.hx()), y = Math.max(0, Math.abs(d.dot(m[1])) - b.hy()), z = Math.max(0, Math.abs(d.dot(m[2])) - b.hz());
            least = Math.min(least, Math.sqrt(x * x + y * y + z * z));
        }
        return least;
    }

    /** How many of a hand's fingers go most of the way round a handle in it. */
    private static int wrapped(String arm) {
        var geo = RealParts.art().get(arm).orElseThrow().geo();
        var fist = dev.primordia.core.look.Fist.of(geo);
        int n = 0;
        for (var root : geo.bones()) {
            if (!root.name().matches("grip_[0-8]_0")) continue;
            double turned = 0;
            for (var b : geo.bones()) if (b.name().startsWith(root.name().substring(0, 7))) turned += Math.abs(b.rotation().x() + fist.bends().get(b.name()).x());
            check(turned > 70 && turned < 300, arm + " " + root.name() + " bends round a handle: " + turned);
            n++;
        }
        return n;
    }

    /** What a body does with its hands goes round without a jump, ends where it began, and is the work of one arm. */
    private static void motions() {
        double[] mouth = {1, 0, 0.8, 0.5, 0.2};
        for (boolean arms : new boolean[]{true, false}) {
            double[] to = arms ? mouth : null;
            for (Clip c : new Clip[]{HandMoves.pick(arms, 0), HandMoves.axe(arms), HandMoves.shovel(arms), HandMoves.eat(to), HandMoves.drink(to), HandMoves.poise(arms), HandMoves.draw(arms), HandMoves.level(arms),
                    HandMoves.guard(arms), HandMoves.raise(to)}) for (FightPose.Ch ch : FightPose.Ch.values())
                check(Math.abs(c.at(c.from).get(ch) - c.at(c.end).get(ch)) < 0.12, c.name + " goes round without a jump: " + ch + " " + c.at(c.from).get(ch) + " " + c.at(c.end).get(ch));
            for (Clip c : new Clip[]{HandMoves.slash(arms, false), HandMoves.slash(arms, true), HandMoves.place(arms), HandMoves.toss(arms), HandMoves.hurl(arms), HandMoves.loose(arms)}) for (FightPose.Ch ch : FightPose.Ch.values())
                check(ch == FightPose.Ch.OWN || Math.abs(c.at(c.end).get(ch)) < 1e-6, c.name + " ends at ease: " + ch);
        }
        for (Clip c : new Clip[]{HandMoves.pick(true, 0), HandMoves.axe(true), HandMoves.shovel(true), HandMoves.eat(mouth), HandMoves.drink(mouth), HandMoves.slash(true, false), HandMoves.place(true)}) {
            double main = 0, other = 0;
            for (double t = 0; t < c.end; t += 0.5) {
                main += Math.abs(c.at(t + 0.5).get(FightPose.Ch.ARM) - c.at(t).get(FightPose.Ch.ARM));
                other += Math.abs(c.at(t + 0.5).get(FightPose.Ch.ARM_LEFT) - c.at(t).get(FightPose.Ch.ARM_LEFT));
            }
            check(main > 1.3 * other, c.name + " is the work of one arm: " + main + " " + other);
            FightPose a = c.at(3), b = c.mirrored().at(3);
            check(a.get(FightPose.Ch.ARM) == b.get(FightPose.Ch.ARM_LEFT) && a.get(FightPose.Ch.TWIST) == -b.get(FightPose.Ch.TWIST), c.name + " may be done with the other hand");
        }
    }

    /** What ender arms hold hangs clear of an open hand, before its palm, whatever it is and however the arm is turned. */
    private static void floats() {
        Genome g = RealParts.species(1, 0, 0);
        java.util.List<dev.primordia.core.genome.PartPlacement> on = new java.util.ArrayList<>(g.parts());
        on.removeIf(p -> PARTS.get(p.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.ARM));
        on.add(LookPreview.p("ender_arms", 0.72, 100, true));
        g = g.withParts(on);
        CreatureRig rig = new CreatureRig(g, PARTS);
        CreatureLook look = CreatureLook.build(g, PARTS, rig, RealParts.art());
        for (double ready : new double[]{0, 1}) for (double arm : new double[]{0, 1, 2}) for (ItemHold.Kind kind : ItemHold.Kind.values()) {
            CreatureRig.Motion m = new CreatureRig.Motion(0, 1, 0, 0);
            m = m.withLife(m.life().fighting(FightPose.NONE.with(FightPose.Ch.ROUSED, ready).with(FightPose.Ch.GRIP, 1).with(FightPose.Ch.GRIP_LEFT, 1).with(FightPose.Ch.HAFT, 1)
                    .with(FightPose.Ch.OWN, arm > 0 ? 1 : 0).with(FightPose.Ch.ARM, arm), null));
            CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look.lift());
            Grasp grasp = Grasp.of(g, PARTS, rig, pose, m, 0, look, look.mesh(PARTS, rig, pose, m, 0, FaceInput.NONE));
            for (boolean other : new boolean[]{false, true}) {
                Grasp.Spot s = other ? grasp.left() : grasp.right();
                check(s != null && s.floats() && s.haft().length() == 0, "An ender arm's hand stays open");
                ItemHold.Put p = ItemHold.held(kind, grasp, other, g.maxRadius(), 0, 0);
                Vec3 middle = switch (kind) {
                    case TRIDENT -> p.point(0, -11.5, 0);
                    case SHIELD -> p.point(0, 0, -1);
                    default -> p.point(8, 8, 8);
                };
                Vec3 off = middle.sub(s.at());
                double out = off.dot(s.palm());
                check(out > 0.05 && out < 1.2 && off.sub(s.palm().scale(out)).length() < 1e-6, "A thing floats straight out from the palm: " + kind + " " + out);
            }
        }
    }

    public static void main(String[] args) {
        motions();
        floats();
        int hands = 0, jaws = 0;
        for (int k = 0; k < 40; k++) {
            Genome g = RealParts.species(1 + k / 8, k % 9, k % 4);
            CreatureRig rig = new CreatureRig(g, PARTS);
            CreatureLook look = CreatureLook.build(g, PARTS, rig, RealParts.art());
            RigAnimator an = new RigAnimator().seed(k);
            for (int tick = 0; tick < 24; tick++) {
                boolean swings = tick > 11;
                double attack = swings ? tick % 6 / 6.0 : 0;
                an.holds(true, true);
                an.tick(rig.plan(), g.spineLength(), RigAnimator.Move.walking(0, 0.1, 0, true, 0));
                if (tick % 5 != 0) continue;
                CreatureRig.Motion m = an.motion(0.5f);
                double shut = m.life().fight(FightPose.Ch.GRIP);
                m = m.withLife(m.life().fighting(m.life().fight().with(FightPose.Ch.HAFT, shut).with(FightPose.Ch.HAFT_LEFT, shut), null));
                CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look.lift());
                BodyMesher.Built built = BodyMesher.built(g, PARTS, rig, pose, m, attack, look, FaceInput.NONE);
                Grasp grasp = Grasp.of(g, PARTS, rig, pose, m, attack, look, built.mesh());
                String of = " (species " + k + ", tick " + tick + ")";
                if (grasp.right() != null) {
                    hands++;
                    check(off(grasp.right().at(), built) < 0.16, "What it holds is in its hand" + of + " " + off(grasp.right().at(), built));
                    check(grasp.left() == null || grasp.left().at().x() * grasp.right().at().x() < 0, "Its hands are on either side" + of);
                } else jaws++;
                check(off(grasp.jaws().at(), built) < 0.13, "Or between its jaws" + of + " " + off(grasp.jaws().at(), built));
                check(off(grasp.flank().at(), built) < 0.2, "Or against its side" + of + " " + off(grasp.flank().at(), built));
                for (ItemHold.Kind kind : ItemHold.Kind.values()) for (boolean other : new boolean[]{false, true}) {
                    ItemHold.Put p = ItemHold.held(kind, grasp, other, g.maxRadius(), swings ? 1 : 0, 0.5);
                    Vec3[] a = {p.x(), p.y(), p.z()};
                    for (int i = 0; i < 3; i++) check(Math.abs(a[i].length() - 1) < 1e-6 && Math.abs(a[i].dot(a[(i + 1) % 3])) < 1e-6, "Its axes are square: " + kind + of);
                    check(p.x().cross(p.y()).dot(p.z()) > 0.99, "It isn't a mirror image: " + kind + of);
                    if (!swings && grasp.right() != null && !other && (kind == ItemHold.Kind.TOOL || kind == ItemHold.Kind.STEM))
                        check(p.point(12, 14, 8).y() > p.at().y(), "A tool and a torch stand up in a hand: " + kind + of);
                }
            }
        }
        // A body that eats before anything else of it is known, with each arm there is.
        for (var part : RealParts.ALL.values()) if (part.slot().is(dev.primordia.core.part.PartSlot.ARM)) {
            Genome of = RealParts.species(2, 3, 2);
            var parts = new java.util.ArrayList<>(of.parts());
            parts.removeIf(p -> PARTS.get(p.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.ARM));
            parts.add(new dev.primordia.core.genome.PartPlacement(part.id(), 0.72, 100, Vec3.ZERO, 1, true));
            of = of.withParts(parts);
            CreatureRig rig = new CreatureRig(of, PARTS);
            double[] to = Grasp.toMouth(of, PARTS, rig, CreatureLook.build(of, PARTS, rig, RealParts.art()), HandMoves.EATS);
            check(to != null && to.length == 5, part.id() + " reaches the mouth");
            if (!part.id().contains("arm_pincer")) continue;
            CreatureLook look = CreatureLook.build(of, PARTS, rig, RealParts.art());
            CreatureRig.Motion m = new CreatureRig.Motion(0, 0, 0, 0);
            m = m.withLife(m.life().fighting(FightPose.NONE.with(FightPose.Ch.GRIP, 1).with(FightPose.Ch.HAFT, 1).with(FightPose.Ch.PINCH, 1), null));
            CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look.lift());
            BodyMesher.Built built = BodyMesher.built(of, PARTS, rig, pose, m, 0, look, FaceInput.NONE);
            Grasp.Spot s = Grasp.of(of, PARTS, rig, pose, m, 0, look, built.mesh()).right();
            check(s.tips() && s.haft().length() == 0 && off(s.at(), built) < 0.05, part.id() + " has something small between its tips: " + off(s.at(), built));
            check(off(ItemHold.of(ItemHold.Kind.SMALL, s, ItemHold.Where.HAND, of.maxRadius(), 0, 0).point(13, 8, 8), built) > 0.05, "and it sticks out ahead of them");
        }
        int fingers = 0;
        for (String id : new String[]{"claw", "claw_2", "claw_3", "grasper", "grasper_2", "grasper_3"}) fingers += wrapped("primordia:arm_" + id);
        check(fingers == 18, "Every finger goes round the handle it holds, and not past it: " + fingers);
        check(hands > 20 && jaws > 20, "Bodies with hands and without: " + hands + " " + jaws);
        System.out.println("HoldingTests: " + checks + " checks passed");
    }
}

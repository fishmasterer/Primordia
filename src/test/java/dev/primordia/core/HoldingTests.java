package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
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

    public static void main(String[] args) {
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
        int fingers = 0;
        for (String id : new String[]{"claw", "claw_2", "claw_3", "grasper", "grasper_2", "grasper_3"}) fingers += wrapped("primordia:arm_" + id);
        check(fingers == 18, "Every finger goes round the handle it holds, and not past it: " + fingers);
        check(hands > 20 && jaws > 20, "Bodies with hands and without: " + hands + " " + jaws);
        System.out.println("HoldingTests: " + checks + " checks passed");
    }
}

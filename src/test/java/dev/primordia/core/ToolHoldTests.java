package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.EyeSight;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.KinWear;
import dev.primordia.core.look.ToolHold;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.List;

/** Tools are held clear of the head on every kind of body, and the eyes can be seen from somewhere past all that somebody wears and carries. */
public final class ToolHoldTests {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        ArtLookup art = RealParts.art();
        CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
        int jaws = 0, hands = 0;
        for (int k = 0; k < 36; k++) {
            Genome g = RealParts.species(1 + k / 6, k % 6, k % 3);
            for (Dress.Job job : List.of(Dress.Job.CHIEF, Dress.Job.HEALER, Dress.Job.BUILDER, Dress.Job.HUNTER)) {
                KinWear.Look on = KinWear.dressed(g, Dress.of(job, 0, false, 0xE07020, g.paint().base()));
                CreatureRig rig = new CreatureRig(on.genome(), PARTS);
                CreatureLook look = CreatureLook.build(on.genome(), PARTS, rig, art, on.body());
                CreatureRig.Pose pose = rig.pose(still, CreatureRig.FLAT);
                BodyMesher.Hold hold = dev.primordia.core.look.Grasp.hold(on.genome(), PARTS, rig, pose, still, 0, look);
                String tool = job == Dress.Job.CHIEF ? "tribe_chief_staff" : job == Dress.Job.HEALER ? "tribe_healer_staff" : job == Dress.Job.BUILDER ? "tribe_mallet" : "tribe_spear";
                String of = tool + " with species " + k;
                if (hold.inMouth()) jaws++;
                else hands++;
                double size = KinWear.toolSize(on.genome().maxRadius());
                ToolHold.Held held = ToolHold.of(on.genome(), PARTS, rig, look, tool).now(hold, pose, still);
                Vec3[] lie = held.lie();
                for (int a = 0; a < 3; a++) check(Math.abs(lie[a].length() - 1) < 1e-6 && Math.abs(lie[a].dot(lie[(a + 1) % 3])) < 1e-6, "Its axes are square: " + of);
                check(tool.equals("tribe_chief_staff") && hold.inMouth() || held.at().sub(hold.at()).length() < 0.9, "Not far from the hand or the jaw: " + of);

                // The model itself, against the head: the mouth, the eyes and the skull.
                BodyMesher.Built built = BodyMesher.built(on.genome(), PARTS, rig, pose, still, 0, look, FaceInput.NONE);
                List<OrientedBox> model = KinLineUp.boxes(tool, held, size);
                for (int i = 0; i < built.boxes().size(); i++) {
                    int owner = i < built.owners().size() ? built.owners().get(i) : -1;
                    boolean face = i >= built.mesh().headFrom() && i < built.mesh().headTo() || owner >= 0 && owner < on.genome().parts().size()
                            && PARTS.get(on.genome().parts().get(owner).partId()).filter(d -> d.slot().is(PartSlot.MOUTH) || d.slot().is(PartSlot.EYES)).isPresent();
                    if (face) for (OrientedBox b : model) check(!inside(b, built.boxes().get(i)), "No tool goes through a head: " + of + (hold.inMouth() ? ", jaws, " : ", a hand, ") + (owner < 0 ? "skull" : on.genome().parts().get(owner).partId()));
                }

                EyeSight eyes = EyeSight.of(on.genome(), PARTS, rig, look, tool);
                check(eyes.count() > 0, "Its eyes are found: " + of);
                double best = 0, high = rig.headPoint(false).y();
                for (int turn = 0; turn < 16; turn++) best = Math.max(best, eyes.seen(new Vec3(5 * Math.sin(turn * Math.PI / 8), high + 0.5, 5 * Math.cos(turn * Math.PI / 8))));
                check(best > 0.55, "Its eyes can be seen from somewhere: " + of + " " + best);
                check(eyes.seen(new Vec3(0, high, -6)) < best, "Not from behind as well as that: " + of);
            }
        }
        check(jaws >= 12 && hands >= 12, "Bodies with hands and without: " + hands + " " + jaws);
        System.out.println("ToolHoldTests: " + checks + " checks passed");
    }

    /** Whether the middle line of one box, along its longest side, goes well into another. */
    private static boolean inside(OrientedBox tool, OrientedBox body) {
        Vec3 along = tool.hy() >= tool.hx() && tool.hy() >= tool.hz() ? tool.ay().scale(tool.hy()) : tool.hx() >= tool.hz() ? tool.ax().scale(tool.hx()) : tool.az().scale(tool.hz());
        Vec3[] m = body.measures();
        for (int i = -8; i <= 8; i++) {
            Vec3 d = tool.center().add(along.scale(i / 8.0)).sub(body.center());
            if (Math.abs(d.dot(m[0])) < body.hx() && Math.abs(d.dot(m[1])) < body.hy() && Math.abs(d.dot(m[2])) < body.hz()) return true;
        }
        return false;
    }
}

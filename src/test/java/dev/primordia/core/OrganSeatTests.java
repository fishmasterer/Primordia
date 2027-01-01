package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.EditorGeometry;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** Sky: the organs "cant be placed anywhere on the body, only on the back". Dragged over a limb, a belly, a head or a tail, an organ goes there and stays there as the creature walks. */
final class OrganSeatTests {
    private OrganSeatTests() {}

    private static final PartLookup P = RealParts.PARTS;

    /** The shapes without their paint, which takes long to lay on and doesn't matter here. */
    private static final java.util.Map<String, java.util.Optional<PartArt>> SHAPES = new java.util.HashMap<>();
    private static final ArtLookup ART = id -> SHAPES.computeIfAbsent(id, k -> RealParts.art().get(k)
            .map(a -> new PartArt(a.partId(), a.geo(), new Img(a.geo().textureWidth(), a.geo().textureHeight()), null, null, a.anim())));

    private static BodyMesher.Built drawn(Genome g, CreatureLook look, CreatureRig rig, CreatureRig.Motion m) {
        return BodyMesher.built(g, P, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, FaceInput.NONE);
    }

    static void run() {
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        List<String> off = new ArrayList<>(), loose = new ArrayList<>(), unsaved = new ArrayList<>(), uneven = new ArrayList<>();
        int tried = 0, onLimb = 0, twins = 0;
        for (String kit : HomeBodies.ALL) {
            Genome g = HomeBodies.wear(LookPreview.starter(new Paint(0x5A3E30, 0xC8A878, 0x3A2A28, "solid")), kit, P);
            g = GenomeEdits.addPart(g, P.get("primordia:acid_sac").orElseThrow());
            int organ = g.parts().size() - 1;
            CreatureRig rig = new CreatureRig(g, P);
            CreatureLook look = CreatureLook.build(g, P, rig, ART);
            var pose = rig.pose(still, CreatureRig.FLAT, look.lift());
            var on = drawn(g, look, rig, still);
            check(kit + ": an organ is held anywhere", PartDrag.hold(on, organ) == CreatureLook.Hold.ANYWHERE);
            List<OrientedBox> seen = new ArrayList<>();
            for (int i = 0; i < on.boxes().size(); i++) if (on.owners().get(i) != organ) seen.add(on.boxes().get(i));
            for (int i = 0; i < on.boxes().size(); i += Math.max(1, on.boxes().size() / 12)) {
                int owner = on.owners().get(i);
                boolean limb = owner >= 0 && P.get(g.parts().get(owner).partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent();
                if (i >= look.bodyBoxes() && !limb) continue;
                OrientedBox b = on.boxes().get(i);
                for (Vec3 dir : List.of(new Vec3(-1, 0, 0), new Vec3(0, -1, 0), new Vec3(0, 1, 0), new Vec3(0, 0, -1), new Vec3(0, 0, 1))) {
                    Vec3 from = b.center().sub(dir.scale(20));
                    EditorGeometry.Hit hit = EditorGeometry.raycast(from, dir, seen);
                    if (hit == null) continue;
                    int k = on.boxes().indexOf(seen.get(hit.box())), by = on.owners().get(k);
                    boolean hitLimb = by >= 0 && P.get(g.parts().get(by).partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent();
                    if (k >= look.bodyBoxes() && !hitLimb) continue; // a mouth, an eye or a tail's end is in front
                    OrientedBox under = seen.get(hit.box());
                    double[] half = {under.hx(), under.hy(), under.hz()};
                    java.util.Arrays.sort(half);
                    if (half[0] < 0.02 || half[1] < 0.045) continue; // nothing grows on a fin, a hair or a claw: it goes to the hide beside it
                    tried++;
                    if (hitLimb) onLimb++;
                    var p = PartDrag.to(on, look.bodyBoxes(), pose.spine(), organ, g.parts().get(organ), PartSlot.DETAIL, true, from, dir, false);
                    if (p.offset().length() > GenomeValidator.MAX_OFFSET) unsaved.add(kit);
                    Genome put = GenomeEdits.setPart(g, organ, p);
                    CreatureLook l = CreatureLook.build(put, P, rig, ART);
                    var now = drawn(put, l, rig, still);
                    double near = 9;
                    for (var m : PartDrag.mounts(now, organ)) near = Math.min(near, m.drawn().distanceTo(hit.point()));
                    var both = PartDrag.mounts(now, organ);
                    if (both.size() == 2) {
                        twins++;
                        Vec3 l1 = both.get(0).drawn(), r1 = both.get(1).drawn();
                        if (new Vec3(-l1.x(), l1.y(), l1.z()).distanceTo(r1) > 0.13) uneven.add(String.format("%s box %d %s: %.2f", kit.substring(14), i, dir, new Vec3(-l1.x(), l1.y(), l1.z()).distanceTo(r1)));
                    }
                    if (near > 0.13) off.add(String.format("%s box %d %s: %.2f", kit.substring(14), i, dir, near));
                    // It goes with what it is on: no nearer and no farther in mid stride.
                    if (hitLimb && onLimb % 4 == 0) {
                        var stride = drawn(put, l, rig, new CreatureRig.Motion(0.6, 0.4, 0, 1));
                        var a = PartDrag.mounts(stride, organ).get(0).drawn();
                        double leg = 9;
                        for (int j = 0; j < stride.owners().size(); j++) if (stride.owners().get(j) == by) {
                            OrientedBox q = stride.boxes().get(j);
                            Vec3 d = a.sub(q.center());
                            double x = Math.max(0, Math.abs(d.dot(q.ax())) - q.hx()), y = Math.max(0, Math.abs(d.dot(q.ay())) - q.hy()), z = Math.max(0, Math.abs(d.dot(q.az())) - q.hz());
                            leg = Math.min(leg, Math.sqrt(x * x + y * y + z * z));
                        }
                        if (leg > 0.13) loose.add(String.format("%s: %.2f", kit, leg));
                    }
                }
            }
        }
        check("organs were put on enough spots (" + tried + ", " + onLimb + " on legs)", tried > 150 && onLimb > 30);
        check("an organ goes where it is dragged, on any part of the body: " + off.size() + " of " + tried + " are off " + off.subList(0, Math.min(16, off.size())), off.size() <= tried * 0.02);
        check("and its twin sits alike on the other side: " + uneven.size() + " of " + twins + " do not " + uneven.subList(0, Math.min(16, uneven.size())), uneven.size() <= twins * 0.02);
        check("and a walking leg takes it along: " + loose, loose.isEmpty());
        check("and it can be saved " + unsaved, unsaved.isEmpty());
    }
}

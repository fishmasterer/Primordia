package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.editor.Clearance;
import dev.primordia.core.editor.NoClip;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartSlot;

import java.util.List;
import java.util.Random;

import static dev.primordia.core.CoreTests.check;

/**
 * Sky's ask: a switch that keeps parts from clipping, and "it has to be really good and reliable". So: a part dragged, sized and
 * turned all over a body never ends up in anything, goes just where the mouse is when there is room, and what is built already stays put.
 */
final class NoClipTests {
    private NoClipTests() {}

    private static final CreatureRig.Motion STILL = new CreatureRig.Motion(0, 0, 0, 0);

    private record Set(Genome g, CreatureRig rig, CreatureLook look) {
        static Set of(Genome g) {
            CreatureRig rig = new CreatureRig(g, EditorDragTests.parts);
            return new Set(g, rig, CreatureLook.build(g, EditorDragTests.parts, rig, EditorDragTests.art()));
        }

        NoClip edit(int part) { return new NoClip(g, EditorDragTests.parts, rig, look, part); }

        List<Clearance.Clash> clashes() { return Clearance.clashes(g, EditorDragTests.parts, rig, look); }
    }

    private static Genome body(String kit, String... ids) {
        Genome g = LookPreview.starter(Paint.DEFAULT).withParts(List.of());
        for (String id : ids) g = add(g, id);
        return kit == null ? g : HomeBodies.wear(g, kit, EditorDragTests.parts);
    }

    private static Genome add(Genome g, String id) { return GenomeEdits.addPart(g, EditorDragTests.parts.get("primordia:" + id).orElseThrow()); }

    private static int find(Genome g, String id) {
        for (int i = 0; i < g.parts().size(); i++) if (g.parts().get(i).partId().equals("primordia:" + id)) return i;
        throw new AssertionError(id);
    }

    static void run() {
        for (String kit : new String[]{null, HomeBodies.ALL.get(0), HomeBodies.ALL.get(3)}) for (String id : new String[]{"detail_horns", "arm_claw", "leg_stout", "spark_gland"}) dragged(kit, id);
        sizedAndTurned();
        organOnALeg();
        builtStaysPut();
        madeRoom();
    }

    /** All over the creature, and off it: never in anything, and where the mouse is whenever that is clear. */
    private static void dragged(String kit, String id) {
        String on = (kit == null ? "the plain body" : kit) + ", " + id;
        Genome g = add(body(kit, "leg_stout", "mouth_basic", "eyes_basic", "spikes_back"), id);
        int i = g.parts().size() - 1;
        Set s = Set.of(g);
        PartPlacement home = s.edit(i).settle(g.parts().get(i));
        s = Set.of(GenomeEdits.setPart(g, i, home));
        NoClip edit = s.edit(i);
        check(on + ": has a clear place to begin with", edit.trouble(home) == 0);
        var pose = s.rig.pose(STILL, CreatureRig.FLAT, s.look.lift());
        var drawn = BodyMesher.built(s.g, EditorDragTests.parts, s.rig, pose, STILL, 0, s.look, FaceInput.NONE);
        PartSlot slot = EditorDragTests.parts.get("primordia:" + id).orElseThrow().slot();
        Vec3 dir = new Vec3(-0.8, -0.35, -0.48).normalize(), right = dir.cross(Vec3.UP).normalize(), up = right.cross(dir).normalize();
        Vec3 from = PartDrag.mounts(drawn, i).get(0).drawn();
        NoClip.Spot spot = (x, y) -> PartDrag.to(drawn, s0(drawn), pose.spine(), i, home, slot, kit != null, from.sub(dir.scale(6)).add(right.scale(x)).add(up.scale(y)), dir, false);
        Random r = new Random(7);
        double x = 0, y = 0, tx = 0, ty = 0;
        int held = 0, free = 0;
        for (int k = 0; k < 60; k++) {
            if (k % 15 == 0) {
                Vec3 to = pose.spine().get(r.nextInt(pose.spine().size())).sub(from);
                tx = to.dot(right) + r.nextDouble() - 0.5;
                ty = to.dot(up) + r.nextDouble() - 0.5;
            }
            x += (tx - x) / 6;
            y += (ty - y) / 6;
            PartPlacement p = edit.drag(x, y, spot, null);
            for (int f = 0; f < 200 && edit.more(); f++) p = edit.drag(x, y, spot, null);
            if (p.equals(spot.at(x, y))) free++;
            else {
                held++;
                if (edit.trouble(spot.at(x, y)) == 0 && !edit.more() && k % 15 == 14) check(on + ": goes where there is room", false);
            }
            check(on + ": stays clear at step " + k, edit.trouble(p) == 0);
            check(on + ": stays where it is while the mouse does", edit.more() || edit.drag(x, y, spot, null).equals(p));
        }
        check(on + ": " + free + " moves were free and " + held + " held", free > 0);
    }

    private static int s0(BodyMesher.Built drawn) { return drawn.mesh().bodyBoxes(); }

    private static void sizedAndTurned() {
        Genome g = body(HomeBodies.ALL.get(0), "leg_stout", "mouth_basic", "eyes_basic", "spikes_back", "wing_feather");
        for (String id : new String[]{"spikes_back", "wing_feather", "leg_stout"}) {
            int i = find(g, id);
            Set s = Set.of(g);
            PartPlacement clear = s.edit(i).settle(g.parts().get(i));
            s = Set.of(GenomeEdits.setPart(g, i, clear));
            NoClip edit = s.edit(i);
            for (double size : new double[]{0.5, 0.8, 1.5, 1}) {
                PartPlacement asked = GenomeEdits.withScale(edit.now(), size), p = edit.toward(asked);
                check(id + " at " + size + " is clear", edit.trouble(p) == 0);
                check(id + " goes all the way to " + size + " or something is in the way", p.equals(asked) == (edit.against() == NoClip.NOTHING));
            }
            for (int turn = -90; turn <= 90; turn += 30) {
                PartPlacement p = edit.toward(edit.now().withShape(edit.now().shape().withRoll(turn).withPitch(turn / 2.0)));
                check(id + " turned " + turn + " is clear", edit.trouble(p) == 0);
            }
        }
    }

    /** An organ may grow on a leg and goes with it: that is no overlap, standing or walking, and it doesn't hold the leg. */
    private static void organOnALeg() {
        Genome g = add(body(HomeBodies.ALL.get(0), "leg_stout", "mouth_basic", "eyes_basic"), "spark_gland");
        int i = g.parts().size() - 1, leg = find(g, "leg_stout");
        Set s = Set.of(g);
        var pose = s.rig.pose(STILL, CreatureRig.FLAT, s.look.lift());
        var drawn = BodyMesher.built(g, EditorDragTests.parts, s.rig, pose, STILL, 0, s.look, FaceInput.NONE);
        Vec3 shin = null;
        for (int b = 0; b < drawn.boxes().size() && shin == null; b++) if (drawn.owners().get(b) == leg && drawn.boxes().get(b).center().x() > 0 && drawn.boxes().get(b).center().y() < 0.45 * pose.spine().get(0).y()) shin = drawn.boxes().get(b).center();
        PartPlacement on = PartDrag.to(drawn, s0(drawn), pose.spine(), i, g.parts().get(i), EditorDragTests.parts.get("primordia:spark_gland").orElseThrow().slot(), true, shin.add(new Vec3(6, 0, 0)), new Vec3(-1, 0, 0), false);
        s = Set.of(GenomeEdits.setPart(g, i, on));
        check("the organ is on the leg", s.look.grewOn(i) == leg);
        check("an organ on a leg is clear of it: " + s.clashes(), s.clashes().stream().noneMatch(c -> c.part() == i || c.other() == i));
        check("and can be put there", s.edit(i).trouble(on) == 0);
    }

    /** Two horns in one place: neither moves by itself, one can stay or come out, and neither goes deeper. */
    private static Genome tangled() {
        Genome g = add(body(null, "leg_stout", "mouth_basic", "eyes_basic", "detail_horns"), "horn_single");
        PartPlacement at = g.parts().get(find(g, "detail_horns"));
        int i = g.parts().size() - 1;
        return GenomeEdits.setPart(g, i, new PartPlacement(g.parts().get(i).partId(), at.seg(), at.angleDeg(), at.offset(), 1, at.mirror()));
    }

    private static void builtStaysPut() {
        Set s = Set.of(tangled());
        int i = find(s.g, "horn_single");
        check("two horns in one place are found out", s.clashes().stream().anyMatch(c -> c.part() == i || c.other() == i));
        NoClip edit = s.edit(i);
        PartPlacement was = s.g.parts().get(i);
        double before = edit.trouble(was);
        check("a part that overlaps is left where it is", edit.now().equals(was) && edit.toward(was).equals(was));
        PartPlacement out = GenomeEdits.withSeg(was, 0.3);
        check("it can be moved out", edit.toward(out).equals(out) && edit.trouble(out) == 0 && before > 0);
        check("and not back in", !edit.toward(was).equals(was) && edit.trouble(edit.now()) == 0 && edit.against() >= 0);
        check("a new part goes nowhere it isn't clear", s.edit(i).fresh().homeless() && s.edit(i).fresh().toward(was).equals(was) && !s.edit(i).fresh().clear(was));
    }

    private static void madeRoom() {
        Set s = Set.of(tangled());
        Genome g = NoClip.untangle(s.g, EditorDragTests.parts, s.look);
        check("Make room leaves nothing in anything", Set.of(g).clashes().isEmpty());
        int moved = 0;
        for (int i = 0; i < g.parts().size(); i++) if (!g.parts().get(i).equals(s.g.parts().get(i))) moved++;
        check("and moves one horn only: " + moved, moved == 1);
        Set clear = Set.of(g);
        check("a creature that is clear is left as it is", NoClip.untangle(g, EditorDragTests.parts, clear.look).equals(g));
    }
}

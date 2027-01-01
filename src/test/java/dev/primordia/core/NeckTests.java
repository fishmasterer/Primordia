package dev.primordia.core;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Neck;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.part.HomeBodies;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;

/** Each kind of home body has a neck of its own length, drawn only: nothing a creature is measured by goes by it. */
final class NeckTests {
    private NeckTests() {}

    static void run() {
        double heavy = 0, hunter = 0, grazing = 9, least = 9;
        for (String k : List.of("ape", "woolly", "tank", "brute")) heavy = Math.max(heavy, mean(k));
        for (String k : List.of("stalker", "sabrecat", "crawler")) { hunter = Math.max(hunter, mean(k)); least = Math.min(least, mean(k)); }
        for (String k : List.of("grazer", "strider", "moa", "longneck", "tallneck")) grazing = Math.min(grazing, mean(k));
        check("heavy bodies have short necks, hunters' are longer, and grazers' and tall birds' longer by far", heavy < least && hunter * 1.2 < grazing);
        check("insects and toads have none", neck(body("ant", 1)) == null && neck(body("hopper", 1)) == null);
        Genome deer = body("strider", 1);
        check("two species of a kind differ, and a species keeps its own", neck(deer).length() != neck(body("strider", 2)).length() && neck(deer).equals(neck(body("strider", 1).withParts(deer.parts()))));
        StringBuilder off = new StringBuilder();
        for (String id : HomeBodies.ALL) {
            Genome g = body(id.replace("primordia:kit_home_", ""), 1);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            BodyFit fit = BodyFit.of(g, rig);
            if (Math.abs(fit.height() - BodyFit.of(body("ant", 1), RealParts.PARTS).height()) > 1e-6) off.append(' ').append(id);
        }
        check("a neck changes nobody's height:" + off, off.isEmpty());

        StringBuilder loose = new StringBuilder();
        for (String kind : List.of("strider", "grazer", "stalker")) {
            double still = gap(kind, 0, 0), turned = gap(kind, 0.9, -0.4);
            if (Math.abs(still - turned) > 0.05) loose.append(' ').append(kind).append(still).append("->").append(turned);
        }
        check("a part tried on the neck goes where it is drawn (" + tried() + " off)", tried() < 1e-6);
        check("gills on the neck stay on it when the head turns:" + loose, loose.isEmpty());
    }

    /** How far gills moved up the neck are, tried on the body drawn without them, from where they are on a body drawn with them. */
    private static double tried() {
        Genome g = body("strider", 1);
        List<PartPlacement> low = new ArrayList<>(g.parts()), high = new ArrayList<>(low);
        low.add(new PartPlacement("primordia:gill_slits", 0.5, 60, Vec3.ZERO, 1, true));
        high.add(new PartPlacement("primordia:gill_slits", 0.8, 60, Vec3.ZERO, 1, true));
        Genome from = g.withParts(low), to = g.withParts(high);
        int part = high.size() - 1;
        CreatureRig rig = new CreatureRig(from, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(from, RealParts.PARTS, rig, RealParts.art(), TroopBody.NONE), whole = CreatureLook.build(to, RealParts.PARTS, rig, RealParts.art(), TroopBody.NONE);
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        var pose = rig.pose(still, CreatureRig.FLAT, look.lift());
        var body = look.mesh(RealParts.PARTS, rig, pose, still, 0, FaceInput.NONE);
        Vec3 a = look.tried(to, part, body).mesh(RealParts.PARTS, rig, pose, still, 0, FaceInput.NONE).mounts().get(part).get(0).drawn();
        return a.distanceTo(whole.mesh(RealParts.PARTS, rig, pose, still, 0, FaceInput.NONE).mounts().get(part).get(0).drawn());
    }

    /** How far gills on the neck are from the nearest of the neck's boxes. */
    private static double gap(String kind, double yaw, double pitch) {
        Genome g = body(kind, 1);
        List<PartPlacement> all = new ArrayList<>(g.parts());
        all.add(new PartPlacement("primordia:gill_slits", 0.8, 60, Vec3.ZERO, 1, true));
        g = g.withParts(all);
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art(), TroopBody.NONE);
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT, look.lift()), still, 0, new FaceInput(yaw, pitch, 0, false, false));
        Vec3 at = mesh.mounts().get(all.size() - 1).get(0).drawn();
        double near = 9;
        for (int i = 0; i < mesh.headFrom(); i++) {
            OrientedBox b = mesh.boxes().get(i);
            Vec3 d = at.sub(b.center());
            double x = Math.max(0, Math.abs(d.dot(b.ax())) - b.hx()), y = Math.max(0, Math.abs(d.dot(b.ay())) - b.hy()), z = Math.max(0, Math.abs(d.dot(b.az())) - b.hz());
            near = Math.min(near, Math.sqrt(x * x + y * y + z * z));
        }
        return near;
    }

    private static Neck neck(Genome g) { return new CreatureRig(g, RealParts.PARTS).neck(); }

    /** The usual length for a kind: the mean of many species. */
    private static double mean(String kind) {
        double sum = 0;
        for (int i = 0; i < 40; i++) sum += Neck.of(body(kind, i)).length();
        return sum / 40;
    }

    private static Genome body(String kind, int species) {
        return HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), "primordia:kit_home_" + kind, RealParts.PARTS).withId(new UUID(0x9E3779B97F4A7C15L * (species + 1), species));
    }
}

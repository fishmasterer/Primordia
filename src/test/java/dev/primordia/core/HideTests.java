package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.part.HomeBodies;

import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** A hide or a shell lies over the trunk of whatever body it is on, and leaves the neck bare. */
final class HideTests {
    private HideTests() {}

    static void run() {
        for (String hide : List.of("body_plates", "body_plates_3", "slag_plates_3", "cinder_hide_3", "mammoth_pelt", "torso_shell", "torso_hump", "lithic_shell", "torso_segments")) {
            StringBuilder over = new StringBuilder();
            for (String body : List.of("grazer", "longneck", "runner", "crawler", "beetle")) for (double seg : new double[]{0.2, 0.5, 0.85}) {
                double[] on = lies(body, hide, seg);
                if (on[1] > 0.82 || on[0] < -0.02 || on[1] - on[0] < 0.15) over.append(' ').append(body).append('@').append(seg).append(':').append(Math.round(on[0] * 100)).append('-').append(Math.round(on[1] * 100));
            }
            check(hide + " lies between the tail and the shoulders wherever it is put:" + over, over.isEmpty());
        }
    }

    /** From where to where along the spine a hide reaches. */
    private static double[] lies(String body, String hide, double seg) {
        var parts = RealParts.PARTS;
        Genome g = HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), "primordia:kit_home_" + body, parts);
        g = GenomeEdits.addPart(g, parts.get("primordia:" + hide).orElseThrow());
        int at = g.parts().size() - 1;
        while (!g.parts().get(at).partId().endsWith(hide)) at--;
        var all = new java.util.ArrayList<>(g.parts());
        var p = all.get(at);
        all.set(at, new dev.primordia.core.genome.PartPlacement(p.partId(), seg, p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
        g = g.withParts(all);
        CreatureRig rig = new CreatureRig(g, parts);
        CreatureLook look = CreatureLook.build(g, parts, rig, RealParts.art(), TroopBody.NONE);
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        var pose = rig.pose(still, CreatureRig.FLAT, look.lift());
        var mesh = look.mesh(parts, rig, pose, still, 0, FaceInput.NONE);
        Vec3 from = pose.spine().get(0), way = pose.spine().get(pose.spine().size() - 1).sub(from);
        double full = way.dot(way), lo = 9, hi = -9;
        for (int i = 0; i < mesh.owners().size(); i++) {
            if (mesh.owners().get(i) != at) continue;
            OrientedBox b = mesh.boxes().get(i);
            double mid = b.center().sub(from).dot(way) / full, r = (Math.abs(b.ax().dot(way)) * b.hx() + Math.abs(b.ay().dot(way)) * b.hy() + Math.abs(b.az().dot(way)) * b.hz()) / full;
            lo = Math.min(lo, mid - r);
            hi = Math.max(hi, mid + r);
        }
        return new double[]{lo, hi};
    }
}

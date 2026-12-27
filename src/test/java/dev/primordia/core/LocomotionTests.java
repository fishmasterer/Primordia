package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** Legs, wings, fins and tail tips in the Tidepool look: drawn from art, sized by the slider, posed sensibly. */
final class LocomotionTests {
    private LocomotionTests() {}

    static final ArtLookup ART = LookPreview.classpathArt();

    static List<OrientedBox> boxes(Genome g, CreatureRig.Motion m, double attack) {
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, ART);
        return BodyMesher.build(g, LookPreview.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, attack, look, FaceInput.NONE);
    }

    static double maxY(List<OrientedBox> bs) {
        double y = -1e9;
        for (OrientedBox b : bs) for (int i = 0; i < 8; i++) y = Math.max(y, b.corner(i).y());
        return y;
    }

    /** The club's 7x6x7 px mass. */
    static Vec3 club(List<OrientedBox> bs) {
        double px = 1 / 16.0;
        return bs.stream().filter(b -> Math.abs(b.hx() - 3.5 * px) < 1e-6 && Math.abs(b.hy() - 3 * px) < 1e-6 && Math.abs(b.hz() - 3.5 * px) < 1e-6)
                .findFirst().orElseThrow().center();
    }

    /** The share of two minutes that a tail club is on the move. */
    static double wagging(Genome g, double rest, double happy) {
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, ART);
        Vec3 last = null;
        int moved = 0;
        for (int i = 0; i <= 1200; i++) {
            CreatureRig.Motion m = new CreatureRig.Motion(0, i / 10.0, 0, 0, 1, 0, 0, 0, 0, 0, new dev.primordia.core.anim.Life(0, 0, 0, 0, rest, 0, 1, happy, false));
            Vec3 at = club(BodyMesher.build(g, LookPreview.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0, look, FaceInput.NONE));
            if (last != null && at.sub(last).length() > 0.25 / 16) moved++;
            last = at;
        }
        return moved / 1200.0;
    }

    static double maxAbsX(List<OrientedBox> bs) {
        double x = 0;
        for (OrientedBox b : bs) for (int i = 0; i < 8; i++) x = Math.max(x, Math.abs(b.corner(i).x()));
        return x;
    }

    static double minZ(List<OrientedBox> bs) {
        double z = 1e9;
        for (OrientedBox b : bs) for (int i = 0; i < 8; i++) z = Math.min(z, b.corner(i).z());
        return z;
    }

    static void run() {
        Paint paint = Paint.DEFAULT;
        // Every part drawn from art, no slot shapes left over.
        for (String leg : List.of("leg_fast", "leg_jumper", "leg_armored", "leg_strider", "leg_paddle")) {
            List<PartPlacement> parts = new ArrayList<>(LocomotionSheet.legs(leg));
            Genome g = LocomotionSheet.body(parts, paint);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, ART);
            var mesh = look.mesh(LookPreview.PARTS, rig, rig.pose(LocomotionSheet.still(0), CreatureRig.FLAT), null, 0, FaceInput.NONE);
            double lowest = 1e9;
            for (OrientedBox b : mesh.boxes()) for (int i = 0; i < 8; i++) lowest = Math.min(lowest, b.corner(i).y());
            check(leg + ": feet rest on the ground (lowest " + lowest + ")", Math.abs(lowest) < 0.03);
            check(leg + ": every box is textured", mesh.boxes().stream().allMatch(b -> b.skin() != null));
        }
        List<PartPlacement> stout = LocomotionSheet.legs("leg_stout");
        for (String id : List.of("wing_membrane", "wing_feather", "wing_stub", "fin_dorsal", "fin_side", "fin_tail", "detail_tail_club")) {
            Genome g = LocomotionSheet.body(LocomotionSheet.with(stout, LocomotionSheet.at(id, id.startsWith("wing") ? 0.6 : id.equals("fin_dorsal") ? 0.5 : 0.0,
                    id.startsWith("wing") ? 75 : id.equals("fin_side") ? 95 : 0, id.startsWith("wing") || id.equals("fin_side"))), paint);
            check(id + ": drawn from its art, never a slot shape", boxes(g, LocomotionSheet.walk(0.3), 0).stream().allMatch(b -> b.skin() != null));
        }

        // The size slider works on wings (and the other posed parts).
        Genome small = LocomotionSheet.body(LocomotionSheet.with(stout, new PartPlacement("primordia:wing_membrane", 0.6, 75, Vec3.ZERO, 0.5, true)), paint);
        Genome big = LocomotionSheet.body(LocomotionSheet.with(stout, new PartPlacement("primordia:wing_membrane", 0.6, 75, Vec3.ZERO, 1.5, true)), paint);
        CreatureRig.Motion glide = LocomotionSheet.air(1, 1);
        check("a bigger wing spans wider in a glide", maxAbsX(boxes(big, glide, 0)) > maxAbsX(boxes(small, glide, 0)) + 0.3);

        // Folded wings stay close to the body; beating wings rise above the back.
        Genome winged = LocomotionSheet.body(LocomotionSheet.with(stout, LocomotionSheet.at("wing_membrane", 0.6, 75, true)), paint);
        Genome bare = LocomotionSheet.body(stout, paint);
        double bodyX = maxAbsX(boxes(bare, LocomotionSheet.still(1), 0));
        check("folded wings tuck in along the side", maxAbsX(boxes(winged, LocomotionSheet.still(1), 0)) < bodyX + 0.2);
        double top = 0;
        for (int i = 0; i < 12; i++) top = Math.max(top, maxY(boxes(winged, LocomotionSheet.air(i / 36.0, 0), 0)));
        check("beating wings rise above the folded ones", top > maxY(boxes(winged, LocomotionSheet.still(1), 0)) + 0.3);
        check("a glide holds the wings out level", maxAbsX(boxes(winged, glide, 0)) > bodyX + 0.5);

        // Tail tips sit past the end of the tail and the club swings on an attack.
        Genome clubbed = LocomotionSheet.body(LocomotionSheet.with(stout, LocomotionSheet.at("detail_tail_club", 0.0, 0, false)), paint);
        check("the tail club sits past the tail's end", minZ(boxes(clubbed, LocomotionSheet.still(0), 0)) < minZ(boxes(bare, LocomotionSheet.still(0), 0)) - 0.2);
        // Sky, 27 Dec 2026: "why does it wag its tail even when resting". Only a dream moves the tail of a body that lies down, and a
        // standing one wags now and then.
        double lying = wagging(clubbed, 1, 0), content = wagging(clubbed, 1, 1), standing = wagging(clubbed, 0, 0), happy = wagging(clubbed, 0, 1);
        check("a resting tail lies still, happy or not (" + lying + ", " + content + ")", lying < 0.1 && content < 0.1);
        check("a standing tail wags now and then (" + standing + ")", standing > 0.1 && standing < 0.5);
        check("a happy one wags more (" + happy + ")", happy > standing + 0.15);
        check("the club winds up before the slam", club(boxes(clubbed, LocomotionSheet.still(0), 0.3)).y() > club(boxes(clubbed, LocomotionSheet.still(0), 0)).y() + 0.05);
    }
}

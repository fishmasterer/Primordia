package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** Legs, wings, fins and tail tips in the Tidepool look: drawn from art, sized by the slider, posed sensibly. */
final class LocomotionTests {
    private LocomotionTests() {}

    static final ArtLookup ART = LookPreview.classpathArt();
    /** With every tier. */
    static final ArtLookup REAL = RealParts.art();

    static List<OrientedBox> boxes(Genome g, CreatureRig.Motion m, double attack) { return boxes(g, m, attack, LookPreview.PARTS, ART); }

    static List<OrientedBox> boxes(Genome g, CreatureRig.Motion m, double attack, PartLookup parts, ArtLookup art) {
        CreatureRig rig = new CreatureRig(g, parts);
        CreatureLook look = CreatureLook.build(g, parts, rig, art);
        return BodyMesher.build(g, parts, rig, rig.pose(m, CreatureRig.FLAT), m, attack, look, FaceInput.NONE);
    }

    static double maxY(List<OrientedBox> bs) {
        double y = -1e9;
        for (OrientedBox b : bs) for (int i = 0; i < 8; i++) y = Math.max(y, b.corner(i).y());
        return y;
    }

    /** The club's mass, 8x6x9 in the art, which is drawn at two thirds. */
    static Vec3 club(List<OrientedBox> bs) {
        double px = 1 / 24.0;
        return bs.stream().filter(b -> Math.abs(b.hx() - 4 * px) < 1e-6 && Math.abs(b.hy() - 3 * px) < 1e-6 && Math.abs(b.hz() - 4.5 * px) < 1e-6)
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

    /** The boxes of {@code g} that {@code bare}, the same body without its last part, does not have. */
    static List<OrientedBox> added(Genome g, Genome bare, CreatureRig.Motion m) {
        List<OrientedBox> without = boxes(bare, m, 0, RealParts.PARTS, REAL);
        return boxes(g, m, 0, RealParts.PARTS, REAL).stream().filter(b -> without.stream().noneMatch(o -> o.center().sub(b.center()).length() < 1e-6 && Math.abs(o.hy() - b.hy()) < 1e-6)).toList();
    }

    /** The most that the distance between any two pieces of a fin changes over two seconds, in model pixels. A stiff board gives 0. */
    static double bends(Genome g, Genome bare, java.util.function.DoubleFunction<CreatureRig.Motion> how) {
        List<List<OrientedBox>> frames = new ArrayList<>();
        for (int t = 0; t < 40; t++) frames.add(added(g, bare, how.apply(t / 20.0)));
        double most = 0;
        for (int i = 0; i < frames.get(0).size(); i++) {
            for (int j = 0; j < i; j++) {
                double low = 1e9, high = 0;
                for (List<OrientedBox> fin : frames) {
                    double d = fin.get(i).center().sub(fin.get(j).center()).length() * 16;
                    low = Math.min(low, d);
                    high = Math.max(high, d);
                }
                most = Math.max(most, high - low);
            }
        }
        return most;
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

        // Fins: every tier is drawn from its own art, moves within itself, and goes on the right part of the body when it is clicked on.
        Genome plain = LocomotionSheet.body(stout, paint);
        for (String id : List.of("fin_dorsal", "fin_dorsal_2", "fin_dorsal_3", "fin_side", "fin_side_2", "fin_side_3", "fin_flipper")) {
            Genome g = GenomeEdits.addPart(plain, RealParts.PARTS.get("primordia:" + id).orElseThrow());
            PartPlacement p = g.parts().get(g.parts().size() - 1);
            boolean back = id.startsWith("fin_dorsal");
            check(id + ": goes on the " + (back ? "back" : "flanks, as a pair"), p.seg() > 0.3 && p.seg() < 0.8 && p.mirror() != back && (back ? p.angleDeg() == 0 : p.angleDeg() > 60 && p.angleDeg() < 130));
            Genome one = back ? g : GenomeEdits.setPart(g, g.parts().size() - 1, new PartPlacement(p.partId(), p.seg(), p.angleDeg(), p.offset(), p.scale(), false));
            check(id + ": drawn from its art", boxes(one, LocomotionSheet.swim(0.3), 0, RealParts.PARTS, REAL).stream().allMatch(b -> b.skin() != null));
            double swims = bends(one, plain, LocomotionSheet::swim), stands = bends(one, plain, LocomotionSheet::still);
            check(id + ": bends as it swims, more than standing about (" + swims + ", " + stands + ")", swims > 0.3 && swims > stands);
        }

        // Long tail ends and great wings stay out of the ground on the lowest wild bodies, in every tier; they used to go two blocks in.
        for (String id : List.of("tail_fins", "tail_fins_4", "tail_blade_4", "detail_tail_club_4", "wing_great_4", "wing_dragon_4")) {
            double low = 0;
            for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
                Genome wild = RealParts.species(82, row, i);
                wild = wild.withParts(wild.parts().stream().filter(p -> !p.partId().contains("tail") && !p.partId().contains("wing_") && !p.partId().contains("fin_")).toList());
                Genome g = GenomeEdits.addPart(wild, RealParts.PARTS.get("primordia:" + id).orElseThrow());
                for (double crouch : new double[]{0, 1})
                    for (OrientedBox b : added(g, wild, new CreatureRig.Motion(0, 1, 0, 0, 1, 0, 0, crouch, 0, 0)))
                        for (int c = 0; c < 8; c++) low = Math.min(low, b.corner(c).y());
            }
            check(id + ": keeps out of the ground on every wild body (" + low + ")", low > -0.2);
        }
    }
}

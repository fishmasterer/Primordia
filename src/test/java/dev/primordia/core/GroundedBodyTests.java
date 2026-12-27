package dev.primordia.core;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.diorama.Stage;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static dev.primordia.core.CoreTests.check;

/**
 * Sky's playtest: "half of the body is in the water". A swimmer with a bent back was sunk into the sea floor of the editor.
 * Whatever a player builds, all of it is over the ground.
 */
final class GroundedBodyTests {
    private GroundedBodyTests() {}

    private static final PartLookup PARTS = RealParts.PARTS;
    private static final dev.primordia.core.look.ArtLookup ART = RealParts.art();
    private static final CreatureRig.Motion REST = new CreatureRig.Motion(0, 0, 0, 0);

    static void run() {
        anyDesignShowsWhole();
        nothingSinksWhileItIsBent();
        aDipDoesNotPressItIn();
        standingBodiesStayAsTheyWere();
        nobodyWalksOnAir();
        fliersDoNotStand();
        aStraightBodyLiesOnItsBelly();
        eyesStayOverTheGround();
        swimmersHangInTheWater();
    }

    /** The lowest of a body at a moment: of its legs, and of all the rest. */
    private record Low(double legs, double rest) {}

    private static Low low(Genome g, CreatureRig.Motion m, boolean lifted) {
        CreatureRig rig = new CreatureRig(g, PARTS);
        CreatureLook look = CreatureLook.build(g, PARTS, rig, ART);
        return low(g, rig, look, m, lifted ? look.lift() : 0);
    }

    private static Low low(Genome g, CreatureRig rig, CreatureLook look, CreatureRig.Motion m, double lift) {
        var drawn = BodyMesher.built(g, PARTS, rig, rig.pose(m, CreatureRig.FLAT, lift), m, 0, look, FaceInput.NONE);
        double legs = Double.MAX_VALUE, rest = Double.MAX_VALUE;
        for (int i = 0; i < drawn.boxes().size(); i++) {
            OrientedBox b = drawn.boxes().get(i);
            double y = Double.MAX_VALUE;
            for (int c = 0; c < 8; c++) y = Math.min(y, b.corner(c).y());
            int of = drawn.owners().get(i);
            if (of >= 0 && PARTS.get(g.parts().get(of).partId()).orElseThrow().slot().is(PartSlot.LEG)) legs = Math.min(legs, y);
            else rest = Math.min(rest, y);
        }
        return new Low(legs, rest);
    }

    private static Genome body(List<PartPlacement> parts, double length, double... radiusAndBend) {
        List<SpineSegment> s = new ArrayList<>();
        int n = radiusAndBend.length / 2;
        for (int i = 0; i < n; i++) s.add(new SpineSegment(i / (n - 1.0), radiusAndBend[2 * i], radiusAndBend[2 * i + 1]));
        return new Genome(Genome.CURRENT_FORMAT, new java.util.UUID(1, 2), "Test", new java.util.UUID(3, 4), s, length, parts, Paint.DEFAULT, 1, 0);
    }

    private static PartPlacement p(String id, double seg, double angle, boolean mirror) { return LookPreview.p(id, seg, angle, mirror); }

    /** Much like the one in Sky's picture: no legs, a hollow back, a big head hanging down and two tail fins. */
    private static Genome skyosaurus(double bend) {
        return body(List.of(p("mouth_basic", 1, 0, false), p("eyes_basic", 0.95, 40, true), p("fin_tail", 0, 0, false), p("tail_fins", 0, 0, false)),
                1.5, 0.2, -bend, 0.24, -bend, 0.4, bend * 0.3);
    }

    private static void anyDesignShowsWhole() {
        Random r = new Random(27);
        List<String> under = List.of("spikes_back", "fin_dorsal", "detail_sail", "detail_quills", "torso_keel", "torso_belly", "arm_claw", "fin_side");
        double worst = 0, before = 0;
        int legless = 0;
        for (int i = 0; i < 400; i++) {
            List<PartPlacement> ps = new ArrayList<>(List.of(p(r.nextBoolean() ? "mouth_basic" : "mouth_tusks", 1, 0, false), p("eyes_basic", 0.95, 40, true)));
            boolean legs = i % 3 == 0;
            if (legs) ps.add(p("leg_stout", 0.2 + r.nextDouble() * 0.6, 90, true));
            else legless++;
            if (r.nextBoolean()) ps.add(p("fin_tail", 0, 0, false));
            for (int k = r.nextInt(4); k > 0; k--)
                ps.add(new PartPlacement("primordia:" + under.get(r.nextInt(under.size())), r.nextDouble(), 120 + r.nextInt(121), Vec3.ZERO, 0.6 + r.nextDouble() * 1.4, r.nextBoolean()));
            int n = 3 + r.nextInt(4);
            double[] s = new double[2 * n];
            for (int k = 0; k < n; k++) {
                s[2 * k] = GenomeEdits.MIN_RADIUS + r.nextDouble() * (GenomeEdits.MAX_RADIUS - GenomeEdits.MIN_RADIUS);
                s[2 * k + 1] = (r.nextDouble() * 2 - 1) * GenomeEdits.MAX_PITCH;
            }
            Genome g = body(ps, GenomeEdits.MIN_LENGTH + r.nextDouble() * (GenomeEdits.MAX_LENGTH - GenomeEdits.MIN_LENGTH), s);
            if (i % 4 == 1) g = HomeBodies.wear(g, HomeBodies.ALL.get(r.nextInt(HomeBodies.ALL.size())), PARTS);
            worst = Math.min(worst, low(g, REST, true).rest);
            before = Math.min(before, low(g, REST, false).rest);
        }
        check("the designs are hard ones: by their spines alone some would sink (" + before + ")", before < -0.3 && legless > 200);
        check("all of any design is over the ground (" + worst + ")", worst > -1e-6);
    }

    /** Every step of a drag that bends or stretches a body, with nothing jumping on the way. */
    private static void nothingSinksWhileItIsBent() {
        double was = Double.NaN, jump = 0, worst = 0;
        for (double bend = -GenomeEdits.MAX_PITCH; bend <= GenomeEdits.MAX_PITCH; bend += 2) {
            Genome g = skyosaurus(bend);
            worst = Math.min(worst, low(g, REST, true).rest);
            double mid = new CreatureRig(g, PARTS).highest() / 2;
            if (!Double.isNaN(was)) jump = Math.max(jump, Math.abs(mid - was));
            was = mid;
        }
        for (double length = GenomeEdits.MIN_LENGTH; length <= GenomeEdits.MAX_LENGTH; length += 0.05) worst = Math.min(worst, low(GenomeEdits.stretch(skyosaurus(70), length / 1.5), REST, true).rest);
        check("none of it sinks while it is bent and stretched (" + worst + ")", worst > -1e-6);
        check("and the view follows smoothly (" + jump + ")", jump < 0.08);
    }

    private static void aDipDoesNotPressItIn() {
        Genome g = skyosaurus(60);
        CreatureRig rig = new CreatureRig(g, PARTS);
        for (double t = 0; t < 8; t += 0.25) for (double moving = 0; moving <= 1; moving++) {
            var pose = rig.pose(new CreatureRig.Motion(t, t, 0, moving), CreatureRig.FLAT);
            check("breathing and slithering keep its spine over the ground", spineLow(rig, pose, 0) > -1e-3);
        }
        for (double crouch = 0; crouch <= 1; crouch += 0.25) {
            var pose = rig.pose(new CreatureRig.Motion(0, 1, 0, 0, 1, 0, 0, crouch, crouch, 0, Life.NONE), CreatureRig.FLAT);
            check("so does lying low", spineLow(rig, pose, 0) > -1e-3);
        }
        var hill = rig.pose(REST, (x, z) -> 2 + 0.3 * z);
        check("and on a hillside it lies along the slope", spineLow(rig, hill, 0.3) > 2 - 1e-3 && spineLow(rig, hill, 0.3) < 2.2);
    }

    private static double spineLow(CreatureRig rig, CreatureRig.Pose pose, double slope) {
        double low = Double.MAX_VALUE;
        for (int i = 0; i <= 8; i++) low = Math.min(low, pose.spine().get(i).y() - slope * pose.spine().get(i).z() - rig.radiusAt(i / 8.0));
        return low;
    }

    private static void standingBodiesStayAsTheyWere() {
        int raised = 0, all = 0;
        for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(20261216L, row, i);
            CreatureRig rig = new CreatureRig(g, PARTS);
            CreatureLook look = CreatureLook.build(g, PARTS, rig, ART);
            all++;
            if (look.lift() > 0.01) raised++;
            Low low = low(g, rig, look, REST, look.lift());
            check(g.name() + ": its feet are on the ground and nothing else is in it (" + low + ")", Math.abs(low.legs) < 0.03 && low.rest > -1e-6);
        }
        check("nearly all the wild's bodies stand as they did (" + raised + " of " + all + " raised)", raised <= 2);
        // One whose head hangs under its feet is raised, and its feet stay down as far as its legs reach.
        Genome g = body(List.of(p("mouth_basic", 1, 0, false), p("leg_stout", 0.3, 90, true)), 1.2, 0.25, 0, 0.35, -80, 0.35, -80);
        Low low = low(g, REST, true);
        check("a head bent down to the ground doesn't go into it (" + low + ")", low(g, REST, false).rest < -0.02 && low.rest > -1e-6);
    }

    /**
     * Sky's playtest of 0.42.0: "that dude walking on air". A body raised for the wings or arms that hang under it kept its short legs,
     * and its feet left the ground with it. The wild, with one more part as an alpha has, on the flat and on slopes, standing and walking.
     */
    private static void nobodyWalksOnAir() {
        List<String> hung = List.of("arm_scythe", "arm_pincer", "arm_claw", "wing_feather", "wing_membrane");
        List<CreatureRig.GroundHeight> lands = List.of(CreatureRig.FLAT, (x, z) -> 0.3 * z, (x, z) -> -0.3 * z, (x, z) -> 0.3 * x);
        double worst = 0, most = 0;
        String who = "";
        for (int world = 0; world < 4; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = GenomeEdits.addPart(RealParts.species(20261216L + world, row, i), RealParts.ALL.get("primordia:" + hung.get((world + row + i) % hung.size())));
            CreatureRig rig = new CreatureRig(g, PARTS);
            double lift = CreatureLook.build(g, PARTS, rig, ART).lift();
            most = Math.max(most, lift);
            for (CreatureRig.GroundHeight land : lands) for (double cycle = 0; cycle < 1; cycle += 0.1) for (int moving = 0; moving <= 1; moving++) {
                for (var leg : rig.pose(new CreatureRig.Motion(cycle, 0, 0, moving), land, lift).legs()) {
                    double off = Math.abs(leg.foot().y() - land.at(leg.foot().x(), leg.foot().z()));
                    if (!leg.planted() || off <= worst) continue;
                    worst = off;
                    who = g.name();
                }
            }
        }
        check("some of them are raised a good deal (" + most + ")", most > 0.2);
        check("a foot that is down is on the ground (" + who + " is " + worst + " off it)", worst < 0.02);
    }

    /** One that is up in the air doesn't look as if it stood there: its legs are drawn up, however long they are. */
    private static void fliersDoNotStand() {
        Genome g = GenomeEdits.addPart(body(List.of(p("mouth_basic", 1, 0, false), p("leg_stout", 0.5, 90, true), p("wing_feather", 0.6, 75, true)), 1.2, 0.2, 0, 0.25, 0, 0.2, 0),
                RealParts.ALL.get("primordia:arm_scythe"));
        CreatureRig rig = new CreatureRig(g, PARTS);
        double lift = CreatureLook.build(g, PARTS, rig, ART).lift();
        for (double glide = 0; glide <= 1; glide++) {
            var stands = rig.pose(REST, CreatureRig.FLAT, lift).legs().get(0);
            var flies = rig.pose(new CreatureRig.Motion(0, 0, 0, 1, 1, 1, 0, 0, 0, glide), CreatureRig.FLAT, lift).legs().get(0);
            double down = stands.hip().y() - stands.foot().y(), up = flies.hip().y() - flies.foot().y();
            check("in the air its legs are drawn up (" + up + " of " + down + ")", up < 0.8 * down);
        }
    }

    private static void aStraightBodyLiesOnItsBelly() {
        for (double[] ends : new double[][]{{0.2, 0.2}, {0.15, 0.5}, {0.5, 0.15}}) {
            Low low = low(body(List.of(p("mouth_basic", 1, 0, false)), 1.4, ends[0], 0, 0.4, 0, ends[1], 0), REST, true);
            check("a straight body touches the ground and doesn't hover (" + low.rest + ")", Math.abs(low.rest) < 1e-6);
        }
    }

    /** The server and the camera know only the spine: it is over the ground there too. */
    private static void eyesStayOverTheGround() {
        for (double bend = -GenomeEdits.MAX_PITCH; bend <= GenomeEdits.MAX_PITCH; bend += 10) {
            Genome g = skyosaurus(bend);
            CreatureRig rig = new CreatureRig(g, PARTS);
            double low = Double.MAX_VALUE;
            for (int i = 0; i <= 32; i++) low = Math.min(low, rig.spinePoint(i / 32.0).y() - rig.radiusAt(i / 32.0));
            check("the spine itself lies on the ground (" + low + ")", Math.abs(low) < 1e-6);
            BodyFit fit = BodyFit.of(g, rig);
            check("and its height covers it", fit.height() >= Math.min(BodyFit.MAX_HEIGHT, rig.highest() * fit.scale()) - 1e-6);
        }
    }

    private static void swimmersHangInTheWater() {
        for (double t = 0; t < 12; t += 0.1) check("a swimmer hangs over the sea floor, never on it", Stage.afloat(t) > 0.2 && Stage.afloat(t) < 0.4);
        var light = dev.primordia.core.diorama.StageLight.of(dev.primordia.core.diorama.Setting.SEABED, dev.primordia.core.diorama.Daylight.DAY);
        int lit = light.land(Vec3.ZERO, 1, List.of()), r = (lit >> 16 & 255) * 219 / 255, g = (lit >> 8 & 255) * 207 / 255, b = (lit & 255) * 163 / 255;
        check("sand on the sea floor looks like sand, not water (" + r + ", " + g + ", " + b + ")", r >= g && g > b + 20);
    }
}

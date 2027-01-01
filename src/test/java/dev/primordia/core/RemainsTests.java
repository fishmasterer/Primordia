package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.remains.BodyPieces;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.core.remains.RemainsRules.Family;
import dev.primordia.core.remains.RemainsRules.Rank;
import dev.primordia.core.remains.RemainsRules.Zone;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;
import static dev.primordia.core.CoreTests.genome;
import static dev.primordia.core.CoreTests.place;

/** Creature loot, step 1: Remains, zones, families and takes. Run from CoreTests. */
final class RemainsTests {
    private RemainsTests() {}

    static PartDefinition part(String id, PartSlot slot, int cost, String family) {
        return new PartDefinition("primordia:" + id, slot, 4, cost, Stats.ZERO, Set.of(), 0.5, Diet.NONE, UnlockRule.NONE,
                null, List.of(), null, family);
    }

    static final PartLookup PARTS;
    static {
        Map<String, PartDefinition> m = new HashMap<>();
        for (PartDefinition d : List.of(part("mouth_fangs", PartSlot.MOUTH, 20, ""), part("eyes_glow", PartSlot.EYES, 10, ""),
                part("leg_stout", PartSlot.LEG, 15, ""), part("body_plates", PartSlot.BODY, 30, "plate"),
                part("detail_tail_club", PartSlot.DETAIL, 25, "quill"), part("wing_feather", PartSlot.WING, 30, ""),
                part("fin_side", PartSlot.FIN, 10, ""), part("cinder_hide", PartSlot.BODY, 20, ""), part("detail_horns", PartSlot.DETAIL, 12, "horn")))
            m.put(d.id(), d);
        PARTS = PartLookup.of(m);
    }

    static PartDefinition def(String id) { return PARTS.get("primordia:" + id).orElseThrow(); }

    /** A dead body is aimed at where it is seen to lie, over on its flank, and not where it stood. */
    private static void lying() {
        for (Genome g : BonesSheet.bodies()) for (float yaw : new float[]{0, 90, 217}) {
            var rig = new dev.primordia.core.anim.CreatureRig(g, BonesSheet.PARTS);
            var body = dev.primordia.core.remains.LyingBody.plain(g, BonesSheet.PARTS, rig, false, 1.5, yaw);
            var mid = body.middle();
            double r = Math.toRadians(yaw);
            var nose = new dev.primordia.core.anim.Vec3(-Math.sin(r), 0, Math.cos(r));
            var side = new dev.primordia.core.anim.Vec3(-Math.cos(r), 0, -Math.sin(r));
            check("lying: it lies to its right side of where it stood", mid.dot(side) > 0.5 * 1.5 * rig.bodyHeight());
            var box = body.bounds();
            check("lying: on the ground, lower than it is long", box[0].y() > -1 && mid.y() < 1.5 * (g.maxRadius() + 0.3));
            var up = new dev.primordia.core.anim.Vec3(0, 9, 0);
            var met = body.meets(mid.add(up), mid.sub(up));
            check("lying: a look down at its middle touches it", met != null && met.y() > mid.y());
            check("lying: its middle is its middle", Zone.ofSeg(body.seg(met)) == Zone.MIDDLE);
            double half = 1.5 * g.spineLength() * 0.45;
            check("lying: its head end is the head", Zone.ofSeg(body.seg(mid.add(nose.scale(half)))) == Zone.HEAD);
            check("lying: its tail end is the rear", Zone.ofSeg(body.seg(mid.sub(nose.scale(half)))) == Zone.REAR);
            var off = side.scale(-1.5 * rig.bodyHeight() - 4);
            check("lying: a look at bare ground goes by", body.meets(off.add(up), off.sub(up)) == null);
        }
    }

    /** Old bones: any body leaves some, on the ground, of its own size, and the same ones each time. */
    private static void skeletons() {
        for (Genome g : BonesSheet.bodies()) {
            var rig = new dev.primordia.core.anim.CreatureRig(g, BonesSheet.PARTS);
            var laid = dev.primordia.core.remains.Skeleton.lay(g, BonesSheet.PARTS, rig, null);
            check("bones: enough of them, and not too many to draw", laid.boxes().size() > 40 && laid.boxes().size() < 260);
            check("bones: all on the ground", laid.boxes().stream().allMatch(b -> b.center().y() > -0.1 && b.center().y() < 1.6 * g.maxRadius() + 0.5));
            check("bones: as long as the body was", laid.length() > g.spineLength() && laid.length() < g.spineLength() * 4);
            check("bones: the same each time", laid.equals(dev.primordia.core.remains.Skeleton.lay(g, BonesSheet.PARTS, rig, null)));
        }
        check("bones: a horn stays, an eye doesn't", dev.primordia.core.remains.Skeleton.keeps(def("detail_horns")) && !dev.primordia.core.remains.Skeleton.keeps(def("eyes_glow")));
    }

    static void run() {
        skeletons();
        lying();
        // Used up (playtest: emptied and fed-on bodies stayed)
        check("remains: taken and fed on crumbles", RemainsRules.spent(0, RemainsRules.BITES - 1));
        check("remains: eaten clean with no takes crumbles", RemainsRules.spent(0, 0));
        check("remains: takes gone but never fed on stays for a meat-eater", !RemainsRules.spent(0, RemainsRules.BITES));
        check("remains: takes left keeps the body", !RemainsRules.spent(1, 0));
        // Takes
        check("remains: an ordinary creature gives 1 take", RemainsRules.takes(Rank.ORDINARY, false) == 1);
        check("remains: alpha 2, giant and apex 3", RemainsRules.takes(Rank.ALPHA, false) == 2
                && RemainsRules.takes(Rank.GIANT, false) == 3 && RemainsRules.takes(Rank.APEX, false) == 3);
        check("remains: a clean kill adds one take", RemainsRules.takes(Rank.ORDINARY, true) == 2 && RemainsRules.takes(Rank.APEX, true) == 4);

        // Families
        check("remains: a part file's family wins", RemainsRules.familyOf(def("detail_tail_club")) == Family.QUILL
                && RemainsRules.familyOf(def("body_plates")) == Family.PLATE && RemainsRules.familyOf(def("detail_horns")) == Family.HORN);
        check("remains: without one, the slot decides", RemainsRules.familyOf(def("mouth_fangs")) == Family.FANG
                && RemainsRules.familyOf(def("eyes_glow")) == Family.GLAND && RemainsRules.familyOf(def("leg_stout")) == Family.CLAW
                && RemainsRules.familyOf(def("wing_feather")) == Family.FEATHER && RemainsRules.familyOf(def("cinder_hide")) == Family.HIDE);
        check("remains: an unknown family line falls back on the slot", RemainsRules.familyOf(part("odd", PartSlot.LEG, 1, "sparkle")) == Family.CLAW);
        check("remains: family ids parse both ways", Family.parse("feather").orElseThrow() == Family.FEATHER && Family.parse(" PLATE ").isPresent());

        // Drops
        Random rng = new Random(7);
        boolean allSome = true, onlyVanilla = true;
        for (PartDefinition d : List.of(def("mouth_fangs"), def("eyes_glow"), def("leg_stout"), def("body_plates"),
                def("detail_tail_club"), def("wing_feather"), def("fin_side"), def("cinder_hide"), def("detail_horns"))) {
            for (int i = 0; i < 50; i++) {
                var drops = RemainsRules.drops(d, false, rng);
                allSome &= !drops.isEmpty();
                for (var x : drops) onlyVanilla &= x.item().startsWith("minecraft:") && x.count() > 0;
            }
        }
        check("remains: every take gives at least one vanilla item", allSome);
        check("remains: takes give only vanilla items, never empty stacks", onlyVanilla);
        check("remains: fins give prismarine, cinder hide magma cream, glow eyes glow ink",
                RemainsRules.drops(def("fin_side"), false, rng).get(0).item().equals("minecraft:prismarine_shard")
                && RemainsRules.drops(def("cinder_hide"), false, rng).get(0).item().equals("minecraft:magma_cream")
                && RemainsRules.drops(def("eyes_glow"), false, rng).get(0).item().equals("minecraft:glow_ink_sac"));
        check("remains: fire burns hide and feathers away", RemainsRules.drops(def("wing_feather"), true, rng).isEmpty()
                && RemainsRules.drops(def("cinder_hide"), true, rng).isEmpty());
        check("remains: fire leaves bone and plate", !RemainsRules.drops(def("mouth_fangs"), true, rng).isEmpty()
                && !RemainsRules.drops(def("body_plates"), true, rng).isEmpty());

        // Samples
        check("remains: the maker of an ordinary kill can roll a sample", RemainsRules.sampleFromTake(true, Rank.ORDINARY, false, 0.1, 0.3));
        check("remains: the sample keeps its 30% chance", !RemainsRules.sampleFromTake(true, Rank.ORDINARY, false, 0.31, 0.3));
        check("remains: found remains give no sample", !RemainsRules.sampleFromTake(false, Rank.ORDINARY, false, 0.0, 0.3));
        check("remains: alphas and bigger keep their own sample drops, no extra", !RemainsRules.sampleFromTake(true, Rank.ALPHA, false, 0.0, 0.3)
                && !RemainsRules.sampleFromTake(true, Rank.APEX, false, 0.0, 0.3));
        check("remains: a burned part gives no sample", !RemainsRules.sampleFromTake(true, Rank.ORDINARY, true, 0.0, 0.3));

        // Zones
        Genome g = genome(List.of(place("primordia:mouth_fangs", 1.0, 0, 1, false), place("primordia:eyes_glow", 0.9, 0, 1, false),
                place("primordia:body_plates", 0.5, 0, 1, false), place("primordia:leg_stout", 0.45, 90, 1, true),
                place("primordia:detail_tail_club", 0.0, 0, 1, false)));
        var zones = RemainsRules.zoneParts(g, PARTS);
        check("remains: the head gives its most valuable part", zones.get(Zone.HEAD).equals("primordia:mouth_fangs"));
        check("remains: the middle gives its most valuable part", zones.get(Zone.MIDDLE).equals("primordia:body_plates"));
        check("remains: the rear gives the tail club", zones.get(Zone.REAR).equals("primordia:detail_tail_club"));
        Genome headless = genome(List.of(place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:detail_tail_club", 0.1, 0, 1, false)));
        var hz = RemainsRules.zoneParts(headless, PARTS);
        check("remains: an empty zone gets the nearest part, so no look is wasted", hz.size() == 3
                && hz.get(Zone.HEAD).equals("primordia:leg_stout") && hz.get(Zone.REAR).equals("primordia:detail_tail_club"));
        check("remains: a body with no known parts has no zones", RemainsRules.zoneParts(genome(List.of(place("addon:mystery", 0.5, 0, 1, false))), PARTS).isEmpty());


        pieces();
        balance();
    }

    static void pieces() {
        // When a take teaches a piece
        check("piece: a clean kill of your own gives a Taken piece",
                BodyPieces.fromTake(true, Rank.ORDINARY, true, false).orElseThrow() == BodyPieces.Stamp.TAKEN);
        check("piece: a rough kill of an ordinary creature gives none",
                BodyPieces.fromTake(true, Rank.ORDINARY, false, false).isEmpty());
        check("piece: an alpha or bigger always gives one to its hunter",
                BodyPieces.fromTake(true, Rank.ALPHA, false, false).isPresent()
                && BodyPieces.fromTake(true, Rank.APEX, false, false).isPresent());
        check("piece: someone else's alpha gives a Found piece, their ordinary kill none",
                BodyPieces.fromTake(false, Rank.ALPHA, false, false).orElseThrow() == BodyPieces.Stamp.FOUND
                && BodyPieces.fromTake(false, Rank.ORDINARY, true, false).isEmpty());
        check("piece: a burned part gives none", BodyPieces.fromTake(true, Rank.APEX, true, true).isEmpty());

        // The body outline
        Genome g = genome(List.of(place("primordia:mouth_fangs", 1.0, 0, 1, false), place("primordia:leg_stout", 0.4, 90, 1, true),
                place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:detail_tail_club", 0.0, 0, 1, false)));
        var outline = BodyPieces.outline(g);
        check("piece: the outline has each part once", outline.equals(List.of("primordia:mouth_fangs", "primordia:leg_stout", "primordia:detail_tail_club")));
        Genome tiered = genome(List.of(place("primordia:mouth_fangs_2", 1.0, 0, 1, false)));
        check("piece: a refined part counts as its base part", BodyPieces.outline(tiered).equals(List.of("primordia:mouth_fangs")));
        Map<String, String> some = Map.of("primordia:mouth_fangs", "taken", "primordia:leg_stout", "given");
        check("piece: two of three pieces is not the whole body", !BodyPieces.complete(outline, some)
                && BodyPieces.held(outline, some) == 2);
        Map<String, String> all = new HashMap<>(some);
        all.put("primordia:detail_tail_club", "found");
        check("piece: every piece knows the body", BodyPieces.complete(outline, all));
        check("piece: an empty body is never known", !BodyPieces.complete(List.of(), all));

        // Sheds and gifts fill the outline first
        Random rng = new Random(3);
        boolean fills = true;
        for (int i = 0; i < 50; i++) fills &= BodyPieces.pickShed(g, some, rng).orElseThrow().equals("primordia:detail_tail_club");
        check("piece: a shed is a part you lack", fills);
        check("piece: with the body known, any part can come", outline.contains(BodyPieces.pickShed(g, all, rng).orElseThrow()));
        check("piece: a fed pack member moults after 3 days", BodyPieces.moults(13, 10, true)
                && !BodyPieces.moults(12, 10, true) && !BodyPieces.moults(20, 10, false));
        check("piece: an allied nest gifts at once, then every 3 days", BodyPieces.giftReady(5, -1)
                && !BodyPieces.giftReady(7, 5) && BodyPieces.giftReady(8, 5));
        check("piece: its name reads as a piece of a species", BodyPieces.title("Tail club", "Thornback").equals("Tail club of a Thornback"));

        // The journal record and the sixth rung
        var rec = new dev.primordia.core.journal.SpeciesRecord("Thornback", 1, 0, 0, "", 0);
        var withPiece = rec.withPiece("primordia:mouth_fangs", "taken");
        check("piece: the journal keeps the first piece's stamp", withPiece.withPiece("primordia:mouth_fangs", "given").pieces().get("primordia:mouth_fangs").equals("taken"));
        check("piece: pieces survive other record changes", withPiece.withHunted(3).withStudied(dev.primordia.core.progress.StudyLadder.Rung.MEET).pieces().size() == 1);
        var j = dev.primordia.core.journal.Journal.EMPTY.piece("sp", "Thornback", 4, "primordia:leg_stout", "given");
        check("piece: a piece of a species you never met journals it", j.hasMet("sp") && j.species().get("sp").pieces().containsKey("primordia:leg_stout"));
        check("piece: Know its body is the sixth study rung", dev.primordia.core.progress.StudyLadder.RUNGS == 6
                && dev.primordia.core.progress.StudyLadder.Rung.KNOW_BODY.ordinal() == 5);
    }

    /**
     * Balance pass (creature loot): from the second hour on, befriending yields at least 70% of the hunter's body pieces
     * and vanilla items an hour, and never more than 130%, so neither route is the poor one.
     */
    static void balance() {
        List<PartDefinition> mix = List.of(def("mouth_fangs"), def("eyes_glow"), def("leg_stout"), def("body_plates"),
                def("detail_tail_club"), def("wing_feather"), def("fin_side"), def("detail_horns"));
        System.out.print(LootPerHourSim.table(mix, 4));
        for (int h = 1; h < 4; h++) {
            var a = LootPerHourSim.hunter(mix, h);
            var b = LootPerHourSim.befriender(mix, h);
            double ks = b.pieces() / a.pieces(), it = b.items() / a.items();
            check("loot balance hour " + (h + 1) + ": befriending pieces within 70-130% of hunting (" + Math.round(ks * 100) + "%)", ks >= 0.7 && ks <= 1.3);
            check("loot balance hour " + (h + 1) + ": befriending vanilla items within 70-130% of hunting (" + Math.round(it * 100) + "%)", it >= 0.7 && it <= 1.3);
        }
        var g = BodyPieces.givenDrops(def("mouth_fangs"), new java.util.Random(1));
        check("a Given fang piece comes with bone", g.stream().anyMatch(d -> d.item().equals("minecraft:bone") && d.count() >= 2));
    }
}

package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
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

    static void run() {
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

        // Looking along the body: yaw 0 faces +z, yaw 90 faces -x (Minecraft).
        check("remains: looking at the nose end is the head", Zone.ofAlong(Zone.along(0, 0, 0.9, 1)) == Zone.HEAD);
        check("remains: looking at the tail end is the rear", Zone.ofAlong(Zone.along(0, 0, -0.9, 1)) == Zone.REAR);
        check("remains: the side of the body is the middle", Zone.ofAlong(Zone.along(0, 0.9, 0.1, 1)) == Zone.MIDDLE);
        check("remains: zones turn with the body", Zone.ofAlong(Zone.along(90, -0.9, 0, 1)) == Zone.HEAD
                && Zone.ofAlong(Zone.along(90, 0.9, 0, 1)) == Zone.REAR);
        check("remains: a look past the ends stays in range", Zone.along(0, 0, 50, 1) == 1 && Zone.along(0, 0, -50, 1) == -1);
    }
}

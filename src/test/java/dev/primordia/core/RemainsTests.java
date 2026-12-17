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

        // Looking along the body: yaw 0 faces +z, yaw 90 faces -x (Minecraft).
        check("remains: looking at the nose end is the head", Zone.ofAlong(Zone.along(0, 0, 0.9, 1)) == Zone.HEAD);
        check("remains: looking at the tail end is the rear", Zone.ofAlong(Zone.along(0, 0, -0.9, 1)) == Zone.REAR);
        check("remains: the side of the body is the middle", Zone.ofAlong(Zone.along(0, 0.9, 0.1, 1)) == Zone.MIDDLE);
        check("remains: zones turn with the body", Zone.ofAlong(Zone.along(90, -0.9, 0, 1)) == Zone.HEAD
                && Zone.ofAlong(Zone.along(90, 0.9, 0, 1)) == Zone.REAR);
        check("remains: a look past the ends stays in range", Zone.along(0, 0, 50, 1) == 1 && Zone.along(0, 0, -50, 1) == -1);

        keepsakes();
        uses();
        towns();
        balance();
        tooltip();
        inventory();
    }

    static void keepsakes() {
        // When a take gives a Keepsake
        check("keepsake: a clean kill of your own gives a Taken piece",
                dev.primordia.core.remains.Keepsakes.fromTake(true, Rank.ORDINARY, true, false).orElseThrow() == dev.primordia.core.remains.Keepsakes.Stamp.TAKEN);
        check("keepsake: a rough kill of an ordinary creature gives none",
                dev.primordia.core.remains.Keepsakes.fromTake(true, Rank.ORDINARY, false, false).isEmpty());
        check("keepsake: an alpha or bigger always gives one to its hunter",
                dev.primordia.core.remains.Keepsakes.fromTake(true, Rank.ALPHA, false, false).isPresent()
                && dev.primordia.core.remains.Keepsakes.fromTake(true, Rank.APEX, false, false).isPresent());
        check("keepsake: someone else's alpha gives a Found piece, their ordinary kill none",
                dev.primordia.core.remains.Keepsakes.fromTake(false, Rank.ALPHA, false, false).orElseThrow() == dev.primordia.core.remains.Keepsakes.Stamp.FOUND
                && dev.primordia.core.remains.Keepsakes.fromTake(false, Rank.ORDINARY, true, false).isEmpty());
        check("keepsake: a burned part gives none", dev.primordia.core.remains.Keepsakes.fromTake(true, Rank.APEX, true, true).isEmpty());

        // The body outline
        Genome g = genome(List.of(place("primordia:mouth_fangs", 1.0, 0, 1, false), place("primordia:leg_stout", 0.4, 90, 1, true),
                place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:detail_tail_club", 0.0, 0, 1, false)));
        var outline = dev.primordia.core.remains.Keepsakes.outline(g);
        check("keepsake: the outline has each part once", outline.equals(List.of("primordia:mouth_fangs", "primordia:leg_stout", "primordia:detail_tail_club")));
        Genome tiered = genome(List.of(place("primordia:mouth_fangs_2", 1.0, 0, 1, false)));
        check("keepsake: a refined part counts as its base part", dev.primordia.core.remains.Keepsakes.outline(tiered).equals(List.of("primordia:mouth_fangs")));
        Map<String, String> some = Map.of("primordia:mouth_fangs", "taken", "primordia:leg_stout", "given");
        check("keepsake: two of three pieces is not the whole body", !dev.primordia.core.remains.Keepsakes.complete(outline, some)
                && dev.primordia.core.remains.Keepsakes.held(outline, some) == 2);
        Map<String, String> all = new HashMap<>(some);
        all.put("primordia:detail_tail_club", "found");
        check("keepsake: every piece knows the body", dev.primordia.core.remains.Keepsakes.complete(outline, all));
        check("keepsake: an empty body is never known", !dev.primordia.core.remains.Keepsakes.complete(List.of(), all));

        // Sheds and gifts fill the outline first
        Random rng = new Random(3);
        boolean fills = true;
        for (int i = 0; i < 50; i++) fills &= dev.primordia.core.remains.Keepsakes.pickShed(g, some, rng).orElseThrow().equals("primordia:detail_tail_club");
        check("keepsake: a shed is a part you lack", fills);
        check("keepsake: with the body known, any part can come", outline.contains(dev.primordia.core.remains.Keepsakes.pickShed(g, all, rng).orElseThrow()));
        check("keepsake: a fed pack member moults after 3 days", dev.primordia.core.remains.Keepsakes.moults(13, 10, true)
                && !dev.primordia.core.remains.Keepsakes.moults(12, 10, true) && !dev.primordia.core.remains.Keepsakes.moults(20, 10, false));
        check("keepsake: an allied nest gifts at once, then every 3 days", dev.primordia.core.remains.Keepsakes.giftReady(5, -1)
                && !dev.primordia.core.remains.Keepsakes.giftReady(7, 5) && dev.primordia.core.remains.Keepsakes.giftReady(8, 5));
        check("keepsake: its name reads as a piece of a species", dev.primordia.core.remains.Keepsakes.title("Tail club", "Thornback").equals("Tail club of a Thornback"));

        // The journal record and the sixth rung
        var rec = new dev.primordia.core.journal.SpeciesRecord("Thornback", 1, 0, 0, "", 0);
        var withPiece = rec.withPiece("primordia:mouth_fangs", "taken");
        check("keepsake: the journal keeps the first piece's stamp", withPiece.withPiece("primordia:mouth_fangs", "given").pieces().get("primordia:mouth_fangs").equals("taken"));
        check("keepsake: pieces survive other record changes", withPiece.withHunted(3).withStudied(dev.primordia.core.progress.StudyLadder.Rung.MEET).pieces().size() == 1);
        var j = dev.primordia.core.journal.Journal.EMPTY.keepsake("sp", "Thornback", 4, "primordia:leg_stout", "given");
        check("keepsake: a piece of a species you never met journals it", j.hasMet("sp") && j.species().get("sp").pieces().containsKey("primordia:leg_stout"));
        check("keepsake: Know its body is the sixth study rung", dev.primordia.core.progress.StudyLadder.RUNGS == 6
                && dev.primordia.core.progress.StudyLadder.Rung.KNOW_BODY.ordinal() == 5);
    }

    static void uses() {
        check("tip: a fang tips a sword, not a pickaxe", dev.primordia.core.remains.KeepsakeUses.tips(Family.FANG, dev.primordia.core.remains.KeepsakeUses.Gear.SWORD)
                && !dev.primordia.core.remains.KeepsakeUses.tips(Family.FANG, dev.primordia.core.remains.KeepsakeUses.Gear.PICKAXE));
        boolean everyFamily = true;
        for (Family f : Family.values()) {
            boolean any = false;
            for (var g : dev.primordia.core.remains.KeepsakeUses.Gear.values()) any |= dev.primordia.core.remains.KeepsakeUses.tips(f, g);
            everyFamily &= any && !dev.primordia.core.remains.KeepsakeUses.tipEffect(f, false).isEmpty() && !dev.primordia.core.remains.KeepsakeUses.rackBonus(f).isEmpty();
        }
        check("tip: every family tips something and says what it does", everyFamily);
        check("tip: a fin's piece on boots swims, a feather's falls", !dev.primordia.core.remains.KeepsakeUses.tipEffect(Family.FEATHER, true)
                .equals(dev.primordia.core.remains.KeepsakeUses.tipEffect(Family.FEATHER, false)));
        check("rack: three fangs are one fang", dev.primordia.core.remains.KeepsakeUses.rackFamilies(List.of(Family.FANG, Family.FANG, Family.FANG)).size() == 1);
        check("rack: only three Keepsakes count", dev.primordia.core.remains.KeepsakeUses.rackFamilies(List.of(Family.FANG, Family.CLAW, Family.HORN, Family.PLATE)).size() == 3);
        check("rack: two racks share their families once", dev.primordia.core.remains.KeepsakeUses.tribeFamilies(List.of(
                java.util.Set.of(Family.FANG, Family.HIDE), java.util.Set.of(Family.HIDE, Family.GLAND))).equals(List.of(Family.FANG, Family.HIDE, Family.GLAND)));
    }

    static void towns() {
        check("town: rarer creatures' pieces are worth more", dev.primordia.core.remains.KeepsakeUses.baseWorth(Rank.ORDINARY)
                < dev.primordia.core.remains.KeepsakeUses.baseWorth(Rank.ALPHA)
                && dev.primordia.core.remains.KeepsakeUses.baseWorth(Rank.ALPHA) < dev.primordia.core.remains.KeepsakeUses.baseWorth(Rank.APEX));
        var TAKEN = dev.primordia.core.remains.Keepsakes.Stamp.TAKEN;
        var GIVEN = dev.primordia.core.remains.Keepsakes.Stamp.GIVEN;
        check("town: a Blade city pays extra for a Taken fang", dev.primordia.core.remains.KeepsakeUses.cityPrice(
                dev.primordia.core.remains.KeepsakeUses.CityMark.BLADE, Family.FANG, TAKEN, Rank.ORDINARY) == 3);
        check("town: a Blade city pays base for a Given fang or a Taken feather",
                dev.primordia.core.remains.KeepsakeUses.cityPrice(dev.primordia.core.remains.KeepsakeUses.CityMark.BLADE, Family.FANG, GIVEN, Rank.ORDINARY) == 1
                && dev.primordia.core.remains.KeepsakeUses.cityPrice(dev.primordia.core.remains.KeepsakeUses.CityMark.BLADE, Family.FEATHER, TAKEN, Rank.ORDINARY) == 1);
        check("town: a Lantern city wants Given feathers and glands", dev.primordia.core.remains.KeepsakeUses.cityPrice(
                dev.primordia.core.remains.KeepsakeUses.CityMark.LANTERN, Family.GLAND, GIVEN, Rank.ALPHA) == 6
                && dev.primordia.core.remains.KeepsakeUses.cityPrice(dev.primordia.core.remains.KeepsakeUses.CityMark.LANTERN, Family.GLAND, TAKEN, Rank.ALPHA) == 2);
        check("town: a Coin city pays fairly for anything", dev.primordia.core.remains.KeepsakeUses.cityPrice(
                dev.primordia.core.remains.KeepsakeUses.CityMark.COIN, Family.HIDE, dev.primordia.core.remains.Keepsakes.Stamp.FOUND, Rank.ORDINARY) == 2);
        check("town: a city you don't hold pays base", dev.primordia.core.remains.KeepsakeUses.cityPrice(
                dev.primordia.core.remains.KeepsakeUses.CityMark.NONE, Family.FANG, TAKEN, Rank.GIANT) == 3);
    }

    /**
     * Balance pass (creature loot): from the second hour on, befriending yields at least 70% of the hunter's Keepsakes
     * and vanilla items an hour, and never more than 130%, so neither route is the poor one.
     */
    static void balance() {
        List<PartDefinition> mix = List.of(def("mouth_fangs"), def("eyes_glow"), def("leg_stout"), def("body_plates"),
                def("detail_tail_club"), def("wing_feather"), def("fin_side"), def("detail_horns"));
        System.out.print(LootPerHourSim.table(mix, 4));
        for (int h = 1; h < 4; h++) {
            var a = LootPerHourSim.hunter(mix, h);
            var b = LootPerHourSim.befriender(mix, h);
            double ks = b.keepsakes() / a.keepsakes(), it = b.items() / a.items();
            check("loot balance hour " + (h + 1) + ": befriending Keepsakes within 70-130% of hunting (" + Math.round(ks * 100) + "%)", ks >= 0.7 && ks <= 1.3);
            check("loot balance hour " + (h + 1) + ": befriending vanilla items within 70-130% of hunting (" + Math.round(it * 100) + "%)", it >= 0.7 && it <= 1.3);
        }
        var g = dev.primordia.core.remains.Keepsakes.givenDrops(def("mouth_fangs"), new java.util.Random(1));
        check("a Given fang piece comes with bone", g.stream().anyMatch(d -> d.item().equals("minecraft:bone") && d.count() >= 2));
    }

    /** Playtest: a Keepsake's tooltip lists what it is for. */
    static void tooltip() {
        check("tooltip: fang gear in words", dev.primordia.core.remains.KeepsakeUses.gearWords(Family.FANG).equals("a sword, axe or trident"));
        check("tooltip: plate gear in words", dev.primordia.core.remains.KeepsakeUses.gearWords(Family.PLATE).equals("a shield"));
        check("tooltip: hide gear in words", dev.primordia.core.remains.KeepsakeUses.gearWords(Family.HIDE).equals("a chestplate"));
        var fang = dev.primordia.core.remains.KeepsakeUses.usesFor(Family.FANG, false, dev.primordia.core.remains.Keepsakes.Stamp.TAKEN, Rank.ALPHA);
        check("tooltip: lists smithing, rack, chest, market and outline", fang.size() == 5);
        check("tooltip: a Taken alpha fang sells best to Blade cities", fang.get(3).contains("6 emeralds") && fang.get(3).contains("Blade"));
        check("tooltip: an alpha is 2 wealth", fang.get(2).contains("2 wealth"));
        var fin = dev.primordia.core.remains.KeepsakeUses.usesFor(Family.FEATHER, true, dev.primordia.core.remains.Keepsakes.Stamp.GIVEN, Rank.ORDINARY);
        check("tooltip: a fin piece swims", fin.get(0).contains("swim"));
        check("tooltip: a Given feather sells best to Lantern cities", fin.get(3).contains("Lantern"));
        var found = dev.primordia.core.remains.KeepsakeUses.usesFor(Family.HIDE, false, dev.primordia.core.remains.Keepsakes.Stamp.FOUND, Rank.ORDINARY);
        check("tooltip: anything else sells best to Coin cities", found.get(3).contains("Coin") && found.get(3).contains("2 emeralds"));
    }

    /** Playtest: Keepsakes filled the inventory too fast. */
    static void inventory() {
        check("inventory: a new piece is given", dev.primordia.core.remains.Keepsakes.givesItem(false, Rank.ORDINARY));
        check("inventory: an ordinary repeat of a held piece is not", !dev.primordia.core.remains.Keepsakes.givesItem(true, Rank.ORDINARY));
        check("inventory: an alpha's repeat is still given as a spare", dev.primordia.core.remains.Keepsakes.givesItem(true, Rank.ALPHA)
                && dev.primordia.core.remains.Keepsakes.givesItem(true, Rank.APEX));
        check("inventory: Keepsakes stack", dev.primordia.core.remains.Keepsakes.STACK > 1);
    }
}

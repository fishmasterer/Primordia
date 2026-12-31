package dev.primordia.core;

import dev.primordia.core.nest.EggThiefRules;
import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.breeding.Inheritance;
import dev.primordia.core.breeding.EggBuild;
import dev.primordia.core.breeding.EggCalling;
import dev.primordia.core.breeding.LandGift;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.wild.WildDesigns;

import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

/** Dependency-free checks for breeding, eggs and growth. Run with {@code ./gradlew breedingTests}. */
public final class BreedingTests {
    private static int passed, failed;
    static final PartLookup PARTS = TidePoolTests.PARTS;

    public static void main(String[] args) {
        onlySameSpeciesBreed();
        childrenAreValidAndInherit();
        mutationRateMatchesArk();
        strongerParentWinsMoreOften();
        clutchSizes();
        growthAndSize();
        feedingSpeedsGrowth();
        courtshipFoods();
        moulting();
        saddlebags();
        landGifts();
        eggBuilds();
        eggCallings();
        eggThieves();
        System.out.println("BreedingTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static Genome wild(long seed) {
        var common = TidePoolTests.PARTS;
        List<dev.primordia.core.part.PartDefinition> pool = java.util.stream.Stream.of("leg_stout", "mouth_grazer", "eyes_basic", "spikes_back")
                .map(n -> common.get("primordia:" + n).orElseThrow()).toList();
        return WildDesigns.generate(new SplittableRandom(seed), pool, List.of(), PARTS);
    }

    static void onlySameSpeciesBreed() {
        Genome a = wild(1), b = wild(2);
        check("same species breeds", Inheritance.compatible(a, a));
        check("different species don't", !Inheritance.compatible(a, b));
    }

    static void childrenAreValidAndInherit() {
        Genome a = wild(3);
        Genome b = a.withParts(a.parts().stream().map(p -> dev.primordia.core.genome.GenomeEdits.withScale(p, p.scale() * 0.8)).toList());
        b = new Genome(b.format(), a.id(), a.name(), a.author(), b.segments(), b.spineLength(), b.parts(),
                new dev.primordia.core.genome.Paint(0x112233, 0x445566, 0x778899, "spots"), b.generation(), 0);
        for (int i = 0; i < 200; i++) {
            var child = Inheritance.breed(a, b, PARTS, new SplittableRandom(i)).genome();
            if (!WildDesigns.valid(child, PARTS)) { check("child " + i + " valid", false); return; }
            if (!child.id().equals(a.id())) { check("child keeps species id", false); return; }
            for (PartPlacement p : child.parts()) {
                if (a.parts().stream().noneMatch(q -> q.partId().equals(p.partId()))) { check("child only has parents' parts", false); return; }
            }
            int base = child.paint().base();
            boolean fromParent = base == a.paint().base() || base == b.paint().base();
            if (!fromParent && i < 20 && Inheritance.breed(a, b, PARTS, new SplittableRandom(i)).mutations().isEmpty()) {
                check("unmutated colour comes from a parent", false); return;
            }
        }
        check("200 children valid, same species, parents' parts", true);
        var x = Inheritance.breed(a, b, PARTS, new SplittableRandom(42)).genome();
        var y = Inheritance.breed(a, b, PARTS, new SplittableRandom(42)).genome();
        check("same seed, same child", x.equals(y));
    }

    static void mutationRateMatchesArk() {
        Genome a = wild(5);
        int mutated = 0, n = 20000;
        for (int i = 0; i < n; i++) if (!Inheritance.breed(a, a, PARTS, new SplittableRandom(i)).mutations().isEmpty()) mutated++;
        double rate = (double) mutated / n;
        // ARK: 1 - 0.975^3 = 7.31% for at least one mutation.
        check("mutation rate near 7.3% (" + rate + ")", rate > 0.06 && rate < 0.087);
    }

    static void strongerParentWinsMoreOften() {
        Genome a = wild(6);
        Genome small = a.withParts(a.parts().stream().map(p -> dev.primordia.core.genome.GenomeEdits.withScale(p, 0.6)).toList());
        Genome big = a.withParts(a.parts().stream().map(p -> dev.primordia.core.genome.GenomeEdits.withScale(p, 1.2)).toList());
        int bigSlots = 0, total = 0;
        for (int i = 0; i < 4000; i++) {
            var c = Inheritance.breed(small, big, PARTS, new SplittableRandom(i));
            if (!c.mutations().isEmpty()) continue;
            for (PartPlacement p : c.genome().parts()) {
                total++;
                if (p.scale() > 1.0) bigSlots++;
            }
        }
        double share = (double) bigSlots / total;
        check("bigger parent's parts win about 55% (" + share + ")", share > 0.52 && share < 0.58);
    }

    static void clutchSizes() {
        check("triplets under 2%", BreedingRules.clutch(0.01) == 3);
        check("twins next 10%", BreedingRules.clutch(0.05) == 2 && BreedingRules.clutch(0.119) == 2);
        check("otherwise one egg", BreedingRules.clutch(0.13) == 1 && BreedingRules.clutch(0.99) == 1);
    }

    static void growthAndSize() {
        check("new hatchling growth 0", BreedingRules.growth(-BreedingRules.GROWTH_TICKS) == 0);
        check("halfway", Math.abs(BreedingRules.growth(-BreedingRules.GROWTH_TICKS / 2) - 0.5) < 1e-9);
        check("adult on cooldown is grown", BreedingRules.growth(6000) == 1);
        check("a quick grower starts at 0", BreedingRules.growth(-1200, 1200) == 0);
        check("a quick grower is half grown halfway", Math.abs(BreedingRules.growth(-600, 1200) - 0.5) < 1e-9);
        check("hatchling size", Math.abs(BreedingRules.sizeAt(0) - BreedingRules.HATCHLING_SIZE) < 1e-9);
        check("adult size 1", BreedingRules.sizeAt(1) == 1);
        check("warm egg twice as fast", BreedingRules.incubationStep(true) == 2 * BreedingRules.incubationStep(false));
    }

    static void feedingSpeedsGrowth() {
        int age = -BreedingRules.GROWTH_TICKS;
        int fed = BreedingRules.fedAge(age);
        check("feeding takes a tenth off", fed == age + BreedingRules.GROWTH_TICKS / 10);
        check("never past adult", BreedingRules.fedAge(-5) == 0);
        check("adults unchanged", BreedingRules.fedAge(100) == 100);
    }

    /** Palworld audit, idea 5: favourite food raises twins to 25%, a golden carrot each mutation roll to 5%. */
    static void courtshipFoods() {
        var fav = BreedingRules.Courtship.FAVOURITE;
        check("courted: triplets stay 2%", BreedingRules.clutch(0.01, fav) == 3 && BreedingRules.clutch(0.021, fav) == 2);
        check("courted: twins up to 27% of rolls", BreedingRules.clutch(0.269, fav) == 2 && BreedingRules.clutch(0.27, fav) == 1);
        check("golden carrot doesn't change twins", BreedingRules.clutch(0.2, BreedingRules.Courtship.GOLDEN) == 1);
        check("a mixed pair is plain", BreedingRules.Courtship.pair(fav, BreedingRules.Courtship.GOLDEN) == BreedingRules.Courtship.PLAIN
                && BreedingRules.Courtship.pair(fav, fav) == fav);
        check("plain mutation chance unchanged", BreedingRules.Courtship.PLAIN.mutationChance() == Inheritance.MUTATION_CHANCE);
        Genome a = wild(5);
        int mutated = 0, n = 20000;
        double chance = BreedingRules.Courtship.GOLDEN.mutationChance();
        for (int i = 0; i < n; i++) if (!Inheritance.breed(a, a, PARTS, new SplittableRandom(i), chance).mutations().isEmpty()) mutated++;
        double rate = (double) mutated / n;
        // 1 - 0.95^3 = 14.3% for at least one mutation.
        check("golden mutation rate near 14% (" + rate + ")", rate > 0.125 && rate < 0.16);
        check("same seed, same child at the plain chance", Inheritance.breed(a, wild(7), PARTS, new SplittableRandom(3)).genome()
                .equals(Inheritance.breed(a, wild(7), PARTS, new SplittableRandom(3), Inheritance.MUTATION_CHANCE).genome()));
    }

    /** Palworld audit, idea 3: one vanilla item a day from the Remains table, never more. */
    static void moulting() {
        Genome a = wild(9);
        java.util.Set<String> table = new java.util.HashSet<>();
        for (var p : a.parts()) {
            var def = PARTS.get(p.partId()).orElseThrow();
            for (int i = 0; i < 50; i++) for (var d : dev.primordia.core.remains.RemainsRules.drops(def, false, new SplittableRandom(i))) table.add(d.item());
        }
        boolean allOne = true, allFromTable = true, always = true;
        for (int i = 0; i < 500; i++) {
            var shed = dev.primordia.core.remains.Moulting.shed(a, PARTS, new SplittableRandom(i));
            if (shed.isEmpty()) { always = false; continue; }
            allOne &= shed.get().count() == 1;
            allFromTable &= table.contains(shed.get().item());
        }
        check("moult: always sheds something", always);
        check("moult: exactly one item", allOne);
        check("moult: only items its Remains give", allFromTable);
        check("moult: nothing from a body with no known parts", dev.primordia.core.remains.Moulting.shed(a, id -> java.util.Optional.empty(), new SplittableRandom(1)).isEmpty());
        check("moult: once a day", dev.primordia.core.remains.Moulting.ready(5, 4) && !dev.primordia.core.remains.Moulting.ready(5, 5)
                && dev.primordia.core.remains.Moulting.ready(5, dev.primordia.core.remains.Moulting.NEVER));
        check("moult: one a day", dev.primordia.core.remains.Moulting.ITEMS_PER_DAY == 1);
    }

    /** Palworld audit, idea 4: a donkey's slots, three bags a pack at most. */
    static void saddlebags() {
        check("bags: none under two Hauler pips", dev.primordia.core.companion.Saddlebags.slots(1) == 0 && dev.primordia.core.companion.Saddlebags.slots(0) == 0);
        check("bags: 9 at two pips, 15 at three or four", dev.primordia.core.companion.Saddlebags.slots(2) == 9
                && dev.primordia.core.companion.Saddlebags.slots(3) == 15 && dev.primordia.core.companion.Saddlebags.slots(4) == 15);
        check("bags: three worn at most", dev.primordia.core.companion.Saddlebags.mayWear(3, 2) && !dev.primordia.core.companion.Saddlebags.mayWear(3, 3)
                && !dev.primordia.core.companion.Saddlebags.mayWear(1, 0));
        check("bags: a pack carries 45 slots at most",
                dev.primordia.core.companion.Saddlebags.MAX_WORN * dev.primordia.core.companion.Saddlebags.slots(4) == 45);
    }

    /** The hatchery, part one: what the land round an egg gives it. */
    static void landGifts() {
        var fur = LandGift.FUR; var eyes = LandGift.NIGHT_EYES;
        check("land: four blocks of cold give fur", LandGift.of(new LandGift.Spot(4, 0, false, false)).orElse(null) == fur && LandGift.of(new LandGift.Spot(3, 0, false, false)).isEmpty());
        check("land: water gives gills, in the dark too", LandGift.of(new LandGift.Spot(0, 9, false, true)).orElse(null) == LandGift.GILLS);
        check("land: the dark gives eyes", LandGift.of(new LandGift.Spot(0, 0, false, true)).orElse(null) == eyes);
        check("land: cold with water, or with fire, cancels out", LandGift.of(new LandGift.Spot(9, 4, false, true)).isEmpty() && LandGift.of(new LandGift.Spot(9, 0, true, false)).isEmpty());
        check("land: more than half of the looks", LandGift.most(10, new int[]{6, 4, 0, 0}).orElse(null) == fur && LandGift.most(10, new int[]{5, 5, 0, 0}).isEmpty() && LandGift.most(0, new int[4]).isEmpty());
        check("land: over after a third", LandGift.over(8000) && !LandGift.over(7999));
        for (LandGift g : LandGift.values()) check("land: id " + g.id, LandGift.byId(g.id).orElse(null) == g);

        java.util.Map<String, dev.primordia.core.part.PartDefinition> more = java.util.Map.of(
                fur.part, new dev.primordia.core.part.PartDefinition(fur.part, dev.primordia.core.part.PartSlot.BODY, 4, 30, dev.primordia.core.part.Stats.ZERO, java.util.Set.of(), 0.2),
                eyes.part, new dev.primordia.core.part.PartDefinition(eyes.part, dev.primordia.core.part.PartSlot.EYES, 7, 50, dev.primordia.core.part.Stats.ZERO, java.util.Set.of("primordia:night_eyes"), 0.12));
        PartLookup parts = id -> more.containsKey(id) ? java.util.Optional.of(more.get(id)) : PARTS.get(id);
        Genome g = wild(5);
        check("land: a part not found isn't given", fur.fate(g, false, parts) == LandGift.Fate.UNFOUND && fur.fate(g, true, parts) == LandGift.Fate.TAKES);
        var furry = fur.give(g, parts);
        check("land: one part more, and never twice", furry.body().parts().size() == g.parts().size() + 1 && fur.fate(furry.body(), true, parts) == LandGift.Fate.HAS);
        check("land: its young are born without it", fur.without(furry.body(), furry.was()).equals(g));
        var seeing = eyes.give(g, parts);
        check("land: new eyes take the place of the old", !seeing.was().isEmpty() && seeing.body().parts().size() == g.parts().size());
        check("land: its young have the old eyes", eyes.without(seeing.body(), seeing.was()).equals(g));
    }

    /** The hatchery, part two: what warmth makes of a build. */
    static void eggBuilds() {
        var slim = EggBuild.SLIMMER; var bulky = EggBuild.BULKIER;
        check("build: fire slims, cold fattens, even by water", EggBuild.of(new LandGift.Spot(0, 0, true, false)).orElse(null) == slim && EggBuild.of(new LandGift.Spot(4, 9, false, true)).orElse(null) == bulky);
        check("build: both or neither do nothing", EggBuild.of(new LandGift.Spot(4, 0, true, false)).isEmpty() && EggBuild.of(new LandGift.Spot(3, 9, false, true)).isEmpty());
        check("build: only the second third", !EggBuild.during(7999) && EggBuild.during(8000) && EggBuild.during(15999) && !EggBuild.during(16000));
        check("build: more than half of the looks", EggBuild.most(4, new int[]{3, 1}).orElse(null) == slim && EggBuild.most(4, new int[]{2, 2}).isEmpty());
        var traits = java.util.Set.of(dev.primordia.core.part.BodyTraits.Trait.SLENDER, dev.primordia.core.part.BodyTraits.Trait.BULKY);
        Genome mid = dev.primordia.core.genome.GenomeEdits.reshape(wild(5), 1.2, 0.35);
        java.util.function.Function<Genome, java.util.Set<dev.primordia.core.part.BodyTraits.Trait>> of = g -> {
            var t = new java.util.HashSet<>(dev.primordia.core.part.BodyTraits.of(g, PARTS));
            t.retainAll(traits);
            return t;
        };
        Genome thin = slim.shape(mid, PARTS), thick = bulky.shape(mid, PARTS);
        check("build: a middling body goes to either end", of.apply(mid).isEmpty() && of.apply(thin).equals(java.util.Set.of(dev.primordia.core.part.BodyTraits.Trait.SLENDER))
                && of.apply(thick).equals(java.util.Set.of(dev.primordia.core.part.BodyTraits.Trait.BULKY)));
        check("build: one step at a time", of.apply(bulky.shape(thin, PARTS)).isEmpty() && of.apply(slim.shape(thick, PARTS)).isEmpty());
        check("build: no further than the end", slim.shape(thin, PARTS).equals(thin) && bulky.shape(thick, PARTS).equals(thick));
        check("build: 20 minutes, 10 by a fire, 26 in the cold", EggBuild.ticksLeft(0, false, false) == 24000 && EggBuild.ticksLeft(0, true, false) == 12000 && EggBuild.ticksLeft(0, false, true) == 32000);
        check("build: the cold slows only the second third", EggBuild.ticksLeft(12000, false, true) == 16000 && EggBuild.ticksLeft(16000, false, true) == 8000);
    }

    /** The hatchery, part three: the job an egg hears. */
    static void eggThieves() {
        check("thieves: never in a first raid, and never the leader alone", !EggThiefRules.comes(false, 5) && !EggThiefRules.comes(true, 1) && EggThiefRules.comes(true, 2));
        int all = BreedingRules.INCUBATION_TICKS;
        check("thieves: an egg they have keeps five minutes, and loses nothing before that", EggThiefRules.held(all - 1, all) == all - 6000 && EggThiefRules.held(4000, all) == 4000 && EggThiefRules.held(0, all) == 0);
        check("thieves: that is still in its last third", EggThiefRules.held(all, all) >= all / 3 * 2);
        check("thieves: they stop far off, or after a minute shut in", EggThiefRules.stops(56, 0) && EggThiefRules.stops(3, 1200) && !EggThiefRules.stops(55, 1199));
        check("thieves: eggs out of their sight are further off than a Nest warms", EggThiefRules.NEAR > 2 && EggThiefRules.NEAR < dev.primordia.core.nest.RaidRules.SPAWN_MIN);
    }

    static void eggCallings() {
        check("calling: nothing heard, no job", EggCalling.of(java.util.Map.of()).isEmpty() && EggCalling.loudest(java.util.Map.of()).isEmpty() && !EggCalling.muddled(java.util.Map.of()));
        check("calling: ten times is enough", EggCalling.of(java.util.Map.of("guard", 10)).orElse("").equals("guard") && EggCalling.of(java.util.Map.of("guard", 9)).isEmpty());
        check("calling: more than all others together", EggCalling.of(java.util.Map.of("guard", 21, "builder", 10, "hauler", 10)).orElse("").equals("guard")
                && EggCalling.of(java.util.Map.of("guard", 20, "builder", 10, "hauler", 10)).isEmpty() && EggCalling.muddled(java.util.Map.of("guard", 20, "builder", 20)));
        check("calling: half way to Seasoned, not there", dev.primordia.core.nest.NestService.seasoned(java.util.Map.of("guard", EggCalling.DAYS)).isEmpty() && EggCalling.DAYS == 5);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + name); }
    }
}

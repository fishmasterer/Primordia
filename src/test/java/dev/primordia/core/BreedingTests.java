package dev.primordia.core;

import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.breeding.Inheritance;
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

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + name); }
    }
}

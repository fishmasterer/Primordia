package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.MicroSwimmers.Role;
import dev.primordia.core.tidepool.SeaFlora;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolRules;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the life of the sea: the roster by growth step, feeding spots and micro-flora. Run with {@code ./gradlew seaLifeTests}. */
public final class SeaLifeTests {
    private static int passed, failed;

    public static void main(String[] args) {
        everyStepBringsSomethingNew();
        theGulperStaysBigger();
        newKindsAreValidSwimBodies();
        rollsFollowTheStep();
        feedingSpotsReward();
        floraIsStableAndVaried();
        plantEatersCanDefendThemselves();
        System.out.println("Sea life tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void everyStepBringsSomethingNew() {
        boolean each = true;
        for (int s = 1; s < TidePoolRules.STEPS; s++) each &= !MicroSwimmers.newAt(s).isEmpty();
        check("each growth step from 1 to 4 brings a new kind", each);
        check("a hatchling meets Glimmerfry, Needlemaws, Driftjaws and Pebbleshells", MicroSwimmers.kindsAt(0).equals(List.of(Kind.GRAZER, Kind.HUNTER, Kind.DRIFTJAW, Kind.PEBBLESHELL)));
        check("by step 4 every kind lives in the water (segments come with their Linkworm; the Old One is sent, not rolled)", MicroSwimmers.kindsAt(4).size() == Kind.values().length - 2);
        check("the water fills up as you grow", MicroSwimmers.maxNearby(4) > MicroSwimmers.maxNearby(0));
        Set<Role> threats = EnumSet.noneOf(Role.class);
        for (Kind k : Kind.values()) if (k.threat()) threats.add(k.role);
        check("prey and three kinds of threat", threats.containsAll(List.of(Role.HUNTER, Role.DRIFTER, Role.AMBUSH, Role.APEX)));
    }

    static void theGulperStaysBigger() {
        check("the Gulper is bigger than a full-grown Spawnling", Kind.GULPER.height > TidePoolRules.height(TidePoolRules.STEPS));
        check("the Gulper hunts Spawnlings from its own step on, never a hatchling",
                !Kind.GULPER.chases(0) && !Kind.GULPER.chases(3) && Kind.GULPER.chases(4) && Kind.GULPER.chases(TidePoolRules.STEPS));
        check("a Lurkjaw leaves Spawnlings below its step alone", !Kind.LURKJAW.chases(2) && Kind.LURKJAW.chases(3));
        check("it only turns up late", Kind.GULPER.fromStep >= 4);
        check("a second apex hunts the weeds", Kind.KELPCOIL.role == Role.APEX && Kind.KELPCOIL.weedHunter() && !Kind.GULPER.weedHunter());
        check("the Kelpcoil only turns up at step 4", Kind.KELPCOIL.fromStep == 4 && !Kind.KELPCOIL.chases(3) && Kind.KELPCOIL.chases(4));
        check("the Kelpcoil is a smaller, weaker apex than the Gulper", Kind.KELPCOIL.health < Kind.GULPER.health && Kind.KELPCOIL.dna < Kind.GULPER.dna);
        check("Needlemaws still behave as before", MicroSwimmers.hunts(3) && !MicroSwimmers.hunts(4));
        check("Needlemaws flee once outgrown", Kind.HUNTER.flees(4) && !Kind.HUNTER.flees(3));
        check("a Lurkjaw strikes until full size", Kind.LURKJAW.chases(4) && !Kind.LURKJAW.chases(TidePoolRules.STEPS));
        check("Stingbells never chase", !Kind.STINGBELL.chases(0) && Kind.STINGBELL.attack > 0);
        check("Shellmites are tougher prey with more meat", Kind.SHELLMITE.health > Kind.GRAZER.health && Kind.SHELLMITE.meat > Kind.GRAZER.meat);
        check("the Gulper is worth the most", Kind.GULPER.dna > Kind.LURKJAW.dna && Kind.GULPER.meat >= 6);
        check("kinds save and load by name", MicroSwimmers.kindNamed("LURKJAW") == Kind.LURKJAW && MicroSwimmers.kindNamed("?") == Kind.GRAZER);
    }

    static void newKindsAreValidSwimBodies() {
        Random rng = new Random(3);
        boolean valid = true, swim = true, diet = true;
        for (Kind k : Kind.values())
            for (int i = 0; i < 60; i++) {
                Genome g = MicroSwimmers.design(k, rng);
                valid &= TidePoolTests.valid(g);
                swim &= SwimParts.allowed(g, TidePoolRules.STEPS, SwimParts.FOUND_ON.keySet());
                Diet d = Diet.of(g, TidePoolTests.PARTS);
                diet &= k.grazes() ? d.eatsPlants() : d.eatsMeat();
                if (!TidePoolTests.valid(g) && i == 0) System.out.println("  invalid " + k);
            }
        check("every kind's designs are valid bodies", valid);
        String bell = dev.primordia.core.tidepool.SwimNames.of(MicroSwimmers.design(Kind.STINGBELL, rng));
        check("new kinds keep their name with a colour (" + bell + ")", bell.endsWith(" Stingbell") && bell.split(" ").length == 2);
        check("the Gulper is just the Gulper", dev.primordia.core.tidepool.SwimNames.of(MicroSwimmers.design(Kind.GULPER, rng)).equals("Gulper"));
        check("every kind is made only of swim parts", swim);
        check("grazers eat plants, hunters eat meat", diet);
    }

    static void rollsFollowTheStep() {
        Random rng = new Random(9);
        Map<Kind, Integer> at0 = new EnumMap<>(Kind.class), at4 = new EnumMap<>(Kind.class);
        for (int i = 0; i < 2000; i++) {
            at0.merge(MicroSwimmers.roll(0, rng), 1, Integer::sum);
            at4.merge(MicroSwimmers.roll(4, rng), 1, Integer::sum);
        }
        check("a hatchling's water has only its four kinds", at0.keySet().equals(EnumSet.of(Kind.GRAZER, Kind.HUNTER, Kind.DRIFTJAW, Kind.PEBBLESHELL)));
        check("Glimmerfry stay the commonest", at4.get(Kind.GRAZER) > at4.get(Kind.HUNTER));
        check("Gulpers are rare (" + at4.getOrDefault(Kind.GULPER, 0) + " of 2000)", at4.getOrDefault(Kind.GULPER, 0) > 50 && at4.getOrDefault(Kind.GULPER, 0) < 300);
        int schools = 0;
        for (int i = 0; i < 200; i++) if (MicroSwimmers.groupSize(Kind.GRAZER, rng) > 1) schools++;
        check("Glimmerfry come in schools", schools > 100 && MicroSwimmers.groupSize(Kind.GULPER, rng) == 1);
    }

    static Genome withEyes(String... eyes) {
        Genome g = SwimParts.starter(UUID.randomUUID(), "S");
        List<PartPlacement> parts = new java.util.ArrayList<>();
        for (PartPlacement p : g.parts()) if (!p.partId().startsWith("primordia:eyes")) parts.add(p);
        for (String e : eyes) parts.add(new PartPlacement(e, 0.9, 40, Vec3.ZERO, 1.0, true));
        return g.withParts(parts);
    }

    static void feedingSpotsReward() {
        double none = FeedingSpots.senseRange(withEyes()), basic = FeedingSpots.senseRange(withEyes("primordia:eyes_basic")),
                stalk = FeedingSpots.senseRange(withEyes("primordia:eyes_stalk")), compound = FeedingSpots.senseRange(withEyes("primordia:eyes_compound")),
                two = FeedingSpots.senseRange(withEyes("primordia:eyes_compound", "primordia:eyes_stalk"));
        check("better eyes see feeding spots from further (" + none + " < " + basic + " < " + stalk + " < " + compound + ")",
                none < basic && basic < stalk && stalk < compound);
        check("a second pair of eyes helps a little", two > compound && two < compound + 6.01);
        check("basic eyes can see a spot at its nearest placement", basic >= FeedingSpots.MIN_DISTANCE + 4);
        Random rng = new Random(1);
        check("herbivores get blooms, carnivores carcasses", FeedingSpots.next(true, false, rng) == FeedingSpots.Kind.BLOOM
                && FeedingSpots.next(false, true, rng) == FeedingSpots.Kind.CARCASS && FeedingSpots.next(false, false, rng) == null);
        int carcass = 0;
        for (int i = 0; i < 300; i++) if (FeedingSpots.next(true, true, rng) == FeedingSpots.Kind.CARCASS) carcass++;
        check("omnivores get both (" + carcass + " carcasses of 300)", carcass > 60 && carcass < 140);
        check("a thick kelp bed sheds more than one plant", FeedingSpots.bedShed(1) == 1 && FeedingSpots.bedShed(5) == FeedingSpots.BED_SHED_MAX && FeedingSpots.bedShed(0) == 0);
        check("a spot moves on when old, eaten out or left behind", FeedingSpots.spent(FeedingSpots.Kind.BLOOM, FeedingSpots.LIFE_TICKS, 0, 5)
                && FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, FeedingSpots.FOOD_TOTAL, 5) && FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, 0, 100)
                && !FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 10, 3, 15));
        check("a carcass gives less than a bloom", FeedingSpots.spent(FeedingSpots.Kind.CARCASS, 0, 12, 5) && !FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, 12, 5));
        check("open water always keeps a few plant bits in reach", FeedingSpots.planktonChance(0) == 1.0
                && FeedingSpots.planktonChance(FeedingSpots.OPEN_WATER_MIN - 1) == 1.0 && FeedingSpots.planktonChance(FeedingSpots.OPEN_WATER_MIN) < 0.5);
        check("a hatchling's first spot is close", FeedingSpots.maxDistance(0) < FeedingSpots.maxDistance(3) && FeedingSpots.minDistance(1) <= 6);
        check("a spot is worth more than the drift around you", FeedingSpots.FOOD_HELD * TidePoolRules.PLANT_GROWTH >= 20);
    }

    static void floraIsStableAndVaried() {
        check("the same block always grows the same garden", SeaFlora.tufts(10, 40, -7).equals(SeaFlora.tufts(10, 40, -7)));
        Set<SeaFlora.Kind> kinds = EnumSet.noneOf(SeaFlora.Kind.class);
        int grown = 0, vents = 0, total = 0;
        boolean inBlock = true, sized = true;
        for (int x = -40; x < 40; x++)
            for (int z = -40; z < 40; z++) {
                total++;
                List<SeaFlora.Tuft> t = SeaFlora.tufts(x, 50, z);
                if (!t.isEmpty()) grown++;
                if (SeaFlora.vent(x, 50, z)) {
                    vents++;
                    inBlock &= t.isEmpty();
                }
                for (SeaFlora.Tuft f : t) {
                    kinds.add(f.kind());
                    inBlock &= f.dx() >= 0 && f.dx() <= 1 && f.dz() >= 0 && f.dz() <= 1;
                    sized &= f.height() >= f.kind().minHeight && f.height() <= f.kind().maxHeight && f.height() < 0.5;
                }
            }
        double share = grown / (double) total;
        check("most of the seabed grows something (" + Math.round(share * 100) + "%)", share > 0.6 && share < 0.8);
        check("all four kinds of flora grow", kinds.size() == SeaFlora.Kind.values().length);
        check("tufts sit on their own block and only vents are bare", inBlock);
        check("tufts are Spawnling-sized", sized);
        check("a few vents bubble (" + vents + " of " + total + ")", vents > total / 100 && vents < total / 15);
    }

    static void plantEatersCanDefendThemselves() {
        Genome plain = SwimParts.starter(UUID.randomUUID(), "S");
        List<PartPlacement> parts = new java.util.ArrayList<>(plain.parts());
        parts.add(new PartPlacement("primordia:spikes_back", 0.4, 0, Vec3.ZERO, 1.0, false));
        Genome spiky = plain.withParts(parts);
        parts.add(new PartPlacement("primordia:detail_quills", 0.6, 0, Vec3.ZERO, 1.0, false));
        Genome quilled = plain.withParts(parts);
        check("a plain body has no thorns or poison", dev.primordia.core.tidepool.SwimDefence.thorns(plain) == 0 && dev.primordia.core.tidepool.SwimDefence.poison(plain) == 0);
        check("back spikes prick biters", dev.primordia.core.tidepool.SwimDefence.thorns(spiky) > 0);
        check("quills poison hunters close by", dev.primordia.core.tidepool.SwimDefence.poison(quilled) > 0);
        check("cover hides you unless a hunter is right there", !dev.primordia.core.tidepool.SwimDefence.seen(true, 3) && dev.primordia.core.tidepool.SwimDefence.seen(true, 1)
                && dev.primordia.core.tidepool.SwimDefence.seen(false, 9));
        check("blooms are guarded, but not for hatchlings or at full size", dev.primordia.core.tidepool.SwimDefence.bloomGuard(0) == null
                && dev.primordia.core.tidepool.SwimDefence.bloomGuard(2) == Kind.HUNTER && dev.primordia.core.tidepool.SwimDefence.bloomGuard(4) == Kind.LURKJAW
                && dev.primordia.core.tidepool.SwimDefence.bloomGuard(TidePoolRules.STEPS) == null);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
}

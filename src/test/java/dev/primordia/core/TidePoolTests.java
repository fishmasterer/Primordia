package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.species.Species;
import dev.primordia.core.species.SpeciesBook;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.stage.StageRules.Feature;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.NewGeneration;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.SwimToLand;
import dev.primordia.core.tidepool.TidePoolRules;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the Tide Pool stage and the per-stage rules. Run with {@code ./gradlew tidePoolTests}. */
public final class TidePoolTests {
    private static int passed, failed;

    /** The swim parts and the land parts a crawl-out can add, with the slots and diets of the real JSON. */
    static final PartLookup PARTS;
    static {
        Map<String, PartDefinition> m = new HashMap<>();
        part(m, "fin_tail", PartSlot.FIN, 8, Diet.NONE, 0.4);
        part(m, "fin_side", PartSlot.FIN, 6, Diet.NONE, 0.3);
        part(m, "fin_dorsal", PartSlot.FIN, 8, Diet.NONE, 0.4);
        part(m, "mouth_basic", PartSlot.MOUTH, 4, Diet.OMNIVORE, 0.25);
        part(m, "mouth_filter", PartSlot.MOUTH, 8, Diet.HERBIVORE, 0.25);
        part(m, "mouth_fangs", PartSlot.MOUTH, 12, Diet.CARNIVORE, 0.3);
        part(m, "mouth_grazer", PartSlot.MOUTH, 6, Diet.HERBIVORE, 0.25);
        part(m, "eyes_basic", PartSlot.EYES, 2, Diet.NONE, 0.1);
        part(m, "eyes_stalk", PartSlot.EYES, 4, Diet.NONE, 0.2);
        part(m, "eyes_compound", PartSlot.EYES, 6, Diet.NONE, 0.1);
        part(m, "spikes_back", PartSlot.DETAIL, 6, Diet.NONE, 0.4);
        part(m, "detail_quills", PartSlot.DETAIL, 6, Diet.NONE, 0.3);
        part(m, "snout_barb", PartSlot.DETAIL, 5, Diet.NONE, 0.3);
        part(m, "fin_jet", PartSlot.FIN, 7, Diet.NONE, 0.35);
        part(m, "spark_gland", PartSlot.DETAIL, 8, Diet.NONE, 0.3);
        part(m, "ink_sac", PartSlot.DETAIL, 8, Diet.NONE, 0.35);
        part(m, "mouth_sucker", PartSlot.MOUTH, 9, Diet.CARNIVORE, 0.25);
        part(m, "cilia", PartSlot.DETAIL, 6, Diet.NONE, 0.25);
        part(m, "old_ones_crest", PartSlot.DETAIL, 6, Diet.NONE, 0.3);
        part(m, "leg_paddle", PartSlot.LEG, 10, Diet.NONE, 0.5);
        part(m, "leg_stout", PartSlot.LEG, 8, Diet.NONE, 0.6);
        part(m, "antennae", PartSlot.DETAIL, 4, Diet.NONE, 0.3);
        part(m, "lure_light", PartSlot.DETAIL, 4, Diet.NONE, 0.3);
        PARTS = PartLookup.of(m);
    }

    private static void part(Map<String, PartDefinition> m, String name, PartSlot slot, int complexity, Diet diet, double reach) {
        String id = "primordia:" + name;
        m.put(id, new PartDefinition(id, slot, complexity, 20, Stats.ZERO, Set.of(), reach, diet, UnlockRule.NONE));
    }

    public static void main(String[] args) {
        stageRulesKeepSpawnlingsOutOfLandSystems();
        spawnlingsAndLandPlayersNeverHurtEachOther();
        growthRunsThroughFiveSteps();
        sizeStartsTinyAndEndsWhereLandBodiesStart();
        aSizeUpComesEveryFiveBites();
        everyDietIsPaidAtOnePace();
        sizeDecidesWhoHuntsWhom();
        dnaMatchesALandStart();
        foodMixSetsTheDiet();
        swimPartsUnlockByStep();
        starterIsAValidSwimBody();
        swimPartsAreFoundOnSwimmers();
        crawlOutMakesAValidLandBody();
        crawlOutMouthFollowsDiet();
        speciesNeverMovesBackwards();
        crawlOutResetsTheFounder();
        microSwimmersAreValidSwimBodies();
        spawnlingsLookAndSoundTheirOwn();
        moistureCantBeGamed();
        friendsKeepTheirShare();
        newTidePoolLife();
        sporesFullRoster();
        theOldOne();
        newGenerationOnlyFromTheCreatureStageAtYourOwnPool();
        newGenerationHatchlingIsTheSameSpecies();
        newGenerationGrowsBackIntoItsParent();
        newGenerationLeavesTheSpeciesAlone();
        everyGrownPartWorksInTheWater();
        filterFeedingIsSlowAndExposed();
        theGulperChokesOnSpines();
        crawlOutSaysWhatCarriedOver();
        huntingIsAGameOfItsOwn();
        spikesGuardTheSideTheySitOn();
        aMateComesToYouInTheEnd();
        System.out.println("Tide pool tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void stageRulesKeepSpawnlingsOutOfLandSystems() {
        for (Feature f : List.of(Feature.NEST_RAIDS, Feature.MIGRATION, Feature.ACTIVE_ABILITIES, Feature.SOCIAL, Feature.PACK,
                Feature.LAND_EDITOR, Feature.GEAR_BONUS, Feature.CREATURE_GOALS, Feature.WILD_DNA)) {
            check("tide pool blocks " + f, !StageRules.allows(Stage.TIDE_POOL, f));
            check("creature allows " + f, StageRules.allows(Stage.CREATURE, f));
        }
        check("tide pool has the swim editor", StageRules.allows(Stage.TIDE_POOL, Feature.SWIM_EDITOR));
        check("tide pool has drift food", StageRules.allows(Stage.TIDE_POOL, Feature.TIDE_POOL_LIFE));
        check("creature has no swim editor", !StageRules.allows(Stage.CREATURE, Feature.SWIM_EDITOR));
        check("creature has no drift food", !StageRules.allows(Stage.CREATURE, Feature.TIDE_POOL_LIFE));
        check("tribe keeps the pack", StageRules.allows(Stage.TRIBE, Feature.PACK));
        check("tribe has no creature goal", !StageRules.allows(Stage.TRIBE, Feature.CREATURE_GOALS));
        for (Feature f : Feature.values()) check("unhatched gets no " + f, !StageRules.allows(Stage.NONE, f));
        check("unknown stage gets nothing", !StageRules.allows("bogus", Feature.PACK));
    }

    static void spawnlingsAndLandPlayersNeverHurtEachOther() {
        check("spawnling vs spawnling", StageRules.canHurt(Stage.TIDE_POOL, Stage.TIDE_POOL));
        check("creature vs creature", StageRules.canHurt(Stage.CREATURE, Stage.CREATURE));
        check("creature vs tribe", StageRules.canHurt(Stage.CREATURE, Stage.TRIBE));
        check("creature cannot hurt spawnling", !StageRules.canHurt(Stage.CREATURE, Stage.TIDE_POOL));
        check("spawnling cannot hurt chief", !StageRules.canHurt(Stage.TIDE_POOL, Stage.TRIBE));
        check("unhatched cannot hurt spawnling", !StageRules.canHurt(Stage.NONE, Stage.TIDE_POOL));
        check("unhatched vs creature is vanilla", StageRules.canHurt(Stage.NONE, Stage.CREATURE));
    }

    static void growthRunsThroughFiveSteps() {
        check("five steps", TidePoolRules.STEPS == 5);
        check("starts at step 0", TidePoolRules.step(0) == 0);
        check("full growth is 600", TidePoolRules.fullGrowth() == 600);
        check("60 reaches step 1", TidePoolRules.step(59) == 0 && TidePoolRules.step(60) == 1);
        check("full at 600", !TidePoolRules.fullSize(599) && TidePoolRules.fullSize(600) && TidePoolRules.step(9999) == 5);
        int[] oldFor = {0, 60, 150, 285, 480, 750};
        boolean sameStep = true, sameShare = true;
        for (int g = 0; g <= 800; g++) {
            int s = 0;
            while (s < 5 && g >= oldFor[s + 1]) s++;
            int now = TidePoolRules.fromOldGrowth(g);
            sameStep &= TidePoolRules.step(now) == s;
            if (s < 5) sameShare &= Math.abs(TidePoolRules.stepProgress(now) - (g - oldFor[s]) / (double) (oldFor[s + 1] - oldFor[s])) < 0.02;
        }
        check("old growth keeps its step", sameStep);
        check("and its share of the way to the next", sameShare);
        check("progress half way", Math.abs(TidePoolRules.stepProgress(30) - 0.5) < 1e-9);
        check("progress full", TidePoolRules.stepProgress(900) == 1);
        int[] reached = TidePoolRules.stepsReached(30, 300);
        check("a big meal reaches steps 1 to 3", reached.length == 3 && reached[0] == 1 && reached[2] == 3);
        check("no step reached", TidePoolRules.stepsReached(41, 42).length == 0);
        int prev = -1;
        boolean rising = true;
        for (int s = 0; s <= 5; s++) { rising &= TidePoolRules.growthFor(s) > prev; prev = TidePoolRules.growthFor(s); }
        check("steps get longer", rising);
        check("a bit is worth the same whatever it is, so every diet grows alike", TidePoolRules.PLANT_GROWTH == TidePoolRules.MEAT_GROWTH);
        check("the meter fills in about 100 bits", 100 * TidePoolRules.PLANT_GROWTH >= TidePoolRules.fullGrowth()
                && 90 * TidePoolRules.PLANT_GROWTH < TidePoolRules.fullGrowth());
    }

    static void aSizeUpComesEveryFiveBites() {
        check("20 size-ups to full size", TidePoolRules.sizes() == 20 && TidePoolRules.size(TidePoolRules.fullGrowth()) == 20 && TidePoolRules.size(9999) == 20);
        boolean onTime = true, rises = true, kept = true, onStep = true;
        int before = 0, sinceUp = 0;
        for (int g = TidePoolRules.PLANT_GROWTH; g <= TidePoolRules.fullGrowth(); g += TidePoolRules.PLANT_GROWTH) {
            sinceUp++;
            int size = TidePoolRules.size(g);
            onTime &= size == before + (sinceUp == 5 ? 1 : 0);
            if (size > before) sinceUp = 0;
            rises &= size == before || TidePoolRules.heightAt(g) > TidePoolRules.heightAt(g - 1);
            before = size;
        }
        for (int g = 0; g <= TidePoolRules.fullGrowth(); g++)
            for (int lost : new int[]{TidePoolRules.afterDeath(g), dev.primordia.core.tidepool.TidePoolLife.leechDrain(g), dev.primordia.core.tidepool.TidePoolLife.drainPlayer(g, 40)})
                kept &= TidePoolRules.size(lost) == TidePoolRules.size(g) && lost <= g;
        for (int s = 0; s <= TidePoolRules.STEPS; s++)
            onStep &= TidePoolRules.growthFor(s) % TidePoolRules.SIZE_GROWTH == 0 && Math.abs(TidePoolRules.heightAt(TidePoolRules.growthFor(s)) - TidePoolRules.height(s)) < 1e-9;
        check("each on the fifth bite", onTime);
        check("each makes the body bigger", rises);
        check("dying, a Leechling or another's sucker never takes one back, so none is earned twice", kept);
        check("a growth step is always a size-up, at the step's own height", onStep);
        int[] at = new int[TidePoolRules.sizes()];
        for (int i = 1; i <= at.length; i++) at[i - 1] = TidePoolRules.sizeInStep(i);
        check("the notes climb through each step and start again: " + java.util.Arrays.toString(at),
                java.util.Arrays.equals(at, new int[]{1, 2, 1, 2, 3, 1, 2, 3, 4, 1, 2, 3, 4, 5, 1, 2, 3, 4, 5, 6}));
    }

    static void everyDietIsPaidAtOnePace() {
        check("a grazer's size-up pays in full, a hunter's what is left to pay", TidePoolRules.sizeDna(0) == TidePoolRules.SIZE_DNA && TidePoolRules.sizeDna(3) == TidePoolRules.SIZE_DNA - 3
                && TidePoolRules.sizeDna(25) == 0);
        check("a kill of the smallest prey is worth a size-up", TidePoolRules.killBits(dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER.meat) * TidePoolRules.MEAT_GROWTH >= TidePoolRules.SIZE_GROWTH);
        check("what can't be eaten leaves nothing", TidePoolRules.killBits(0) == 0);
        check("food is pulled further on a phone", TidePoolRules.PULL_PHONE > TidePoolRules.PULL);
    }

    /** The one rule of the water: smaller than you is food or flees, your size is a fight, bigger is danger. */
    static void sizeDecidesWhoHuntsWhom() {
        for (var k : dev.primordia.core.tidepool.MicroSwimmers.Kind.values()) {
            if (!k.mind().attacksSpawnlings() || k.role == dev.primordia.core.tidepool.MicroSwimmers.Role.APEX || k.height != k.bulk()) continue;
            boolean one = true;
            for (int s = k.fromStep; s <= TidePoolRules.STEPS; s++) one &= !(k.chases(s) && TidePoolRules.height(s) >= k.height);
            check(k + " never hunts a Spawnling its own size or bigger", one);
        }
    }

    static void sizeStartsTinyAndEndsWhereLandBodiesStart() {
        check("hatchling about 0.18 blocks", Math.abs(TidePoolRules.height(0) - 0.18) < 1e-9);
        check("full size is the smallest land body", Math.abs(TidePoolRules.height(5) - dev.primordia.core.anim.BodyFit.MIN_HEIGHT) < 1e-9);
        check("scale above the vanilla floor of 0.0625", TidePoolRules.scale(0) >= 0.0625);
        boolean growing = true;
        for (int s = 1; s <= 5; s++) growing &= TidePoolRules.height(s) > TidePoolRules.height(s - 1);
        check("every step is bigger", growing);
        check("out of range clamps", TidePoolRules.height(-3) == TidePoolRules.height(0) && TidePoolRules.height(12) == TidePoolRules.height(5));
    }

    static void dnaMatchesALandStart() {
        int dna = TidePoolRules.expectedDna(93, 47);
        check("a run pays steps, size-ups and crawling out, not food (" + dna + ")", dna == 290 && TidePoolRules.expectedDna(0, 0) == dna);
        check("each step pays more", TidePoolRules.stepDna(1) < TidePoolRules.stepDna(5));
        check("no DNA for step 0 or 6", TidePoolRules.stepDna(0) == 0 && TidePoolRules.stepDna(6) == 0);
    }

    static void foodMixSetsTheDiet() {
        check("nothing eaten is omnivore", FoodLog.EMPTY.diet() == Diet.OMNIVORE);
        check("all plants is herbivore", new FoodLog(40, 0).diet() == Diet.HERBIVORE);
        check("mostly plants is herbivore", new FoodLog(70, 30).diet() == Diet.HERBIVORE);
        check("mostly meat is carnivore", new FoodLog(30, 70).diet() == Diet.CARNIVORE);
        check("a mix is omnivore", new FoodLog(50, 50).diet() == Diet.OMNIVORE);
        check("eat counts", FoodLog.EMPTY.eat(true).eat(false).eat(false).equals(new FoodLog(2, 1)));
        check("negative counts clamp", new FoodLog(-2, -1).total() == 0);
    }

    static void swimPartsUnlockByStep() {
        check("hatchling has three parts", SwimParts.unlockedAt(0).size() == 3);
        check("side fins at step 1", SwimParts.newAt(1).contains("primordia:fin_side"));
        check("fangs are found, not grown", !SwimParts.unlockedAt(4).contains("primordia:mouth_fangs") && SwimParts.isSwimPart("primordia:mouth_fangs"));
        check("everything by step 4", SwimParts.unlockedAt(4).size() == SwimParts.UNLOCK_STEP.size());
        check("wings are not swim parts", !SwimParts.isSwimPart("primordia:wing_membrane"));
        for (String id : SwimParts.UNLOCK_STEP.keySet()) check("swim part exists: " + id, PARTS.get(id).isPresent());
        for (String id : SwimParts.FOUND_ON.keySet()) check("found swim part exists: " + id, PARTS.get(id).isPresent());
    }

    /** Density check gap 2: parts found on the swimmers that wear them, plus an attack part and a speed part. */
    static void swimPartsAreFoundOnSwimmers() {
        check("ten found parts, the rest grown", SwimParts.FOUND_ON.size() == 10 && SwimParts.UNLOCK_STEP.size() == 8);
        check("spikes from a Shellmite, quills from a Stingbell", SwimParts.FOUND_ON.get("primordia:spikes_back") == dev.primordia.core.tidepool.MicroSwimmers.Kind.SHELLMITE
                && SwimParts.FOUND_ON.get("primordia:detail_quills") == dev.primordia.core.tidepool.MicroSwimmers.Kind.STINGBELL);
        java.util.Random rng = new java.util.Random(9);
        boolean wear = true;
        for (var e : SwimParts.FOUND_ON.entrySet())
            for (int i = 0; i < 30; i++)
                wear &= dev.primordia.core.tidepool.MicroSwimmers.design(e.getValue(), rng).parts().stream().anyMatch(p -> p.partId().equals(e.getKey()));
        check("every kind always wears the part it leaves", wear);
        Genome mite = dev.primordia.core.tidepool.MicroSwimmers.design(dev.primordia.core.tidepool.MicroSwimmers.Kind.SHELLMITE, rng);
        check("a lucky kill leaves the part", SwimParts.dropFrom(mite, Set.of(), 0.1, 0.5).equals(java.util.Optional.of("primordia:spikes_back")));
        check("an unlucky kill leaves nothing", SwimParts.dropFrom(mite, Set.of(), SwimParts.FIND_CHANCE, 0.5).isEmpty());
        check("a part you have isn't left again", SwimParts.dropFrom(mite, Set.of("primordia:spikes_back"), 0.0, 0.5).isEmpty());
        Genome lurk = dev.primordia.core.tidepool.MicroSwimmers.design(dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW, rng);
        java.util.Set<String> lurkDrops = new java.util.HashSet<>();
        for (double pick = 0; pick < 1; pick += 0.1) SwimParts.dropFrom(lurk, Set.of(), 0, pick).ifPresent(lurkDrops::add);
        check("a Lurkjaw can leave its barb, fangs or spikes " + lurkDrops, lurkDrops.contains(SwimParts.BARB) && lurkDrops.size() == 3);
        // The attack part adds bite and the speed part adds swim speed, both capped.
        Genome g = SwimParts.starter(UUID.randomUUID(), "S");
        var vz = dev.primordia.core.anim.Vec3.ZERO;
        Genome armed = g.withParts(new java.util.ArrayList<>(g.parts()) {{
            add(new PartPlacement(SwimParts.BARB, 0.95, 0, vz, 1, false));
            add(new PartPlacement(SwimParts.JET, 0.2, 0, vz, 1, false));
        }});
        check("no barb, no extra bite; no jet, no extra speed", SwimParts.barbBite(g) == 0 && SwimParts.jetSpeed(g) == 0);
        check("a barb adds bite", SwimParts.barbBite(armed) == SwimParts.BARB_BITE);
        check("a jet adds swim speed", SwimParts.jetSpeed(armed) == SwimParts.JET_SPEED);
        Genome stacked = armed;
        for (int i = 0; i < 4; i++) stacked = stacked.withParts(new java.util.ArrayList<>(stacked.parts()) {{
            add(new PartPlacement(SwimParts.BARB, 0.9, 0, vz, 1, false));
            add(new PartPlacement(SwimParts.JET, 0.25, 0, vz, 1, false));
        }});
        check("barbs and jets are capped", SwimParts.barbBite(stacked) == SwimParts.BARB_MAX && SwimParts.jetSpeed(stacked) == SwimParts.JET_MAX);
        check("barb and jet are usable once found", SwimParts.usable(SwimParts.BARB, 0, Set.of(SwimParts.BARB)) && !SwimParts.usable(SwimParts.JET, 4, Set.of()));
        check("found parts and grown parts don't overlap", SwimParts.FOUND_ON.keySet().stream().noneMatch(SwimParts.UNLOCK_STEP::containsKey));
    }

    static void starterIsAValidSwimBody() {
        Genome g = SwimParts.starter(UUID.randomUUID(), "Spawnling");
        check("starter uses step-0 parts", SwimParts.allowed(g, 0, Set.of()));
        check("starter is valid", valid(g));
        check("starter can move", StatCalculator.profile(g, PARTS).canMove());
        Genome fangs = g.withParts(List.of(new PartPlacement("primordia:mouth_fangs", 1, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:fin_tail", 0, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("fangs not allowed until found", !SwimParts.allowed(fangs, 4, Set.of()));
        check("fangs allowed once found, at any step", SwimParts.allowed(fangs, 0, Set.of("primordia:mouth_fangs")));
        Genome legs = g.withParts(List.of(new PartPlacement("primordia:leg_stout", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 1, true)));
        check("land legs never allowed in the swim editor", !SwimParts.allowed(legs, 5, Set.of("primordia:leg_stout")));
    }

    static void crawlOutMakesAValidLandBody() {
        Genome starter = SwimParts.starter(UUID.randomUUID(), "Spawnling");
        Genome land = SwimToLand.convert(starter, new FoodLog(50, 50), PARTS);
        check("starter lands valid", valid(land));
        check("no side fins grows stout legs", count(land, SwimToLand.STOUT_LEG) == 2);
        check("tail fin carries over", count(land, "primordia:fin_tail") == 1);
        check("eyes carry over", count(land, "primordia:eyes_basic") == 1);
        check("next generation", land.generation() == starter.generation() + 1);
        check("same genome id and paint", land.id().equals(starter.id()) && land.paint().equals(starter.paint()));

        Genome finned = starter.withParts(List.of(
                new PartPlacement("primordia:fin_tail", 0, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:fin_side", 0.95, 90, dev.primordia.core.anim.Vec3.ZERO, 1.2, true),
                new PartPlacement("primordia:mouth_filter", 1, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:spikes_back", 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        Genome finnedLand = SwimToLand.convert(finned, new FoodLog(60, 5), PARTS);
        check("side fins become paddle legs", count(finnedLand, SwimToLand.PADDLE_LEG) == 1 && count(finnedLand, "primordia:fin_side") == 0);
        check("no extra stout legs", count(finnedLand, SwimToLand.STOUT_LEG) == 0);
        check("paddle legs keep their size", finnedLand.parts().stream().anyMatch(p -> p.partId().equals(SwimToLand.PADDLE_LEG) && p.scale() == 1.2 && p.mirror()));
        check("legs kept on the body", finnedLand.parts().stream().filter(p -> p.partId().equals(SwimToLand.PADDLE_LEG)).allMatch(p -> p.seg() <= 0.8));
        check("spikes carry over", count(finnedLand, "primordia:spikes_back") == 1);
        check("finned lands valid", valid(finnedLand));
        check("paddle legs are new parts to unlock", SwimToLand.partsAdded(finned, finnedLand).contains(SwimToLand.PADDLE_LEG));
    }

    static void crawlOutMouthFollowsDiet() {
        Genome starter = SwimParts.starter(UUID.randomUUID(), "Spawnling");
        check("plant eater gets a grazer mouth", count(SwimToLand.convert(starter, new FoodLog(90, 5), PARTS), "primordia:mouth_grazer") == 1);
        check("meat eater gets fangs", count(SwimToLand.convert(starter, new FoodLog(5, 90), PARTS), "primordia:mouth_fangs") == 1);
        check("mixed eater keeps the basic mouth", count(SwimToLand.convert(starter, new FoodLog(50, 50), PARTS), "primordia:mouth_basic") == 1);
        check("land diet follows food", Diet.of(SwimToLand.convert(starter, new FoodLog(5, 90), PARTS), PARTS) == Diet.CARNIVORE);
        Genome filter = starter.withParts(List.of(new PartPlacement("primordia:fin_tail", 0, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:mouth_filter", 1, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("a matching swim mouth is kept", count(SwimToLand.convert(filter, new FoodLog(90, 0), PARTS), "primordia:mouth_filter") == 1);
        Genome two = filter.withParts(List.of(new PartPlacement("primordia:fin_tail", 0, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:mouth_filter", 1, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:mouth_fangs", 0.9, 180, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        Genome twoLand = SwimToLand.convert(two, new FoodLog(90, 0), PARTS);
        int mouths = (int) twoLand.parts().stream().filter(p -> p.partId().startsWith("primordia:mouth")).count();
        check("one mouth on land", mouths == 1);
        Genome none = filter.withParts(List.of(new PartPlacement("primordia:fin_tail", 0, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("a mouthless swimmer grows a mouth", count(SwimToLand.convert(none, FoodLog.EMPTY, PARTS), "primordia:mouth_basic") == 1);
    }

    static void speciesNeverMovesBackwards() {
        check("later of creature and tide pool", StageRules.later(Stage.CREATURE, Stage.TIDE_POOL).equals(Stage.CREATURE));
        check("later of tide pool and tribe", StageRules.later(Stage.TIDE_POOL, Stage.TRIBE).equals(Stage.TRIBE));
        check("none is earliest", StageRules.later(Stage.NONE, Stage.TIDE_POOL).equals(Stage.TIDE_POOL));

        SpeciesBook book = new SpeciesBook();
        UUID chief = UUID.randomUUID(), late = UUID.randomUUID();
        Genome land = SwimToLand.convert(SwimParts.starter(chief, "Chief"), FoodLog.EMPTY, PARTS);
        UUID species = land.id();
        book.player(chief, species, land, land, "Kin", Stage.TRIBE);
        Genome larva = SwimParts.starter(late, "Late");
        book.player(late, species, larva, larva, "Kin", Stage.TIDE_POOL);
        Species s = book.find(species).orElseThrow();
        check("a late spawnling keeps the species in its stage", s.stage().equals(Stage.TRIBE));
        check("a late spawnling's larva is not the species body", s.body().equals(land));
        check("the late spawnling still joins as owner", s.owners().contains(late));
        book.player(chief, species, land, land, "Kin", Stage.CIVILIZATION);
        check("moving forward still works", book.find(species).orElseThrow().stage().equals(Stage.CIVILIZATION));
    }

    static void crawlOutResetsTheFounder() {
        SpeciesBook book = new SpeciesBook();
        UUID p = UUID.randomUUID();
        Genome larva = SwimParts.starter(p, "Spawnling");
        book.player(p, larva.id(), larva, larva, "Spawnling", Stage.TIDE_POOL);
        Genome land = SwimToLand.convert(larva, new FoodLog(10, 30), PARTS);
        check("crawl out changes the record", book.crawledOut(larva.id(), land));
        Species s = book.find(larva.id()).orElseThrow();
        check("the land body is the founder", s.founderBody().equals(land));
        check("the land body is current", s.body().equals(land));
        check("the species is a creature now", s.stage().equals(Stage.CREATURE));
        check("unknown species changes nothing", !book.crawledOut(UUID.randomUUID(), land));
    }

    static void microSwimmersAreValidSwimBodies() {
        java.util.Random rng = new java.util.Random(11);
        boolean valid = true, swim = true;
        int hunters = 0;
        for (int i = 0; i < 400; i++) {
            var kind = dev.primordia.core.tidepool.MicroSwimmers.roll(rng);
            if (kind == dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER) hunters++;
            Genome g = dev.primordia.core.tidepool.MicroSwimmers.design(kind, rng);
            valid &= valid(g);
            swim &= SwimParts.allowed(g, 5, SwimParts.FOUND_ON.keySet());
            if (kind == dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER) valid &= Diet.of(g, PARTS) == Diet.CARNIVORE;
            else valid &= Diet.of(g, PARTS).eatsPlants();
        }
        check("micro-swimmers are valid bodies with the right diet", valid);
        check("micro-swimmers use only swim parts", swim);
        check("about a third are hunters (" + hunters + ")", hunters > 80 && hunters < 160);
        check("hunters chase small spawnlings only", dev.primordia.core.tidepool.MicroSwimmers.hunts(1) && !dev.primordia.core.tidepool.MicroSwimmers.hunts(2));
        check("hunters are bigger than grazers", dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER.height > dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER.height);
    }

    // ---- brief O: more life in the Tide Pool -------------------------------------------------------------------

    static void newTidePoolLife() {
        dev.primordia.core.tidepool.MicroSwimmers.Kind ring = dev.primordia.core.tidepool.MicroSwimmers.Kind.RINGFIN,
                leech = dev.primordia.core.tidepool.MicroSwimmers.Kind.LEECHLING, spit = dev.primordia.core.tidepool.MicroSwimmers.Kind.SPITFRY,
                bloat = dev.primordia.core.tidepool.MicroSwimmers.Kind.BLOATFIN, needle = dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER;
        // Each new kind appears at its step and never before.
        boolean steps = true;
        for (var k : List.of(ring, leech, spit, bloat))
            for (int s = 0; s <= TidePoolRules.STEPS; s++)
                steps &= dev.primordia.core.tidepool.MicroSwimmers.kindsAt(s).contains(k) == (s >= k.fromStep);
        check("each new kind appears at its step and never before", steps && ring.fromStep == 1 && leech.fromStep == 2 && spit.fromStep == 2 && bloat.fromStep == 3);
        check("each new kind is announced at its step", dev.primordia.core.tidepool.MicroSwimmers.newAt(1).contains(ring)
                && dev.primordia.core.tidepool.MicroSwimmers.newAt(2).containsAll(List.of(leech, spit)) && dev.primordia.core.tidepool.MicroSwimmers.newAt(3).contains(bloat));
        check("a rolled kind is never one from a later step", rollsStayInStep());
        // The cap: one more swimmer at steps 2 and 4, and one area cap plus half for each extra Spawnling.
        int m1 = dev.primordia.core.tidepool.MicroSwimmers.maxNearby(1), m2 = dev.primordia.core.tidepool.MicroSwimmers.maxNearby(2),
                m3 = dev.primordia.core.tidepool.MicroSwimmers.maxNearby(3), m4 = dev.primordia.core.tidepool.MicroSwimmers.maxNearby(4);
        check("room for one more swimmer at steps 2, 3 and 4", m2 - m1 == 2 && m3 - m2 == 2 && m4 - m3 == 2);
        check("one Spawnling has the cap", dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 1) == 9 && dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 0) == 9);
        check("two share one cap plus half, rounded up", dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 2) == 14 && dev.primordia.core.tidepool.MicroSwimmers.areaCap(10, 2) == 15);
        check("three and four add half a cap each", dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 3) == 18 && dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 4) == 23);
        check("a crowded pool is less than a soup", dev.primordia.core.tidepool.MicroSwimmers.areaCap(9, 4) < TidePoolRules.sharedCap(9, 4));
        // The Leechling.
        boolean floor = true;
        for (int g = 0; g <= TidePoolRules.fullGrowth(); g++) {
            int after = dev.primordia.core.tidepool.TidePoolLife.leechDrain(g);
            floor &= after <= g && TidePoolRules.step(after) == TidePoolRules.step(g) && after >= g - dev.primordia.core.tidepool.TidePoolLife.LEECH_DRAIN;
        }
        check("a Leechling never drains below the size reached", floor && dev.primordia.core.tidepool.TidePoolLife.leechDrain(TidePoolRules.growthFor(2)) == TidePoolRules.growthFor(2));
        check("a drain on a player never goes below their size either", dev.primordia.core.tidepool.TidePoolLife.drainPlayer(TidePoolRules.growthFor(3) + 1, 5) == TidePoolRules.growthFor(3));
        Genome plain = body("fin_tail", "mouth_basic", "eyes_basic");
        check("a Leechling latches onto a moving Spawnling", dev.primordia.core.tidepool.TidePoolLife.canLatch(false, 0, false, plain));
        check("never in the Swim Editor, never on an idle player, never two",
                !dev.primordia.core.tidepool.TidePoolLife.canLatch(true, 0, false, plain)
                        && !dev.primordia.core.tidepool.TidePoolLife.canLatch(false, dev.primordia.core.tidepool.TidePoolLife.STILL_TICKS, false, plain)
                        && !dev.primordia.core.tidepool.TidePoolLife.canLatch(false, 0, true, plain));
        check("back spikes keep a Leechling off", !dev.primordia.core.tidepool.TidePoolLife.canLatch(false, 0, false, body("fin_tail", "mouth_basic", "spikes_back")));
        check("a dash, a scrape at speed or a zap shakes it off", dev.primordia.core.tidepool.TidePoolLife.shakesOff(0.25, true, false, false)
                && dev.primordia.core.tidepool.TidePoolLife.shakesOff(0.12, false, true, false) && dev.primordia.core.tidepool.TidePoolLife.shakesOff(0, false, false, true)
                && !dev.primordia.core.tidepool.TidePoolLife.shakesOff(0.12, true, false, false) && !dev.primordia.core.tidepool.TidePoolLife.shakesOff(0.05, false, true, false));
        check("a Leechling goes by real size, not a dorsal fin", leech.chases(3, 4) && !leech.chases(1, 1));
        // Fears.
        check("fears are data on the kinds", needle.fears.contains(dev.primordia.core.tidepool.MicroSwimmers.Fear.ZAP) && spit.fears.contains(dev.primordia.core.tidepool.MicroSwimmers.Fear.MOUTHS)
                && dev.primordia.core.tidepool.MicroSwimmers.Fear.parse("zap", "poison", "mouths", "spikes", "?").size() == 4);
        check("a Needlemaw breaks off from a spark gland or back spikes", dev.primordia.core.tidepool.TidePoolLife.breaksOff(needle, body("fin_tail", "mouth_basic", "spark_gland"))
                && dev.primordia.core.tidepool.TidePoolLife.breaksOff(needle, body("fin_tail", "mouth_basic", "spikes_back"))
                && !dev.primordia.core.tidepool.TidePoolLife.breaksOff(needle, plain));
        check("a Lurkjaw fears quills and ink", dev.primordia.core.tidepool.TidePoolLife.breaksOff(dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW, body("fin_tail", "mouth_basic", "ink_sac"))
                && dev.primordia.core.tidepool.TidePoolLife.breaksOff(dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW, body("fin_tail", "mouth_basic", "detail_quills")));
        check("a Spitfry fears mouths that crack", dev.primordia.core.tidepool.TidePoolLife.breaksOff(spit, body("fin_tail", "mouth_fangs"))
                && dev.primordia.core.tidepool.TidePoolLife.breaksOff(spit, body("fin_tail", "mouth_basic", "snout_barb")) && !dev.primordia.core.tidepool.TidePoolLife.breaksOff(spit, plain));
        check("the Gulper fears nothing", dev.primordia.core.tidepool.MicroSwimmers.Kind.GULPER.fears.isEmpty());
        // Ringfin, Spitfry, Bloatfin.
        check("a Ringfin closes each lap, then darts", dev.primordia.core.tidepool.TidePoolLife.orbitRadius(0) == 2.0
                && dev.primordia.core.tidepool.TidePoolLife.orbitRadius(1) < 2.0 && !dev.primordia.core.tidepool.TidePoolLife.dartsThrough(2) && dev.primordia.core.tidepool.TidePoolLife.dartsThrough(3)
                && dev.primordia.core.tidepool.TidePoolLife.orbitRadius(10) >= dev.primordia.core.tidepool.TidePoolLife.ORBIT_MIN);
        check("a Ringfin bites for half a heart and pays 2 meat", ring.attack == 1 && ring.meat == 2);
        check("a Spitfry keeps 5 to 7 blocks and flees when closed on",
                dev.primordia.core.tidepool.TidePoolLife.keep(6) == dev.primordia.core.tidepool.TidePoolLife.Keep.HOLD
                        && dev.primordia.core.tidepool.TidePoolLife.keep(9) == dev.primordia.core.tidepool.TidePoolLife.Keep.CLOSE_IN
                        && dev.primordia.core.tidepool.TidePoolLife.keep(4) == dev.primordia.core.tidepool.TidePoolLife.Keep.BACK_OFF
                        && dev.primordia.core.tidepool.TidePoolLife.keep(2) == dev.primordia.core.tidepool.TidePoolLife.Keep.FLEE);
        check("a Spitfry fires every 3 seconds, never while fleeing", dev.primordia.core.tidepool.TidePoolLife.shoots(6, 60) && !dev.primordia.core.tidepool.TidePoolLife.shoots(6, 59)
                && !dev.primordia.core.tidepool.TidePoolLife.shoots(2, 200) && dev.primordia.core.tidepool.TidePoolLife.SPINE_DAMAGE == 1f);
        check("a Bloatfin swells when hurt or crowded, then rests", dev.primordia.core.tidepool.TidePoolLife.puffs(true, 0, 1000)
                && dev.primordia.core.tidepool.TidePoolLife.puffs(false, 3, 1000) && !dev.primordia.core.tidepool.TidePoolLife.puffs(false, 2, 1000)
                && !dev.primordia.core.tidepool.TidePoolLife.puffs(true, 5, 10) && bloat.meat == 4 && !bloat.chases(4) && bloat.grazes());
        // The parts.
        check("the three parts are found on the swimmers that wear them", SwimParts.FOUND_ON.get(SwimParts.SPARK) == ring
                && SwimParts.FOUND_ON.get(SwimParts.INK) == bloat && SwimParts.FOUND_ON.get(SwimParts.SUCKER) == leech);
        java.util.Random rng = new java.util.Random(5);
        boolean wears = true;
        for (int i = 0; i < 30; i++)
            wears &= count(dev.primordia.core.tidepool.MicroSwimmers.design(ring, rng), SwimParts.SPARK) > 0
                    && count(dev.primordia.core.tidepool.MicroSwimmers.design(bloat, rng), SwimParts.INK) > 0
                    && count(dev.primordia.core.tidepool.MicroSwimmers.design(leech, rng), SwimParts.SUCKER) > 0;
        check("each wears its part, so it can drop it", wears);
        var spark = dev.primordia.core.tidepool.TidePoolLife.Power.SPARK;
        var ink = dev.primordia.core.tidepool.TidePoolLife.Power.INK;
        check("recharges: zap 8 s, ink 12 s", spark.recharge == 160 && ink.recharge == 240
                && dev.primordia.core.tidepool.TidePoolLife.rechargeLeft(spark, 100, 200) == 60 && dev.primordia.core.tidepool.TidePoolLife.rechargeLeft(spark, 100, 260) == 0
                && dev.primordia.core.tidepool.TidePoolLife.rechargeLeft(ink, 0, 239) == 1);
        check("land recharges: shock 12 s, ink puff 20 s", dev.primordia.core.tidepool.TidePoolLife.SHOCK_RECHARGE == 240 && dev.primordia.core.tidepool.TidePoolLife.PUFF_LAND_RECHARGE == 400);
        check("the zap is on the first key and the ink on the second, two at most",
                dev.primordia.core.tidepool.TidePoolLife.powers(body("fin_tail", "mouth_basic", "ink_sac", "spark_gland")).equals(List.of(spark, ink))
                        && dev.primordia.core.tidepool.TidePoolLife.powers(plain).isEmpty() && dev.primordia.core.tidepool.TidePoolLife.Power.onKey(2) == null);
        int total = 0, meats = 0, g0 = 100, g = g0;
        for (int t = 1; t <= dev.primordia.core.tidepool.TidePoolLife.SUCK_TICKS + 40; t++) {
            int gain = dev.primordia.core.tidepool.TidePoolLife.suckGain(t);
            if (gain > 0 && dev.primordia.core.tidepool.TidePoolLife.logsMeat(g, g + gain)) meats++;
            g += gain;
            total += gain;
        }
        check("a sucker gains 2 growth a second for up to 5 seconds (" + total + ")", total == 10);
        check("the sucker's gain is counted as meat (" + meats + ")", meats == (g0 + total) / TidePoolRules.MEAT_GROWTH - g0 / TidePoolRules.MEAT_GROWTH && meats >= 2);
        check("a sucker takes only something bigger, never a weak spot", dev.primordia.core.tidepool.TidePoolLife.canSuck(0.9, 0.3, false)
                && !dev.primordia.core.tidepool.TidePoolLife.canSuck(0.2, 0.3, false) && !dev.primordia.core.tidepool.TidePoolLife.canSuck(3, 0.3, true));
        check("zap, ink and sucker leave players alone unless creature fighting is on", !dev.primordia.core.tidepool.TidePoolLife.touchesPlayers(false)
                && dev.primordia.core.tidepool.TidePoolLife.touchesPlayers(true));
        check("a sucker mouth is a meat mouth", Diet.of(body("fin_tail", "mouth_sucker"), PARTS) == Diet.CARNIVORE);
        check("the new parts are swim parts you must find", SwimParts.isSwimPart(SwimParts.SPARK) && !SwimParts.usable(SwimParts.INK, 5, Set.of())
                && SwimParts.usable(SwimParts.SUCKER, 0, Set.of(SwimParts.SUCKER)));
    }

    // ---- brief O part 2: every Spore cell mind has a swimmer --------------------------------------------------------

    static void sporesFullRoster() {
        java.util.Map<dev.primordia.core.tidepool.MicroSwimmers.Kind, Integer> steps = java.util.Map.of(
                dev.primordia.core.tidepool.MicroSwimmers.Kind.DRIFTJAW, 0, dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL, 0,
                dev.primordia.core.tidepool.MicroSwimmers.Kind.POPBLADDER, 1, dev.primordia.core.tidepool.MicroSwimmers.Kind.SEEPLING, 1,
                dev.primordia.core.tidepool.MicroSwimmers.Kind.NIPPER, 2, dev.primordia.core.tidepool.MicroSwimmers.Kind.LINKWORM, 3);
        boolean at = true;
        for (var e : steps.entrySet())
            for (int s = 0; s <= TidePoolRules.STEPS; s++) at &= dev.primordia.core.tidepool.MicroSwimmers.kindsAt(s).contains(e.getKey()) == (s >= e.getValue());
        check("the six new minds arrive at their steps and never before", at);
        check("a Linkworm segment is never rolled or announced", !dev.primordia.core.tidepool.MicroSwimmers.kindsAt(TidePoolRules.STEPS).contains(dev.primordia.core.tidepool.MicroSwimmers.Kind.LINK_SEGMENT)
                && dev.primordia.core.tidepool.MicroSwimmers.Kind.LINK_SEGMENT.weight == 0);
        java.util.Set<dev.primordia.core.tidepool.MicroSwimmers.Role> roles = java.util.EnumSet.noneOf(dev.primordia.core.tidepool.MicroSwimmers.Role.class);
        for (var k : dev.primordia.core.tidepool.MicroSwimmers.Kind.values()) roles.add(k.role);
        check("every Spore cell mind has a swimmer", roles.size() == dev.primordia.core.tidepool.MicroSwimmers.Role.values().length);
        // Mind flags as data.
        var grazer = dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER;
        check("flocking is a flag: Glimmerfry school, others don't", grazer.mind().flocks() && !dev.primordia.core.tidepool.MicroSwimmers.Kind.NIPPER.mind().flocks()
                && dev.primordia.core.tidepool.MicroSwimmers.groupSize(dev.primordia.core.tidepool.MicroSwimmers.Kind.NIPPER, new java.util.Random(1)) == 1);
        check("the won't-attack flags are data", !grazer.mind().attacksSpawnlings() && dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER.mind().attacksSpawnlings()
                && dev.primordia.core.tidepool.MicroSwimmers.Kind.GULPER.mind().sparesSmall());
        boolean harmless = true;
        for (var k : List.of(dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL, dev.primordia.core.tidepool.MicroSwimmers.Kind.POPBLADDER, dev.primordia.core.tidepool.MicroSwimmers.Kind.SEEPLING))
            for (int s = 0; s <= TidePoolRules.STEPS; s++) harmless &= !k.chases(s);
        check("Pebbleshells, Popbladders and Seeplings never attack", harmless);
        check("pure hazards are kept out of the threats", dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL.hazard() && dev.primordia.core.tidepool.MicroSwimmers.Kind.POPBLADDER.hazard()
                && !dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL.threat() && dev.primordia.core.tidepool.MicroSwimmers.MAX_HAZARDS == 2);
        // Spikes are positional, and a Linkworm never passes the cap (design review of PR 519).
        check("back spikes prick a bite from above and spare one from below", dev.primordia.core.tidepool.TidePoolLife.spikesPrick(2.0, 1.5)
                && !dev.primordia.core.tidepool.TidePoolLife.spikesPrick(1.0, 1.5) && !dev.primordia.core.tidepool.TidePoolLife.spikesPrick(1.5, 1.5));
        check("a Linkworm's segments are clamped to the room left", dev.primordia.core.tidepool.TidePoolLife.linkSegments(6, 5) == 5
                && dev.primordia.core.tidepool.TidePoolLife.linkSegments(6, 9) == 6 && dev.primordia.core.tidepool.TidePoolLife.linkSegments(6, 3) == 0);
        // The sleeper.
        var lurk = dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW.mind();
        check("the Lurkjaw sleeps on a cycle", lurk.sleeps() && !lurk.asleepAt(0) && lurk.asleepAt(lurk.awakeTicks()) && !lurk.asleepAt(lurk.awakeTicks() + lurk.asleepTicks()));
        check("others never sleep", !dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER.mind().sleeps() && !dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER.mind().asleepAt(99999));
        // The others.
        var drift = dev.primordia.core.tidepool.MicroSwimmers.Kind.DRIFTJAW;
        check("a Driftjaw hunts hatchlings and flees from step 1", drift.chases(0) && !drift.chases(1) && drift.flees(1) && !drift.flees(0) && drift.meat == 2);
        check("a Nipper dies in one bite and flees for 6 seconds", dev.primordia.core.tidepool.MicroSwimmers.Kind.NIPPER.health <= 1
                && dev.primordia.core.tidepool.TidePoolLife.NIP_FLEE_TICKS == 120);
        check("a Seepling always survives a Spawnling's bite", dev.primordia.core.tidepool.TidePoolLife.seepAfterBite(8, 20) == 1 && dev.primordia.core.tidepool.TidePoolLife.seepAfterBite(5, 2) == 3);
        check("only the end of a Linkworm can be bitten", dev.primordia.core.tidepool.TidePoolLife.linkBitable(false) && !dev.primordia.core.tidepool.TidePoolLife.linkBitable(true));
        check("each lost segment speeds it up", dev.primordia.core.tidepool.TidePoolLife.linkSpeed(0) == 1 && dev.primordia.core.tidepool.TidePoolLife.linkSpeed(2) > dev.primordia.core.tidepool.TidePoolLife.linkSpeed(1)
                && dev.primordia.core.tidepool.MicroSwimmers.Kind.LINK_SEGMENT.meat == 2);
        check("a Popbladder bursts into 3 plant bits and pushes 2 blocks", dev.primordia.core.tidepool.TidePoolLife.POP_MORSELS == 3 && dev.primordia.core.tidepool.TidePoolLife.POP_PUSH == 2.0);
        check("a Pebbleshell pays nothing (it can't be eaten)", dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL.meat == 0 && dev.primordia.core.tidepool.MicroSwimmers.Kind.PEBBLESHELL.dna == 0);
        // Cilia.
        Genome cil = body("fin_tail", "mouth_basic", "cilia");
        check("cilia: slower, but bites miss more", SwimParts.swimSpeed(cil) < 0 && SwimParts.dodge(cil) > SwimParts.dodge(body("fin_tail", "mouth_basic")));
        check("cilia are found on Nippers", SwimParts.FOUND_ON.get(SwimParts.CILIA) == dev.primordia.core.tidepool.MicroSwimmers.Kind.NIPPER);
    }

    static boolean rollsStayInStep() {
        java.util.Random rng = new java.util.Random(4);
        for (int s = 0; s <= TidePoolRules.STEPS; s++)
            for (int i = 0; i < 300; i++)
                if (dev.primordia.core.tidepool.MicroSwimmers.roll(s, rng).fromStep > s) return false;
        return true;
    }

    static void friendsKeepTheirShare() {
        check("caps grow with each Spawnling in the water", TidePoolRules.sharedCap(10, 1) == 10 && TidePoolRules.sharedCap(10, 3) == 30
                && TidePoolRules.sharedCap(10, 0) == 10);
        check("a teammate's assist is half a kill's DNA, rounded up", TidePoolRules.huntAssist(9) == 5 && TidePoolRules.huntAssist(6) == 3);
    }

    static void moistureCantBeGamed() {
        int full = TidePoolRules.MOISTURE_MAX;
        check("deep water refills moisture", TidePoolRules.moisture(100, true, true, false) == 100 + TidePoolRules.MOISTURE_REFILL);
        check("a puddle or a bucket splash only holds it", TidePoolRules.moisture(100, false, true, false) == 100);
        check("rain pauses drying, it doesn't stop the meter for good", TidePoolRules.moisture(100, false, false, true) == 100
                && TidePoolRules.moisture(100, false, false, false) == 99);
        check("moisture stays between 0 and full", TidePoolRules.moisture(0, false, false, false) == 0 && TidePoolRules.moisture(full, true, true, false) == full);
        int m = full, ticks = 0;
        while (m > 0) { m = TidePoolRules.moisture(m, false, false, false); ticks++; }
        check("30 seconds on land before washing back (" + ticks + " ticks)", ticks == 600);
        int g = TidePoolRules.growthFor(2) + 5;
        check("death costs some growth but never a size-up", TidePoolRules.afterDeath(g) == TidePoolRules.sizeFloor(g)
                && TidePoolRules.afterDeath(TidePoolRules.growthFor(2) + 25) == TidePoolRules.growthFor(2) + 5);
    }

    static void spawnlingsLookAndSoundTheirOwn() {
        Set<String> shapes = new HashSet<>(), paints = new HashSet<>();
        boolean valid = true, stepZero = true;
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 200; i++) {
            Genome g = SwimParts.starter(new UUID(r.nextLong(), r.nextLong()), "S");
            shapes.add(g.segments().size() + ":" + Math.round(g.maxRadius() * 50));
            paints.add(Integer.toHexString(g.paint().base()));
            valid &= valid(g);
            stepZero &= SwimParts.allowed(g, 0, Set.of());
        }
        check("starter Spawnlings are valid step 0 bodies", valid && stepZero);
        check("starter Spawnlings come in many shapes (" + shapes.size() + ") and colours (" + paints.size() + ")", shapes.size() >= 6 && paints.size() > 150);
        UUID me = UUID.randomUUID();
        Genome a = SwimParts.starter(me, "A"), b = SwimParts.starter(me, "A");
        check("the same player always hatches looking the same", a.segments().equals(b.segments()) && a.paint().equals(b.paint()) && a.parts().equals(b.parts()));

        Set<String> swimmerLooks = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            Genome g = dev.primordia.core.tidepool.MicroSwimmers.design(dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER, r);
            swimmerLooks.add(g.segments().size() + ":" + Integer.toHexString(g.paint().base()));
        }
        check("micro-swimmers don't repeat a look (" + swimmerLooks.size() + " of 100)", swimmerLooks.size() > 90);
        Set<String> names = new HashSet<>();
        boolean endings = true;
        for (int i = 0; i < 200; i++) {
            var kind = i % 3 == 0 ? dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER : dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER;
            Genome g = dev.primordia.core.tidepool.MicroSwimmers.design(kind, r);
            String n = dev.primordia.core.tidepool.SwimNames.of(g);
            names.add(n);
            endings &= kind == dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER ? n.endsWith("maw") || n.endsWith("jaw") : n.endsWith("fry") || n.endsWith("let");
            endings &= n.equals(dev.primordia.core.tidepool.SwimNames.of(g));
        }
        check("micro-swimmers have many names (" + names.size() + "), not one per kind", names.size() > 40);
        check("hunters' names end in -maw or -jaw, grazers' in -fry or -let, the same every time", endings);

        var v = dev.primordia.core.voice.Voice.sea(a, PARTS, 0.18);
        check("a Spawnling squeaks, not a land voice", v.timbre() == dev.primordia.core.voice.Voice.SQUEAKER);
        Genome fangs = a.withParts(List.of(new PartPlacement("primordia:mouth_fangs", 1.0, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false)));
        check("fangs snap, they don't sound like a wolf", dev.primordia.core.voice.Voice.sea(fangs, PARTS, 0.3).timbre() == dev.primordia.core.voice.Voice.SNAPPER);
        Set<Integer> pitches = new HashSet<>();
        for (int i = 0; i < 50; i++) pitches.add(Math.round(dev.primordia.core.voice.Voice.sea(SwimParts.starter(UUID.randomUUID(), "S"), PARTS, 0.18).pitch() * 100));
        check("Spawnlings of one size don't share a pitch (" + pitches.size() + " pitches)", pitches.size() > 15);
        check("a grown Spawnling sounds lower than a hatchling",
                dev.primordia.core.voice.Voice.sea(a, PARTS, 0.5).pitch() < dev.primordia.core.voice.Voice.sea(a, PARTS, 0.18).pitch());
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    static boolean valid(Genome g) {
        Set<String> all = new HashSet<>();
        for (String n : List.of("fin_tail", "fin_side", "fin_dorsal", "mouth_basic", "mouth_filter", "mouth_fangs", "mouth_grazer",
                "eyes_basic", "eyes_stalk", "eyes_compound", "spikes_back", "detail_quills", "snout_barb", "fin_jet", "spark_gland", "ink_sac", "mouth_sucker", "cilia", "old_ones_crest", "leg_paddle", "leg_stout"))
            all.add("primordia:" + n);
        var v = GenomeValidator.validate(g, g, PARTS, new GenomeValidator.PlayerContext(all, 0));
        if (!v.isEmpty()) System.out.println("  invalid: " + v);
        return v.isEmpty();
    }

    static long count(Genome g, String id) {
        return g.parts().stream().filter(p -> p.partId().equals(id)).mapToInt(PartPlacement::instances).count();
    }

    // ---- a new generation -----------------------------------------------------------------------------------------

    static void newGenerationOnlyFromTheCreatureStageAtYourOwnPool() {
        check("new generation from a creature at its own pool", NewGeneration.blocked(true, true, Stage.CREATURE, true, true).isEmpty());
        check("not before the tide pool ships", NewGeneration.blocked(false, true, Stage.CREATURE, true, true).equals(NewGeneration.SOON));
        check("not when the server turns it off", NewGeneration.blocked(true, false, Stage.CREATURE, true, true).equals(NewGeneration.OFF));
        check("not as a spawnling", NewGeneration.blocked(true, true, Stage.TIDE_POOL, true, true).equals(NewGeneration.STAGE));
        check("not unhatched", NewGeneration.blocked(true, true, Stage.NONE, true, true).equals(NewGeneration.STAGE));
        check("not from the tribe stage", NewGeneration.blocked(true, true, Stage.TRIBE, true, true).equals(NewGeneration.STAGE));
        check("not at a teammate's nest", NewGeneration.blocked(true, true, Stage.CREATURE, false, true).equals(NewGeneration.NOT_OWNER));
        check("not without a pool", NewGeneration.blocked(true, true, Stage.CREATURE, true, false).equals(NewGeneration.NO_WATER));
    }

    /** A land parent: crawled out from a meat-eating Spawnling, so it has fangs and stout legs. */
    static Genome landParent() {
        return SwimToLand.convert(SwimParts.starter(UUID.randomUUID(), "Gulper"), new FoodLog(5, 90), PARTS);
    }

    static void newGenerationHatchlingIsTheSameSpecies() {
        Genome parent = landParent();
        Genome h = NewGeneration.hatchling(parent);
        check("hatchling is the same species", h.id().equals(parent.id()));
        check("hatchling keeps the name and author", h.name().equals(parent.name()) && h.author().equals(parent.author()));
        check("hatchling keeps the colours", h.paint().equals(parent.paint()));
        check("hatchling is one generation on", h.generation() == parent.generation() + 1);
        check("hatchling is a valid swim body", valid(h) && h.parts().stream().allMatch(p -> SwimParts.isSwimPart(p.partId())));
        check("hatchling has the starter's parts", h.parts().equals(SwimParts.starter(parent.author(), "x").parts()));
    }

    static void newGenerationGrowsBackIntoItsParent() {
        Genome parent = landParent();
        Genome swim = NewGeneration.hatchling(parent);
        Genome same = NewGeneration.grownUp(parent, swim, new FoodLog(5, 90), PARTS);
        check("same diet: the parent's parts come back", same.parts().equals(parent.parts()));
        check("same diet: same spine and colours", same.segments().equals(parent.segments()) && same.paint().equals(parent.paint()));
        check("grown up is one generation on", same.generation() == parent.generation() + 1);
        check("grown up is the same species", same.id().equals(parent.id()));
        check("no new parts to unlock", SwimToLand.partsAdded(parent, same).isEmpty());
        Genome grazer = NewGeneration.grownUp(parent, swim, new FoodLog(90, 5), PARTS);
        check("a plant-eating generation gets a grazer mouth", count(grazer, "primordia:mouth_grazer") == 1 && count(grazer, "primordia:mouth_fangs") == 0);
        check("its diet changes", Diet.of(grazer, PARTS) == Diet.HERBIVORE);
        check("the new mouth is unlocked", SwimToLand.partsAdded(parent, grazer).equals(List.of("primordia:mouth_grazer")));
        check("everything else is the parent's", grazer.parts().size() == parent.parts().size() && count(grazer, "primordia:leg_stout") == count(parent, "primordia:leg_stout"));
        check("the grown-up body is valid", valid(grazer));
        Genome mouthless = parent.withParts(parent.parts().stream().filter(p -> !p.partId().startsWith("primordia:mouth")).toList());
        check("a mouthless parent stays mouthless", NewGeneration.grownUp(mouthless, swim, new FoodLog(90, 0), PARTS).parts().equals(mouthless.parts()));
    }

    static void newGenerationLeavesTheSpeciesAlone() {
        SpeciesBook book = new SpeciesBook();
        UUID p = UUID.randomUUID();
        Genome parent = landParent();
        book.player(p, parent.id(), parent, parent, parent.name(), Stage.CREATURE);
        Species before = book.find(parent.id()).orElseThrow();
        Genome h = NewGeneration.hatchling(parent);
        book.player(p, parent.id(), parent, h, parent.name(), Stage.TIDE_POOL);
        Species during = book.find(parent.id()).orElseThrow();
        check("species stays a creature while its player is a spawnling", during.stage().equals(Stage.CREATURE));
        check("species keeps its land body", during.body().equals(before.body()) && during.founderBody().equals(parent));
    }

    private static Genome body(String... parts) {
        List<PartPlacement> out = new java.util.ArrayList<>();
        for (String id : parts) out.add(new PartPlacement("primordia:" + id, 0.5, id.equals("fin_side") ? 90 : 0, dev.primordia.core.anim.Vec3.ZERO, 1, id.equals("fin_side")));
        return SwimParts.starter(new UUID(1, 2), "S").withParts(out);
    }

    /** Cell-stage research point 5: side fins, the dorsal fin and the filter mouth now each do one thing in the water. */
    static void everyGrownPartWorksInTheWater() {
        Genome plain = body("fin_tail", "mouth_basic", "eyes_basic");
        check("no side fins, no dodge", SwimParts.dodge(plain) == 0 && !SwimParts.dodges(plain, 0.0));
        Genome fins = body("fin_tail", "mouth_basic", "fin_side");
        check("a pair of side fins dodges 15%", Math.abs(SwimParts.dodge(fins) - 0.15) < 1e-9 && SwimParts.dodges(fins, 0.1) && !SwimParts.dodges(fins, 0.2));
        check("side fin dodge caps at 30%", SwimParts.dodge(body("fin_side", "fin_side", "fin_side", "fin_side")) == SwimParts.FIN_DODGE_MAX);

        Genome sail = body("fin_tail", "mouth_basic", "fin_dorsal");
        check("a dorsal fin looks a step bigger", SwimParts.apparentStep(sail, 3) == 4 && SwimParts.apparentStep(plain, 3) == 3);
        check("never past full size", SwimParts.apparentStep(sail, TidePoolRules.STEPS) == TidePoolRules.STEPS);
        var K = dev.primordia.core.tidepool.MicroSwimmers.Kind.class;
        var needle = dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER;
        var lurk = dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW;
        var gulper = dev.primordia.core.tidepool.MicroSwimmers.Kind.GULPER;
        check("Needlemaws give up on a finned step 1", needle.chases(1, 1) && !needle.chases(1, SwimParts.apparentStep(sail, 1)));
        check("Lurkjaws give up on a finned step 4", lurk.chases(4, 4) && !lurk.chases(4, SwimParts.apparentStep(sail, 4)));
        check("the Gulper isn't fooled", gulper.chases(4, 5));
        check("looking bigger never brings a predator to a hatchling", !lurk.chases(2, 3));
        check("one-argument chases is unchanged", needle.chases(1) && !needle.chases(2) && K != null);

        for (String id : SwimParts.UNLOCK_STEP.keySet()) check("water tip for " + id, SwimParts.waterTipKey(id) != null);
        for (String id : SwimParts.FOUND_ON.keySet()) check("water tip for " + id, SwimParts.waterTipKey(id) != null);
        check("no water tip for a land part", SwimParts.waterTipKey("primordia:wing_membrane") == null);
        String lang;
        try { lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json")); }
        catch (java.io.IOException e) { lang = ""; }
        for (String id : SwimParts.UNLOCK_STEP.keySet()) check("water tip text for " + id, lang.contains("\"primordia.ui." + SwimParts.waterTipKey(id) + "\""));
        for (String id : SwimParts.FOUND_ON.keySet()) check("water tip text for " + id, lang.contains("\"primordia.ui." + SwimParts.waterTipKey(id) + "\""));
    }

    /** The third way to eat: slower than grazing bits, only out of cover, never a way to sit safe in kelp. */
    static void filterFeedingIsSlowAndExposed() {
        Genome filter = body("fin_tail", "mouth_filter");
        check("still in open water filters", SwimParts.filters(filter, true, false, 0.0, false));
        check("moving doesn't", !SwimParts.filters(filter, true, false, 0.2, false));
        check("not in cover", !SwimParts.filters(filter, true, true, 0.0, false));
        check("not in a puddle", !SwimParts.filters(filter, false, false, 0.0, false));
        check("not at full size", !SwimParts.filters(filter, true, false, 0.0, true));
        check("only with a filter mouth", !SwimParts.filters(body("fin_tail", "mouth_basic"), true, false, 0.0, false));
        double perMinute = 1200.0 / SwimParts.FILTER_TICKS * SwimParts.FILTER_GROWTH;
        check("filtering is slower than grazing (about 45 a minute)", perMinute <= 35 && perMinute >= 20);
        check("a logged plant per plant morsel's worth", SwimParts.FILTER_PER_PLANT == TidePoolRules.PLANT_GROWTH);
    }

    /** Spore's epics have a weak point tied to a part: the Gulper chokes on spikes and quills. */
    static void theGulperChokesOnSpines() {
        var gulper = dev.primordia.core.tidepool.MicroSwimmers.Kind.GULPER;
        var needle = dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER;
        check("spikes choke a Gulper", dev.primordia.core.tidepool.SwimDefence.chokes(gulper, body("fin_tail", "spikes_back")));
        check("quills choke a Gulper", dev.primordia.core.tidepool.SwimDefence.chokes(gulper, body("fin_tail", "detail_quills")));
        check("a bare body doesn't", !dev.primordia.core.tidepool.SwimDefence.chokes(gulper, body("fin_tail", "mouth_basic")));
        check("only the Gulper chokes", !dev.primordia.core.tidepool.SwimDefence.chokes(needle, body("fin_tail", "spikes_back")));
        check("choking is a short window with real damage", dev.primordia.core.tidepool.SwimDefence.CHOKE_TICKS == 60 && dev.primordia.core.tidepool.SwimDefence.CHOKE_DAMAGE == 2f);
    }

    static void crawlOutSaysWhatCarriedOver() {
        Genome finned = body("fin_tail", "fin_side", "mouth_filter", "spikes_back", "eyes_basic");
        Genome land = SwimToLand.convert(finned, new FoodLog(60, 5), PARTS);
        var c = SwimToLand.carried(finned, land);
        check("fins to legs counted", c.finLegs() == 1);
        check("filter mouth kept for a plant eater", "primordia:mouth_filter".equals(c.mouthBefore()) && "primordia:mouth_filter".equals(c.mouthAfter()));
        check("three other parts kept", c.kept() == 3);
        Genome meat = SwimToLand.convert(finned, new FoodLog(5, 60), PARTS);
        check("mouth swapped for a meat eater", "primordia:mouth_fangs".equals(SwimToLand.carried(finned, meat).mouthAfter()));
        var bare = SwimToLand.carried(body("fin_tail"), SwimToLand.convert(body("fin_tail"), new FoodLog(10, 10), PARTS));
        check("no fins, no mouth: grew legs and a mouth", bare.finLegs() == 0 && bare.mouthBefore() == null && "primordia:mouth_basic".equals(bare.mouthAfter()));
    }

    /** Hunting: strikes, shells and fleeing prey (SwimHunting). */
    static void huntingIsAGameOfItsOwn() {
        var H = dev.primordia.core.tidepool.SwimHunting.class;
        var shell = dev.primordia.core.tidepool.MicroSwimmers.Kind.SHELLMITE;
        var fry = dev.primordia.core.tidepool.MicroSwimmers.Kind.GRAZER;
        Genome plain = body("fin_tail", "mouth_basic");
        check("a plain bite is unchanged", dev.primordia.core.tidepool.SwimHunting.bite(2f, false, fry, plain) == 2f);
        check("a strike lands half again", dev.primordia.core.tidepool.SwimHunting.bite(2f, true, fry, plain) == 3f);
        check("a shell halves a plain bite", dev.primordia.core.tidepool.SwimHunting.bite(2f, false, shell, plain) == 1f);
        check("fangs crack shells", dev.primordia.core.tidepool.SwimHunting.bite(2f, false, shell, body("fin_tail", "mouth_fangs")) == 2f);
        check("a barb cracks shells", dev.primordia.core.tidepool.SwimHunting.bite(2f, false, shell, body("fin_tail", "mouth_basic", "snout_barb")) == 2f);
        check("a strike on a shell still counts", dev.primordia.core.tidepool.SwimHunting.bite(2f, true, shell, plain) == 1.5f);
        check("a fish or no body is just a bite", dev.primordia.core.tidepool.SwimHunting.bite(2f, false, null, null) == 2f);
        float hatchling = dev.primordia.core.tidepool.SwimHunting.bite(TidePoolRules.bite(0), true, fry, plain);
        check("a hatchling's strike kills a Glimmerfry in one and a Needlemaw in two", hatchling >= fry.health
                && 2 * hatchling >= dev.primordia.core.tidepool.MicroSwimmers.Kind.HUNTER.health);
        check("the bite grows half a point a step", TidePoolRules.bite(0) == 2f && TidePoolRules.bite(3) == 3.5f && TidePoolRules.bite(5) == 4.5f);
        check("one chaser on the smallest, two from step 2", !dev.primordia.core.tidepool.SwimHunting.mayChase(1, 1, 999)
                && dev.primordia.core.tidepool.SwimHunting.mayChase(1, 0, 999) && dev.primordia.core.tidepool.SwimHunting.mayChase(2, 1, 999)
                && !dev.primordia.core.tidepool.SwimHunting.mayChase(2, 2, 999));
        check("6 seconds of rest after one lets go", !dev.primordia.core.tidepool.SwimHunting.mayChase(4, 0, 119)
                && dev.primordia.core.tidepool.SwimHunting.mayChase(4, 0, 120));
        check("the mouth is within 50 degrees of the look", dev.primordia.core.tidepool.SwimHunting.mouthMeets(Math.cos(Math.toRadians(49)), 1)
                && !dev.primordia.core.tidepool.SwimHunting.mouthMeets(Math.cos(Math.toRadians(51)), 1) && !dev.primordia.core.tidepool.SwimHunting.mouthMeets(-0.3, 0.3)
                && dev.primordia.core.tidepool.SwimHunting.mouthMeets(0, 0));
        boolean both = true;
        for (var two : SwimParts.OFFERS) both &= two.size() == 2 && SwimParts.FOUND_ON.keySet().containsAll(two);
        check("each step from 1 to 4 offers two found parts", both && SwimParts.OFFERS.size() == 4 && SwimParts.offerAt(0).isEmpty() && SwimParts.offerAt(5).isEmpty());
        int open = SwimParts.withOffer(SwimParts.withOffer(0, 3), 1);
        check("open choices come oldest first", SwimParts.firstOffer(open) == 1 && SwimParts.firstOffer(SwimParts.withoutOffer(open, 1)) == 3
                && SwimParts.firstOffer(0) == 0 && SwimParts.withOffer(open, 5) == open);
        check("only Glimmerfry dart", dev.primordia.core.tidepool.SwimHunting.darts(fry) && !dev.primordia.core.tidepool.SwimHunting.darts(shell) && H != null);
    }

    /** Placement matters: back spikes guard the side they are placed on. */
    static void spikesGuardTheSideTheySitOn() {
        var D = dev.primordia.core.tidepool.SwimDefence.class;
        Genome tail = SwimParts.starter(new UUID(1, 2), "S").withParts(List.of(
                new PartPlacement("primordia:spikes_back", 0.05, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("tail spikes prick a chaser from behind", dev.primordia.core.tidepool.SwimDefence.thornsToward(tail, 0, 0, -1) == 3f);
        check("tail spikes don't guard the front", dev.primordia.core.tidepool.SwimDefence.thornsToward(tail, 0, 0, 1) == 0f);
        Genome head = tail.withParts(List.of(new PartPlacement("primordia:spikes_back", 0.95, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("head spikes guard the front", dev.primordia.core.tidepool.SwimDefence.thornsToward(head, 0, 0, 1) == 3f
                && dev.primordia.core.tidepool.SwimDefence.thornsToward(head, 0, 0, -1) == 0f);
        Genome top = tail.withParts(List.of(new PartPlacement("primordia:spikes_back", 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("mid-back spikes guard above and level, not below", dev.primordia.core.tidepool.SwimDefence.thornsToward(top, 0, 1, 0) == 3f
                && dev.primordia.core.tidepool.SwimDefence.thornsToward(top, 1, 0, 0) == 3f
                && dev.primordia.core.tidepool.SwimDefence.thornsToward(top, 0, -1, 0) == 0f);
        Genome right = tail.withParts(List.of(new PartPlacement("primordia:spikes_back", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("side spikes guard their side only", dev.primordia.core.tidepool.SwimDefence.thornsToward(right, 1, 0, 0) == 3f
                && dev.primordia.core.tidepool.SwimDefence.thornsToward(right, -1, 0, 0) == 0f);
        Genome both = tail.withParts(List.of(new PartPlacement("primordia:spikes_back", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 1, true)));
        check("mirrored side spikes guard both sides", dev.primordia.core.tidepool.SwimDefence.thornsToward(both, -1, 0, 0) == 3f && D != null);
        Genome armoured = tail.withParts(List.of(
                new PartPlacement("primordia:spikes_back", 0.05, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:spikes_back", 0.2, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false),
                new PartPlacement("primordia:spikes_back", 0.95, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false)));
        check("only the facing sets add up", dev.primordia.core.tidepool.SwimDefence.thornsToward(armoured, 0, 0, -1) == 6f);
        check("no direction falls back to all spikes", dev.primordia.core.tidepool.SwimDefence.thornsToward(armoured, 0, 0, 0)
                == dev.primordia.core.tidepool.SwimDefence.thorns(armoured));
    }

    static void aMateComesToYouInTheEnd() {
        check("a mate waits first", !TidePoolRules.mateApproaches(0) && !TidePoolRules.mateApproaches(TidePoolRules.MATE_PATIENCE - 1));
        check("then swims to you", TidePoolRules.mateApproaches(TidePoolRules.MATE_PATIENCE));
        check("after about ten seconds", TidePoolRules.MATE_PATIENCE == 200);
        // From the far edge of the call band it arrives in well under ten more seconds.
        check("and it isn't slow about it", TidePoolRules.MATE_MAX / TidePoolRules.MATE_APPROACH < 200);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }

    // ---- brief O part 3: the Old One ---------------------------------------------------------------------------

    static void theOldOne() {
        var K = dev.primordia.core.tidepool.MicroSwimmers.Kind.OLD_ONE;
        check("the Old One is never rolled or announced", K.weight == 0 && !dev.primordia.core.tidepool.MicroSwimmers.kindsAt(TidePoolRules.STEPS).contains(K));
        boolean harmless = true;
        for (int s = 0; s <= TidePoolRules.STEPS; s++) harmless &= !K.chases(s);
        check("it never hunts a Spawnling on its own", harmless);
        check("seen from step 3, fought from step 4", !dev.primordia.core.tidepool.OldOneRules.shows(2) && dev.primordia.core.tidepool.OldOneRules.shows(3)
                && !dev.primordia.core.tidepool.OldOneRules.canPickFight(3) && dev.primordia.core.tidepool.OldOneRules.canPickFight(4));
        check("a shadow only hurts what swims into its mouth", !dev.primordia.core.tidepool.OldOneRules.hurts(false, false)
                && dev.primordia.core.tidepool.OldOneRules.hurts(false, true) && dev.primordia.core.tidepool.OldOneRules.hurts(true, false));
        check("health grows 60% for each extra fighter", dev.primordia.core.tidepool.OldOneRules.health(1) == 90f
                && Math.abs(dev.primordia.core.tidepool.OldOneRules.health(2) - 144f) < 1e-3 && Math.abs(dev.primordia.core.tidepool.OldOneRules.health(3) - 198f) < 1e-3);
        check("only a step 4 Spawnling's bite on the open spot counts", dev.primordia.core.tidepool.OldOneRules.takes(true, 4, true, 1.0)
                && !dev.primordia.core.tidepool.OldOneRules.takes(false, 4, true, 1.0) && !dev.primordia.core.tidepool.OldOneRules.takes(true, 3, true, 1.0)
                && !dev.primordia.core.tidepool.OldOneRules.takes(true, 4, false, 1.0) && !dev.primordia.core.tidepool.OldOneRules.takes(true, 4, true, 2.0));
        check("it comes back after three days", dev.primordia.core.tidepool.OldOneRules.back(-1, 0) && !dev.primordia.core.tidepool.OldOneRules.back(10, 12)
                && dev.primordia.core.tidepool.OldOneRules.back(10, 13));
        check("the crest is a 40% roll", dev.primordia.core.tidepool.OldOneRules.crest(0.39) && !dev.primordia.core.tidepool.OldOneRules.crest(0.4));
        check("the spots open in turn", dev.primordia.core.tidepool.OldOneRules.spot(0) == 0 && dev.primordia.core.tidepool.OldOneRules.spot(1) == 1
                && dev.primordia.core.tidepool.OldOneRules.spot(2) == 2 && dev.primordia.core.tidepool.OldOneRules.spot(3) == 0);
        boolean tells = true;
        for (var mv : dev.primordia.core.tidepool.OldOneRules.Move.values()) tells &= mv.tell() >= 24 && mv.damage > 0 && mv.acts > 0;
        check("every move is telegraphed with a boss's tell", tells && dev.primordia.core.tidepool.OldOneRules.Move.GULP.next() == dev.primordia.core.tidepool.OldOneRules.Move.SWEEP
                && dev.primordia.core.tidepool.OldOneRules.Move.CHARGE.next() == dev.primordia.core.tidepool.OldOneRules.Move.GULP);
        check("swim sideways out of the gulp", dev.primordia.core.tidepool.OldOneRules.inGulp(3, 0.5) && !dev.primordia.core.tidepool.OldOneRules.inGulp(3, 4)
                && !dev.primordia.core.tidepool.OldOneRules.inGulp(-1, 0) && !dev.primordia.core.tidepool.OldOneRules.inGulp(7, 0));
        check("go over or under the sweep", dev.primordia.core.tidepool.OldOneRules.sweepHits(2, 0.2) && !dev.primordia.core.tidepool.OldOneRules.sweepHits(2, 1.0)
                && !dev.primordia.core.tidepool.OldOneRules.sweepHits(4, 0));
        check("get off the charge line", dev.primordia.core.tidepool.OldOneRules.chargeHits(0.5) && !dev.primordia.core.tidepool.OldOneRules.chargeHits(1.5));
        check("its crest is found only on it", SwimParts.FOUND_ON.get(dev.primordia.core.tidepool.OldOneRules.CREST) == K && PARTS.get(dev.primordia.core.tidepool.OldOneRules.CREST).isPresent());
        check("a sucker can't ride a weak spot", !dev.primordia.core.tidepool.TidePoolLife.canSuck(2.5, 0.4, true) && dev.primordia.core.tidepool.TidePoolLife.canSuck(2.5, 0.4, false));
        waysOut();
    }

    /** The three ways out of the pool, and the body each gives. */
    private static void waysOut() {
        var W = dev.primordia.core.tidepool.WayOut.values();
        var swim = SwimParts.starter(UUID.randomUUID(), "Spawnling");
        for (var way : W) {
            var body = way.body(swim, FoodLog.EMPTY, PARTS);
            var ids = body.parts().stream().map(x -> x.partId()).toList();
            check(way + " gives a mouth and its own parts: " + ids, ids.stream().anyMatch(x -> x.contains("mouth_")) && ids.containsAll(way.gains));
            check(way + " gives what it moves on: " + ids, ids.stream().anyMatch(x -> x.contains(way == dev.primordia.core.tidepool.WayOut.SEA ? "fin_" : "leg_")));
            check(way + " is one generation on", body.generation() == swim.generation() + 1);
            check(way + " adds nothing twice", way.fit(body, FoodLog.EMPTY, PARTS).equals(body));
            check(way + " is the way to what it is born to", dev.primordia.core.tidepool.WayOut.of(way.born) == way);
        }
        check("the sea keeps every part", dev.primordia.core.tidepool.WayOut.SEA.body(swim, FoodLog.EMPTY, PARTS).parts().containsAll(swim.parts()));
    }
}

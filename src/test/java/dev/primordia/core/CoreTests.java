package dev.primordia.core;

import dev.primordia.core.anim.FootCycle;
import dev.primordia.core.anim.GaitPlanner;
import dev.primordia.core.anim.GaitPlanner.Gait;
import dev.primordia.core.anim.GaitPlanner.GaitPlan;
import dev.primordia.core.anim.LegIK;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.SpineSpring;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.GenomeValidator.PlayerContext;
import dev.primordia.core.part.GenomeValidator.Violation;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.EvadeRules.Build;
import dev.primordia.core.companion.EvadeRules.Result;
import dev.primordia.core.companion.EvadeRules.Step;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.PackAnswers;
import dev.primordia.core.companion.PackAnswers.Answer;
import dev.primordia.core.companion.PackPlaces;
import dev.primordia.core.companion.PackPlays;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dependency-free tests for the core (no JUnit needed): run with
 * {@code java -cp out dev.primordia.core.CoreTests}. In the Gradle build these can move to JUnit unchanged.
 */
public final class CoreTests {
    private static int passed, failed;

    static final PartLookup PARTS = PartLookup.of(Map.of(
            "primordia:leg_stout", new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20,
                    new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6),
            "primordia:leg_fast", new PartDefinition("primordia:leg_fast", PartSlot.LEG, 10, 35,
                    new Stats(0, 0.04, 0, 0, 0, 0.05), Set.of("primordia:sprint"), 0.7),
            "primordia:mouth_crusher", new PartDefinition("primordia:mouth_crusher", PartSlot.MOUTH, 12, 60,
                    new Stats(0, 0, 4, 0, 1, 0), Set.of("primordia:bite"), 0.3),
            "primordia:spikes_back", new PartDefinition("primordia:spikes_back", PartSlot.DETAIL, 6, 25,
                    new Stats(0, 0, 0, 3, 0, 0), Set.of("primordia:intimidate"), 0.4),
            "primordia:wing_membrane", new PartDefinition("primordia:wing_membrane", PartSlot.WING, 20, 80,
                    new Stats(0, 0.02, 0, 0, 2, 0.1), Set.of("primordia:glide"), 0.9),
            "primordia:eyes_basic", new PartDefinition("primordia:eyes_basic", PartSlot.EYES, 2, 5,
                    new Stats(0, 0, 0, 0, 2, 0), Set.of(), 0.1),
            "primordia:fin_tail", new PartDefinition("primordia:fin_tail", PartSlot.FIN, 8, 30,
                    new Stats(0, 0.02, 0, 0, 0, 0), Set.of("primordia:swim"), 0.4),
            "primordia:arm_claw", new PartDefinition("primordia:arm_claw", PartSlot.ARM, 10, 45,
                    new Stats(0, 0, 3, 0, 0, 0), Set.of("primordia:dig"), 0.6),
            "primordia:arm_pincer", new PartDefinition("primordia:arm_pincer", PartSlot.ARM, 10, 45,
                    new Stats(0, 0, 3, 1, 0, 0), Set.of(), 0.6),
            "primordia:arm_grasper", new PartDefinition("primordia:arm_grasper", PartSlot.ARM, 10, 45,
                    new Stats(0, 0, 1, 0, 0, 0), Set.of(), 0.6)));

    static final Set<String> ALL_UNLOCKED = Set.of("primordia:leg_stout", "primordia:leg_fast",
            "primordia:mouth_crusher", "primordia:spikes_back", "primordia:wing_membrane");

    static PartPlacement place(String id, double seg, double angle, double scale, boolean mirror) {
        return new PartPlacement(id, seg, angle, Vec3.ZERO, scale, mirror);
    }

    static Genome genome(List<PartPlacement> parts) {
        return new Genome(1, UUID.randomUUID(), "Gravelback", UUID.randomUUID(),
                List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(0.5, 0.45, -10), new SpineSegment(1, 0.25, 15)),
                1.6, parts, Paint.DEFAULT, 1, 0);
    }

    /** The example creature from the design doc: 4 stout legs, crusher mouth, back spikes. */
    static Genome gravelback() {
        return genome(List.of(
                place("primordia:leg_stout", 0.2, 90, 1.0, true),
                place("primordia:leg_stout", 0.8, 90, 1.0, true),
                place("primordia:mouth_crusher", 1.0, 0, 1.2, false),
                place("primordia:spikes_back", 0.5, 0, 0.8, false)));
    }

    /** Every part a vanilla mob can teach is a real part that isn't kept for special finds; the roll is a chance. */
    static void mobPartsExist() {
        boolean ok = true;
        for (String mob : dev.primordia.core.progress.MobParts.mobs())
            for (String id : dev.primordia.core.progress.MobParts.of(mob)) {
                var f = java.nio.file.Path.of("src/main/resources/data/primordia/parts/" + id.substring(id.indexOf(':') + 1) + ".json");
                try {
                    ok &= !java.nio.file.Files.readString(f).replaceAll("\\s", "").contains("\"type\":\"none\"");
                } catch (java.io.IOException e) { ok = false; }
            }
        check("every part a vanilla mob teaches exists and can be found", ok);
        check("breeding sniffers teaches a part sniffers have", dev.primordia.core.progress.MobParts.of("minecraft:sniffer").contains(dev.primordia.core.progress.MobParts.bred("minecraft:sniffer"))
                && dev.primordia.core.progress.MobParts.bred("minecraft:cow") == null);
        check("a part's hint names the breeding that teaches it", dev.primordia.core.progress.MobParts.hint(RealParts.ALL.get("primordia:mouth_snuffler")).startsWith("Breed two sniffers. ")
                && !dev.primordia.core.progress.MobParts.hint(RealParts.ALL.get("primordia:mouth_tube")).contains("Breed"));
        boolean own = true;
        var kin = Map.of("minecraft:glow_squid", "minecraft:squid", "minecraft:zoglin", "minecraft:hoglin"); // one beast in two forms shares one part
        for (var d : RealParts.ALL.values())
            if (d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.MOB)
                own &= dev.primordia.core.progress.MobParts.of(d.unlock().where()).contains(d.id()) && !d.unlock().secret() && dev.primordia.core.progress.MobParts.mobs().stream()
                        .filter(m -> dev.primordia.core.progress.MobParts.of(m).contains(d.id()) && !m.equals(d.unlock().where())).allMatch(m -> d.unlock().where().equals(kin.get(m)));
        check("a mob's own part is taught by that mob and no other but its close kin", own && RealParts.PARTS.get("primordia:warden_chest").orElseThrow().unlock().where().equals("minecraft:warden"));
        check("its hint names the mob", RealParts.PARTS.get("primordia:axolotl_gills").orElseThrow().unlock().hint().startsWith("Hunt an axolotl")
                && RealParts.PARTS.get("primordia:horns_goat").orElseThrow().unlock().hint().startsWith("Hunt a goat"));
        MobBalanceTests.run();
        MoveKeysTests.run();
        MovePowerTests.run();
        check("a first warden always leaves a sample", dev.primordia.core.progress.MobParts.chance("minecraft:warden", false) == 1);
        check("a vanilla mob has parts", !dev.primordia.core.progress.MobParts.of("minecraft:spider").isEmpty());
        check("no sample on a high roll", dev.primordia.core.progress.MobParts.pick(java.util.List.of("primordia:leg_insect"), 0.99, 0) == null);
        check("a sample on a low roll", "primordia:leg_insect".equals(dev.primordia.core.progress.MobParts.pick(java.util.List.of("primordia:leg_insect"), 0.01, 3)));
        check("nothing left to learn, nothing dropped", dev.primordia.core.progress.MobParts.pick(java.util.List.of(), 0.0, 0) == null);
        check("a boss's first kill always leaves a sample", dev.primordia.core.progress.MobParts.pick(java.util.List.of("primordia:tail_blade"), 0.99,
                0, dev.primordia.core.progress.MobParts.chance("minecraft:ender_dragon", false)) != null);
        check("a boss's sure sample is what it is known for first: the dragon teaches its wings", "primordia:wing_dragon".equals(dev.primordia.core.progress.MobParts.of("minecraft:ender_dragon").get(0))
                && dev.primordia.core.progress.MobParts.of("minecraft:bee").contains("primordia:wing_insect"));
        check("a boss already taken from is an ordinary kill", dev.primordia.core.progress.MobParts.chance("minecraft:wither", true) == dev.primordia.core.progress.MobParts.SAMPLE_CHANCE
                && dev.primordia.core.progress.MobParts.chance("minecraft:cow", false) == dev.primordia.core.progress.MobParts.SAMPLE_CHANCE);
        check("newer mobs teach parts", !dev.primordia.core.progress.MobParts.of("minecraft:breeze").isEmpty() && !dev.primordia.core.progress.MobParts.of("minecraft:piglin").isEmpty());
        boolean fishOk = true;
        for (String id : dev.primordia.core.progress.FishingParts.PARTS) {
            var f = java.nio.file.Path.of("src/main/resources/data/primordia/parts/" + id.substring(id.indexOf(':') + 1) + ".json");
            try {
                String j = java.nio.file.Files.readString(f).replaceAll("\\s", "");
                fishOk &= !j.contains("\"type\":\"none\"") && !j.contains("\"type\":\"alien\"") && !j.contains("\"type\":\"space\"");
            } catch (java.io.IOException e) { fishOk = false; }
        }
        check("every sea part fishing teaches exists and can be found", fishOk);
        check("a brushed fossil has the better part chance", dev.primordia.core.progress.DnaRewards.BRUSHED_FOSSIL_PART_CHANCE > dev.primordia.core.progress.DnaRewards.FOSSIL_PART_CHANCE
                && dev.primordia.core.progress.DnaRewards.BRUSHED_FOSSIL_PART_CHANCE < 1
                && dev.primordia.core.progress.DnaRewards.fossil(java.util.List.of("primordia:fin_side"), new java.util.Random(1) {
                    @Override public double nextDouble() { return 0.45; }
                }, dev.primordia.core.progress.DnaRewards.BRUSHED_FOSSIL_PART_CHANCE).part().isPresent());
        check("vanilla milestones pay 180 DNA at most", dev.primordia.core.progress.VanillaMilestones.ADVANCEMENTS.size() * dev.primordia.core.progress.VanillaMilestones.DNA <= 180
                && dev.primordia.core.progress.VanillaMilestones.ADVANCEMENTS.stream().distinct().count() == dev.primordia.core.progress.VanillaMilestones.ADVANCEMENTS.size());
        check("a milestone pays once, only to a creature, only if it counts",
                dev.primordia.core.progress.VanillaMilestones.pay("minecraft:story/mine_diamond", true, false) == 15
                && dev.primordia.core.progress.VanillaMilestones.pay("minecraft:story/mine_diamond", true, true) == 0
                && dev.primordia.core.progress.VanillaMilestones.pay("minecraft:story/mine_diamond", false, false) == 0
                && dev.primordia.core.progress.VanillaMilestones.pay("minecraft:story/root", true, false) == 0);
        check("fishing: a sample only on a low roll", dev.primordia.core.progress.FishingParts.pick(java.util.List.of("primordia:fin_side"), 0.04, 0) == null
                && dev.primordia.core.progress.FishingParts.pick(java.util.List.of("primordia:fin_side"), 0.02, 0) != null);
    }

    public static void main(String[] args) throws java.io.IOException {
        mobPartsExist();
        statsAndAbilities();
        editCostChargesOnlyNewInstances();
        validGenomePasses();
        validatorCatchesProblems();
        sizeLimit();
        validatorRefusesBrokenNumbers();
        editorNamesAreCleaned();
        editorSnapping();
        pairEdits();
        editorMood();
        dance();
        clipsAndPostcards();
        bodyTraits();
        shareCodes();
        spineTools();
        bodyShapesAndHideIdeas();
        homeBodies();
        vertebraDepth();
        gaitSelection();
        uprightBipeds();
        trotPairsAreDiagonal();
        waveGaitSeparatesSides();
        footCycleIsContinuousAndDoesNotSlide();
        frequencyMatchesBodySpeed();
        ikKeepsBoneLengths();
        ikBendsTowardPole();
        rigPlantsFeetAndKeepsBones();
        feetLandOnSteps();
        bodyTiltsUpSlopes();
        bendCurvesIntoTurns();
        springSettlesAndStaysBounded();
        idleBreathesOnlyWhenStill();
        lifeLayer();
        creatureTactics();
        moveRules();
        evadeRules();
        evadeOnAController();
        packAnswers();
        packPlaces();
        packPlays();
        partMovesAndSides();
        stagger();
        recovery();
        signatureMoves();
        bondAndStanding();
        heavyAndRaids();
        meshIsWellFormed();
        meshFollowsPoseAndSymmetry();
        editsWork();
        dietsComeFromMouths();
        unlockHintsReadWell();
        dnaRewardsAreBalanced();
        dnaPerHourMeetsTargets();
        studyLadderAndInstincts();
        everyUiKeyIsInTheLangFile();
        langUsesTheGlossary();
        pathsAreOneColourEach();
        oneRelationshipBar();
        oneOrderWheel();
        fossilsRollFairly();
        wildDesignsAreValidAndVaried();
        wildSpeciesGrowByGeneration();
        playerDesignsLiveWild();
        mobPartsStayWithTheMob();
        companionRules();
        bodyRules();
        animatorMatchesOldBehaviour();
        bodyGaps();
        armsMove();
        combatRules();
        stealthRules();
        socialPath();
        champions();
        stageGoal();
        roamingGiants();
        editorManipulation();
        partHooks();
        creatureLoop();
        lineageMarks();
        partTiers();
        partCategories();
        tribeUpgrades();
        sculpting();
        movementFeel();
        bodyFit();
        teams();
        meshLod();
        LookTests.run();
        EditorDragTests.run();
        NoClipTests.run();
        GroundedBodyTests.run();
        KeepClearTests.run();
        EditorFeelTests.run();
        HideTests.run();
        NeckTests.run();
        OrganSeatTests.run();
        EditorStageTests.run(RealParts.ALL.values());
        ApexLookTests.run();
        LairHomeTests.run();
        EyePlacesTests.run();
        SeaFaceTests.run();
        FaceClearTests.run();
        ArmyFlagTests.run();
        dev.primordia.core.fx.FxTests.run(CoreTests::check);
        VoiceTests.run();
        PlacesTests.run();
        RemainsTests.run();
        PreviewFitTests.run();
        WildEventTests.run();

        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        if (failed > 0) System.exit(1);
    }

    // ---- stats -------------------------------------------------------------------------------------------

    static void statsAndAbilities() {
        CreatureProfile p = StatCalculator.profile(gravelback(), PARTS);
        // 4 legs x 8 + mouth 12 + spikes 6
        check("complexity sums instances", p.complexity() == 50);
        // base 10 + 4 legs x 2
        near("health from legs", p.stats().health(), 18);
        // base 1 + crusher 4: part size is cosmetic, as in Spore (0.16.1)
        near("attack ignores part size", p.stats().attack(), 5);
        near("defence from legs and spikes", p.stats().defence(), 4 + 3);
        check("abilities collected", p.abilities().equals(Set.of("primordia:bite", "primordia:intimidate")));
        check("legs give locomotion", p.canMove());
    }

    static void editCostChargesOnlyNewInstances() {
        Genome before = gravelback();
        List<PartPlacement> parts = new ArrayList<>(before.parts());
        parts.add(place("primordia:leg_stout", 0.5, 90, 1.0, true)); // +2 stout legs = 40
        parts.add(place("primordia:wing_membrane", 0.6, 60, 1.0, true)); // +2 wings = 160
        Genome after = before.withParts(parts);
        check("edit cost = new instances only", StatCalculator.editCost(before, after, PARTS) == 200);
        check("no change costs nothing", StatCalculator.editCost(before, before, PARTS) == 0);
        check("new creature pays for everything", StatCalculator.editCost(null, before, PARTS) == 80 + 60 + 25);
        // Removing parts refunds their price (Spore: a full refund), but never more than was spent on the body.
        List<PartPlacement> fewer = new ArrayList<>(before.parts());
        fewer.removeIf(pl -> pl.partId().equals("primordia:spikes_back"));
        Genome trimmed = before.withParts(fewer);
        check("a free body refunds nothing", StatCalculator.editCost(before, trimmed, PARTS) == 0);
        Genome paid = spent(before, 500);
        check("removing a part refunds its price", StatCalculator.editCost(paid, trimmed, PARTS) == -25);
        check("the refund is capped by DNA spent", StatCalculator.editCost(spent(before, 10), trimmed, PARTS) == -10);
        check("a swap pays the difference", StatCalculator.editCost(paid, after.withParts(swapSpikes(after)), PARTS) == 220 - 25);
    }

    static Genome spent(Genome g, int dna) {
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), dna);
    }

    /** {@code g}'s parts with the back spikes (25 DNA) swapped for one stout leg (20). */
    static List<PartPlacement> swapSpikes(Genome g) {
        List<PartPlacement> out = new ArrayList<>(g.parts());
        out.removeIf(pl -> pl.partId().equals("primordia:spikes_back"));
        out.add(place("primordia:leg_stout", 0.4, 90, 1.0, false));
        return out;
    }

    // ---- validation --------------------------------------------------------------------------------------

    static void validGenomePasses() {
        List<Violation> v = GenomeValidator.validate(null, gravelback(), PARTS, new PlayerContext(ALL_UNLOCKED, 500));
        check("example creature is valid " + v, v.isEmpty());
    }

    static void validatorCatchesProblems() {
        Genome noLegs = genome(List.of(place("primordia:mouth_crusher", 1.0, 0, 1.0, false)));
        check("no locomotion flagged", codes(noLegs, 500, ALL_UNLOCKED).contains("no_locomotion"));

        check("locked part flagged", codes(gravelback(), 500, Set.of("primordia:mouth_crusher")).contains("locked_part"));
        check("not enough DNA flagged", codes(gravelback(), 10, ALL_UNLOCKED).contains("not_enough_dna"));

        Genome badScale = genome(List.of(place("primordia:leg_stout", 0.5, 90, 3.0, true)));
        check("bad scale flagged", codes(badScale, 500, ALL_UNLOCKED).contains("bad_scale"));

        Genome unknown = genome(List.of(place("othermod:tentacle", 0.5, 90, 1.0, true)));
        check("unknown part flagged", codes(unknown, 500, ALL_UNLOCKED).contains("unknown_part"));

        List<PartPlacement> many = new ArrayList<>();
        for (int i = 0; i < 13; i++) many.add(place("primordia:leg_stout", i / 13.0, 90, 0.5, true));
        Set<String> c = codes(genome(many), 10_000, ALL_UNLOCKED);
        check("too many parts flagged", c.contains("too_many_parts"));
        check("over complexity flagged", c.contains("over_complexity"));
    }

    static void sizeLimit() {
        Genome huge = genome(List.of(place("primordia:wing_membrane", 0.5, 90, 1.5, true),
                place("primordia:leg_stout", 0.5, 90, 1.0, true)));
        check("wide wingspan flagged as too big", codes(huge, 1000, ALL_UNLOCKED).contains("too_big"));
    }

    /**
     * Saves come from the client. A NaN is false on both sides of every "< min || > max" range check, so before the
     * shared-core pass a NaN scale, spine radius or spine length passed validation (and a NaN size passed the size
     * cap). Each is refused now, and so is a part pushed off its socket.
     */
    static void validatorRefusesBrokenNumbers() {
        Genome ok = gravelback();
        check("baseline creature is valid", codes(ok, 500, ALL_UNLOCKED).isEmpty());
        double[] bad = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double x : bad) {
            List<PartPlacement> parts = new ArrayList<>(ok.parts());
            PartPlacement leg = parts.get(0);
            parts.set(0, new PartPlacement(leg.partId(), leg.seg(), leg.angleDeg(), Vec3.ZERO, x, leg.mirror()));
            check("scale " + x + " refused", codes(genome(parts), 500, ALL_UNLOCKED).contains("bad_number"));
            parts.set(0, new PartPlacement(leg.partId(), x, leg.angleDeg(), Vec3.ZERO, leg.scale(), leg.mirror()));
            check("seg " + x + " refused", codes(genome(parts), 500, ALL_UNLOCKED).contains("bad_number"));
            parts.set(0, new PartPlacement(leg.partId(), leg.seg(), x, Vec3.ZERO, leg.scale(), leg.mirror()));
            check("angle " + x + " refused", codes(genome(parts), 500, ALL_UNLOCKED).contains("bad_number"));
            parts.set(0, new PartPlacement(leg.partId(), leg.seg(), leg.angleDeg(), new Vec3(0, x, 0), leg.scale(), leg.mirror()));
            check("offset " + x + " refused", codes(genome(parts), 500, ALL_UNLOCKED).contains("bad_number"));
            Genome spine = new Genome(1, ok.id(), ok.name(), ok.author(),
                    List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(0.5, x, -10), new SpineSegment(1, 0.25, 15)),
                    1.6, ok.parts(), Paint.DEFAULT, 1, 0);
            check("spine radius " + x + " refused", codes(spine, 500, ALL_UNLOCKED).contains("bad_number"));
            Genome length = new Genome(1, ok.id(), ok.name(), ok.author(), ok.segments(), x, ok.parts(), Paint.DEFAULT, 1, 0);
            check("spine length " + x + " refused", codes(length, 500, ALL_UNLOCKED).contains("bad_number"));
        }
        List<PartPlacement> moved = new ArrayList<>(ok.parts());
        PartPlacement leg = moved.get(0);
        moved.set(0, new PartPlacement(leg.partId(), leg.seg(), leg.angleDeg(), new Vec3(0, -40, 0), leg.scale(), leg.mirror()));
        check("part far off its socket refused", codes(genome(moved), 500, ALL_UNLOCKED).contains("bad_position"));
        Genome longPattern = new Genome(1, ok.id(), ok.name(), ok.author(), ok.segments(), ok.spineLength(), ok.parts(),
                new Paint(Paint.DEFAULT.base(), Paint.DEFAULT.accent(), Paint.DEFAULT.detail(), "x".repeat(500)), 1, 0);
        check("overlong paint pattern refused", codes(longPattern, 500, ALL_UNLOCKED).contains("bad_paint"));
    }

    static void editorSnapping() {
        var S = dev.primordia.core.genome.EditorSnap.class;
        Genome g = genome(List.of(
                place("primordia:leg_stout", 0.2, 90, 1, true),
                place("primordia:leg_stout", 0.8, 90, 1, true),
                place("primordia:leg_fast", 0.5, 90, 1, true),
                place("primordia:spikes_back", 0.3, 60, 1, true),
                place("primordia:wing_membrane", 0.4, 75, 1, true),
                place("primordia:mouth_crusher", 1, 0, 1, false)));
        // The dragged leg (index 2) lines up with nothing at 0.35, clicks to the middle near it and to the even
        // step between its neighbours.
        var free = dev.primordia.core.genome.EditorSnap.snap(g, 2, place("primordia:leg_fast", 0.35, 90, 1, true), PartSlot.LEG, PARTS);
        check("a leg far from every guide stays where it was dragged", !free.snapped() && free.placement().seg() == 0.35);
        var even = dev.primordia.core.genome.EditorSnap.snap(g, 2, place("primordia:leg_fast", 0.51, 90, 1, true), PartSlot.LEG, PARTS);
        check("a leg near the gap between two pairs clicks into the even spot (" + even.along() + ")",
                even.along() != null && even.along().kind() == dev.primordia.core.genome.EditorSnap.Kind.EVEN && Math.abs(even.placement().seg() - 0.5) < 1e-9);
        var level = dev.primordia.core.genome.EditorSnap.snap(g, 2, place("primordia:leg_fast", 0.41, 90, 1, true), PartSlot.LEG, PARTS);
        check("a leg clicks level with the wings (" + level.along() + ")",
                level.along() != null && level.along().kind() == dev.primordia.core.genome.EditorSnap.Kind.LEVEL && level.along().other() == 4
                        && level.placement().seg() == 0.4 && level.around() == null && level.placement().angleDeg() == 90);
        var notSpikes = dev.primordia.core.genome.EditorSnap.snap(g, 2, place("primordia:leg_fast", 0.31, 90, 1, true), PartSlot.LEG, PARTS);
        check("a leg does not line up with back spikes", !notSpikes.snapped());
        // Around the body: an eighth of a turn, or the angle of a part of the same kind.
        Genome two = genome(List.of(place("primordia:spikes_back", 0.3, 60, 1, true), place("primordia:spikes_back", 0.7, 100, 1, true)));
        var step = dev.primordia.core.genome.EditorSnap.snap(two, 1, place("primordia:spikes_back", 0.7, 133, 1, true), PartSlot.DETAIL, PARTS);
        check("spikes click to an eighth of a turn (" + step.placement().angleDeg() + ")",
                step.placement().angleDeg() == 135 && step.around().kind() == dev.primordia.core.genome.EditorSnap.Kind.ANGLE_STEP);
        var same = dev.primordia.core.genome.EditorSnap.snap(two, 1, place("primordia:spikes_back", 0.7, 57, 1, true), PartSlot.DETAIL, PARTS);
        check("spikes click to the angle of the other spikes", same.placement().angleDeg() == 60
                && same.around().kind() == dev.primordia.core.genome.EditorSnap.Kind.SAME_ANGLE && same.around().other() == 0);
        var leftSingle = dev.primordia.core.genome.EditorSnap.snap(two, 1, place("primordia:spikes_back", 0.7, 302, 1, false), PartSlot.DETAIL, PARTS);
        check("a single part on the left clicks to the mirror of that angle (" + leftSingle.placement().angleDeg() + ")", leftSingle.placement().angleDeg() == 300);
        var pairStaysRight = dev.primordia.core.genome.EditorSnap.snap(two, 1, place("primordia:spikes_back", 0.7, 176, 1, true), PartSlot.DETAIL, PARTS);
        check("a pair never snaps onto the centre line", pairStaysRight.placement().angleDeg() == 176);
        var centre = dev.primordia.core.genome.EditorSnap.snap(two, 1, place("primordia:spikes_back", 0.31, 0, 1, false), PartSlot.DETAIL, PARTS);
        check("a centre-line part keeps its angle and still lines up along the spine",
                centre.placement().angleDeg() == 0 && centre.placement().seg() == 0.3 && centre.around() == null);
        var mouth = place("primordia:mouth_crusher", 1, 0, 1, false);
        check("mouths never snap", dev.primordia.core.genome.EditorSnap.snap(g, 5, mouth, PartSlot.MOUTH, PARTS).placement() == mouth);
        var eyes = dev.primordia.core.genome.EditorSnap.snap(g, 0, place("primordia:eyes_basic", 0.95, 47, 1, true), PartSlot.EYES, PARTS);
        check("eyes snap their height only", eyes.along() == null && eyes.placement().seg() == 0.95 && eyes.placement().angleDeg() == 45);
        // One step past the end of a row.
        Genome row = genome(List.of(place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:leg_stout", 0.45, 90, 1, true),
                place("primordia:leg_fast", 0.9, 90, 1, true)));
        var past = dev.primordia.core.genome.EditorSnap.snap(row, 2, place("primordia:leg_fast", 0.69, 90, 1, true), PartSlot.LEG, PARTS);
        check("a third pair clicks one even step past the row (" + past.placement().seg() + ")",
                past.along() != null && past.along().kind() == dev.primordia.core.genome.EditorSnap.Kind.EVEN && Math.abs(past.placement().seg() - 0.7) < 1e-9);
        check("snapped placements pass the validator's position rule", past.placement().seg() >= 0 && past.placement().seg() <= 1 && S != null);
    }

    static void pairEdits() {
        PartShape bent = PartShape.DEFAULT.withLength(1.4).withYaw(20).withRoll(-10);
        Genome g = genome(List.of(
                place("primordia:leg_stout", 0.2, 90, 1, true),
                place("primordia:arm_claw", 0.75, 100, 1.2, true).withShape(bent),
                place("primordia:leg_stout", 0.3, 90, 1, true),
                place("primordia:leg_fast", 0.9, 90, 0.8, true),
                place("primordia:spikes_back", 0.5, 0, 1, false)));
        Genome split = dev.primordia.core.genome.PairEdits.splitPair(g, 1);
        PartPlacement r = split.parts().get(1), l = split.parts().get(2);
        check("splitting a pair gives a right and a left part", split.parts().size() == 6 && !r.mirror() && !l.mirror()
                && r.angleDeg() == 100 && l.angleDeg() == 260 && l.shape().equals(bent.mirrored()) && r.shape().equals(bent) && l.scale() == 1.2);
        check("splitting keeps the instance count, so it is free",
                split.placedCount() == g.placedCount() && StatCalculator.editCost(g, split, PARTS) == 0);
        check("splitting a single part does nothing", dev.primordia.core.genome.PairEdits.splitPair(g, 4) == g);
        check("the halves are each other's partner", dev.primordia.core.genome.PairEdits.partnerOf(split, 1) == 2
                && dev.primordia.core.genome.PairEdits.partnerOf(split, 2) == 1 && dev.primordia.core.genome.PairEdits.partnerOf(g, 4) == -1);
        check("joining them again gives the pair back", dev.primordia.core.genome.PairEdits.joinPair(split, 1).parts().equals(g.parts()));
        // Joining from the left half takes the left half's look and lands one index lower.
        Genome reshaped = GenomeEdits.setPart(split, 2, split.parts().get(2).withShape(PartShape.DEFAULT.withYaw(-30)));
        Genome fromLeft = dev.primordia.core.genome.PairEdits.joinPair(reshaped, 2);
        int at = dev.primordia.core.genome.PairEdits.indexAfterJoin(reshaped, 2);
        check("joining from the left half keeps its shape, mirrored onto the right (" + at + ")", at == 1 && fromLeft.parts().size() == 5
                && fromLeft.parts().get(1).mirror() && fromLeft.parts().get(1).angleDeg() == 100 && fromLeft.parts().get(1).shape().yaw() == 30);
        Genome moved = GenomeEdits.setPart(split, 2, GenomeEdits.withSeg(split.parts().get(2), 0.4));
        check("a half moved away has no partner to join", dev.primordia.core.genome.PairEdits.joinPair(moved, 1) == moved);
        Genome flipped = dev.primordia.core.genome.PairEdits.flipSide(split, 1);
        check("flipping a single part moves it across with its shape mirrored",
                flipped.parts().get(1).angleDeg() == 260 && flipped.parts().get(1).shape().equals(bent.mirrored()));
        check("pairs and centre-line parts don't flip", dev.primordia.core.genome.PairEdits.flipSide(g, 0) == g && dev.primordia.core.genome.PairEdits.flipSide(g, 4) == g);
        // Three leg pairs at 0.2, 0.3 and 0.9 spread to 0.2, 0.55 and 0.9; arms and spikes stay.
        Genome even = dev.primordia.core.genome.PairEdits.spaceEvenly(g, 0, PARTS);
        check("legs spread evenly between the rearmost and the foremost", even.parts().get(0).seg() == 0.2
                && Math.abs(even.parts().get(2).seg() - 0.55) < 1e-9 && even.parts().get(3).seg() == 0.9 && even.parts().get(1).equals(g.parts().get(1)));
        check("an even row is left alone", dev.primordia.core.genome.PairEdits.spaceEvenly(even, 0, PARTS) == even
                && dev.primordia.core.genome.PairEdits.spaceEvenly(g, 1, PARTS) == g);
        Genome splitLegs = dev.primordia.core.genome.PairEdits.splitPair(g, 2);
        Genome evenSplit = dev.primordia.core.genome.PairEdits.spaceEvenly(splitLegs, 0, PARTS);
        check("the two halves of a split pair move together", Math.abs(evenSplit.parts().get(2).seg() - 0.55) < 1e-9
                && evenSplit.parts().get(2).seg() == evenSplit.parts().get(3).seg());
        Genome matched = dev.primordia.core.genome.PairEdits.matchKind(g, 3, PARTS);
        check("matching gives every leg the selected leg's size", matched.parts().get(0).scale() == 0.8 && matched.parts().get(2).scale() == 0.8
                && matched.parts().get(1).scale() == 1.2 && matched.parts().get(0).partId().equals("primordia:leg_stout"));
        Genome matchedArms = dev.primordia.core.genome.PairEdits.matchKind(split, 2, PARTS);
        check("matching from a left half keeps the right half its mirror", matchedArms == split);
        check("every pair edit leaves a valid shape", dev.primordia.core.genome.PairEdits.matchKind(matched, 3, PARTS) == matched
                && split.parts().stream().allMatch(p -> p.shape().valid()));
    }

    static void runMood(dev.primordia.core.anim.EditorMood mood, double seconds) {
        for (int i = 0, n = (int) Math.round(seconds / 0.01); i < n; i++) mood.update(0.01, false);
    }

    static void dance() {
        var D = dev.primordia.core.anim.Dance.Step.class;
        var all = dev.primordia.core.anim.Dance.steps(true, true, true, true);
        check("a body with everything has every step", all.size() == D.getEnumConstants().length && new java.util.HashSet<>(all).size() == all.size());
        var plain = dev.primordia.core.anim.Dance.steps(false, false, false, false);
        check("any body can sway, hop and turn about", plain.equals(java.util.List.of(dev.primordia.core.anim.Dance.Step.SWAY, dev.primordia.core.anim.Dance.Step.HOP, dev.primordia.core.anim.Dance.Step.TWIRL)));
        for (var tune : dev.primordia.core.anim.Dance.Tune.values()) {
            check(tune + " is a whole tune", tune.anthem.valid());
            int heard = 0;
            for (double t = 0; t < 2 * tune.length() - 1e-9; t += 0.05) heard += tune.between(t == 0 ? -1e-6 : t, Math.min(t + 0.05, 2 * tune.length() - 1e-6)).size();
            check(tune + " sounds each note once a round: " + heard, heard == 2 * tune.anthem.hits().size());
            double step = tune.beat() * dev.primordia.core.anim.Dance.BEATS, worst = 0;
            boolean flies = false, turns = false;
            for (int i = 0; i < all.size(); i++) {
                var rest = dev.primordia.core.anim.Dance.at(i * step + 1e-9, tune, all, 1);
                check(tune + " step " + i + " starts from rest", rest.motion().moving() < 0.01 && rest.lift() < 0.01 && rest.motion().airborne() < 0.01 && Math.abs(rest.motion().bend()) < 0.01 && rest.motion().life().celebrate() < 0.01 && Math.abs(Math.sin(rest.turn() / 2)) < 0.01);
            }
            var before = dev.primordia.core.anim.Dance.at(0, tune, all, 1);
            for (double t = 0.01; t < step * all.size(); t += 0.01) {
                var f = dev.primordia.core.anim.Dance.at(t, tune, all, 1);
                worst = Math.max(worst, Math.max(Math.abs(f.motion().bend() - before.motion().bend()), Math.max(Math.abs(f.lift() - before.lift()), Math.abs(Math.sin((f.turn() - before.turn()) / 2)))));
                flies |= f.lift() > 0.2;
                turns |= Math.abs(f.turn() - Math.PI) < 0.1;
                before = f;
            }
            check(tune + " never jerks: " + worst, worst < 0.12);
            check(tune + " flutters and turns about", flies && turns);
        }
        var box = new dev.primordia.core.anim.OrientedBox(new Vec3(1, 2, 3), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.5, 1, 2, dev.primordia.core.anim.OrientedBox.Paint.BASE).placed(0.4, new Vec3(1, 0, 0));
        check("a box of its young is as much smaller and as much nearer the ground", Math.abs(box.center().x() - 1.4) < 1e-9 && Math.abs(box.center().y() - 0.8) < 1e-9 && Math.abs(box.hz() - 0.8) < 1e-9);
    }

    static void clipsAndPostcards() throws java.io.IOException {
        int w = 48, h = 27;
        java.util.List<int[]> pictures = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int[] p = new int[w * h];
            java.util.Arrays.fill(p, i % 2 == 0 ? 0xC04020 : 0x2040C0);
            pictures.add(p);
        }
        var out = new java.io.ByteArrayOutputStream();
        dev.primordia.core.editor.Clip.write(pictures, w, h, out);
        var reader = javax.imageio.ImageIO.getImageReadersByFormatName("gif").next();
        reader.setInput(javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(out.toByteArray())));
        check("a clip has all its pictures, each its own", reader.getNumImages(true) == 5 && reader.read(0).getWidth() == w && (reader.read(0).getRGB(5, 5) & 0xFFFFFF) == 0xC04020 && (reader.read(1).getRGB(5, 5) & 0xFFFFFF) == 0x2040C0);
        String said = new String(out.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1);
        check("and never ends", said.contains("NETSCAPE2.0"));
        check("a clip is three seconds and once about", dev.primordia.core.editor.Clip.FRAMES * dev.primordia.core.editor.Clip.DELAY == 300 && dev.primordia.core.editor.Clip.turn(0) == 0 && dev.primordia.core.editor.Clip.turn(dev.primordia.core.editor.Clip.FRAMES) == 360);

        int[] wide = new int[300 * 200]; // red at the sides, which a postcard cuts off, and grey in the middle
        for (int i = 0; i < wide.length; i++) wide[i] = i % 300 < 50 || i % 300 >= 250 ? 0xFF0000 : 0x808080;
        int[] square = dev.primordia.core.editor.Postcard.square(wide, 300, 200);
        check("a postcard is the middle of the picture", square.length == 128 * 128 && java.util.Arrays.stream(square).allMatch(c -> c == 0x808080));
        int[] palette = {-1, -1, -1, -1, 0x000000, 0xFFFFFF, 0xFF0000};
        byte[] painted = dev.primordia.core.editor.Postcard.paint(square, palette);
        long white = 0;
        for (byte b : painted) if (b == 5) white++;
        check("a colour there is none of is mixed from those there are: " + white, white > painted.length * 0.4 && white < painted.length * 0.6);
        check("only colours there are", dev.primordia.core.editor.Postcard.valid(painted, palette.length) && !dev.primordia.core.editor.Postcard.valid(painted, 5)
                && !dev.primordia.core.editor.Postcard.valid(new byte[128 * 128], 248) && !dev.primordia.core.editor.Postcard.valid(new byte[100], 248) && !dev.primordia.core.editor.Postcard.valid(null, 248));
    }

    static void editorMood() {
        var M = dev.primordia.core.anim.EditorMood.class;
        var mood = new dev.primordia.core.anim.EditorMood();
        check("a fresh creature is calm", mood.life(1).busy() == 0 && mood.attack() == 0 && mood.stepping() == 0 && M != null);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.ADDED);
        runMood(mood, 0.3);
        check("a new part gets a cheer (" + mood.life(1).celebrate() + ")", mood.life(1).celebrate() > 0.9 && mood.life(1).happy() > 0.2);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.REMOVED);
        runMood(mood, 0.08);
        check("taking a part off gets a flinch and ends the cheer", mood.life(1).hurt() > 0.8 && mood.life(1).celebrate() == 0);
        runMood(mood, 1);
        check("the flinch passes", mood.life(1).hurt() == 0);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.NEW_LEGS);
        runMood(mood, 0.5);
        check("new legs get tried out on the spot", mood.stepping() > 0.9);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.NEW_MOUTH);
        runMood(mood, 0.5);
        check("a new mouth chomps", mood.life(1).eat() > 0.9);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.PAINTED);
        runMood(mood, 0.6);
        check("fresh paint gets shaken out", mood.life(1).shake() > 0.9);
        // A bite: the coil, then the snap, then a breath, in that order and never together.
        var biter = new dev.primordia.core.anim.EditorMood();
        biter.play(dev.primordia.core.anim.EditorMood.Move.BITE);
        runMood(biter, 0.3);
        boolean coil = biter.life(1).windup() > 0.5 && biter.attack() == 0 && biter.life(1).pose() == dev.primordia.core.companion.MoveRules.Pose.REAR_BACK;
        runMood(biter, 0.25);
        boolean strike = biter.attack() > 0.2 && biter.attack() < 1 && biter.life(1).windup() == 0;
        runMood(biter, 0.25);
        boolean breath = biter.attack() == 0 && biter.life(1).spent() > 0;
        for (int i = 0; i < 10; i++) runMood(biter, 0.1);
        check("a bite coils, snaps, then catches its breath", coil && strike && breath && biter.life(1).busy() == 0);
        // Rest toggles, and an edit gets the creature up.
        var sleeper = new dev.primordia.core.anim.EditorMood();
        sleeper.play(dev.primordia.core.anim.EditorMood.Move.REST);
        for (int i = 0; i < 40; i++) sleeper.update(0.1, false);
        boolean down = sleeper.resting() && sleeper.life(1).rest() > 0.95;
        sleeper.play(dev.primordia.core.anim.EditorMood.Move.REST);
        for (int i = 0; i < 20; i++) sleeper.update(0.1, false);
        check("rest lies down, rest again gets up (" + sleeper.life(1).rest() + ")", down && !sleeper.resting() && sleeper.life(1).rest() < 0.01);
        sleeper.play(dev.primordia.core.anim.EditorMood.Move.REST);
        sleeper.react(dev.primordia.core.anim.EditorMood.Cue.ADDED);
        check("an edit wakes it", !sleeper.resting());
        // Left alone it fidgets; while a part is held it never does; picking something up stops a fidget.
        var idle = new dev.primordia.core.anim.EditorMood();
        java.util.Set<dev.primordia.core.anim.Personality.Act> seen = new java.util.HashSet<>();
        double firstAt = -1;
        for (int i = 0; i < 1200; i++) {
            idle.update(0.05, false);
            if (idle.fidget() != dev.primordia.core.anim.Personality.Act.NONE) {
                if (firstAt < 0) firstAt = i * 0.05;
                seen.add(idle.fidget());
            }
        }
        check("left alone it starts to fidget after about five seconds (" + firstAt + "), in several ways (" + seen.size() + ")",
                firstAt > 4.5 && firstAt < 5.5 && seen.size() >= 4 && !seen.contains(dev.primordia.core.anim.Personality.Act.SIT));
        var heldStill = new dev.primordia.core.anim.EditorMood();
        boolean fidgeted = false;
        for (int i = 0; i < 600; i++) {
            heldStill.update(0.05, true);
            fidgeted |= heldStill.fidget() != dev.primordia.core.anim.Personality.Act.NONE;
        }
        check("it holds still while a part is dragged", !fidgeted && heldStill.life(1).busy() == 0);
        var picked = new dev.primordia.core.anim.EditorMood();
        while (picked.fidget() == dev.primordia.core.anim.Personality.Act.NONE) picked.update(0.05, false);
        for (int i = 0; i < 20; i++) picked.update(0.05, true);
        check("picking a part up ends a fidget", picked.fidget() == dev.primordia.core.anim.Personality.Act.NONE && picked.life(1).actBlend() == 0);
        // Looking at the cursor. Front view: the creature's right is screen left.
        double[] right = dev.primordia.core.anim.EditorMood.gaze(-200, 0, -30, 0, 0, -30);
        double[] up = dev.primordia.core.anim.EditorMood.gaze(0, -45, -30, 0, 0, -30);
        double[] sideOn = dev.primordia.core.anim.EditorMood.gaze(200, 0, 0.001, 0, 0, -30);
        check("the cursor on its right turns the head right, all the way when far", Math.abs(right[0] - dev.primordia.core.anim.EditorMood.MAX_LOOK_YAW) < 1e-9 && right[1] == 0);
        check("the cursor above tips the head up by half", Math.abs(up[1] + dev.primordia.core.anim.EditorMood.MAX_LOOK_PITCH / 2) < 1e-9 && up[0] == 0);
        check("seen side on, the head doesn't swing", Math.abs(sideOn[0]) < 0.01);
        var looker = new dev.primordia.core.anim.EditorMood();
        for (int i = 0; i < 40; i++) looker.look(5, -5, 0.05);
        boolean turned = Math.abs(looker.lookYaw() - dev.primordia.core.anim.EditorMood.MAX_LOOK_YAW) < 0.01
                && Math.abs(looker.lookPitch() + dev.primordia.core.anim.EditorMood.MAX_LOOK_PITCH) < 0.01;
        looker.play(dev.primordia.core.anim.EditorMood.Move.REST);
        for (int i = 0; i < 40; i++) looker.look(5, -5, 0.05);
        check("the head eases to the cursor within its limits, and faces front to rest", turned && Math.abs(looker.lookYaw()) < 0.01);
    }

    static void bodyTraits() {
        var T = dev.primordia.core.part.BodyTraits.Trait.class;
        Genome plain = gravelback();
        check("a body left at its defaults earns no traits", dev.primordia.core.part.BodyTraits.of(plain, PARTS).isEmpty() && T != null);
        Stats base = StatCalculator.profile(plain, PARTS).stats();
        // Torso: thick is tougher and slower, thin the other way.
        Genome bulky = GenomeEdits.reshape(plain, plain.spineLength(), 0.55);
        Stats bs = StatCalculator.profile(bulky, PARTS).stats();
        check("a thick torso is bulky: more health, less speed", dev.primordia.core.part.BodyTraits.of(bulky, PARTS).contains(dev.primordia.core.part.BodyTraits.Trait.BULKY)
                && Math.abs(bs.health() - base.health() - 3) < 1e-9 && Math.abs(bs.speed() - base.speed() + 0.01) < 1e-9);
        Genome thin = GenomeEdits.reshape(plain, plain.spineLength(), 0.2);
        check("a thin torso is slender", dev.primordia.core.part.BodyTraits.of(thin, PARTS).equals(java.util.EnumSet.of(dev.primordia.core.part.BodyTraits.Trait.SLENDER)));
        // Legs: sculpted long for speed, or short and thick for toughness.
        List<PartPlacement> longLegs = new ArrayList<>(), stocky = new ArrayList<>(), shortThin = new ArrayList<>();
        for (PartPlacement p : plain.parts()) {
            boolean leg = p.partId().contains(":leg_");
            longLegs.add(leg ? p.withShape(PartShape.DEFAULT.withLength(1.4)) : p);
            stocky.add(leg ? p.withShape(PartShape.DEFAULT.withLength(0.7).withWidth(1.5)) : p);
            shortThin.add(leg ? p.withShape(PartShape.DEFAULT.withLength(0.7)) : p);
        }
        Stats ls = StatCalculator.profile(plain.withParts(longLegs), PARTS).stats();
        check("long legs are faster and a little less sturdy", Math.abs(ls.speed() - base.speed() - 0.015) < 1e-9 && Math.abs(ls.defence() - base.defence() + 1) < 1e-9);
        check("short thick legs are stocky; short thin ones are nothing",
                dev.primordia.core.part.BodyTraits.of(plain.withParts(stocky), PARTS).contains(dev.primordia.core.part.BodyTraits.Trait.STOCKY)
                        && dev.primordia.core.part.BodyTraits.of(plain.withParts(shortThin), PARTS).isEmpty());
        // Armour on the back.
        Genome plated = genome(List.of(place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:spikes_back", 0.4, 0, 1, false),
                place("primordia:spikes_back", 0.6, 30, 1, true)));
        Genome sides = genome(List.of(place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:spikes_back", 0.4, 120, 1, true)));
        check("armour along the top of the back counts, armour on the flanks doesn't",
                dev.primordia.core.part.BodyTraits.of(plated, PARTS).contains(dev.primordia.core.part.BodyTraits.Trait.ARMOURED_BACK)
                        && dev.primordia.core.part.BodyTraits.of(sides, PARTS).isEmpty());
        // The breakdown adds up to the stats.
        for (Genome g : List.of(plain, bulky, plain.withParts(longLegs), plated)) {
            Stats sum = Stats.ZERO;
            for (var share : StatCalculator.breakdown(g, PARTS)) sum = sum.plus(share.stats());
            Stats want = StatCalculator.profile(g, PARTS).stats();
            check("the breakdown adds up to the profile", Math.abs(sum.health() - want.health()) < 1e-9 && Math.abs(sum.speed() - want.speed()) < 1e-9
                    && Math.abs(sum.defence() - want.defence()) < 1e-9 && Math.abs(sum.attack() - want.attack()) < 1e-9);
        }
        var shares = StatCalculator.breakdown(bulky, PARTS);
        check("the breakdown starts with the body and ends with traits", shares.get(0).part() == -1 && shares.get(0).trait() == null
                && shares.get(shares.size() - 1).trait() == dev.primordia.core.part.BodyTraits.Trait.BULKY
                && shares.stream().anyMatch(sh -> sh.part() >= 0 && sh.instances() == 2));
    }

    static void shareCodes() {
        var SC = dev.primordia.core.genome.ShareCode.class;
        Genome made = GenomeEdits.bendVertebra(GenomeEdits.setPart(gravelback(), 0,
                gravelback().parts().get(0).withShape(PartShape.DEFAULT.withLength(1.3333).withYaw(-12.5))), 1, 33.25)
                .withBuild(new dev.primordia.core.genome.BodyBuild(1.2, 0.9, 1.1));
        made = GenomeEdits.withPaint(made, new Paint(0x00FF10, 0xABCDEF, 0x000001, "stripes"));
        String code = dev.primordia.core.genome.ShareCode.encode(made);
        Genome mine = spent(genome(List.of(place("primordia:leg_fast", 0.5, 90, 1, true))), 120);
        Genome pasted = dev.primordia.core.genome.ShareCode.apply("  " + code + "\n", mine).orElse(null);
        check("a code is one short line (" + code.length() + " characters)", code.startsWith("PRIMORDIA1:") && code.length() < 400
                && !code.contains(" ") && !code.contains("\n") && SC != null);
        check("a pasted code brings the whole look", pasted != null && pasted.parts().equals(made.parts()) && pasted.segments().equals(made.segments())
                && pasted.paint().equals(made.paint()) && pasted.build().equals(made.build()) && pasted.spineLength() == made.spineLength());
        check("and leaves who you are alone", pasted != null && pasted.id().equals(mine.id()) && pasted.author().equals(mine.author())
                && pasted.name().equals(mine.name()) && pasted.generation() == mine.generation() && pasted.dnaSpent() == 120);
        check("a pasted design is priced like any edit", pasted != null
                && StatCalculator.editCost(mine, pasted, PARTS) == StatCalculator.editCost(mine, mine.withParts(made.parts()), PARTS));
        check("encoding twice gives the same code", code.equals(dev.primordia.core.genome.ShareCode.encode(made)));
        // Anything else is refused, never thrown on.
        String body = code.substring("PRIMORDIA1:".length());
        for (String bad : new String[]{null, "", "hello", "PRIMORDIA1:", "PRIMORDIA1:!!!!", "PRIMORDIA2:" + body,
                "PRIMORDIA1:" + body.substring(0, body.length() / 2), "PRIMORDIA1:" + "A".repeat(9000)}) {
            check("a bad code is refused (" + (bad == null ? "null" : bad.substring(0, Math.min(16, bad.length()))) + ")",
                    dev.primordia.core.genome.ShareCode.apply(bad, mine).isEmpty());
        }
        // A design too big to be one: 65 parts.
        List<PartPlacement> many = new ArrayList<>();
        for (int i = 0; i < 65; i++) many.add(place("primordia:spikes_back", i / 65.0, 0, 1, false));
        check("a code with too many parts is refused", dev.primordia.core.genome.ShareCode.apply(
                dev.primordia.core.genome.ShareCode.encode(genome(many)), mine).isEmpty());
        check("what a code brings is still checked by the validator", pasted != null
                && !GenomeValidator.validate(mine, pasted, PARTS, new PlayerContext(Set.of(), 0)).isEmpty());
    }

    static void spineTools() {
        var SE = dev.primordia.core.genome.SpineEdits.class;
        Genome lumpy = genome(List.of()).withSegments(List.of(new SpineSegment(0, 0.2, 0), new SpineSegment(0.2, 0.6, 40),
                new SpineSegment(0.3, 0.2, -40), new SpineSegment(0.9, 0.5, 20), new SpineSegment(1, 0.3, 10)));
        Genome smooth = dev.primordia.core.genome.SpineEdits.smooth(lumpy);
        double before = 0, after = 0;
        for (int i = 1; i < 5; i++) {
            before += Math.abs(lumpy.segments().get(i).radius() - lumpy.segments().get(i - 1).radius());
            after += Math.abs(smooth.segments().get(i).radius() - smooth.segments().get(i - 1).radius());
        }
        check("smoothing evens out the outline (" + String.format("%.2f to %.2f", before, after) + ") and keeps the vertebrae in place",
                after < before * 0.6 && smooth.segments().get(2).t() == 0.3 && Math.abs(smooth.segments().get(1).pitchDeg()) < 40 && SE != null);
        Genome settled = lumpy;
        for (int i = 0; i < 200; i++) settled = dev.primordia.core.genome.SpineEdits.smooth(settled);
        check("smoothing a smooth body does nothing more", dev.primordia.core.genome.SpineEdits.smooth(settled) == settled);
        Genome straight = dev.primordia.core.genome.SpineEdits.straighten(lumpy);
        check("straightening takes out every bend and nothing else", straight.segments().stream().allMatch(v -> v.pitchDeg() == 0)
                && straight.segments().get(1).radius() == 0.6 && dev.primordia.core.genome.SpineEdits.straighten(straight) == straight);
        Genome even = dev.primordia.core.genome.SpineEdits.spaceEvenly(lumpy);
        check("vertebrae space out evenly, tail to head", even.segments().size() == 5 && Math.abs(even.segments().get(1).t() - 0.25) < 1e-9
                && Math.abs(even.segments().get(3).t() - 0.75) < 1e-9 && even.segments().get(4).t() == 1
                && dev.primordia.core.genome.SpineEdits.spaceEvenly(even) == even);
        check("and take the thickness the body had there", Math.abs(even.segments().get(1).radius() - 0.4) < 1e-9);
        Genome thinHead = dev.primordia.core.genome.SpineEdits.taper(lumpy, true, 0.5);
        Genome thinTail = dev.primordia.core.genome.SpineEdits.taper(lumpy, false, 0.5);
        check("tapering the head end leaves the tail alone", thinHead.segments().get(0).radius() == 0.2 && Math.abs(thinHead.segments().get(4).radius() - 0.15) < 1e-9
                && Math.abs(thinHead.segments().get(3).radius() - 0.5 * 0.55) < 1e-9);
        check("tapering the tail end leaves the head alone, within the thinnest allowed", thinTail.segments().get(4).radius() == 0.3
                && thinTail.segments().get(0).radius() == GenomeEdits.MIN_RADIUS);
        for (Genome g : List.of(smooth, straight, even, thinHead, thinTail, dev.primordia.core.genome.SpineEdits.taper(lumpy, true, 3))) {
            check("a sculpted spine is still a valid one", codes(g.withParts(gravelback().parts()), 9999, ALL_UNLOCKED).stream().noneMatch(c -> c.equals("bad_spine")));
        }
    }

    static void homeBodies() {
        var HB = dev.primordia.core.part.HomeBodies.class;
        check("24 home bodies to pick from (" + dev.primordia.core.part.HomeBodies.ALL.size() + ")",
                dev.primordia.core.part.HomeBodies.ALL.size() == 24 && HB != null);
        Genome plain = gravelback();
        String woolly = "primordia:kit_home_woolly", ant = "primordia:kit_home_ant";
        Genome worn = dev.primordia.core.part.HomeBodies.wear(plain, woolly, PARTS);
        long kept = plain.parts().stream().filter(p -> !PARTS.get(p.partId()).map(d -> d.slot().is(PartSlot.BODY)).orElse(false)
                && !p.partId().contains(":ears_")).count();
        check("wearing a home body adds it once and keeps every part but coats and ears", dev.primordia.core.part.HomeBodies.worn(worn).equals(woolly)
                && worn.parts().size() == kept + 1);
        var kit = worn.parts().stream().filter(p -> p.partId().equals(woolly)).findFirst().orElseThrow();
        check("it sits mid-back, sized to the spine within the part limits", kit.seg() == 0.5 && kit.scale() >= 0.5 && kit.scale() <= 1.5);
        Genome swapped = dev.primordia.core.part.HomeBodies.wear(worn, ant, PARTS);
        check("another body takes its place", dev.primordia.core.part.HomeBodies.worn(swapped).equals(ant)
                && swapped.parts().stream().noneMatch(p -> p.partId().equals(woolly)) && swapped.parts().size() == worn.parts().size());
        check("Classic takes it off", dev.primordia.core.part.HomeBodies.worn(dev.primordia.core.part.HomeBodies.wear(swapped, null, PARTS)) == null
                && dev.primordia.core.part.HomeBodies.wear(swapped, null, PARTS).parts().size() == kept);
        Genome alien = dev.primordia.core.part.HomeBodies.wear(worn, "primordia:kit_ape", PARTS);
        check("a body from another planet takes its place too", "primordia:kit_ape".equals(dev.primordia.core.part.HomeBodies.body(alien))
                && alien.parts().stream().filter(p -> dev.primordia.core.look.BodyKit.is(p.partId())).count() == 1 && alien.parts().size() == worn.parts().size());
        check("a classic body wears none", dev.primordia.core.part.HomeBodies.body(plain) == null);
        // As in the data files: a body part of no complexity or cost, never found.
        Map<String, PartDefinition> defs = new java.util.HashMap<>();
        for (String id : plain.parts().stream().map(PartPlacement::partId).distinct().toList()) defs.put(id, PARTS.get(id).orElseThrow());
        for (String id : dev.primordia.core.part.HomeBodies.ALL) defs.put(id, new PartDefinition(id, PartSlot.BODY, 0, 0, new Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.3));
        var lookup = PartLookup.of(defs);
        var have = new PlayerContext(Set.copyOf(plain.parts().stream().map(PartPlacement::partId).toList()), 0);
        for (String id : dev.primordia.core.part.HomeBodies.ALL) {
            Genome g = dev.primordia.core.part.HomeBodies.wear(plain, id, lookup);
            check(id + " is free to wear: saving needs no unlock", GenomeValidator.validate(null, g, lookup, have).stream()
                    .noneMatch(v -> v.code().equals("locked_part") || v.code().equals("unknown_part")));
        }
    }

    static void bodyShapesAndHideIdeas() {
        var SE = dev.primordia.core.genome.SpineEdits.class;
        Genome plain = gravelback();
        double top = plain.maxRadius();
        for (var shape : dev.primordia.core.genome.SpineEdits.Shape.values()) {
            Genome g = dev.primordia.core.genome.SpineEdits.shape(plain, shape);
            check("the " + shape + " outline keeps the body's girth", Math.abs(g.maxRadius() - top) < 1e-9);
            check("the " + shape + " outline is found again and a second press changes nothing",
                    dev.primordia.core.genome.SpineEdits.shapeOf(g) == shape && dev.primordia.core.genome.SpineEdits.shape(g, shape) == g);
            check("the " + shape + " outline keeps the vertebrae and bends", g.segments().size() == plain.segments().size()
                    && g.segments().get(1).t() == plain.segments().get(1).t() && g.segments().get(1).pitchDeg() == plain.segments().get(1).pitchDeg());
            check("the " + shape + " outline is a valid spine", codes(g, 9999, ALL_UNLOCKED).stream().noneMatch(c -> c.equals("bad_spine")));
        }
        Genome chest = dev.primordia.core.genome.SpineEdits.shape(plain, dev.primordia.core.genome.SpineEdits.Shape.CHEST);
        var cs = chest.segments();
        check("a heavy chest runs thick to thin toward the tail", cs.get(0).radius() < cs.get(cs.size() - 1).radius()
                && cs.get(0).radius() < top * 0.5 && SE != null);
        var shapes = dev.primordia.core.genome.SpineEdits.Shape.values();
        check("the shape button steps through every outline and round again",
                dev.primordia.core.genome.SpineEdits.nextShape(chest) == shapes[(dev.primordia.core.genome.SpineEdits.Shape.CHEST.ordinal() + 1) % shapes.length]);
        Genome lumpy = plain.withSegments(List.of(new SpineSegment(0, 0.2, 0), new SpineSegment(0.2, 0.6, 40), new SpineSegment(1, 0.3, 10)));
        check("a body of the player's own shape names no outline, and the button starts at the first",
                dev.primordia.core.genome.SpineEdits.shapeOf(lumpy) == null && dev.primordia.core.genome.SpineEdits.nextShape(lumpy) == shapes[0]);

        var HI = dev.primordia.core.genome.HideIdeas.class;
        for (var idea : dev.primordia.core.genome.HideIdeas.IDEAS) {
            var pt = idea.paint();
            check("the " + idea.key() + " scheme has a belly paler than its body and a pattern the painter knows",
                    dev.primordia.core.genome.HideIdeas.brightness(pt.accent()) > dev.primordia.core.genome.HideIdeas.brightness(pt.base())
                            && dev.primordia.core.genome.PaintColours.PATTERNS.contains(pt.pattern()));
        }
        var random = new java.util.Random(7);
        boolean pale = true, strong = true, patterned = true;
        for (int i = 0; i < 500; i++) {
            var pt = dev.primordia.core.genome.HideIdeas.surprise(random);
            double body = dev.primordia.core.genome.HideIdeas.brightness(pt.base());
            pale &= dev.primordia.core.genome.HideIdeas.brightness(pt.accent()) > body + 0.1;
            strong &= dev.primordia.core.genome.HideIdeas.brightness(pt.detail()) < body * 0.6
                    || colourDistance(pt.detail(), pt.base()) > 120;
            patterned &= !pt.pattern().equals("solid") && dev.primordia.core.genome.PaintColours.PATTERNS.contains(pt.pattern());
        }
        check("Surprise me always gives a pale belly", pale && HI != null);
        check("and a pattern colour that stands out from the body", strong);
        check("and a pattern, never plain", patterned);
        check("Surprise me gives the same scheme for the same roll", dev.primordia.core.genome.HideIdeas.surprise(new java.util.Random(3))
                .equals(dev.primordia.core.genome.HideIdeas.surprise(new java.util.Random(3))));
    }

    private static double colourDistance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    static void vertebraDepth() {
        Genome plain = gravelback();
        check("a vertebra's depth starts at 1 and stays in its limits", plain.segments().get(1).depth() == 1
                && new SpineSegment(0, 0.3, 0, 9).depth() == SpineSegment.MAX_DEPTH && new SpineSegment(0, 0.3, 0, Double.NaN).depth() == 1);
        Genome flatTail = GenomeEdits.deepenVertebra(plain, 0, 0.6);
        check("depth runs evenly between vertebrae", Math.abs(GenomeEdits.depthAt(flatTail.segments(), 0.25) - 0.8) < 1e-9
                && GenomeEdits.depthAt(flatTail.segments(), 0.9) == 1);
        // Every edit that rebuilds vertebrae keeps their depth.
        Genome edited = GenomeEdits.sizeVertebra(GenomeEdits.bendVertebra(GenomeEdits.scaleRadiusAt(GenomeEdits.reshape(flatTail, 2, 0.5), 0.5, 1.1), 0, 20), 0, 0.3);
        check("resizing, bending and reshaping keep a vertebra's depth", edited.segments().get(0).depth() == 0.6);
        Genome added = GenomeEdits.addVertebra(flatTail, 0.25);
        check("a new vertebra takes the depth the body has there", added.segments().size() == 4 && Math.abs(added.segments().get(1).depth() - 0.8) < 1e-9);
        check("the spine tools keep depth too", dev.primordia.core.genome.SpineEdits.straighten(flatTail).segments().get(0).depth() == 0.6
                && dev.primordia.core.genome.SpineEdits.taper(flatTail, true, 0.8).segments().get(0).depth() == 0.6
                && Math.abs(dev.primordia.core.genome.SpineEdits.smooth(added).segments().get(0).depth() - 0.65) < 1e-9);
        // The body kit follows it: a flat tail end is wider than it is tall against the plain one, and the chest is untouched.
        var rigA = new CreatureRig(plain, PARTS);
        var lookA = dev.primordia.core.look.CreatureLook.build(plain, PARTS, rigA, id -> java.util.Optional.empty());
        Genome flatHips = GenomeEdits.deepenVertebra(GenomeEdits.addVertebra(plain, 0.3), 1, 0.6);
        var lookB = dev.primordia.core.look.CreatureLook.build(flatHips, PARTS, new CreatureRig(flatHips, PARTS), id -> java.util.Optional.empty());
        var hipsA = lookA.pieces().stream().filter(p -> p.kind() == dev.primordia.core.look.CreatureLook.Kind.HIPS).findFirst().orElseThrow();
        var hipsB = lookB.pieces().stream().filter(p -> p.kind() == dev.primordia.core.look.CreatureLook.Kind.HIPS).findFirst().orElseThrow();
        check("flat hips are wider and lower (" + hipsA.w() + "x" + hipsA.h() + " to " + hipsB.w() + "x" + hipsB.h() + ")", hipsB.w() > hipsA.w() && hipsB.h() < hipsA.h());
        // Share codes carry it, and a code without it still reads.
        Genome mine = genome(List.of());
        Genome back = dev.primordia.core.genome.ShareCode.apply(dev.primordia.core.genome.ShareCode.encode(flatTail), mine).orElseThrow();
        check("a share code carries vertebra depth", back.segments().equals(flatTail.segments()));
        check("a body without depth makes the same code as before", dev.primordia.core.genome.ShareCode.apply(
                dev.primordia.core.genome.ShareCode.encode(plain), mine).orElseThrow().segments().equals(plain.segments()));
    }

    static void editorNamesAreCleaned() {
        check("plain name kept", dev.primordia.core.genome.GenomeEdits.cleanName("Gravelback", "Old").equals("Gravelback"));
        check("name trimmed", dev.primordia.core.genome.GenomeEdits.cleanName("  Gravelback  ", "Old").equals("Gravelback"));
        check("colour codes dropped", dev.primordia.core.genome.GenomeEdits.cleanName("\u00a7cRed\u00a7r", "Old").equals("cRedr"));
        check("control characters dropped", dev.primordia.core.genome.GenomeEdits.cleanName("A\nB\u0000C", "Old").equals("ABC"));
        check("long name cut to the editor's limit",
                dev.primordia.core.genome.GenomeEdits.cleanName("x".repeat(200), "Old").length() == dev.primordia.core.genome.GenomeEdits.MAX_NAME);
        check("blank keeps the old name", dev.primordia.core.genome.GenomeEdits.cleanName("   ", "Old").equals("Old"));
        check("null keeps the old name", dev.primordia.core.genome.GenomeEdits.cleanName(null, "Old").equals("Old"));
    }

    static Set<String> codes(Genome g, int dna, Set<String> unlocked) {
        Set<String> out = new java.util.HashSet<>();
        for (Violation v : GenomeValidator.validate(null, g, PARTS, new PlayerContext(unlocked, dna))) out.add(v.code());
        return out;
    }

    // ---- gait --------------------------------------------------------------------------------------------

    static GaitPlan planFor(Genome g) {
        return GaitPlanner.plan(GaitPlanner.extractLegs(g, PARTS));
    }

    /** A biped can bend its spine all the way upright, and its hips stay on its legs while it does. */
    static void uprightBipeds() {
        List<PartPlacement> legs = List.of(place("primordia:leg_fast", 0.4, 90, 1, true));
        Genome flat = new Genome(1, UUID.randomUUID(), "Flat", UUID.randomUUID(),
                List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(1, 0.3, 0)), 1.4, legs, Paint.DEFAULT, 1, 0);
        // Tail level behind the hips, torso straight up from them.
        Genome upright = new Genome(1, UUID.randomUUID(), "Upright", UUID.randomUUID(),
                List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(0.35, 0.3, 0), new SpineSegment(0.45, 0.3, 120),
                        new SpineSegment(1, 0.3, 120)), 1.1, legs, Paint.DEFAULT, 1, 0);
        var flatRig = new CreatureRig(flat, PARTS);
        var rig = new CreatureRig(upright, PARTS);
        Vec3 chest = rig.spinePoint(0.6), head = rig.spinePoint(1);
        double rise = head.y() - chest.y(), run = Math.abs(head.z() - chest.z());
        check("full bend stands the torso upright (rise " + rise + ", run " + run + ")", rise > 0.4 && run < 0.05 * rise);
        check("upright hips stay at standing height", Math.abs(rig.spinePoint(0.4).y() - rig.bodyHeight()) < 0.02);
        check("straight spine keeps its old place", Math.abs(flatRig.spinePoint(0).z() + 0.7) < 1e-6
                && Math.abs(flatRig.spinePoint(0.4).y() - flatRig.bodyHeight()) < 1e-6);
        var pose = rig.pose(0.0, CreatureRig.FLAT);
        check("upright feet reach the ground", pose.legs().stream().allMatch(l -> l.foot().y() < 0.05));
        var fit = dev.primordia.core.anim.BodyFit.of(upright, PARTS);
        var flatFit = dev.primordia.core.anim.BodyFit.of(flat, PARTS);
        check("upright body stands taller than flat (" + fit.height() + " vs " + flatFit.height() + ")",
                fit.height() > flatFit.height() + 0.4);
        check("gentle bends stay gentle", Math.abs(CreatureRig.spineRise(flat)[1]) < 1e-9);
        List<Violation> uv = GenomeValidator.validate(null, upright, PARTS, new PlayerContext(ALL_UNLOCKED, 10_000));
        check("upright body passes the size check " + uv, uv.stream().noneMatch(v -> v.code().equals("too_big") || v.code().equals("bad_spine")));
    }

    static void gaitSelection() {
        check("no legs -> crawl", planFor(genome(List.of(place("primordia:mouth_crusher", 1, 0, 1, false)))).gait() == Gait.CRAWL);
        check("one leg -> hop", planFor(genome(List.of(place("primordia:leg_stout", 0.5, 180, 1, false)))).gait() == Gait.HOP);
        check("two legs -> biped", planFor(genome(List.of(place("primordia:leg_fast", 0.4, 90, 1, true)))).gait() == Gait.BIPED);
        check("four legs in two pairs -> trot", planFor(gravelback()).gait() == Gait.TROT);
        Genome six = genome(List.of(place("primordia:leg_stout", 0.1, 90, 1, true),
                place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:leg_stout", 0.9, 90, 1, true)));
        check("six legs -> wave", planFor(six).gait() == Gait.WAVE);
        check("mirrored placements make left and right legs", GaitPlanner.extractLegs(six, PARTS).size() == 6);
    }

    static void trotPairsAreDiagonal() {
        GaitPlan plan = planFor(gravelback());
        for (GaitPlanner.LegPhase a : plan.legs()) {
            for (GaitPlanner.LegPhase b : plan.legs()) {
                if (a == b || Math.abs(a.offset() - b.offset()) > 1e-9) continue;
                boolean diagonal = a.leg().side() != b.leg().side() && a.leg().seg() != b.leg().seg();
                check("legs in step together are diagonal", diagonal);
            }
        }
    }

    static void waveGaitSeparatesSides() {
        Genome six = genome(List.of(place("primordia:leg_stout", 0.1, 90, 1, true),
                place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:leg_stout", 0.9, 90, 1, true)));
        GaitPlan plan = planFor(six);
        for (GaitPlanner.LegPhase a : plan.legs()) {
            for (GaitPlanner.LegPhase b : plan.legs()) {
                if (a.leg().seg() == b.leg().seg() && a.leg().side() != b.leg().side()) {
                    near("left/right of a rank are half a cycle apart",
                            FootCycle.wrap(a.offset() - b.offset()), 0.5, 1e-9);
                }
            }
        }
        // At any moment, at least 3 of 6 feet are planted (static stability).
        boolean stable = true;
        for (int i = 0; i < 100; i++) {
            double t = i / 100.0;
            long planted = plan.legs().stream().filter(l -> FootCycle.isPlanted(t + l.offset(), plan.duty())).count();
            stable &= planted >= 3;
        }
        check("wave gait keeps 3+ feet down", stable);
    }

    static void footCycleIsContinuousAndDoesNotSlide() {
        double duty = 0.6, L = 0.5, lift = 0.15;
        // Continuity across the stance/swing boundary and the wrap-around.
        near("touchdown == end of swing", FootCycle.footOffset(0, duty, L, lift).z(), FootCycle.footOffset(0.999999, duty, L, lift).z(), 1e-4);
        near("lift-off == start of swing", FootCycle.footOffset(duty - 1e-9, duty, L, lift).z(), FootCycle.footOffset(duty, duty, L, lift).z(), 1e-4);
        // Planted foot stays on the ground and moves at a constant rate.
        double z1 = FootCycle.footOffset(0.1, duty, L, lift).z(), z2 = FootCycle.footOffset(0.2, duty, L, lift).z();
        double z3 = FootCycle.footOffset(0.3, duty, L, lift).z();
        near("stance is linear", z1 - z2, z2 - z3, 1e-9);
        near("stance foot on ground", FootCycle.footOffset(0.3, duty, L, lift).y(), 0);
        near("peak lift mid-swing", FootCycle.footOffset(duty + (1 - duty) / 2, duty, L, lift).y(), lift, 1e-9);
    }

    static void frequencyMatchesBodySpeed() {
        GaitPlan plan = planFor(gravelback());
        double v = 2.0; // blocks per second
        double f = plan.frequency(v);
        // During stance the foot covers stepLength in duty/f seconds -> foot speed must equal body speed.
        double footSpeed = plan.stepLength() / (plan.duty() / f);
        near("planted feet don't slide", footSpeed, v, 1e-9);
        check("standing still means no stepping", plan.frequency(0) == 0);
    }

    // ---- IK ----------------------------------------------------------------------------------------------

    static void ikKeepsBoneLengths() {
        Vec3 hip = new Vec3(0, 1, 0);
        double upper = 0.35, lower = 0.4;
        Vec3[] targets = { new Vec3(0, 0.4, 0.1), new Vec3(0.2, 0.5, -0.2), new Vec3(0, 0.95, 0), new Vec3(0, -3, 0) };
        for (Vec3 target : targets) {
            Vec3 knee = LegIK.solveKnee(hip, target, upper, lower, new Vec3(0, 0, 1));
            Vec3 foot = LegIK.reachedFoot(hip, target, upper, lower);
            near("thigh length kept", hip.distanceTo(knee), upper, 1e-5);
            near("shin length kept", knee.distanceTo(foot), lower, 1e-5);
        }
        Vec3 reachable = new Vec3(0, 0.45, 0.1);
        near("reachable target is reached", LegIK.reachedFoot(hip, reachable, upper, lower).distanceTo(reachable), 0, 1e-9);
    }

    static void ikBendsTowardPole() {
        Vec3 hip = new Vec3(0, 1, 0), target = new Vec3(0, 0.5, 0);
        Vec3 kneeFwd = LegIK.solveKnee(hip, target, 0.35, 0.35, new Vec3(0, 0, 1));
        Vec3 kneeBack = LegIK.solveKnee(hip, target, 0.35, 0.35, new Vec3(0, 0, -1));
        check("knee bends forward with forward pole", kneeFwd.z() > 0.1);
        check("knee bends backward with backward pole", kneeBack.z() < -0.1);
    }

    // ---- rig ---------------------------------------------------------------------------------------------

    static void rigPlantsFeetAndKeepsBones() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        boolean feetOk = true, bonesOk = true, kneesUp = true;
        for (int i = 0; i < 50; i++) {
            var pose = rig.pose(i / 50.0, CreatureRig.FLAT);
            check("pose has 4 legs", pose.legs().size() == 4);
            for (var leg : pose.legs()) {
                double bone = 0.55 * leg.leg().reach();
                if (leg.planted()) feetOk &= Math.abs(leg.foot().y()) < 1e-6;
                else feetOk &= leg.foot().y() >= -1e-6;
                bonesOk &= Math.abs(leg.hip().distanceTo(leg.knee()) - bone) < 1e-5;
                bonesOk &= Math.abs(leg.knee().distanceTo(leg.foot()) - bone) < 1e-5;
                kneesUp &= leg.knee().y() > leg.foot().y();
            }
        }
        check("planted feet on the ground, swinging feet above it", feetOk);
        check("rig keeps bone lengths through the cycle", bonesOk);
        check("knees sit above feet", kneesUp);
        var p = rig.pose(0, CreatureRig.FLAT);
        check("head is in front of tail", p.spine().get(8).z() > p.spine().get(0).z());
        near("spine roughly keeps its length", p.spine().get(8).distanceTo(p.spine().get(0)), 1.6, 0.05);
    }

    // ---- terrain and motion ------------------------------------------------------------------------------

    /** A half-slab step: ground is 0.25 higher in front of z = 0.3. */
    static final CreatureRig.GroundHeight STEP = (x, z) -> z > 0.3 ? 0.25 : 0.0;

    static void feetLandOnSteps() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        boolean onGround = true, bones = true, kneesUp = true;
        for (int i = 0; i < 60; i++) {
            var pose = rig.pose(i / 60.0, STEP);
            for (var leg : pose.legs()) {
                double g = STEP.at(leg.foot().x(), leg.foot().z());
                double bone = 0.55 * leg.leg().reach();
                if (leg.planted()) onGround &= Math.abs(leg.foot().y() - g) < 1e-6;
                bones &= Math.abs(leg.hip().distanceTo(leg.knee()) - bone) < 1e-5
                        && Math.abs(leg.knee().distanceTo(leg.foot()) - bone) < 1e-5;
                kneesUp &= leg.knee().y() > leg.foot().y() - 1e-9;
            }
        }
        check("planted feet stand on the step they're over", onGround);
        check("bone lengths hold on a step", bones);
        check("knees stay above feet on a step", kneesUp);
    }

    static void bodyTiltsUpSlopes() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        CreatureRig.GroundHeight slope = (x, z) -> 0.3 * z;
        var flat = rig.pose(0, CreatureRig.FLAT);
        var up = rig.pose(0, slope);
        double flatRise = flat.spine().get(8).y() - flat.spine().get(0).y();
        double upRise = up.spine().get(8).y() - up.spine().get(0).y();
        near("body tilts to match a 0.3 slope", upRise - flatRise, 0.3 * 1.6, 0.03);
        CreatureRig.GroundHeight cliff = (x, z) -> 5 * z;
        var steep = rig.pose(0, cliff);
        check("tilt is capped on cliffs", steep.spine().get(8).y() - steep.spine().get(0).y() - flatRise < 0.6 * 1.6 + 0.05);
    }

    static void bendCurvesIntoTurns() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        var straight = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
        var turning = rig.pose(new CreatureRig.Motion(0, 0, 0.5, 0), CreatureRig.FLAT);
        near("straight spine stays on the centre line", straight.spine().get(0).x(), 0);
        check("bend moves head and tail to the same side", turning.spine().get(0).x() > 0.1 && turning.spine().get(8).x() > 0.1);
        near("bend leaves the middle in place", turning.spine().get(4).x(), 0, 0.02);
    }

    static void springSettlesAndStaysBounded() {
        SpineSpring s = new SpineSpring();
        double target = SpineSpring.targetForTurnRate(2.0);
        double peak = 0;
        for (int i = 0; i < 40; i++) peak = Math.max(peak, s.update(target, 0.05));
        near("spring settles on its target within 2 s", s.bend(), target, 0.01);
        check("spring overshoot is small", peak < target * 1.1);
        for (int i = 0; i < 40; i++) s.update(0, 0.05);
        near("spring returns to straight", s.bend(), 0, 0.01);
        SpineSpring wild = new SpineSpring();
        for (int i = 0; i < 100; i++) wild.update(i % 2 == 0 ? 50 : -50, 5.0);
        check("spring stays bounded under lag spikes", Math.abs(wild.bend()) <= SpineSpring.MAX_BEND);
    }

    static void idleBreathesOnlyWhenStill() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        double a = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT).spine().get(4).y();
        double b = rig.pose(new CreatureRig.Motion(0, 1, 0, 0), CreatureRig.FLAT).spine().get(4).y();
        check("standing creature breathes", Math.abs(a - b) > 0.005);
        double c = rig.pose(new CreatureRig.Motion(0, 0, 0, 1), CreatureRig.FLAT).spine().get(4).y();
        double d = rig.pose(new CreatureRig.Motion(0, 1, 0, 1), CreatureRig.FLAT).spine().get(4).y();
        near("walking creature doesn't breathe-bob", c, d, 1e-9);
    }

    static void creatureTactics() {
        java.util.function.Predicate<dev.primordia.core.companion.CreatureTactics.Move> ready = m -> true;
        java.util.Set<String> spitter = java.util.Set.of(dev.primordia.core.companion.Abilities.SPIT_GLAND);
        check("spitter spits from range",
                dev.primordia.core.companion.CreatureTactics.choose(sit(spitter, false, 8, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.SPIT);
        check("spitter doesn't spit point blank",
                dev.primordia.core.companion.CreatureTactics.choose(sit(spitter, false, 2, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.NONE);
        check("no spit while recharging",
                dev.primordia.core.companion.CreatureTactics.choose(sit(spitter, false, 8, 1, 1, 0, false), m -> false) == dev.primordia.core.companion.CreatureTactics.Move.NONE);
        java.util.Set<String> roarer = java.util.Set.of(dev.primordia.core.companion.Abilities.INTIMIDATE);
        check("roars when outnumbered",
                dev.primordia.core.companion.CreatureTactics.choose(sit(roarer, true, 3, 1, 3, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.ROAR);
        check("no roar one on one at full health",
                dev.primordia.core.companion.CreatureTactics.choose(sit(roarer, true, 3, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.NONE);
        java.util.Set<String> runner = java.util.Set.of(dev.primordia.core.companion.Abilities.SPRINT);
        check("hurt wild sprinter bolts",
                dev.primordia.core.companion.CreatureTactics.choose(sit(runner, false, 2, 0.2, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.DASH_AWAY);
        check("pack sprinter dashes in",
                dev.primordia.core.companion.CreatureTactics.choose(sit(runner, true, 8, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.DASH_IN);
        java.util.Set<String> biter = java.util.Set.of(dev.primordia.core.companion.Abilities.BITE);
        check("biter lunges",
                dev.primordia.core.companion.CreatureTactics.choose(sit(biter, false, 4, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.LUNGE);
        java.util.Set<String> pouncer = java.util.Set.of(dev.primordia.core.companion.Abilities.BITE, dev.primordia.core.companion.Abilities.POUNCE);
        check("pouncers pounce instead of lunging",
                dev.primordia.core.companion.CreatureTactics.choose(sit(pouncer, false, 4, 1, 1, 0, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.NONE);
        java.util.Set<String> flyer = java.util.Set.of(dev.primordia.core.companion.Abilities.GLIDE);
        check("winged takes off over a ledge to a target below",
                dev.primordia.core.companion.CreatureTactics.choose(sit(flyer, false, 10, 1, 1, 4, true), ready) == dev.primordia.core.companion.CreatureTactics.Move.TAKE_OFF);
        check("no take-off on flat ground",
                dev.primordia.core.companion.CreatureTactics.choose(sit(flyer, false, 10, 1, 1, 4, false), ready) == dev.primordia.core.companion.CreatureTactics.Move.NONE);
        check("glides down to its owner", dev.primordia.core.companion.CreatureTactics.glideToOwner(flyer, true, 10, 6, true));
        check("walks to an owner on its level", !dev.primordia.core.companion.CreatureTactics.glideToOwner(flyer, true, 10, 0, true));
        java.util.Set<String> sneak = java.util.Set.of(dev.primordia.core.companion.Abilities.STEALTH);
        check("stalks from afar", dev.primordia.core.companion.CreatureTactics.stalks(sneak, true, 10, false, false, 0));
        check("revealed up close", !dev.primordia.core.companion.CreatureTactics.stalks(sneak, true, 3, false, false, 0));
        check("revealed when hurt", !dev.primordia.core.companion.CreatureTactics.stalks(sneak, true, 10, true, false, 0));
        check("stays seen once revealed, even backing off", !dev.primordia.core.companion.CreatureTactics.stalks(sneak, true, 10, false, true, 0));
        check("a stalk that can't close in ends",
                !dev.primordia.core.companion.CreatureTactics.stalks(sneak, true, 10, false, false, dev.primordia.core.companion.CreatureTactics.STALK_MAX_TICKS));
        check("wild spit has a tell", dev.primordia.core.companion.CreatureTactics.needsTell(dev.primordia.core.companion.CreatureTactics.Move.SPIT, false));
        check("and so has the pack's: every shot is told", dev.primordia.core.companion.CreatureTactics.needsTell(dev.primordia.core.companion.CreatureTactics.Move.SPIT, true));
        check("spit recharge matches the player's", dev.primordia.core.companion.CreatureTactics.cooldown(dev.primordia.core.companion.CreatureTactics.Move.SPIT) == 80);
    }

    static dev.primordia.core.companion.CreatureTactics.Situation sit(java.util.Set<String> a, boolean tame, double d, double health, int enemies,
                                                                      double drop, boolean dropAhead) {
        return new dev.primordia.core.companion.CreatureTactics.Situation(a, tame, d, true, true, health, enemies, drop, dropAhead);
    }

    static void lifeLayer() {
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        CreatureRig.Motion still = new CreatureRig.Motion(0, 0.3, 0, 0);
        CreatureRig.Pose base = rig.pose(still, CreatureRig.FLAT);
        dev.primordia.core.anim.Life n = dev.primordia.core.anim.Life.NONE;
        CreatureRig.Pose resting = rig.pose(still.withLife(new dev.primordia.core.anim.Life(0, 0, 0, 0, 1, 0, 1, 0, true)), CreatureRig.FLAT);
        check("resting lies lower than standing", resting.bodyHeight() < base.bodyHeight() - 0.3 * rig.bodyHeight());
        CreatureRig.Pose hopping = rig.pose(new CreatureRig.Motion(0, 0.28, 0, 0).withLife(new dev.primordia.core.anim.Life(0, 0, 0, 1, 0, 0, 1, 0, true)), CreatureRig.FLAT);
        double feetUp = hopping.legs().stream().mapToDouble(l -> l.foot().y()).min().orElse(0);
        check("a celebration hops the feet off the ground", feetUp > 0.02);
        CreatureRig.Pose flinch = rig.pose(still.withLife(new dev.primordia.core.anim.Life(1, 0, 0, 0, 0, 0, 1, 0, true)), CreatureRig.FLAT);
        check("a flinch pulls the body back", flinch.spine().get(4).z() < base.spine().get(4).z() - 0.01);
        check("no life is the old pose", rig.pose(still.withLife(n), CreatureRig.FLAT).spine().get(8).equals(base.spine().get(8)));

        // Personality: idle acts, sleep curl, dreams and the wake-up stretch.
        {
            check("a temperament is fixed by the seed", dev.primordia.core.anim.Personality.of(42) == dev.primordia.core.anim.Personality.of(42));
            java.util.Set<dev.primordia.core.anim.Personality> seen = new java.util.HashSet<>();
            for (long k = 1; k < 64; k++) seen.add(dev.primordia.core.anim.Personality.of(k * 7919));
            check("creatures get different temperaments", seen.size() == dev.primordia.core.anim.Personality.values().length);
            java.util.Set<dev.primordia.core.anim.Personality.Act> acts = new java.util.HashSet<>();
            for (int k = 0; k < 200; k++) acts.add(dev.primordia.core.anim.Personality.PLAYFUL.pick(9, k));
            check("a playful creature plays several acts", acts.size() >= 5 && !acts.contains(dev.primordia.core.anim.Personality.Act.NONE));

            long seed = 0x1234_5678_9ABCL;
            var idler = new dev.primordia.core.anim.RigAnimator().seed(seed);
            var standing = dev.primordia.core.anim.RigAnimator.Move.walking(0, 0, 0, true, 0);
            var npcCue = new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true);
            boolean played = false;
            for (int i = 0; i < 20 * 30 && !played; i++) {
                idler.tick(rig.plan(), 1.6, standing, npcCue);
                played = idler.motion(1f).life().act() != dev.primordia.core.anim.Personality.Act.NONE;
            }
            check("a creature standing about plays an idle act", played);
            for (int i = 0; i < 10; i++) idler.tick(rig.plan(), 1.6, dev.primordia.core.anim.RigAnimator.Move.walking(0, 0.2, 0, true, 0), npcCue);
            check("and stops it when it walks off", idler.motion(1f).life().actBlend() < 0.05);
            var player = new dev.primordia.core.anim.RigAnimator().seed(seed);
            boolean playerActs = false;
            var playerCue = new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, false);
            for (int i = 0; i < 20 * 30; i++) {
                player.tick(rig.plan(), 1.6, standing, playerCue);
                playerActs |= player.motion(1f).life().act() != dev.primordia.core.anim.Personality.Act.NONE;
            }
            check("a player's own body never plays idle acts", !playerActs);

            var sleeper = new dev.primordia.core.anim.RigAnimator().seed(seed);
            var restCue = new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.REST, false, false, 1, false, false, true);
            for (int i = 0; i < 150; i++) sleeper.tick(rig.plan(), 1.6, standing, restCue);
            var asleep = sleeper.motion(1f);
            int side = asleep.life().sleepSide();
            var curled = rig.pose(asleep, CreatureRig.FLAT);
            check("asleep the body curls to its side", Math.signum(curled.spine().get(8).x()) == side && Math.signum(curled.spine().get(0).x()) == side);
            sleeper.tick(rig.plan(), 1.6, standing, npcCue);
            check("waking calmly starts with a stretch", sleeper.motion(1f).life().act() == dev.primordia.core.anim.Personality.Act.STRETCH);
            boolean yawned = false;
            for (int i = 0; i < 80; i++) {
                sleeper.tick(rig.plan(), 1.6, standing, npcCue);
                yawned |= sleeper.motion(1f).life().act() == dev.primordia.core.anim.Personality.Act.YAWN;
            }
            check("then a yawn", yawned);

            double dreamAt = -1;
            for (double t = 0; t < 60 && dreamAt < 0; t += 0.05) if (CreatureRig.dream(seed, t) > 0.9) dreamAt = t;
            check("a sleeper dreams now and then", dreamAt > 0);
            var sleepLife = new dev.primordia.core.anim.Life(0, 0, 0, 0, 1, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0,
                    dev.primordia.core.anim.Personality.Act.NONE, 0, 0, seed);
            double quiet = dreamAt + 30;
            while (CreatureRig.dream(seed, quiet) > 0) quiet += 0.5;
            double peak = dreamAt + 0.05, maxDz = 0;
            var dreamPose = rig.pose(new CreatureRig.Motion(0, peak, 0, 0).withLife(sleepLife), CreatureRig.FLAT);
            var calmPose = rig.pose(new CreatureRig.Motion(0, quiet, 0, 0).withLife(sleepLife), CreatureRig.FLAT);
            for (int k = 0; k < dreamPose.legs().size(); k++) maxDz = Math.max(maxDz, Math.abs(dreamPose.legs().get(k).foot().z() - calmPose.legs().get(k).foot().z()));
            check("dreaming paws paddle", maxDz > 0.01);

            var scratching = new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0,
                    dev.primordia.core.anim.Personality.Act.SCRATCH, 0.5, 1, seed);
            var sp = rig.pose(still.withLife(scratching), CreatureRig.FLAT);
            check("a scratch lifts one hind foot", sp.legs().stream().filter(l -> l.foot().y() > 0.05).count() == 1);
            var bow = rig.pose(still.withLife(new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0,
                    dev.primordia.core.anim.Personality.Act.STRETCH, 0.5, 1, seed)), CreatureRig.FLAT);
            check("a stretch bows the front down", bow.spine().get(8).y() < bow.spine().get(0).y());
            var sat = rig.pose(still.withLife(new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0,
                    dev.primordia.core.anim.Personality.Act.SIT, 0.5, 1, seed)), CreatureRig.FLAT);
            check("sitting drops the rear", sat.spine().get(0).y() < sat.spine().get(8).y() - 0.1);
        }

        // The animator: a still creature allowed to rest lies down after a while and gets up when hit.
        var plan = rig.plan();
        dev.primordia.core.anim.RigAnimator a = new dev.primordia.core.anim.RigAnimator();
        var standStill = dev.primordia.core.anim.RigAnimator.Move.walking(0, 0, 0, true, 0);
        var night = new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, true, true);
        for (int i = 0; i < 200; i++) a.tick(plan, 1, standStill, night);
        check("not resting after ten seconds", a.life(1).rest() < 0.05);
        for (int i = 0; i < 250; i++) a.tick(plan, 1, standStill, night);
        check("resting after standing still at night", a.life(1).rest() > 0.9);
        var hit = new dev.primordia.core.anim.RigAnimator.Cues(10, dev.primordia.core.anim.Activity.NONE, false, false, 0.8, false, true, true);
        a.tick(plan, 1, standStill, hit);
        a.tick(plan, 1, standStill, hit);
        check("a hit gets it up and flinching", a.life(1).rest() < 0.6 && a.life(1).hurt() > 0.8);
        // Out of the water after a swim: a shake.
        dev.primordia.core.anim.RigAnimator w = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < 20; i++) w.tick(plan, 1, new dev.primordia.core.anim.RigAnimator.Move(0, 0, 0, false, 0, 1, true, false, false));
        w.tick(plan, 1, standStill);
        w.tick(plan, 1, standStill);
        check("shakes off water after a swim", w.life(1).shake() > 0.1);
    }

    // ---- deeper combat, step 1: tell, strike, recovery ----------------------------------------------------

    static void moveRules() {
        var M = dev.primordia.core.companion.MoveRules.class;
        var W = dev.primordia.core.companion.MoveRules.Weight.values();
        boolean rising = true;
        var T = dev.primordia.core.companion.MoveRules.Tempo.values();
        var light = dev.primordia.core.companion.MoveRules.Weight.LIGHT;
        var heavy = dev.primordia.core.companion.MoveRules.Weight.HEAVY;
        var signature = dev.primordia.core.companion.MoveRules.Weight.SIGNATURE;
        var tame = dev.primordia.core.companion.MoveRules.Tempo.TAME;
        var wild = dev.primordia.core.companion.MoveRules.Tempo.WILD;
        var boss = dev.primordia.core.companion.MoveRules.Tempo.BOSS;
        for (int i = 1; i < W.length; i++) {
            rising &= W[i].recovery > W[i - 1].recovery;
            for (var t : T) rising &= W[i].tell(t) > W[i - 1].tell(t);
        }
        check("a heavier move always has a longer tell and a longer opening", rising && M != null);
        check("wild tells are 0.5, 1 and 1.5 s", light.tell(wild) == 10 && heavy.tell(wild) == 20 && signature.tell(wild) == 30);
        check("boss tells are 0.7, 1.2 and 1.8 s", light.tell(boss) == 14 && heavy.tell(boss) == 24 && signature.tell(boss) == 36);
        check("pack creatures keep their tells", light.tell(tame) == 8 && heavy.tell(tame) == 16 && signature.tell(tame) == 24);
        check("the least warning a wild creature gives", light.tell(wild) == dev.primordia.core.companion.CombatRules.WINDUP_TICKS);
        check("recoveries are the same for all", light.recovery == 8 && heavy.recovery == 24 && signature.recovery == 40);
        check("only what fights as a boss winds up like one", dev.primordia.core.companion.MoveRules.Tempo.of(false, true) == boss
                && dev.primordia.core.companion.MoveRules.Tempo.of(false, false) == wild && dev.primordia.core.companion.MoveRules.Tempo.of(true, true) == tame);
        var snap = dev.primordia.core.companion.MoveRules.Kind.SNAP;
        var charge = dev.primordia.core.companion.MoveRules.Kind.CHARGE;
        var tell = dev.primordia.core.companion.MoveRules.Phase.TELL;
        check("relaxed fights: wild wind-ups are 25% longer, rounded up", dev.primordia.core.companion.MoveRules.duration(snap, tell, wild, true) == 13
                && dev.primordia.core.companion.MoveRules.duration(snap, tell, boss, true) == 18 && dev.primordia.core.companion.MoveRules.duration(charge, tell, boss, true) == 45);
        check("relaxed fights leave pack creatures and recoveries alone", dev.primordia.core.companion.MoveRules.duration(charge, tell, tame, true) == 24
                && dev.primordia.core.companion.MoveRules.duration(charge, dev.primordia.core.companion.MoveRules.Phase.RECOVERY, boss, true) == 40);
        boolean outlasts = true;
        for (var w : W) for (var t : T) outlasts &= w.tell(t) > dev.primordia.core.companion.MoveRules.aimLock(w, t);
        check("every tell outlasts the aim lock, so the target always sees it before it locks", outlasts);
        check("aim locks 4 ticks before a light strike", !dev.primordia.core.companion.MoveRules.aimLocked(light, boss, 5) && dev.primordia.core.companion.MoveRules.aimLocked(light, boss, 4)
                && dev.primordia.core.companion.MoveRules.aimLocked(light, wild, 1));
        check("and 6 before a heavier one", !dev.primordia.core.companion.MoveRules.aimLocked(heavy, wild, 7) && dev.primordia.core.companion.MoveRules.aimLocked(heavy, wild, 6)
                && dev.primordia.core.companion.MoveRules.aimLocked(signature, boss, 6) && !dev.primordia.core.companion.MoveRules.aimLocked(heavy, tame, 6));
        boolean red = true;
        for (var k : dev.primordia.core.companion.MoveRules.Kind.values())
            red &= dev.primordia.core.companion.MoveRules.shape(k).blockable() != (k == charge || k == dev.primordia.core.companion.MoveRules.Kind.STOMP || k == dev.primordia.core.companion.MoveRules.Kind.QUAKE
                    || k == dev.primordia.core.companion.MoveRules.Kind.FURY || k == dev.primordia.core.companion.MoveRules.Kind.PULL || k == dev.primordia.core.companion.MoveRules.Kind.FURROW
                    || k == dev.primordia.core.companion.MoveRules.Kind.DROP || k == dev.primordia.core.companion.MoveRules.Kind.SNARE || k == dev.primordia.core.companion.MoveRules.Kind.AVALANCHE || k == dev.primordia.core.companion.MoveRules.Kind.HUG || k == dev.primordia.core.companion.MoveRules.Kind.REAP || k == dev.primordia.core.companion.MoveRules.Kind.GRASP
                    || java.util.EnumSet.of(dev.primordia.core.companion.MoveRules.Kind.RIPTIDE, dev.primordia.core.companion.MoveRules.Kind.CROWN_DIVE, dev.primordia.core.companion.MoveRules.Kind.TIDE_RING, dev.primordia.core.companion.MoveRules.Kind.UPHEAVAL, dev.primordia.core.companion.MoveRules.Kind.STING, dev.primordia.core.companion.MoveRules.Kind.ROOT_ROWS, dev.primordia.core.companion.MoveRules.Kind.FLOP, dev.primordia.core.companion.MoveRules.Kind.HUSK, dev.primordia.core.companion.MoveRules.Kind.STILLNESS, dev.primordia.core.companion.MoveRules.Kind.PRIDE, dev.primordia.core.companion.MoveRules.Kind.BUBBLES, dev.primordia.core.companion.MoveRules.Kind.CROAK, dev.primordia.core.companion.MoveRules.Kind.LEAF_FALL, dev.primordia.core.companion.MoveRules.Kind.SAND_SWIM, dev.primordia.core.companion.MoveRules.Kind.LANTERN, dev.primordia.core.companion.MoveRules.Kind.DUST_STEP, dev.primordia.core.companion.MoveRules.Kind.TAIL_WAVE, dev.primordia.core.companion.MoveRules.Kind.DEATH_ROLL, dev.primordia.core.companion.MoveRules.Kind.EMBERS, dev.primordia.core.companion.MoveRules.Kind.SHELL_DROP, dev.primordia.core.companion.MoveRules.Kind.ERUPT, dev.primordia.core.companion.MoveRules.Kind.PLOUGH, dev.primordia.core.companion.MoveRules.Kind.BLAST, dev.primordia.core.companion.MoveRules.Kind.HEAVY_STOMP, dev.primordia.core.companion.MoveRules.Kind.HERD, dev.primordia.core.companion.MoveRules.Kind.SPORES, dev.primordia.core.companion.MoveRules.Kind.FORGE_LINE, dev.primordia.core.companion.MoveRules.Kind.ANCHOR, dev.primordia.core.companion.MoveRules.Kind.ROLL_UP, dev.primordia.core.companion.MoveRules.Kind.LANDSLIDE).contains(k)
                    || dev.primordia.core.companion.MoveRules.breaksGuard(k));
        check("only the charge, the stomp, the quake, the shield breakers, the roar between phases, the pull, the furrow, the drop, the snare, the avalanche, the hug, the reap, the grasp and what the later apexes sting, shake, burn, freeze or hold with glint red", red);
        check("only spent or stunned is open", dev.primordia.core.companion.MoveRules.open(dev.primordia.core.companion.MoveRules.Phase.RECOVERY)
                && dev.primordia.core.companion.MoveRules.open(dev.primordia.core.companion.MoveRules.Phase.STUNNED)
                && !dev.primordia.core.companion.MoveRules.open(dev.primordia.core.companion.MoveRules.Phase.TELL)
                && !dev.primordia.core.companion.MoveRules.open(dev.primordia.core.companion.MoveRules.Phase.NONE));
        check("the wall stun is the longest opening", dev.primordia.core.companion.MoveRules.WALL_STUN_TICKS
                > dev.primordia.core.companion.MoveRules.Weight.SIGNATURE.recovery);

        // Shapes. Yaw 0 faces +z.
        check("snap cone: straight ahead is hit", dev.primordia.core.companion.MoveRules.inCone(0, 0, 2, 60, 0.3, 0.5));
        check("snap cone: a step to the side misses", !dev.primordia.core.companion.MoveRules.inCone(0, 2, 1, 60, 0.3, 0.5));
        check("snap cone: behind misses", !dev.primordia.core.companion.MoveRules.inCone(0, 0, -2, 60, 0.3, 0.5));
        check("snap cone: a big target's edge still counts", dev.primordia.core.companion.MoveRules.inCone(0, 1.4, 2, 60, 0.8, 0.5));
        check("snap cone: standing inside the attacker is always hit", dev.primordia.core.companion.MoveRules.inCone(0, 0.3, -0.2, 60, 0.3, 0.5));
        check("snap cone follows facing", dev.primordia.core.companion.MoveRules.inCone(90, -2, 0, 60, 0.3, 0.5)
                && !dev.primordia.core.companion.MoveRules.inCone(90, 2, 0, 60, 0.3, 0.5));
        check("line: ahead within its width", dev.primordia.core.companion.MoveRules.onLine(0, 0.5, 6, 12, 1)
                && !dev.primordia.core.companion.MoveRules.onLine(0, 2, 6, 12, 1)
                && !dev.primordia.core.companion.MoveRules.onLine(0, 0, -1, 12, 1)
                && !dev.primordia.core.companion.MoveRules.onLine(0, 0, 13, 12, 1));
        check("yaw toward +z is 0, toward -x is 90", Math.abs(dev.primordia.core.companion.MoveRules.yawToward(0, 1)) < 1e-9
                && Math.abs(dev.primordia.core.companion.MoveRules.yawToward(-1, 0) - 90) < 1e-9);
        check("turning goes the short way round and is capped", Math.abs(dev.primordia.core.companion.MoveRules.turnToward(170, -170, 30) - 190) < 1e-9
                && Math.abs(dev.primordia.core.companion.MoveRules.turnToward(0, 90, 30) - 30) < 1e-9);

        // Zones.
        var Z = dev.primordia.core.companion.MoveRules.Zone.class;
        check("zones: front, side, rear", dev.primordia.core.companion.MoveRules.zone(0, 0, 2) == dev.primordia.core.companion.MoveRules.Zone.FRONT
                && dev.primordia.core.companion.MoveRules.zone(0, 2, 0) == dev.primordia.core.companion.MoveRules.Zone.SIDE
                && dev.primordia.core.companion.MoveRules.zone(0, 0, -2) == dev.primordia.core.companion.MoveRules.Zone.REAR && Z != null);
        check("the rear zone matches the tail club's 'behind'", dev.primordia.core.companion.MoveRules.zone(30, 1.5, -2)
                == dev.primordia.core.companion.MoveRules.Zone.REAR) ;

        // Skill-based bite.
        var front = dev.primordia.core.companion.MoveRules.Zone.FRONT;
        var rear = dev.primordia.core.companion.MoveRules.Zone.REAR;
        check("bite: nothing on a plain hit from the front", dev.primordia.core.companion.MoveRules.biteMultiplier(true, false, front) == 1);
        check("bite: 1.5x into an opening", dev.primordia.core.companion.MoveRules.biteMultiplier(true, true, front) == 1.5);
        check("bite: 1.5x from behind", dev.primordia.core.companion.MoveRules.biteMultiplier(true, false, rear) == 1.5);
        check("no bite parts, no bonus", dev.primordia.core.companion.MoveRules.biteMultiplier(false, true, rear) == 1);

        // Moves come from parts (through their abilities).
        var none = dev.primordia.core.companion.MoveRules.movesFor(java.util.Set.of());
        check("every body can snap", none.equals(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP)));
        var fangs = dev.primordia.core.companion.MoveRules.movesFor(java.util.Set.of(dev.primordia.core.companion.Abilities.BITE));
        check("bite parts lunge", fangs.contains(dev.primordia.core.companion.MoveRules.Kind.LUNGE));
        var jumper = dev.primordia.core.companion.MoveRules.movesFor(java.util.Set.of(dev.primordia.core.companion.Abilities.BITE,
                dev.primordia.core.companion.Abilities.POUNCE));
        check("jumper legs pounce instead of lunging", jumper.contains(dev.primordia.core.companion.MoveRules.Kind.POUNCE)
                && !jumper.contains(dev.primordia.core.companion.MoveRules.Kind.LUNGE));
        check("the charge is the heaviest move", dev.primordia.core.companion.MoveRules.Kind.CHARGE.weight
                == dev.primordia.core.companion.MoveRules.Weight.SIGNATURE);
        check("the charge runs about 11 blocks", Math.abs(dev.primordia.core.companion.MoveRules.CHARGE_RUN_SPEED
                * dev.primordia.core.progress.StageGoals.CHARGE_TICKS - 11) < 1.01);

        // Poses: the tell and the recovery move the body.
        CreatureRig rig = new CreatureRig(gravelback(), PARTS);
        CreatureRig.Motion still = new CreatureRig.Motion(0, 0.3, 0, 0);
        CreatureRig.Pose base = rig.pose(still, CreatureRig.FLAT);
        var crouch = new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 1, dev.primordia.core.companion.MoveRules.Pose.CROUCH, 0, 0);
        check("a pounce tell crouches", rig.pose(still.withLife(crouch), CreatureRig.FLAT).bodyHeight() < base.bodyHeight() - 0.1 * rig.bodyHeight());
        var rearBack = new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 1, dev.primordia.core.companion.MoveRules.Pose.REAR_BACK, 0, 0);
        CreatureRig.Pose reared = rig.pose(still.withLife(rearBack), CreatureRig.FLAT);
        check("a bite tell rears back", reared.spine().get(4).z() < base.spine().get(4).z() - 0.01
                && reared.spine().get(8).y() > base.spine().get(8).y());
        var spent = new dev.primordia.core.anim.Life(0, 0, 0, 0, 0, 0, 1, 0, true, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 1, 0);
        check("a spent body sags", rig.pose(still.withLife(spent), CreatureRig.FLAT).bodyHeight() < base.bodyHeight());
        var a = new dev.primordia.core.anim.RigAnimator();
        var plan = rig.plan();
        var stand = dev.primordia.core.anim.RigAnimator.Move.walking(0, 0, 0, true, 0);
        for (int i = 0; i < 8; i++) a.tick(plan, 1, stand, new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE,
                false, false, 1, false, false, true, new dev.primordia.core.anim.RigAnimator.Combat(dev.primordia.core.companion.MoveRules.Kind.SNAP,
                dev.primordia.core.companion.MoveRules.Phase.TELL, i / 8.0)));
        check("the animator builds the tell", a.life(1).windup() > 0.8 && a.life(1).pose() == dev.primordia.core.companion.MoveRules.Pose.REAR_BACK);
        for (int i = 0; i < 6; i++) a.tick(plan, 1, stand, new dev.primordia.core.anim.RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE,
                false, false, 1, false, false, true, new dev.primordia.core.anim.RigAnimator.Combat(dev.primordia.core.companion.MoveRules.Kind.SNAP,
                dev.primordia.core.companion.MoveRules.Phase.RECOVERY, i / 8.0)));
        check("then drops it and goes spent", a.life(1).windup() < 0.1 && a.life(1).spent() > 0.9);
    }

    // ---- deeper combat, step 2: part moves and sides ------------------------------------------------------

    // ---- Evade: sidestep, brace, parry, stamina ---------------------------------------------------------

    private static boolean meets(Kind k, boolean big, boolean parry, Build b, double stamina, Result want, double cost) {
        var got = EvadeRules.meet(k, big, parry, b, stamina, false);
        return got.result() == want && Math.abs(got.cost() - cost) < 1e-9;
    }

    static void evadeRules() {
        Build plain = Build.PLAIN;
        Build plates = new Build(Step.SIDESTEP, true, true, false, false, false, false, false);
        Build legs = new Build(Step.HEAVY, true, false, false, true, false, false, false);
        Build stout = new Build(Step.HEAVY, false, false, false, true, false, false, false);
        Build shell = new Build(Step.SIDESTEP, true, true, true, false, false, false, false);
        Build tank = new Build(Step.HEAVY, true, true, false, true, false, false, false);
        // The brace table.
        check("a brace stops a light hit for 10", meets(Kind.SNAP, false, false, plain, 100, Result.STOPPED, 10));
        check("a brace halves a heavy hit for 30", meets(Kind.CRUNCH, false, false, plain, 100, Result.HALVED, 30));
        check("plates stop both for half", meets(Kind.SNAP, false, false, plates, 100, Result.STOPPED, 5)
                && meets(Kind.CRUNCH, false, false, plates, 100, Result.STOPPED, 15));
        check("armoured legs stop both for 30% less", meets(Kind.SNAP, false, false, legs, 100, Result.STOPPED, 7)
                && meets(Kind.CRUNCH, false, false, legs, 100, Result.STOPPED, 21));
        check("stout legs are cheaper but no armour", meets(Kind.CRUNCH, false, false, stout, 100, Result.HALVED, 21));
        check("plates and legs add up", meets(Kind.CRUNCH, false, false, tank, 100, Result.STOPPED, 10.5));
        boolean red = true;
        for (Kind k : new Kind[]{Kind.CHARGE, Kind.STOMP}) for (boolean parry : new boolean[]{false, true})
            red &= meets(k, false, parry, tank, 100, Result.THROUGH, 0);
        check("red moves are never braced or parried", red);
        // Size.
        check("a giant's light hit counts as heavy", meets(Kind.SNAP, true, false, plain, 100, Result.HALVED, 30)
                && meets(Kind.SNAP, true, false, plates, 100, Result.STOPPED, 15));
        check("a giant's heavy hit can't be braced", meets(Kind.CRUNCH, true, false, tank, 100, Result.THROUGH, 0));
        check("more than twice as tall is a giant", !EvadeRules.tooBig(3.6, 1.8) && EvadeRules.tooBig(3.7, 1.8));
        // Out of stamina.
        check("a hit that costs more than is left breaks the brace", meets(Kind.CRUNCH, false, false, plates, 14, Result.BROKEN, 14)
                && new EvadeRules.Outcome(Result.BROKEN, 0).damage() == 0.5);
        check("exactly enough holds", meets(Kind.SNAP, false, false, plain, 10, Result.STOPPED, 10));
        var quill = EvadeRules.meet(Kind.QUILL_FAN, false, false, plain, 12, false, 3);
        check("three quills cost one heavy hit between them", quill.result() == Result.HALVED && Math.abs(quill.cost() - 10) < 1e-9
                && EvadeRules.meet(Kind.QUILL_FAN, false, true, plain, 12, false, 3).cost() == -5);
        // Parry.
        check("a parry takes any white hit and gives 15 back", meets(Kind.CRUNCH, true, true, plain, 0, Result.PARRIED, -15)
                && new EvadeRules.Outcome(Result.PARRIED, 0).damage() == 0);
        check("the window is 6 ticks", EvadeRules.parryWindow(0, 0) == 6);
        check("ping stretches it by up to 4", EvadeRules.parryWindow(100, 0) == 8 && EvadeRules.parryWindow(900, 0) == 10);
        check("timing help adds to it, within its limit", EvadeRules.parryWindow(0, 2) == 8 && EvadeRules.parryWindow(900, 99) == 14
                && EvadeRules.parryWindow(0, -5) == 6);
        // Sides.
        check("a brace covers the front half", plain.covers(90) && plain.covers(-90) && !plain.covers(91) && !plain.covers(180) && plain.covers(-359));
        check("a shell covers the back too", shell.covers(180) && !plates.covers(180));
        // Stamina.
        double small = dev.primordia.core.companion.CombatRules.MIN_SCALE, large = dev.primordia.core.companion.CombatRules.MAX_SCALE;
        check("stamina goes from 70 to 100 to 140", Math.abs(EvadeRules.maxStamina(small) - 70) < 1e-9 && EvadeRules.maxStamina(1) == 100
                && Math.abs(EvadeRules.maxStamina(large) - 140) < 1e-9 && EvadeRules.maxStamina(0.01) == EvadeRules.maxStamina(small));
        check("the larger the body the slower the refill", EvadeRules.refillPerTick(small) > EvadeRules.refillPerTick(1)
                && EvadeRules.refillPerTick(1) == 1 && EvadeRules.refillPerTick(large) < 1);
        var s = new EvadeRules.Stamina();
        s.spend(40, 100);
        for (long t = 101; t <= 120; t++) s.tick(t, 100, 1);
        check("no refill for a second after a spend", s.left() == 60);
        for (long t = 121; t <= 140; t++) s.tick(t, 100, 1);
        check("then 20 a second", s.left() == 80);
        s.spend(200, 200);
        check("at nothing left it is winded for 30 ticks", s.left() == 0 && s.winded(200) && s.winded(229) && !s.winded(230));
        s.give(500, 100);
        check("stamina never goes over its most", s.left() == 100);
        // Sidesteps.
        check("a sidestep costs 25, 15 for a small body", EvadeRules.stepCost(Step.SIDESTEP, 1, false) == 25 && EvadeRules.stepCost(Step.SIDESTEP, 0.5, false) == 15);
        check("a dash costs 35 at any size", EvadeRules.stepCost(Step.DASH, 0.5, false) == 35 && EvadeRules.stepCost(Step.DASH, 1, false) == 35);
        check("relaxed fights cost 30% less", Math.abs(EvadeRules.stepCost(Step.SIDESTEP, 1, true) - 17.5) < 1e-9
                && Math.abs(EvadeRules.braceCost(true, plain, true) - 21) < 1e-9);
        check("a dash goes further and lasts longer", Step.DASH.blocks == 6 && Step.DASH.untouchable == 10 && Step.SIDESTEP.blocks == 3
                && Step.SIDESTEP.untouchable == 6 && Step.HEAVY.blocks == 2);
        check("a hop clears stomps and sweeps, not bites", EvadeRules.hopClears(Kind.STOMP) && EvadeRules.hopClears(Kind.GORE_SWEEP)
                && EvadeRules.hopClears(Kind.TAIL_SLAM) && !EvadeRules.hopClears(Kind.SNAP) && !EvadeRules.hopClears(Kind.CHARGE));
    }

    // ---- the pack in a fight: answers to wind-ups, places around a boss ------------------------------------

    static void packAnswers() {
        Build plain = Build.PLAIN;
        Build fast = new Build(Step.DASH, false, false, false, false, false, false, false);
        Build stout = new Build(Step.HEAVY, false, false, false, true, false, false, false);
        Build shell = new Build(Step.SIDESTEP, true, true, true, false, false, false, false);
        check("a bystander walks out of a wide move", PackAnswers.answer(Kind.GORE_SWEEP, false, true, shell, false, false) == Answer.STEP_OUT);
        check("but not out of a bite meant for another", PackAnswers.answer(Kind.SNAP, false, true, plain, false, true) == Answer.NONE);
        check("and not when it isn't in it", PackAnswers.answer(Kind.STOMP, false, false, plain, false, true) == Answer.NONE);
        check("fast legs sidestep, red or white", PackAnswers.answer(Kind.STOMP, true, true, fast, false, true) == Answer.SIDESTEP
                && PackAnswers.answer(Kind.SNAP, true, true, fast, false, true) == Answer.SIDESTEP);
        check("shells and stout legs brace a white hit", PackAnswers.answer(Kind.CRUNCH, true, true, shell, false, true) == Answer.BRACE
                && PackAnswers.answer(Kind.CRUNCH, true, true, stout, false, true) == Answer.BRACE);
        check("and walk out of a red one", PackAnswers.answer(Kind.STOMP, true, true, shell, false, true) == Answer.STEP_OUT
                && PackAnswers.answer(Kind.CHARGE, true, true, stout, false, true) == Answer.STEP_OUT);
        check("its brace is the player's: size and armour count", PackAnswers.braced(Kind.CRUNCH, shell, false) == 0
                && PackAnswers.braced(Kind.CRUNCH, stout, false) == 0.5 && PackAnswers.braced(Kind.SNAP, stout, true) == 0.5
                && PackAnswers.braced(Kind.SNAP, shell, true) == 0 && PackAnswers.braced(Kind.CRUNCH, shell, true) == 1);
        check("and it walks out of what is too big to brace", PackAnswers.answer(Kind.CRUNCH, true, true, shell, true, true) == Answer.STEP_OUT);
        check("any other body backs away", PackAnswers.answer(Kind.CRUNCH, true, true, plain, false, true) == Answer.BACK_AWAY);
        check("not again too soon", PackAnswers.answer(Kind.CRUNCH, true, true, shell, false, false) == Answer.NONE);
        check("every 8 s, 6 from Trusted, 4 at Devoted", PackAnswers.every(dev.primordia.core.companion.Bond.Tier.WARY) == 160
                && PackAnswers.every(dev.primordia.core.companion.Bond.Tier.FAMILIAR) == 160 && PackAnswers.every(dev.primordia.core.companion.Bond.Tier.TRUSTED) == 120
                && PackAnswers.every(dev.primordia.core.companion.Bond.Tier.LOYAL) == 120 && PackAnswers.every(dev.primordia.core.companion.Bond.Tier.DEVOTED) == 80);
        boolean out = true, near = true;
        for (Kind k : Kind.values()) {
            if (!dev.primordia.core.companion.MoveRules.wide(k)) continue;
            for (int yaw = 0; yaw < 360; yaw += 30) for (int a = 0; a < 360; a += 20) for (double d = 0; d < 5; d += 0.7) {
                double x = Math.cos(Math.toRadians(a)) * d, z = Math.sin(Math.toRadians(a)) * d;
                if (!PackAnswers.inside(k, yaw, x, z, 0.8, 0.5)) continue;
                double[] to = PackAnswers.wayOut(k, yaw, x, z, 0.8, 0.5);
                out &= !PackAnswers.inside(k, yaw, to[0], to[1], 0.8, 0.5);
                near &= Math.hypot(to[0] - x, to[1] - z) <= 0.8 + 0.5 + dev.primordia.core.companion.MoveRules.shape(k).reach() + 3;
            }
        }
        check("the way out is always out", out);
        check("and never far", near);
        check("a hop stays over a stomp", PackAnswers.untouchable(Step.HOP, Kind.STOMP) > PackAnswers.untouchable(Step.HOP, Kind.SNAP));
    }

    static void packPlays() {
        var NONE = PackPlays.Command.NONE;
        // command, opening, between moves, stagger, tips, line, owner near
        var calm = new PackPlays.Fight(NONE, false, false, 0.3, 0, false, false);
        check("hold the line: Stand guard waits for someone who needs it", PackPlays.saves(SignatureMoves.Signature.STAND_GUARD, false, calm, 0)
                && !PackPlays.saves(SignatureMoves.Signature.STAND_GUARD, false, new PackPlays.Fight(NONE, false, false, 0, 0, true, false), 0));
        check("who needs it: Shooters, Healers, whoever falls back, and an owner below half", PackPlays.needsGuard(Place.RANGE, false)
                && PackPlays.needsGuard(Place.FAR, false) && PackPlays.needsGuard(Place.FRONT, true) && !PackPlays.needsGuard(Place.FRONT, false)
                && !PackPlays.needsGuard(Place.FLANK, false) && PackPlays.ownerNeedsGuard(0.49) && !PackPlays.ownerNeedsGuard(0.5));
        for (var tip : List.of(SignatureMoves.Signature.ROAR, SignatureMoves.Signature.CHARGE))
            check("tip the stagger: " + tip + " as today below 60%, then saved until together they fill it",
                    !PackPlays.saves(tip, false, new PackPlays.Fight(NONE, false, false, 0.59, 0.15, false, false), 0)
                            && PackPlays.saves(tip, false, new PackPlays.Fight(NONE, false, false, 0.6, 0.25, false, false), 0)
                            && !PackPlays.saves(tip, false, new PackPlays.Fight(NONE, false, false, 0.6, 0.4, false, false), 0));
        check("a Roar and a Charge tip it from 60%", PackPlays.TIP_FROM + PackPlays.tips(SignatureMoves.Signature.ROAR) + PackPlays.tips(SignatureMoves.Signature.CHARGE) >= 1);
        check("punish together: Maul waits for a long opening", PackPlays.saves(SignatureMoves.Signature.MAUL, false, calm, 0)
                && !PackPlays.saves(SignatureMoves.Signature.MAUL, false, new PackPlays.Fight(NONE, true, false, 0, 0, false, false), 0));
        check("a stagger is one, and so is the rest after a parry or a red move, but not after a bite",
                PackPlays.opening(dev.primordia.core.companion.MoveRules.Phase.STUNNED, 10) && PackPlays.opening(dev.primordia.core.companion.MoveRules.Phase.RECOVERY, dev.primordia.core.companion.MoveRules.Weight.LIGHT.recovery + EvadeRules.PARRY_REST_TICKS)
                        && PackPlays.opening(dev.primordia.core.companion.MoveRules.Phase.RECOVERY, dev.primordia.core.companion.MoveRules.Weight.SIGNATURE.recovery) && !PackPlays.opening(dev.primordia.core.companion.MoveRules.Phase.RECOVERY, dev.primordia.core.companion.MoveRules.Weight.HEAVY.recovery)
                        && !PackPlays.opening(dev.primordia.core.companion.MoveRules.Phase.TELL, 60));
        check("pin and turn: only with the owner near and the boss between moves", PackPlays.saves(SignatureMoves.Signature.PIN, false, calm, 0)
                && PackPlays.saves(SignatureMoves.Signature.PIN, false, new PackPlays.Fight(NONE, false, true, 0, 0, false, false), 0)
                && PackPlays.saves(SignatureMoves.Signature.PIN, false, new PackPlays.Fight(NONE, false, false, 0, 0, false, true), 0)
                && !PackPlays.saves(SignatureMoves.Signature.PIN, false, new PackPlays.Fight(NONE, false, true, 0, 0, false, true), 0));
        check("cover the fallen: a Runner keeps its Nip for it", PackPlays.saves(SignatureMoves.Signature.NIP, true, calm, 0)
                && !PackPlays.saves(SignatureMoves.Signature.NIP, false, calm, 0));
        boolean capped = true, spent = true;
        for (var s : SignatureMoves.Signature.values()) {
            capped &= !PackPlays.saves(s, true, new PackPlays.Fight(NONE, false, false, 0.7, 0, false, false), PackPlays.SAVE_TICKS);
            spent &= !PackPlays.saves(s, true, new PackPlays.Fight(PackPlays.Command.ALL_IN, false, false, 0.7, 0, false, false), 0);
        }
        check("nothing is saved past 20 s", PackPlays.SAVE_TICKS == 400 && capped);
        check("All in saves nothing", spent);
        check("a command survives the trip to the client", PackPlays.Command.of(PackPlays.Command.FALL_BACK.ordinal()) == PackPlays.Command.FALL_BACK
                && PackPlays.Command.of(99) == NONE);
        var fight = dev.primordia.core.companion.OrderWheel.now("tribe", false, true);
        check("wheel: a fight opens it without a whistle, for the fight commands only", fight.equals(List.of(
                dev.primordia.core.companion.OrderWheel.Entry.FOCUS, dev.primordia.core.companion.OrderWheel.Entry.ALL_IN, dev.primordia.core.companion.OrderWheel.Entry.FALL_BACK)));
        check("wheel: with one the other orders follow", dev.primordia.core.companion.OrderWheel.now("tribe", true, true).size() == 3 + dev.primordia.core.companion.OrderWheel.forStage("tribe").size()
                && dev.primordia.core.companion.OrderWheel.now("tribe", true, false).equals(dev.primordia.core.companion.OrderWheel.forStage("tribe"))
                && !dev.primordia.core.companion.OrderWheel.offered("tribe", dev.primordia.core.companion.OrderWheel.Entry.FOCUS));
    }

    static void packPlaces() {
        check("each fighting word has its place", PackPlaces.of(dev.primordia.core.companion.Might.Word.BRUISER, false) == Place.FRONT
                && PackPlaces.of(dev.primordia.core.companion.Might.Word.STRIKER, false) == Place.FLANK
                && PackPlaces.of(dev.primordia.core.companion.Might.Word.RUNNER, false) == Place.CIRCLE
                && PackPlaces.of(dev.primordia.core.companion.Might.Word.FLIER, false) == Place.BEHIND
                && PackPlaces.of(dev.primordia.core.companion.Might.Word.SHOOTER, false) == Place.RANGE);
        check("a Healer stays out whatever its body", PackPlaces.of(dev.primordia.core.companion.Might.Word.BRUISER, true) == Place.FAR);
        double[] f = PackPlaces.front(0, 8, 2);
        check("in front is on the owner's side", Math.abs(f[0]) < 1e-9 && Math.abs(f[1] - 2) < 1e-9);
        double[] b = PackPlaces.behind(0, 5);
        check("behind is behind", Math.abs(b[0]) < 1e-9 && Math.abs(b[1] + 5) < 1e-9);
        double[] c = PackPlaces.circle(0, 5, 5, true);
        check("a circle keeps its distance", Math.abs(Math.hypot(c[0], c[1]) - 5) < 1e-9 && Math.abs(PackPlaces.apart(0, 5, c[0], c[1]) - PackPlaces.CIRCLE_STEP) < 1e-6);
        double[] s = PackPlaces.shooter(0, -8, 0, 2, 8);
        check("a Shooter goes round behind the Bruiser, a little to one side", s != null
                && Math.abs(PackPlaces.apart(0, 2, s[0], s[1]) - PackPlaces.SHOOTER_OFF) < 1e-6 && PackPlaces.shooter(3, 8, 0, 2, 8) == null);
    }

    /** On foot the left bumper is Evade; at the helm it looks around; in a ship's crew seat it still steps the tool belt. */
    static void evadeOnAController() {
        try {
            String pad = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/controlify/controllers/default_bind/default.json"));
            String bridge = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/dev/primordia/neoforge/compat/controlify/PrimordiaControlify.java"));
            var bumper = java.util.regex.Pattern.compile("\"([a-z_:0-9]+)\": \\{ \"button\": \"controlify:button/left_shoulder\"").matcher(pad).results().map(m -> m.group(1)).toList();
            check("the left bumper is Evade, looking around and the belt", bumper.equals(List.of("primordia:evade", "primordia:look_around", "primordia:belt_back"))
                    && pad.contains("\"controlify:prev_slot\": { \"type\": \"empty\" }"));
            check("each only in its own place", bridge.contains("EvadeClient.EVADE, iconId(\"ability_dash\"), AFOOT)")
                    && java.util.regex.Pattern.compile("\"look_around\"[^;]*, HELM\\)").matcher(bridge).find()
                    && java.util.regex.Pattern.compile("\"belt_back\"\\)[^;]*allowedContexts\\(CREW\\)").matcher(bridge).find());
        } catch (java.io.IOException e) {
            check("controller defaults can be read: " + e, false);
        }
    }

    static void partMovesAndSides() {
        var K = dev.primordia.core.companion.MoveRules.Kind.class;
        // Part JSON names moves; every shipped move id round-trips.
        boolean ids = true;
        for (var k : dev.primordia.core.companion.MoveRules.Kind.values()) ids &= dev.primordia.core.companion.MoveRules.Kind.byId(k.id()).orElse(null) == k;
        check("every move has an id parts can name", ids && K != null);
        var tusks = dev.primordia.core.companion.MoveRules.movesFor(java.util.Set.of(), List.of("primordia:gore_sweep", "primordia:not_yet", "primordia:gore_sweep"));
        check("part moves join snap once each, unknown ids skipped", tusks.equals(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP, dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP)));
        // Every shipped part move reads from the part JSON on disk.
        java.util.Map<String, String> expect = java.util.Map.of("mouth_tusks", "primordia:gore_sweep", "mouth_crusher", "primordia:crunch",
                "detail_horns", "primordia:charge", "arm_claw", "primordia:double_swipe", "detail_tail_club", "primordia:tail_slam",
                "leg_stout", "primordia:stomp");
        boolean onDisk = true;
        for (var e : expect.entrySet()) {
            try {
                String json = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/primordia/parts/" + e.getKey() + ".json"));
                onDisk &= json.contains("\"" + e.getValue() + "\"");
            } catch (java.io.IOException ex) { onDisk = false; }
        }
        check("the shipped parts carry their moves in JSON", onDisk);

        // The fairness rules hold for every move.
        boolean fair = true;
        for (var k : dev.primordia.core.companion.MoveRules.Kind.values()) {
            var sh = dev.primordia.core.companion.MoveRules.shape(k);
            if (sh.damage() > 1.0) fair &= k.weight != dev.primordia.core.companion.MoveRules.Weight.LIGHT;
            if (sh.damage() >= 1.75) fair &= k.weight != dev.primordia.core.companion.MoveRules.Weight.LIGHT;
        }
        check("anything that hits harder than a plain bite has a heavy tell or longer", fair);

        // Shapes: you can step out of every one. Yaw 0 faces +z; attacker radius 0.6, target 0.3.
        check("gore sweep catches a wide front arc", dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, 0, 1.6, 1.0, 0, 0.6, 0.3, true));
        check("but not its rear or beyond its reach", !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, 0, 0, -2, 0, 0.6, 0.3, true)
                && !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, 0, 0, 4, 0, 0.6, 0.3, true));
        check("crunch is narrow: a side step clears it", dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.CRUNCH, 0, 0, 1.5, 0, 0.6, 0.3, true)
                && !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.CRUNCH, 0, 1.5, 0.8, 0, 0.6, 0.3, true));
        check("tail slam hits behind, not in front", dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM, 0, 0.5, -2, 0, 0.6, 0.3, true)
                && !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM, 0, 0, 2, 0, 0.6, 0.3, true));
        arenas();
        check("stomp: a jump clears the ring", dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.STOMP, 0, 2, 2, 0, 0.6, 0.3, true)
                && !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.STOMP, 0, 2, 2, 0.8, 0.6, 0.3, false));
        check("stomp: outside the ring is safe", !dev.primordia.core.companion.MoveRules.hits(dev.primordia.core.companion.MoveRules.Kind.STOMP, 0, 4, 3, 0, 0.6, 0.3, true));
        check("crunch, stomp and the charge get past a shield; the sweep doesn't",
                dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.CRUNCH).breaksShield() && dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.STOMP).breaksShield()
                        && dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.CHARGE).breaksShield() && !dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP).breaksShield());

        // Choosing.
        var body = List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP, dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, dev.primordia.core.companion.MoveRules.Kind.STOMP, dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM);
        check("in front it uses a part move", dev.primordia.core.companion.MoveRules.chooseMelee(body, dev.primordia.core.companion.MoveRules.Zone.FRONT, dev.primordia.core.companion.MoveRules.Kind.SNAP, k -> true) == dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP);
        check("never the same heavy move twice in a row", dev.primordia.core.companion.MoveRules.chooseMelee(body, dev.primordia.core.companion.MoveRules.Zone.FRONT, dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, k -> true) == dev.primordia.core.companion.MoveRules.Kind.STOMP);
        check("recharging moves wait, and it snaps", dev.primordia.core.companion.MoveRules.chooseMelee(body, dev.primordia.core.companion.MoveRules.Zone.FRONT, dev.primordia.core.companion.MoveRules.Kind.SNAP, k -> false) == dev.primordia.core.companion.MoveRules.Kind.SNAP);
        check("behind it, the tail slams", dev.primordia.core.companion.MoveRules.chooseMelee(body, dev.primordia.core.companion.MoveRules.Zone.REAR, dev.primordia.core.companion.MoveRules.Kind.SNAP, k -> true) == dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM);
        check("no tail, nothing new behind", dev.primordia.core.companion.MoveRules.chooseMelee(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP, dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP), dev.primordia.core.companion.MoveRules.Zone.REAR, dev.primordia.core.companion.MoveRules.Kind.SNAP, k -> true) == dev.primordia.core.companion.MoveRules.Kind.SNAP);

        // Sides.
        var plain = dev.primordia.core.companion.MoveRules.Sides.PLAIN;
        check("a plain body is soft at the rear", plain.hit(dev.primordia.core.companion.MoveRules.Zone.REAR, false, false) == dev.primordia.core.companion.MoveRules.HitKind.SOFT
                && plain.hit(dev.primordia.core.companion.MoveRules.Zone.FRONT, false, false) == dev.primordia.core.companion.MoveRules.HitKind.PLAIN && plain.hit(dev.primordia.core.companion.MoveRules.Zone.SIDE, false, false) == dev.primordia.core.companion.MoveRules.HitKind.PLAIN);
        var plated = dev.primordia.core.companion.MoveRules.Sides.of(java.util.Set.of(dev.primordia.core.companion.MoveRules.Guard.FRONT));
        check("plates guard the front", plated.hit(dev.primordia.core.companion.MoveRules.Zone.FRONT, false, false) == dev.primordia.core.companion.MoveRules.HitKind.GUARDED
                && plated.hit(dev.primordia.core.companion.MoveRules.Zone.REAR, false, false) == dev.primordia.core.companion.MoveRules.HitKind.SOFT);
        var shelled = dev.primordia.core.companion.MoveRules.Sides.of(java.util.Set.of(dev.primordia.core.companion.MoveRules.Guard.REAR));
        check("a shell guards the rear and moves the soft spot to the sides", shelled.hit(dev.primordia.core.companion.MoveRules.Zone.REAR, false, false) == dev.primordia.core.companion.MoveRules.HitKind.GUARDED
                && shelled.hit(dev.primordia.core.companion.MoveRules.Zone.SIDE, false, false) == dev.primordia.core.companion.MoveRules.HitKind.SOFT);
        var tank = dev.primordia.core.companion.MoveRules.Sides.of(java.util.Set.of(dev.primordia.core.companion.MoveRules.Guard.FRONT, dev.primordia.core.companion.MoveRules.Guard.REAR));
        check("even a fully armoured body is open when spent", tank.hit(dev.primordia.core.companion.MoveRules.Zone.FRONT, true, false) == dev.primordia.core.companion.MoveRules.HitKind.OPEN);
        check("after a tail slam the rear is soft, shell or not", shelled.hit(dev.primordia.core.companion.MoveRules.Zone.REAR, false, true) == dev.primordia.core.companion.MoveRules.HitKind.SOFT);
        check("guarded takes less, soft more, open most", dev.primordia.core.companion.MoveRules.HitKind.GUARDED.multiplier < 1 && dev.primordia.core.companion.MoveRules.HitKind.SOFT.multiplier > 1
                && dev.primordia.core.companion.MoveRules.HitKind.OPEN.multiplier > dev.primordia.core.companion.MoveRules.HitKind.SOFT.multiplier);
        check("bite bites on the soft side and openings only", dev.primordia.core.companion.MoveRules.biteMultiplier(true, dev.primordia.core.companion.MoveRules.HitKind.SOFT) == 1.5
                && dev.primordia.core.companion.MoveRules.biteMultiplier(true, dev.primordia.core.companion.MoveRules.HitKind.OPEN) == 1.5 && dev.primordia.core.companion.MoveRules.biteMultiplier(true, dev.primordia.core.companion.MoveRules.HitKind.GUARDED) == 1
                && dev.primordia.core.companion.MoveRules.biteMultiplier(true, dev.primordia.core.companion.MoveRules.HitKind.PLAIN) == 1);

        // A body's fight profile comes from its parts.
        var lookup = (dev.primordia.core.part.PartLookup) id -> java.util.Optional.ofNullable(switch (id) {
            case "t:tusks" -> new dev.primordia.core.part.PartDefinition(id, dev.primordia.core.part.PartSlot.MOUTH, 1, 1, dev.primordia.core.part.Stats.ZERO,
                    java.util.Set.of(), 0.3, null, null, null, List.of("primordia:gore_sweep"), null);
            case "t:plates" -> new dev.primordia.core.part.PartDefinition(id, dev.primordia.core.part.PartSlot.BODY, 1, 1, dev.primordia.core.part.Stats.ZERO,
                    java.util.Set.of(), 0.3, null, null, null, List.of(), dev.primordia.core.companion.MoveRules.Guard.FRONT);
            default -> null;
        });
        var g = genome(List.of(place("t:tusks", 1.0, 0, 1.0, false), place("t:plates", 0.5, 0, 1.0, false)));
        var fb = dev.primordia.core.companion.MoveRules.Body.of(g, lookup);
        check("a body's moves and sides come from its parts", fb.has(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP) && fb.sides().front() && !fb.sides().rear());
    }

    // ---- allies in the fight: signature moves and attack slots ------------------------------------------

    static void signatureMoves() {
        java.util.function.BiFunction<List<dev.primordia.core.companion.MoveRules.Kind>, java.util.Set<String>, dev.primordia.core.companion.SignatureMoves.Signature> sig =
                (moves, abilities) -> dev.primordia.core.companion.SignatureMoves.of(new dev.primordia.core.companion.MoveRules.Body(moves,
                        dev.primordia.core.companion.MoveRules.Sides.PLAIN, abilities));
        check("pincers pin", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.PIN, dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP), java.util.Set.of())
                == dev.primordia.core.companion.SignatureMoves.Signature.PIN);
        check("tusks gore", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM), java.util.Set.of())
                == dev.primordia.core.companion.SignatureMoves.Signature.GORE_SWEEP);
        check("horns charge", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.CHARGE), java.util.Set.of()) == dev.primordia.core.companion.SignatureMoves.Signature.CHARGE);
        check("a tail weapon slams", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM), java.util.Set.of()) == dev.primordia.core.companion.SignatureMoves.Signature.TAIL_SLAM);
        var shellBody = new dev.primordia.core.companion.MoveRules.Body(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP),
                dev.primordia.core.companion.MoveRules.Sides.of(java.util.Set.of(dev.primordia.core.companion.MoveRules.Guard.REAR)), java.util.Set.of(dev.primordia.core.companion.Abilities.BITE));
        check("a shell stands guard, ahead of a bite", dev.primordia.core.companion.SignatureMoves.of(shellBody) == dev.primordia.core.companion.SignatureMoves.Signature.STAND_GUARD);
        check("a spit gland spits", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP), java.util.Set.of(dev.primordia.core.companion.Abilities.SPIT_GLAND, dev.primordia.core.companion.Abilities.BITE))
                == dev.primordia.core.companion.SignatureMoves.Signature.SPIT);
        check("intimidate roars", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP), java.util.Set.of(dev.primordia.core.companion.Abilities.INTIMIDATE))
                == dev.primordia.core.companion.SignatureMoves.Signature.ROAR);
        check("fangs maul", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP), java.util.Set.of(dev.primordia.core.companion.Abilities.BITE))
                == dev.primordia.core.companion.SignatureMoves.Signature.MAUL);
        check("claws maul", sig.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.DOUBLE_SWIPE), java.util.Set.of()) == dev.primordia.core.companion.SignatureMoves.Signature.MAUL);
        check("a plain body nips", dev.primordia.core.companion.SignatureMoves.of(dev.primordia.core.companion.MoveRules.Body.PLAIN) == dev.primordia.core.companion.SignatureMoves.Signature.NIP);
        check("every signature move has a light or heavier tell", java.util.Arrays.stream(dev.primordia.core.companion.SignatureMoves.Signature.values())
                .allMatch(s -> s.kind.weight.tell(dev.primordia.core.companion.MoveRules.Tempo.TAME) >= dev.primordia.core.companion.MoveRules.Weight.LIGHT.tell(dev.primordia.core.companion.MoveRules.Tempo.TAME)));
        check("a charge needs a run-up", !dev.primordia.core.companion.SignatureMoves.inRange(dev.primordia.core.companion.SignatureMoves.Signature.CHARGE, 2, 0.5, 0.5)
                && dev.primordia.core.companion.SignatureMoves.inRange(dev.primordia.core.companion.SignatureMoves.Signature.CHARGE, 6, 0.5, 0.5));
        check("a nip is made from bite range", dev.primordia.core.companion.SignatureMoves.inRange(dev.primordia.core.companion.SignatureMoves.Signature.NIP, 1.8, 0.5, 0.5)
                && !dev.primordia.core.companion.SignatureMoves.inRange(dev.primordia.core.companion.SignatureMoves.Signature.NIP, 5, 0.5, 0.5));
        check("big bodies reach from further off", dev.primordia.core.companion.SignatureMoves.inRange(dev.primordia.core.companion.SignatureMoves.Signature.MAUL, 3.5, 1.5, 0.5));
        check("signature moves recharge in 10 s", dev.primordia.core.companion.SignatureMoves.COOLDOWN_TICKS == 200);
        check("two attackers at a time", dev.primordia.core.companion.SignatureMoves.slotFree(0) && dev.primordia.core.companion.SignatureMoves.slotFree(1)
                && !dev.primordia.core.companion.SignatureMoves.slotFree(2) && !dev.primordia.core.companion.SignatureMoves.slotFree(5));
        check("ally-only moves never join a wild creature's melee choice", !dev.primordia.core.companion.MoveRules.MELEE_PART_MOVES.contains(dev.primordia.core.companion.MoveRules.Kind.PIN)
                && dev.primordia.core.companion.MoveRules.chooseMelee(List.of(dev.primordia.core.companion.MoveRules.Kind.PIN), dev.primordia.core.companion.MoveRules.Zone.FRONT,
                dev.primordia.core.companion.MoveRules.Kind.SNAP, k -> true) == dev.primordia.core.companion.MoveRules.Kind.SNAP);
    }

    // ---- bond and standing (combat-allies-reputation plan, release 2) ------------------------------------

    static void bondAndStanding() {
        var T = dev.primordia.core.companion.Bond.Tier.class;
        check("wary unlocks nothing", !dev.primordia.core.companion.BondPerks.followsUp(dev.primordia.core.companion.Bond.Tier.WARY));
        check("familiar follows up, not covers", dev.primordia.core.companion.BondPerks.followsUp(dev.primordia.core.companion.Bond.Tier.FAMILIAR)
                && !dev.primordia.core.companion.BondPerks.covers(dev.primordia.core.companion.Bond.Tier.FAMILIAR));
        check("trusted covers, doesn't stand over", dev.primordia.core.companion.BondPerks.covers(dev.primordia.core.companion.Bond.Tier.TRUSTED)
                && !dev.primordia.core.companion.BondPerks.standsOver(dev.primordia.core.companion.Bond.Tier.TRUSTED));
        check("loyal stands over and keeps the lower perks", dev.primordia.core.companion.BondPerks.standsOver(dev.primordia.core.companion.Bond.Tier.LOYAL)
                && dev.primordia.core.companion.BondPerks.covers(dev.primordia.core.companion.Bond.Tier.LOYAL) && dev.primordia.core.companion.BondPerks.followsUp(dev.primordia.core.companion.Bond.Tier.LOYAL));
        check("devoted recharges in 6 s, the rest in 10", dev.primordia.core.companion.BondPerks.signatureCooldown(dev.primordia.core.companion.Bond.Tier.DEVOTED) == 120
                && dev.primordia.core.companion.BondPerks.signatureCooldown(dev.primordia.core.companion.Bond.Tier.LOYAL) == 200);
        check("standing over is once a day", dev.primordia.core.companion.BondPerks.standOverReady(-1, 0) && !dev.primordia.core.companion.BondPerks.standOverReady(4, 4)
                && dev.primordia.core.companion.BondPerks.standOverReady(4, 5));
        check("every tier says what it unlocks", java.util.Arrays.stream(dev.primordia.core.companion.Bond.Tier.values())
                .allMatch(t -> !dev.primordia.core.companion.BondPerks.describe(t).isBlank()) && T != null);
        check("defending pays twice a day", dev.primordia.core.social.Reputation.defendPays(0) && dev.primordia.core.social.Reputation.defendPays(1)
                && !dev.primordia.core.social.Reputation.defendPays(2));
        check("hostile climbs 2 a clean day", dev.primordia.core.social.Reputation.forgiven(-60, 1) == -58 && dev.primordia.core.social.Reputation.forgiven(-60, 5) == -50);
        check("forgiveness stops at the edge of wary", dev.primordia.core.social.Reputation.forgiven(-12, 10) == -10
                && dev.primordia.core.social.Reputation.band(dev.primordia.core.social.Reputation.forgiven(-100, 1000)) == dev.primordia.core.social.Reputation.Band.WARY);
        check("good and mild standing never fade", dev.primordia.core.social.Reputation.forgiven(50, 10) == 50 && dev.primordia.core.social.Reputation.forgiven(-5, 10) == -5);
        check("no clean day, no forgiveness", dev.primordia.core.social.Reputation.forgiven(-60, 0) == -60);
        check("only allied species answer a call", dev.primordia.core.social.Reputation.answersCall(dev.primordia.core.social.Reputation.Band.ALLIED)
                && !dev.primordia.core.social.Reputation.answersCall(dev.primordia.core.social.Reputation.Band.FRIENDLY));
        for (var d : dev.primordia.core.social.Display.values())
            check(d + " answers its own mood", dev.primordia.core.anim.BodyTalk.mood(d).answer().orElse(null) == d);
        var singing = dev.primordia.core.anim.BodyTalk.SINGING;
        var glowing = dev.primordia.core.anim.BodyTalk.GLOWING;
        check("a singer is answered in its pause, never into its song", !singing.inTime(0) && !singing.inTime(27) && singing.inTime(28) && singing.inTime(49) && !singing.inTime(50));
        check("a glowing one as it brightens", !glowing.inTime(0) && glowing.inTime(15) && glowing.inTime(30) && !glowing.inTime(45)
                && dev.primordia.core.anim.BodyTalk.light(30) > 0.99 && dev.primordia.core.anim.BodyTalk.light(60) < 0.01);
        {
            // Rearing up to look: a dip first, then up past the top and back to it, and never still after.
            var up = dev.primordia.core.anim.BodyTalk.LOOKOUT;
            var lean = dev.primordia.core.anim.FightPose.Ch.LEAN;
            var feet = dev.primordia.core.anim.FightPose.Ch.FEET;
            double most = 0;
            for (int t = 0; t < 40; t++) most = Math.max(most, up.pose(t, 4).get(lean));
            check("it dips before it rears", up.pose(2, 4).get(lean) < 0 && up.pose(2, 4).get(dev.primordia.core.anim.FightPose.Ch.SINK) > 0.2);
            check("it comes up past the top and settles", most > up.pose(60, 4).get(lean) + 0.03 && Math.abs(up.pose(60, 4).get(lean) - 1.05) < 0.12);
            check("its front feet are off the ground", up.pose(30, 4).get(feet) == 1 && up.pose(30, 6).get(feet) == 1);
            check("two legs stretch up and lift no foot", up.pose(30, 2).get(feet) == 0 && up.pose(30, 2).get(lean) < 0.4 && up.pose(30, 2).get(dev.primordia.core.anim.FightPose.Ch.SINK) < 0);
            check("no legs lift no foot either", up.pose(30, 0).get(feet) == 0 && up.pose(30, 0).get(lean) > 1);
            check("its head is held level, for its owner to turn", up.pose(30, 4).get(dev.primordia.core.anim.FightPose.Ch.LEVEL) > 0.99 && up.pose(30, 2).get(dev.primordia.core.anim.FightPose.Ch.LEVEL) > 0.99 && up.pose(30, 0).get(dev.primordia.core.anim.FightPose.Ch.LEVEL) > 0.99 && up.pose(0, 4).get(dev.primordia.core.anim.FightPose.Ch.LEVEL) == 0);
            check("it never stands still", up.pose(100, 4).get(lean) != up.pose(130, 4).get(lean));
            Genome four = gravelback();
            var rig = new dev.primordia.core.anim.CreatureRig(four, PARTS);
            var fit = dev.primordia.core.anim.BodyFit.of(four, rig);
            double rise = dev.primordia.core.anim.Lookout.rise(four, PARTS, fit.scale(), fit.eyeHeight());
            check("its eyes are higher for it, and no higher than a meerkat's would be", rise > 0.25 && fit.eyeHeight() + rise <= dev.primordia.core.anim.Lookout.CEILING + 1e-9);
            check("a body that is tall already gains nothing", dev.primordia.core.anim.Lookout.rise(four, PARTS, fit.scale(), dev.primordia.core.anim.Lookout.CEILING + 1) == 0);
            // A legless body's hind end stays down as its front comes up.
            check("a snake's tail stays on the ground", dev.primordia.core.anim.CreatureRig.coil(0.2) == 0 && dev.primordia.core.anim.CreatureRig.coil(1) == 1);
        }
        check("each mood leaves time to answer well before the next", dev.primordia.core.social.SocialRules.WISH_TICKS >= 110);
        check("it comes closer with each step of trust, and never stands inside you", dev.primordia.core.social.SocialRules.stands(0) > dev.primordia.core.social.SocialRules.stands(0.5)
                && dev.primordia.core.social.SocialRules.stands(1) >= 1 && dev.primordia.core.social.SocialRules.stands(0) + 2 < dev.primordia.core.social.SocialRules.RANGE);
        check("each pack helper adds a quarter, two at most", dev.primordia.core.social.SocialRules.withPack(40, 0) == 40 && dev.primordia.core.social.SocialRules.withPack(40, 1) == 50
                && dev.primordia.core.social.SocialRules.withPack(40, 2) == 60 && dev.primordia.core.social.SocialRules.withPack(40, 5) == 60);
        check("no power, no help", dev.primordia.core.social.SocialRules.withPack(0, 2) == 0);
    }

    // ---- your heavy move and raid roles (combat-allies-reputation plan, release 3) -----------------------

    static void heavyAndRaids() {
        java.util.function.Function<List<dev.primordia.core.companion.MoveRules.Kind>, dev.primordia.core.companion.MoveRules.Body> body =
                m -> new dev.primordia.core.companion.MoveRules.Body(m, dev.primordia.core.companion.MoveRules.Sides.PLAIN);
        var K = dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP;
        check("tusks give the gore sweep", dev.primordia.core.companion.HeavyMoves.of(body.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP, K)), false) == K);
        check("a tail weapon slams when the target is behind", dev.primordia.core.companion.HeavyMoves.of(body.apply(List.of(K, dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM)), true)
                == dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM);
        check("otherwise the first heavy part on the body", dev.primordia.core.companion.HeavyMoves.of(body.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM, K)), false) == K);
        check("no tail, nothing behind changes", dev.primordia.core.companion.HeavyMoves.of(body.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.STOMP)), true)
                == dev.primordia.core.companion.MoveRules.Kind.STOMP);
        check("a plain body has no heavy move", !dev.primordia.core.companion.HeavyMoves.has(dev.primordia.core.companion.MoveRules.Body.PLAIN)
                && !dev.primordia.core.companion.HeavyMoves.has(body.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.SNAP, dev.primordia.core.companion.MoveRules.Kind.CRUNCH))));
        check("horns charge", dev.primordia.core.companion.HeavyMoves.of(body.apply(List.of(dev.primordia.core.companion.MoveRules.Kind.CHARGE)), false) == dev.primordia.core.companion.MoveRules.Kind.CHARGE);
        check("heavy winds up 12 ticks and recharges in 8 s", dev.primordia.core.companion.HeavyMoves.WINDUP_TICKS == 12 && dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS == 160);
        check("the first raider leads", dev.primordia.core.nest.RaidRoles.role(0, true) == dev.primordia.core.nest.RaidRoles.Role.LEADER);
        check("a raid has brutes, skirmishers and spitters", dev.primordia.core.nest.RaidRoles.role(1, true) == dev.primordia.core.nest.RaidRoles.Role.BRUTE
                && dev.primordia.core.nest.RaidRoles.role(2, true) == dev.primordia.core.nest.RaidRoles.Role.SKIRMISHER
                && dev.primordia.core.nest.RaidRoles.role(3, true) == dev.primordia.core.nest.RaidRoles.Role.SPITTER);
        check("a body that can't spit never spits", dev.primordia.core.nest.RaidRoles.role(3, false) == dev.primordia.core.nest.RaidRoles.Role.BRUTE);
        check("near the leader raiders take 20% less", dev.primordia.core.nest.RaidRoles.damageTaken(10, true) == 8 && dev.primordia.core.nest.RaidRoles.damageTaken(10, false) == 10);
        check("spitters hold at 8 to 12 blocks", dev.primordia.core.nest.RaidRoles.spitterStep(5) < 0 && dev.primordia.core.nest.RaidRoles.spitterStep(10) == 0
                && dev.primordia.core.nest.RaidRoles.spitterStep(15) > 0);
    }

    // ---- big creatures recover between fights ---------------------------------------------------------------

    static void recovery() {
        int quiet = dev.primordia.core.companion.RecoveryRules.FIGHT_OVER_TICKS;
        check("a big creature recovers when the last one fighting it dies", dev.primordia.core.companion.RecoveryRules.starts(0, true, 1));
        check("not while a teammate or pack creature fights on", !dev.primordia.core.companion.RecoveryRules.starts(1, true, 1));
        check("not in a lull", !dev.primordia.core.companion.RecoveryRules.starts(0, false, quiet - 1));
        check("but once the fight has been quiet for 15 seconds", dev.primordia.core.companion.RecoveryRules.starts(0, false, quiet) && quiet == 300);
        check("a whole recovery gives all its health back", Math.abs(dev.primordia.core.companion.RecoveryRules.heal(450, dev.primordia.core.companion.RecoveryRules.RECOVER_TICKS) - 450) < 1e-9);
        check("ordinary creatures don't", !dev.primordia.core.companion.RecoveryRules.recovers(dev.primordia.core.progress.StageGoals.Rank.NORMAL)
                && dev.primordia.core.companion.RecoveryRules.recovers(dev.primordia.core.progress.StageGoals.Rank.ALPHA));
    }

    // ---- deeper combat, step 3: stagger -------------------------------------------------------------------

    static void stagger() {
        check("only alphas, giants and the apex stagger", dev.primordia.core.companion.StaggerRules.staggers(dev.primordia.core.progress.StageGoals.Rank.ALPHA) && dev.primordia.core.companion.StaggerRules.staggers(dev.primordia.core.progress.StageGoals.Rank.GIANT)
                && dev.primordia.core.companion.StaggerRules.staggers(dev.primordia.core.progress.StageGoals.Rank.APEX) && !dev.primordia.core.companion.StaggerRules.staggers(dev.primordia.core.progress.StageGoals.Rank.NORMAL));
        check("weak spots and openings fill it twice as fast", dev.primordia.core.companion.StaggerRules.fill(10, dev.primordia.core.companion.MoveRules.HitKind.SOFT) == 20
                && dev.primordia.core.companion.StaggerRules.fill(10, dev.primordia.core.companion.MoveRules.HitKind.OPEN) == 20 && dev.primordia.core.companion.StaggerRules.fill(10, dev.primordia.core.companion.MoveRules.HitKind.PLAIN) == 10);
        double cap = dev.primordia.core.companion.StaggerRules.capacity(dev.primordia.core.progress.StageGoals.APEX_HEALTH, dev.primordia.core.progress.StageGoals.Rank.APEX);
        check("the apex's bar is three quarters of its health, an alpha's a quarter", cap == dev.primordia.core.progress.StageGoals.APEX_HEALTH * 0.75
                && dev.primordia.core.companion.StaggerRules.capacity(100, dev.primordia.core.progress.StageGoals.Rank.ALPHA) == 25);
        check("a few good rounds fill it: 10 to 12 open blows of a bone weapon on the apex (" + (int) Math.ceil(cap / dev.primordia.core.companion.StaggerRules.fill(FightModel.grown().hit() * 1.5, dev.primordia.core.companion.MoveRules.HitKind.OPEN)) + ")",
                Math.ceil(cap / dev.primordia.core.companion.StaggerRules.fill(FightModel.grown().hit() * 1.5, dev.primordia.core.companion.MoveRules.HitKind.OPEN)) <= 12);
        check("it holds for a while after a hit", dev.primordia.core.companion.StaggerRules.decay(50, cap, 20) == 50);
        check("then drains", dev.primordia.core.companion.StaggerRules.decay(50, cap, 200) < 50 && dev.primordia.core.companion.StaggerRules.decay(0.01, cap, 200) == 0);
        check("a roar is a real chunk but never a knockdown on its own", dev.primordia.core.companion.StaggerRules.ROAR_SHARE > 0.1 && dev.primordia.core.companion.StaggerRules.ROAR_SHARE * 3 < 1);
    }

    // ---- mesh --------------------------------------------------------------------------------------------

    static Genome decorated() {
        return genome(List.of(
                place("primordia:leg_stout", 0.2, 90, 1.0, true),
                place("primordia:leg_stout", 0.8, 90, 1.0, true),
                place("primordia:mouth_crusher", 1.0, 0, 1.0, false),
                place("primordia:spikes_back", 0.5, 0, 1.0, false),
                place("primordia:eyes_basic", 0.95, 40, 1.0, true),
                place("primordia:wing_membrane", 0.6, 70, 0.6, true),
                place("primordia:fin_tail", 0.0, 0, 1.0, false)));
    }

    static void meshIsWellFormed() {
        Genome g = decorated();
        CreatureRig rig = new CreatureRig(g, PARTS);
        var pose = rig.pose(new CreatureRig.Motion(0.3, 1, 0.4, 1), (x, z) -> 0.2 * z);
        var boxes = dev.primordia.core.anim.BodyMesher.build(g, PARTS, rig, pose);
        // body 8 + 4 legs x 4 + mouth 2 + spikes 3 + eyes 2x2 + wings 2x2 + fin 1
        check("expected box count (got " + boxes.size() + ")", boxes.size() == 8 + 16 + 2 + 3 + 4 + 4 + 1);
        boolean ok = true;
        for (var b : boxes) {
            ok &= b.hx() > 0 && b.hy() > 0 && b.hz() > 0;
            ok &= Math.abs(b.ax().length() - 1) < 1e-6 && Math.abs(b.ay().length() - 1) < 1e-6 && Math.abs(b.az().length() - 1) < 1e-6;
            ok &= Math.abs(b.ax().dot(b.ay())) < 1e-6 && Math.abs(b.ay().dot(b.az())) < 1e-6 && Math.abs(b.az().dot(b.ax())) < 1e-6;
            ok &= b.ax().cross(b.ay()).distanceTo(b.az()) < 1e-6; // right-handed
            ok &= Double.isFinite(b.center().x() + b.center().y() + b.center().z());
        }
        check("every box has positive size and an orthonormal right-handed frame", ok);
    }

    static void meshFollowsPoseAndSymmetry() {
        Genome g = decorated();
        CreatureRig rig = new CreatureRig(g, PARTS);
        var pose = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
        var boxes = dev.primordia.core.anim.BodyMesher.build(g, PARTS, rig, pose);
        var leg = pose.legs().get(0);
        Vec3 thighMid = leg.hip().add(leg.knee()).scale(0.5);
        check("a thigh box sits between hip and knee",
                boxes.stream().anyMatch(b -> b.center().distanceTo(thighMid) < 1e-6));
        Vec3 head = pose.spine().get(pose.spine().size() - 1);
        check("mouth boxes sit in front of the head",
                boxes.stream().filter(b -> b.paint() == dev.primordia.core.anim.OrientedBox.Paint.ACCENT)
                        .anyMatch(b -> b.center().z() > head.z()));
        // Mirrored eyes and wings: for every box with x > 0.05 there's a mirror box at -x.
        // (Legs are left out on purpose: gaits put left and right legs at different phases.)
        Genome noLegs = g.withParts(g.parts().stream().filter(p -> !p.partId().contains("leg")).toList());
        CreatureRig rig2 = new CreatureRig(noLegs, PARTS);
        var sym = dev.primordia.core.anim.BodyMesher.build(noLegs, PARTS, rig2, rig2.pose(0, CreatureRig.FLAT));
        boolean symmetric = true;
        for (var b : sym) {
            if (Math.abs(b.center().x()) < 0.05) continue;
            Vec3 m = new Vec3(-b.center().x(), b.center().y(), b.center().z());
            symmetric &= sym.stream().anyMatch(o -> o.center().distanceTo(m) < 0.02);
        }
        check("mirrored parts produce symmetric boxes", symmetric);
        Vec3 tail = pose.spine().get(0);
        check("tail fin extends behind the tail", boxes.stream().anyMatch(b -> b.center().z() < tail.z() - 0.1));
    }

    // ---- editor edits ------------------------------------------------------------------------------------

    static void editsWork() {
        Genome g = genome(List.of());
        PartDefinition leg = PARTS.get("primordia:leg_stout").orElseThrow();
        Genome one = dev.primordia.core.genome.GenomeEdits.addPart(g, leg);
        Genome two = dev.primordia.core.genome.GenomeEdits.addPart(one, leg);
        check("added legs are mirrored at the sides", two.parts().stream().allMatch(p -> p.mirror() && p.angleDeg() == 90));
        check("second leg pair goes to a different spot", Math.abs(two.parts().get(0).seg() - two.parts().get(1).seg()) > 0.2);
        check("default quadruped is valid", GenomeValidator.validate(null, two, PARTS,
                new PlayerContext(ALL_UNLOCKED, 1000)).isEmpty());
        check("default quadruped trots", planFor(two).gait() == Gait.TROT);

        PartPlacement p = two.parts().get(0);
        check("seg is clamped", dev.primordia.core.genome.GenomeEdits.withSeg(p, 4).seg() == 1);
        check("angle wraps", dev.primordia.core.genome.GenomeEdits.withAngle(p, -90).angleDeg() == 270);
        check("scale is clamped", dev.primordia.core.genome.GenomeEdits.withScale(p, 9).scale() == 1.5);
        PartPlacement centre = new PartPlacement("primordia:spikes_back", 0.5, 0, Vec3.ZERO, 1, false);
        check("mirroring a centre part moves it to the side", dev.primordia.core.genome.GenomeEdits.withMirror(centre, true).angleDeg() == 90);

        Genome removed = dev.primordia.core.genome.GenomeEdits.removePart(two, 0);
        check("remove drops one placement", removed.parts().size() == 1);
        Genome dup = dev.primordia.core.genome.GenomeEdits.duplicatePart(two, 0);
        PartPlacement copy = dup.parts().get(dup.parts().size() - 1);
        check("duplicate adds a copy last", dup.parts().size() == 3 && copy.partId().equals(p.partId()) && copy.scale() == p.scale()
                && copy.mirror() == p.mirror() && copy.shape().equals(p.shape()) && copy.angleDeg() == p.angleDeg());
        check("the copy sits a step along the spine", Math.abs(Math.abs(copy.seg() - p.seg()) - dev.primordia.core.genome.GenomeEdits.DUPLICATE_STEP) < 1e-9);
        PartPlacement atHead = dev.primordia.core.genome.GenomeEdits.withSeg(p, 1);
        Genome dupHead = dev.primordia.core.genome.GenomeEdits.duplicatePart(two.withParts(List.of(atHead)), 0);
        check("a copy of a head-end part steps back toward the tail", dupHead.parts().get(1).seg() < 1);
        check("duplicating nothing changes nothing", dev.primordia.core.genome.GenomeEdits.duplicatePart(two, 9) == two);

        Genome shaped = dev.primordia.core.genome.GenomeEdits.reshape(two, 2.0, 0.3);
        near("reshape sets length", shaped.spineLength(), 2.0);
        near("reshape sets thickest radius", shaped.maxRadius(), 0.3);
        near("reshape keeps taper", shaped.segments().get(0).radius() / shaped.segments().get(1).radius(),
                two.segments().get(0).radius() / two.segments().get(1).radius());
        near("reshape clamps length", dev.primordia.core.genome.GenomeEdits.reshape(two, 99, 0.3).spineLength(), 2.6);

        check("blank name keeps the old one", dev.primordia.core.genome.GenomeEdits.withName(two, "  ").name().equals(two.name()));
        check("long names are cut to 24", dev.primordia.core.genome.GenomeEdits.withName(two, "x".repeat(40)).name().length() == 24);
    }

    // ---- movement feel ----------------------------------------------------------------------------------

    static dev.primordia.core.anim.RigAnimator run(CreatureRig rig, double len, int ticks, dev.primordia.core.anim.RigAnimator.Move m) {
        var a = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < ticks; i++) a.tick(rig.plan(), len, m);
        return a;
    }

    static dev.primordia.core.anim.RigAnimator.Move move(double dx, double dy, boolean ground, double yaw, double scale,
                                                         boolean water, boolean sneak) {
        return new dev.primordia.core.anim.RigAnimator.Move(dx, 0, dy, ground, yaw, scale, water, sneak, false);
    }

    static void movementFeel() {
        var A = dev.primordia.core.anim.RigAnimator.class;
        Genome g = gravelback();
        CreatureRig rig = new CreatureRig(g, PARTS);
        var plan = rig.plan();

        // A body drawn twice as big steps at half the rate for the same world speed, so its feet stay put.
        var small = run(rig, 1.6, 30, move(0.1, 0, true, 0, 1, false, false));
        var big = run(rig, 1.6, 30, move(0.2, 0, true, 0, 2, false, false));
        near("scaled bodies step at rig speed", big.cyclePhase(1f), small.cyclePhase(1f), 1e-9);

        // Strides lengthen with speed, within the cap, and the cadence then keeps planted feet from sliding.
        near("slow walking uses the resting stride", dev.primordia.core.anim.RigAnimator.strideFor(plan, 0.3), 1.0);
        double sprintStride = dev.primordia.core.anim.RigAnimator.strideFor(plan, 6);
        check("sprinting lengthens the stride", sprintStride > 1.2 && sprintStride <= dev.primordia.core.anim.RigAnimator.MAX_STRIDE);
        var sprint = run(rig, 1.6, 60, move(0.3, 0, true, 0, 1, false, false));
        double freq = (sprint.cyclePhase(1f) - run(rig, 1.6, 59, move(0.3, 0, true, 0, 1, false, false)).cyclePhase(1f)) * 20;
        double footSpeed = sprint.motion(1f).stride() * plan.stepLength() * freq / sprint.motion(1f).flow().duty(plan);
        near("planted feet move with the ground at a sprint", footSpeed, 6.0, 0.05);
        check("short legs step quicker", dev.primordia.core.anim.RigAnimator.naturalCadence(0.2) > dev.primordia.core.anim.RigAnimator.naturalCadence(0.8));

        // Turning on the spot shuffles the feet; standing still doesn't.
        check("turning in place steps", run(rig, 1.6, 20, move(0, 0, true, 15, 1, false, false)).cyclePhase(1f) > 0.05);

        // Legless bodies slither: the cycle advances and the spine waves side to side, the head least.
        Genome snake = genome(List.of(place("primordia:mouth_crusher", 1.0, 0, 1, false)));
        CreatureRig snakeRig = new CreatureRig(snake, PARTS);
        var slither = run(snakeRig, 1.6, 30, move(0.1, 0, true, 0, 1, false, false));
        check("legless bodies cycle while moving", slither.cyclePhase(1f) > 0.3);
        var wavy = snakeRig.pose(slither.motion(1f), CreatureRig.FLAT);
        double tailX = Math.abs(wavy.spine().get(1).x()), headX = Math.abs(wavy.spine().get(8).x());
        double maxX = wavy.spine().stream().mapToDouble(v -> Math.abs(v.x())).max().orElse(0);
        check("slithering waves the body", maxX > 0.02);
        check("the head waves least", headX < 0.3 * maxX && tailX > headX);

        // Jumping and falling: legs tuck up after a moment, and the ground far below doesn't drag the body down.
        var air = run(rig, 1.6, 12, move(0.1, -0.3, false, 0, 1, false, false));
        check("off the ground the legs tuck", air.motion(1f).airborne() > 0.9);
        var stand = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
        var falling = rig.pose(air.motion(1f), (x, z) -> -3);
        near("the body ignores the ground far below", falling.spine().get(4).y(), stand.spine().get(4).y(), 0.05);
        for (var leg : falling.legs()) check("tucked feet hang under the hips", leg.foot().y() < leg.hip().y() && leg.foot().y() > -1);
        check("a step off a stair doesn't tuck", run(rig, 1.6, 2, move(0.1, -0.1, false, 0, 1, false, false)).motion(1f).airborne() < 0.01);

        // Landing squashes the body, harder falls more, and it springs back.
        var landed = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < 10; i++) landed.tick(plan, 1.6, move(0, -0.8, false, 0, 1, false, false));
        landed.tick(plan, 1.6, move(0, -0.2, true, 0, 1, false, false));
        double squash = landed.motion(1f).land();
        check("a hard landing squashes", squash > 0.5);
        check("a soft landing barely does", dev.primordia.core.anim.RigAnimator.landSquash(-0.3) < 0.1);
        var squashed = rig.pose(landed.motion(1f), CreatureRig.FLAT);
        check("squash lowers the body", squashed.spine().get(4).y() < stand.spine().get(4).y() - 0.05);
        for (int i = 0; i < 15; i++) landed.tick(plan, 1.6, move(0, 0, true, 0, 1, false, false));
        check("and it springs back", landed.motion(1f).land() < 0.01);

        // Flight: a winged body tucks its legs, rides its wingbeats, banks into turns, and flares on touchdown;
        // a wingless body in the air does none of it.
        {
            var flier = FlightPreview.flier();
            var frig = new CreatureRig(flier, LookPreview.PARTS);
            check("wings make a body winged", frig.winged() && !rig.winged());
            var fa = new dev.primordia.core.anim.RigAnimator();
            for (int i = 0; i < 12; i++) fa.tick(frig.plan(), flier.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0.2, 0.05, false, 0, 1, false, false, false));
            var fm = fa.motion(1f);
            check("in the air a winged body flies", frig.flight(fm) > 0.9);
            check("a wingless body never flies", rig.flight(air.motion(1f)) == 0 && rig.flightPitch(air.motion(1f)) == 0 && rig.flightRoll(air.motion(1f)) == 0);
            var flying = frig.pose(fm, CreatureRig.FLAT);
            for (var leg : flying.legs()) {
                double drop = leg.hip().y() - leg.foot().y();
                check("flying legs tuck up under the body", drop > 0 && drop < 0.6 * leg.leg().reach());
                if (leg.leg().seg() < 0.6) check("hind legs trail back", leg.foot().z() < leg.hip().z() - 0.3 * leg.leg().reach());
            }
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, pLo = Double.MAX_VALUE, pHi = -Double.MAX_VALUE;
            for (int k = 0; k < 8; k++) {
                var mk = new CreatureRig.Motion(fm.cyclePhase(), k / (8.0 * CreatureRig.FLAP_HZ), 0, fm.moving(), 1, 1, 0, 0, 0, 0);
                double y = frig.pose(mk, CreatureRig.FLAT).spine().get(4).y();
                lo = Math.min(lo, y); hi = Math.max(hi, y);
                pLo = Math.min(pLo, frig.flightPitch(mk)); pHi = Math.max(pHi, frig.flightPitch(mk));
            }
            check("the body bobs with each wingbeat", hi - lo > 0.06);
            check("and pitches with it", pHi - pLo > 0.1);
            var right = new CreatureRig.Motion(0, 0, 0.6, 1, 1, 1, 0, 0, 0, 0);
            check("it banks into a right turn", frig.flightRoll(right) > 0.3);
            check("and the other way into a left turn", frig.flightRoll(new CreatureRig.Motion(0, 0, -0.6, 1, 1, 1, 0, 0, 0, 0)) < -0.3);
            check("a glide holds the body steady", Math.abs(frig.flightPitch(new CreatureRig.Motion(0, 0.1, 0, 1, 1, 1, 0, 0, 0, 1))) < 0.05);
            for (int i = 0; i < 10; i++) fa.tick(frig.plan(), flier.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0, -0.4, false, 0, 1, false, false, false));
            check("coming down fast the feet reach for the ground", fa.motion(1f).descend() > 0.8);
            fa.tick(frig.plan(), flier.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0, -0.2, true, 0, 1, false, false, false));
            fa.tick(frig.plan(), flier.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false));
            check("touchdown flares the body nose up", frig.flightPitch(fa.motion(1f)) > 0.05);
            for (int i = 0; i < 12; i++) fa.tick(frig.plan(), flier.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false));
            check("then settles", Math.abs(frig.flightPitch(fa.motion(1f))) < 1e-6);
        }

        // Detail parts without clips: spines bristle at a threat, horns aim on a charge, barbels sway.
        {
            java.util.Map<String, Vec3> calm = new java.util.HashMap<>(), angry = new java.util.HashMap<>();
            var spikes = java.util.List.of("spike0_0", "spike0_1", "horn0", "barbel1_0", "barbel1_1");
            dev.primordia.core.look.DetailMotion.add(calm, detailBones(spikes), new dev.primordia.core.look.DetailMotion.Drive(1, 0, 0, 0, 0, 0, 0, 7));
            dev.primordia.core.look.DetailMotion.add(angry, detailBones(spikes), new dev.primordia.core.look.DetailMotion.Drive(1, 0, 1, 1, 0, 0, 0, 7));
            check("spines stand up at a threat", angry.get("spike0_0").x() < calm.get("spike0_0").x() - 10);
            check("horns aim forward on a charge", angry.get("horn0").x() < -10);
            java.util.Map<String, Vec3> later = new java.util.HashMap<>();
            dev.primordia.core.look.DetailMotion.add(later, detailBones(spikes), new dev.primordia.core.look.DetailMotion.Drive(1.5, 0, 0, 0, 0, 0, 0, 7));
            check("barbels sway on their own", Math.abs(later.get("barbel1_1").z() - calm.get("barbel1_1").z()) > 1);
            java.util.Map<String, Vec3> flown = new java.util.HashMap<>();
            dev.primordia.core.look.DetailMotion.add(flown, detailBones(spikes), new dev.primordia.core.look.DetailMotion.Drive(1, 0, 0, 0, 0, 1, 0, 7));
            check("in flight spines lie back", flown.get("spike0_0").x() > calm.get("spike0_0").x() + 8);
        }

        // Sneaking crouches.
        var sneak = run(rig, 1.6, 15, move(0, 0, true, 0, 1, false, true));
        check("sneaking lowers the body", rig.pose(sneak.motion(1f), CreatureRig.FLAT).spine().get(4).y() < stand.spine().get(4).y() - 0.05);

        // Swimming paddles even when still, and pitches the body along its path.
        var swimIdle = run(rig, 1.6, 20, move(0, 0, false, 0, 1, true, false));
        check("swimmers paddle in place", swimIdle.cyclePhase(1f) > 0.3 && swimIdle.motion(1f).swim() > 0.9);
        var dive = run(rig, 1.6, 30, move(0.1, -0.1, false, 0, 1, true, false));
        check("diving tips the nose down", dive.pitch(1f) < -0.3 && dive.pitch(1f) >= -dev.primordia.core.anim.RigAnimator.MAX_PITCH);
        check("walking doesn't pitch", run(rig, 1.6, 30, move(0.1, 0.1, true, 0, 1, false, false)).pitch(1f) == 0 && A != null);
    }

    // ---- teams (0.9.0) -------------------------------------------------------------------------------------

    static void meshLod() {
        check("lod: full up close", dev.primordia.core.anim.MeshLod.tier(10 * 10, 1) == dev.primordia.core.anim.MeshLod.Tier.FULL);
        check("lod: reduced at mid range", dev.primordia.core.anim.MeshLod.tier(30 * 30, 1) == dev.primordia.core.anim.MeshLod.Tier.REDUCED);
        check("lod: keyframes far away", dev.primordia.core.anim.MeshLod.tier(60 * 60, 1) == dev.primordia.core.anim.MeshLod.Tier.KEYFRAME);
        check("lod: big bodies keep detail further", dev.primordia.core.anim.MeshLod.tier(30 * 30, 2) == dev.primordia.core.anim.MeshLod.Tier.FULL);
        check("lod: small bodies never lose detail sooner", dev.primordia.core.anim.MeshLod.tier(10 * 10, 0.5) == dev.primordia.core.anim.MeshLod.Tier.FULL);

        var still = new CreatureRig.Motion(0.37, 5, 0, 0);
        check("lod: standing uses the idle keyframe", dev.primordia.core.anim.MeshLod.keyframe(still) == dev.primordia.core.anim.MeshLod.WALK_FRAMES);
        boolean phasesOk = true;
        for (int k = 0; k < dev.primordia.core.anim.MeshLod.WALK_FRAMES; k++) {
            double phase = 3 + (double) k / dev.primordia.core.anim.MeshLod.WALK_FRAMES + 0.02;
            phasesOk &= dev.primordia.core.anim.MeshLod.keyframe(new CreatureRig.Motion(phase, 0, 0, 1)) == k;
        }
        check("lod: walk phase picks the nearest keyframe", phasesOk);
        check("lod: phase just under 1 wraps to keyframe 0",
                dev.primordia.core.anim.MeshLod.keyframe(new CreatureRig.Motion(0.99, 0, 0, 1)) == 0);

        Genome g = decorated();
        CreatureRig rig = new CreatureRig(g, PARTS);
        int[] builds = {0};
        var keys = new dev.primordia.core.anim.MeshLod.Keyframes(m -> {
            builds[0]++;
            var p = rig.pose(m, CreatureRig.FLAT);
            return new dev.primordia.core.anim.MeshLod.Posed(p, dev.primordia.core.anim.BodyMesher.build(g, PARTS, rig, p, m, 0));
        });
        var a = keys.get(new CreatureRig.Motion(0.25, 0, 0, 1));
        var b = keys.get(new CreatureRig.Motion(1.25, 9, 0.3, 1));
        check("lod: a herd shares one keyframe mesh", a == b && builds[0] == 1);
        keys.get(still);
        check("lod: keyframes are built lazily", keys.built() == 2 && builds[0] == 2);
        check("lod: keyframe meshes are not empty", !a.boxes().isEmpty());

        var cache = new dev.primordia.core.anim.MeshLod.TickCache();
        check("lod: tick cache starts empty", cache.get(5) == null);
        cache.put(5, a);
        check("lod: tick cache reuses within a tick", cache.get(5) == a);
        check("lod: tick cache rebuilds on the next tick", cache.get(6) == null);
    }

    static void teams() {
        dev.primordia.core.team.TeamRoster r = new dev.primordia.core.team.TeamRoster();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID();
        check("charm on yourself does nothing", r.invite(a, a, 0, 8) == dev.primordia.core.team.TeamRoster.Result.SELF);
        check("first use invites", r.invite(a, b, 0, 8) == dev.primordia.core.team.TeamRoster.Result.INVITED);
        check("an invite alone is not a team", !r.allied(a, b) && r.teamOf(a).isEmpty());
        check("invite is waiting", r.hasInvite(a, b, 10));
        check("answering forms the team", r.invite(b, a, 20, 8) == dev.primordia.core.team.TeamRoster.Result.JOINED && r.allied(a, b));
        check("teammates both ways", r.allied(b, a) && r.membersWith(a).equals(List.of(a, b)));
        check("again says already teammates", r.invite(a, b, 30, 8) == dev.primordia.core.team.TeamRoster.Result.ALREADY_TEAMMATES);
        check("a stranger is not allied", !r.allied(a, c) && r.membersWith(c).equals(List.of(c)));
        // A late answer does nothing: the invite expired.
        check("c invited", r.invite(c, a, 100, 8) == dev.primordia.core.team.TeamRoster.Result.INVITED);
        long late = 100 + dev.primordia.core.team.TeamRoster.INVITE_TICKS;
        check("expired invite is gone", !r.hasInvite(c, a, late));
        check("late answer is a new invite", r.invite(a, c, late, 8) == dev.primordia.core.team.TeamRoster.Result.INVITED && !r.allied(a, c));
        check("answering a member's invite joins their team", r.invite(c, a, late + 5, 8) == dev.primordia.core.team.TeamRoster.Result.JOINED
                && r.allied(b, c) && r.membersWith(b).size() == 3);
        // The size cap.
        dev.primordia.core.team.TeamRoster small = new dev.primordia.core.team.TeamRoster();
        small.invite(a, b, 0, 2);
        small.invite(b, a, 0, 2);
        check("only the leader brings in a new player", r.invite(b, d, late + 6, 8) == dev.primordia.core.team.TeamRoster.Result.NOT_LEADER
                && !r.hasInvite(b, d, late + 7));
        check("a handshake with a member who doesn't lead is no way in", r.invite(d, c, late + 6, 8) == dev.primordia.core.team.TeamRoster.Result.ASK_LEADER
                && !r.hasInvite(d, c, late + 7) && r.invite(c, d, late + 8, 8) == dev.primordia.core.team.TeamRoster.Result.NOT_LEADER && !r.allied(c, d));
        check("a full team refuses invites", small.invite(a, c, 0, 2) == dev.primordia.core.team.TeamRoster.Result.TEAM_FULL);
        check("and refuses joiners", small.invite(c, a, 0, 2) == dev.primordia.core.team.TeamRoster.Result.TEAM_FULL && !small.allied(a, c));
        // Two teams can't merge.
        small.invite(c, d, 0, 8);
        small.invite(d, c, 0, 8);
        check("second team formed", small.allied(c, d));
        check("two teams can't merge", small.invite(a, c, 0, 8) == dev.primordia.core.team.TeamRoster.Result.BOTH_IN_TEAMS);
        // Leaving.
        check("leaving a pair dissolves it", small.leave(a).equals(Set.of(b)) && small.teamOf(b).isEmpty() && !small.allied(a, b));
        check("leaving with no team is harmless", small.leave(a).isEmpty());
        check("leaving three leaves two", r.leave(a).equals(Set.of(b, c)) && r.allied(b, c) && !r.allied(a, b));
        // Save and load.
        dev.primordia.core.team.TeamRoster copy = new dev.primordia.core.team.TeamRoster();
        r.teams().forEach(copy::restore);
        small.teams().forEach(copy::restore);
        check("restored teams keep members", copy.allied(b, c) && !copy.allied(a, b) && copy.teams().size() == 1);
        dev.primordia.core.team.TeamRoster bad = new dev.primordia.core.team.TeamRoster();
        bad.restore(UUID.randomUUID(), List.of(a));
        check("a saved team of one is dropped", bad.teams().isEmpty() && bad.teamOf(a).isEmpty());
        bad.restore(UUID.randomUUID(), List.of(a, b));
        bad.restore(UUID.randomUUID(), List.of(a, c, d));
        check("a player is never on two teams", bad.allied(a, b) && bad.allied(c, d) && !bad.allied(a, c));
        teamLeaders();
        check("hostility: co-op turns both switches off, rivals the packs on, war both",
                !dev.primordia.core.team.Hostility.CO_OP.creaturePvp && !dev.primordia.core.team.Hostility.CO_OP.townWar
                        && dev.primordia.core.team.Hostility.RIVALS.creaturePvp && !dev.primordia.core.team.Hostility.RIVALS.townWar
                        && dev.primordia.core.team.Hostility.WAR.creaturePvp && dev.primordia.core.team.Hostility.WAR.townWar);
        check("hostility: an old switch still turns its part on", dev.primordia.core.team.Hostility.CO_OP.townWar(true)
                && dev.primordia.core.team.Hostility.CO_OP.creaturePvp(true) && !dev.primordia.core.team.Hostility.CO_OP.townWar(false)
                && dev.primordia.core.team.Hostility.WAR.townWar(false));
        check("hostility: a line only when fighting was asked for and the server's PvP is off",
                dev.primordia.core.team.Hostility.mismatch(false, false, false) == null && dev.primordia.core.team.Hostility.mismatch(true, true, true) == null
                        && dev.primordia.core.team.Hostility.mismatch(true, false, false).contains("pvp is false")
                        && dev.primordia.core.team.Hostility.mismatch(true, true, false).contains("town wars"));
    }

    /** Team names, the leader, passing the lead and removing members. */
    static void teamLeaders() {
        dev.primordia.core.team.TeamRoster r = new dev.primordia.core.team.TeamRoster();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), x = UUID.randomUUID();
        r.invite(a, b, 0, 8);
        r.invite(b, a, 0, 8);
        r.invite(c, a, 0, 8);
        r.invite(a, c, 0, 8);
        check("leader: whoever offered first leads", r.isLeader(a) && !r.isLeader(b) && r.leaderOf(c).equals(java.util.Optional.of(a)));
        check("leader: a new team has no name", r.nameOf(a).isEmpty());
        check("leader: only the leader renames", !r.rename(b, "Nope") && r.rename(a, "  The  Mossbacks ") && r.nameOf(c).equals(java.util.Optional.of("The Mossbacks")));
        check("leader: names are cleaned and cut", dev.primordia.core.team.TeamRoster.cleanName("\u00a7cRed" + "x".repeat(40)).length() == dev.primordia.core.team.TeamRoster.MAX_NAME
                && !dev.primordia.core.team.TeamRoster.cleanName("\u00a7cRed").contains("\u00a7"));
        check("leader: a member can't remove", r.kick(b, c).isEmpty() && r.allied(b, c));
        check("leader: can't remove a stranger", r.kick(a, x).isEmpty());
        check("leader: can't pass the lead to a stranger", !r.promote(a, x) && r.isLeader(a));
        check("leader: passes the lead", r.promote(a, b) && r.isLeader(b) && !r.isLeader(a) && !r.promote(a, c));
        dev.primordia.core.team.TeamRoster copy = new dev.primordia.core.team.TeamRoster();
        r.teams().forEach((id, m) -> copy.restore(id, m, r.teamName(id).orElse(null), r.teamLeader(id).orElse(null)));
        check("leader: name and leader survive a save", copy.isLeader(b) && copy.nameOf(a).equals(java.util.Optional.of("The Mossbacks")));
        check("leader: removing a member", r.kick(b, c).equals(java.util.Optional.of(Set.of(a, b))) && !r.allied(b, c) && r.allied(a, b));
        r.invite(b, c, 0, 8);
        r.invite(c, b, 0, 8);
        r.leave(b);
        check("leader: when the leader leaves, the longest-standing member leads", r.isLeader(a) && r.allied(a, c) && r.nameOf(c).isPresent());
        r.leave(a);
        check("leader: a dissolved team forgets its name and leader", r.nameOf(c).isEmpty() && r.leaderOf(c).isEmpty() && !r.isLeader(a));
    }

    static void bodyFit() {
        var F = dev.primordia.core.anim.BodyFit.class;
        var fit = dev.primordia.core.anim.BodyFit.of(gravelback(), PARTS);
        check("height within limits", fit.height() >= 0.5 && fit.height() <= 2.5);
        check("width within limits", fit.width() >= 0.3 && fit.width() <= 0.6);
        check("eyes below the top", fit.eyeHeight() > 0 && fit.eyeHeight() <= fit.height());

        Genome tiny = dev.primordia.core.genome.GenomeEdits.reshape(genome(List.of(place("primordia:leg_stout", 0.5, 90, 0.5, true))), 0.4, 0.08);
        Genome huge = dev.primordia.core.genome.GenomeEdits.reshape(genome(List.of(place("primordia:leg_fast", 0.5, 90, 3, true))), 2.6, 0.6);
        var t = dev.primordia.core.anim.BodyFit.of(tiny, PARTS);
        var h = dev.primordia.core.anim.BodyFit.of(huge, PARTS);
        check("tiny bodies are at least half a block tall", t.height() >= 0.5 && t.height() < 0.7);
        near("huge bodies stop at 2.5 blocks", h.height(), 2.5);
        check("huge bodies still fit past an open door or a ladder", h.width() <= 0.6);
        near("a 2.5-block body has a human's hitbox height", 2.5 * dev.primordia.core.anim.BodyFit.hitboxShare(2.5 / 1.8), 1.8);
        check("a small body keeps its own height", dev.primordia.core.anim.BodyFit.hitboxShare(0.5) == 1);
        check("tiny bodies have a hittable box", t.width() >= 0.3);
        check("small bodies are never shrunk, huge ones are", t.scale() >= 1 && h.scale() < 1);

        Genome shortLegs = genome(List.of(place("primordia:leg_stout", 0.5, 90, 0.6, true)));
        Genome longLegs = genome(List.of(place("primordia:leg_stout", 0.5, 90, 2.0, true)));
        Genome legless = genome(List.of(place("primordia:mouth_crusher", 1.0, 0, 1, false)));
        var s = dev.primordia.core.anim.BodyFit.of(shortLegs, PARTS);
        var l = dev.primordia.core.anim.BodyFit.of(longLegs, PARTS);
        var n = dev.primordia.core.anim.BodyFit.of(legless, PARTS);
        check("long legs run faster", l.speedMultiplier() > s.speedMultiplier());
        check("long legs jump higher", l.jumpBonus() > s.jumpBonus());
        check("legless bodies are slowest", n.speedMultiplier() <= s.speedMultiplier() && n.jumpBonus() <= s.jumpBonus());
        for (var f : List.of(s, l, n, fit, t, h)) {
            check("speed effect stays small", f.speedMultiplier() >= 0.85 && f.speedMultiplier() <= 1.15);
            check("jump effect stays small", f.jumpBonus() >= -0.06 && f.jumpBonus() <= 0.08 && F != null);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------

    static java.util.List<dev.primordia.core.look.GeoModel.Bone> detailBones(java.util.List<String> names) {
        var out = new java.util.ArrayList<dev.primordia.core.look.GeoModel.Bone>();
        for (String n : names) out.add(new dev.primordia.core.look.GeoModel.Bone(n, null, Vec3.ZERO, Vec3.ZERO, java.util.List.of()));
        return out;
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }

    static void near(String name, double actual, double expected) { near(name, actual, expected, 1e-6); }

    static void near(String name, double actual, double expected, double tol) {
        check(name + " (got " + actual + ", want " + expected + ")", Math.abs(actual - expected) <= tol);
    }

    // ---- progression (M3) --------------------------------------------------------------------------------

    static PartDefinition mouth(String id, dev.primordia.core.progress.Diet diet) {
        return new PartDefinition(id, PartSlot.MOUTH, 4, 10, Stats.ZERO, Set.of(), 0.2, diet,
                dev.primordia.core.progress.UnlockRule.STARTER);
    }

    static void dietsComeFromMouths() {
        var D = dev.primordia.core.progress.Diet.class;
        var herb = dev.primordia.core.progress.Diet.HERBIVORE;
        var carn = dev.primordia.core.progress.Diet.CARNIVORE;
        PartLookup parts = PartLookup.of(Map.of(
                "t:grazer", mouth("t:grazer", herb),
                "t:fang", mouth("t:fang", carn),
                "t:leg", new PartDefinition("t:leg", PartSlot.LEG, 8, 20, Stats.ZERO, Set.of(), 0.6,
                        carn, dev.primordia.core.progress.UnlockRule.STARTER))); // a diet on a leg is ignored
        Genome none = genome(List.of(place("t:leg", 0.3, 90, 1, true)));
        Genome grazer = genome(List.of(place("t:leg", 0.3, 90, 1, true), place("t:grazer", 1, 0, 1, false)));
        Genome both = genome(List.of(place("t:grazer", 1, 0, 1, false), place("t:fang", 0.9, 0, 1, false)));
        check("no mouth means no diet", dev.primordia.core.progress.Diet.of(none, parts) == dev.primordia.core.progress.Diet.NONE);
        check("plant mouth makes a herbivore", dev.primordia.core.progress.Diet.of(grazer, parts) == herb);
        check("plant + meat mouths make an omnivore",
                dev.primordia.core.progress.Diet.of(both, parts) == dev.primordia.core.progress.Diet.OMNIVORE);
        check("herbivore refuses meat", !herb.accepts(true) && herb.accepts(false));
        check("carnivore refuses plants", carn.accepts(true) && !carn.accepts(false));
        check("diet ids parse back", dev.primordia.core.progress.Diet.parse("carnivore").orElse(null) == carn
                && dev.primordia.core.progress.Diet.parse("rocks").isEmpty() && D != null);
    }

    static void unlockHintsReadWell() {
        var fossil = new dev.primordia.core.progress.UnlockRule(dev.primordia.core.progress.UnlockRule.Type.FOSSIL, "minecraft:is_badlands", 0);
        var ocean = new dev.primordia.core.progress.UnlockRule(dev.primordia.core.progress.UnlockRule.Type.FOSSIL, "minecraft:is_ocean", 0);
        var loot = new dev.primordia.core.progress.UnlockRule(dev.primordia.core.progress.UnlockRule.Type.LOOT, "minecraft:chests/desert_pyramid", 2);
        check("fossil hint names the biome", fossil.hint().equals("Dig up fossils in badlands"));
        check("ocean hint is plural", ocean.hint().equals("Dig up fossils in oceans"));
        check("loot hint names the chest", loot.hint().equals("Find a sample in desert pyramid chests"));
        check("loot chance is clamped to 1", loot.chance() == 1.0);
    }

    static void dnaRewardsAreBalanced() {
        int zombie = dev.primordia.core.progress.DnaRewards.kill(20, true, true);
        int zombieBase = dev.primordia.core.progress.DnaRewards.killBase(20, true, true);
        int cowBase = dev.primordia.core.progress.DnaRewards.killBase(10, false, true);
        int wardenBase = dev.primordia.core.progress.DnaRewards.killBase(500, true, true);
        int zombieByPlayerBase = dev.primordia.core.progress.DnaRewards.killBase(20, true, false);
        // 0.18: kills are pocket change; the study ladder's firsts carry the stage.
        check("a zombie kill is pocket change (" + zombie + ")", zombie >= 1 && zombie <= 2);
        check("a creature's worth: hostiles above animals", zombieBase > cowBase);
        check("a creature's worth is capped at 40", wardenBase == 40);
        check("no kill pays more than the cap", dev.primordia.core.progress.DnaRewards.kill(500, true, true) <= dev.primordia.core.progress.DnaRewards.KILL_CAP);
        check("your own kill counts half of your creature's", zombieByPlayerBase < zombieBase && zombieByPlayerBase >= 1);
        check("a tiny mob still pays 1", dev.primordia.core.progress.DnaRewards.kill(1, false, false) == 1);
        check("a meal pays a fifth of its nutrition, rounded up", dev.primordia.core.progress.DnaRewards.food(8, 0) == 2
                && dev.primordia.core.progress.DnaRewards.food(3, 0) == 1);
        check("repeat meals pay less", dev.primordia.core.progress.DnaRewards.food(8, 1) == 1
                && dev.primordia.core.progress.DnaRewards.food(8, 7) == 0);
        check("the first few kills of a kind pay in full",
                dev.primordia.core.progress.DnaRewards.kill(20, true, true, 3) == zombie);
        check("farming one mob pays less and less",
                dev.primordia.core.progress.DnaRewards.kill(20, true, true, 7) < zombie
                        && dev.primordia.core.progress.DnaRewards.kill(20, true, true, 40) == 0);
        check("no upkeep for a starter body", dev.primordia.core.progress.DietRules.upkeepExhaustionPerSecond(24) == 0);
        check("upkeep grows with complexity", dev.primordia.core.progress.DietRules.upkeepExhaustionPerSecond(60)
                < dev.primordia.core.progress.DietRules.upkeepExhaustionPerSecond(100)
                && dev.primordia.core.progress.DietRules.upkeepExhaustionPerSecond(100) == dev.primordia.core.progress.DietRules.UPKEEP_AT_CAP);
        check("no nutrition, no DNA", dev.primordia.core.progress.DnaRewards.food(0, 0) == 0);
        int starter = 100, legCost = 20;
        check("a new biome buys most of a leg", dev.primordia.core.progress.DnaRewards.NEW_BIOME * 2 >= legCost
                && dev.primordia.core.progress.DnaRewards.NEW_BIOME < starter);
    }

    /** Balance targets from ROADMAP.md, checked against the DNA-per-hour model in {@link DnaPerHourSim}. */
    static void dnaPerHourMeetsTargets() {
        System.out.print(DnaPerHourSim.table());
        var now = DnaPerHourSim.run(DnaPerHourSim.NOW, 12);
        int first = now.get(0).total();
        check("first hour earns 400-700 DNA (" + first + ")", first >= 400 && first <= 700);
        check("later hours still earn 300+ DNA (" + now.get(7).total() + ")", now.get(7).total() >= 300);
        int fossilHours = DnaPerHourSim.hoursToUnlock(DnaPerHourSim.NOW, DnaPerHourSim.FOSSIL_PARTS, 30);
        // Home finds hold about 10 of the 82 parts and bring the whole set about an hour sooner (docs/home-finds.md).
        check("fossil parts take about 6-11 hours to collect (" + fossilHours + ")", fossilHours >= 6 && fossilHours <= 11);
        int farm = DnaPerHourSim.farmPerHour(DnaPerHourSim.NOW);
        check("a mob farm earns less than an hour of normal play (" + farm + ")", farm < first / 2);
        // The five parts that let a body live in another element are dear on purpose (docs/elements.md) and have prices of their own.
        var organs = java.util.Map.of("gill_slits.json", 120, "lung_sac.json", 120, "slime_skin.json", 60, "side_line.json", 60, "eyes_lidded.json", 60, "lure_light.json", 80, "axolotl_gills.json", 120);
        boolean dear = true;
        // Part prices track complexity: all parts about 2,000 DNA, a full 100-complexity body 500 to 700 (0.8.1).
        boolean fair = true;
        int total = 0;
        double ratioSum = 0;
        int found = 0;
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/primordia/parts"))) {
            for (var f : files.toList()) {
                String json = java.nio.file.Files.readString(f);
                if (planetPart(json) || json.contains("parts/kit_home_")) continue; // so is a home body: a form, free and not found, // a planet's family is Voyage's reward, outside the home world's DNA budget
                int c = jsonInt(json, "complexity"), cost = jsonInt(json, "cost");
                Integer organ = organs.get(f.getFileName().toString());
                if (organ != null) { dear &= cost == organ && cost > 9 * c; continue; }
                if (!json.contains("\"mob\"")) total += cost; // a mob's own part is one more to hunt for, outside the budget of the fossils
                if (json.contains("\"starter\"")) continue;
                double ratio = cost / (double) c;
                ratioSum += ratio;
                found++;
                if (ratio < 5 || ratio > 9) { fair = false; System.out.println("  price out of line: " + f.getFileName() + " " + ratio); }
            }
        } catch (java.io.IOException e) {
            fair = false;
        }
        check("a part for another element costs more than 9 DNA per complexity point", dear);
        check("every found part costs 5-9 DNA per complexity point", fair);
        check("all tier I parts together cost about 5,400 DNA (" + total + ")", total >= 3650 && total <= 5600); // seven mouths to find, and dragon, great and insect wings (31 Dec 2026); seven more eyes (31 Dec 2026); brief O: spark gland, ink sac, sucker mouth, cilia, the Old One's crest; 0.15.0: spitter, padded legs and ears; 0.18.0: nine creature-variety parts; part redesign: 22 new parts; tide pool snout barb and jet fin; Nether: five fossil parts, two chest samples and Soul Howl. Tiers II and III are optional upgrades on top (PartTiers)
        double body = 100 * ratioSum / Math.max(1, found);
        check("a full 100-complexity body of found parts costs 500-700 DNA (" + (int) body + ")", body >= 500 && body <= 700);
        // Levels by lifetime DNA: level 2 near 45 minutes, 3 near 2 hours, 4 near 4.5 hours, 5 near 8 hours.
        double[] reach = new double[dev.primordia.core.progress.DnaRewards.LEVEL_DNA.length];
        double sum = 0;
        for (int h = 0; h < now.size(); h++) {
            double before = sum;
            sum += now.get(h).total();
            for (int l = 1; l < reach.length; l++)
                if (reach[l] == 0 && sum >= dev.primordia.core.progress.DnaRewards.LEVEL_DNA[l]) reach[l] = h + (dev.primordia.core.progress.DnaRewards.LEVEL_DNA[l] - before) / now.get(h).total();
        }
        System.out.printf("  levels reached at hours: 2=%.1f 3=%.1f 4=%.1f 5=%.1f%n", reach[1], reach[2], reach[3], reach[4]);
        check("level 2 near 45 min, 3 near 2 h, 4 near 4.5 h, 5 near 8 h (each within half an hour)",
                Math.abs(reach[1] - 0.75) <= 0.5 && Math.abs(reach[2] - 2) <= 0.5 && Math.abs(reach[3] - 4.5) <= 0.5 && Math.abs(reach[4] - 8) <= 0.5);
        // 0.12.0: no hour above the ceiling (migrations used to spike hours 2, 3 and 5), none below 400 in 12 hours.
        // 0.18 counts the Daily Instincts in the model, so the ceiling is 750 (700 without them).
        int hi = now.stream().mapToInt(DnaPerHourSim.Hour::total).max().orElse(0), lo = now.stream().mapToInt(DnaPerHourSim.Hour::total).min().orElse(0);
        check("every hour of 12 earns 400-750 DNA (" + lo + " to " + hi + ")", lo >= 400 && hi <= 750);
        // 0.17 growth steps: level 4, the three steps and level 5 each come within about an hour of the last.
        int[] marks = {dev.primordia.core.progress.DnaRewards.LEVEL_DNA[3], dev.primordia.core.progress.DnaRewards.GROWTH_STEP_DNA[0],
                dev.primordia.core.progress.DnaRewards.GROWTH_STEP_DNA[1], dev.primordia.core.progress.DnaRewards.GROWTH_STEP_DNA[2],
                dev.primordia.core.progress.DnaRewards.LEVEL_DNA[4]};
        double[] at = new double[marks.length];
        double acc = 0;
        for (int h = 0; h < now.size(); h++) {
            double before = acc;
            acc += now.get(h).total();
            for (int k = 0; k < marks.length; k++) if (at[k] == 0 && acc >= marks[k]) at[k] = h + (marks[k] - before) / now.get(h).total();
        }
        double gap = 0;
        for (int k = 1; k < marks.length; k++) gap = Math.max(gap, at[k] - at[k - 1]);
        System.out.printf("  level 4, steps and level 5 at hours: %.1f %.1f %.1f %.1f %.1f%n", at[0], at[1], at[2], at[3], at[4]);
        check("from level 4 on, a reward comes at least every 1.2 hours (longest gap " + String.format("%.2f", gap) + ")", gap <= 1.2 && at[4] > 0);
        int[] byHour = DnaPerHourSim.rewardsByHour(DnaPerHourSim.NOW, 9);
        check("hours 5 to 8 each bring a level or growth step " + java.util.Arrays.toString(byHour),
                byHour[4] > 0 && byHour[5] > 0 && byHour[6] > 0 && byHour[7] > 0);
        check("level 5 takes 6 to 10 hours (" + String.format("%.1f", reach[4]) + ")", reach[4] >= 6 && reach[4] <= 10);
        check("level 2 takes 30 to 60 minutes (" + String.format("%.2f", reach[1]) + ")", reach[1] >= 0.5 && reach[1] <= 1.0);
        // 0.18: the Daily Instincts are real income and the model counts two a day. Worst case: all three every
        // day, and night pay on hunting and impressing (taken as 60% of an hour's DNA, night half the time).
        double[] fast = new double[dev.primordia.core.progress.DnaRewards.LEVEL_DNA.length];
        double fastSum = 0;
        for (int h = 0; h < now.size(); h++) {
            int base = now.get(h).total();
            int hour = base + 3 * dev.primordia.core.progress.Instincts.INSTINCT_DNA
                    + (int) (base * 0.6 * 0.5 * (dev.primordia.core.progress.Instincts.NIGHT_DNA - 1));
            double before = fastSum;
            fastSum += hour;
            for (int l = 1; l < fast.length; l++)
                if (fast[l] == 0 && fastSum >= dev.primordia.core.progress.DnaRewards.LEVEL_DNA[l]) fast[l] = h + (dev.primordia.core.progress.DnaRewards.LEVEL_DNA[l] - before) / hour;
        }
        System.out.printf("  with every instinct done: 2=%.1f 3=%.1f 4=%.1f 5=%.1f%n", fast[1], fast[2], fast[3], fast[4]);
        check("with every instinct done, level 5 still takes 6+ hours (" + String.format("%.1f", fast[4]) + ")", fast[4] >= 6);
        check("with every instinct done, level 2 still takes 30+ minutes (" + String.format("%.2f", fast[1]) + ")", fast[1] >= 0.5);
        // 0.18 routes: the pacifist route reached level 5 in about 3 hours in a 0.17.5 playtest (the model agrees:
        // 150 DNA bonds from three quick impresses each). Focused routes may beat the typical mix, but not by half,
        // and neither route may outrun the other by more than an hour.
        double pacifist = DnaPerHourSim.levelHours(DnaPerHourSim.NOW, DnaPerHourSim.PACIFIST, 14)[4];
        double hunter = DnaPerHourSim.levelHours(DnaPerHourSim.NOW, DnaPerHourSim.HUNTER, 14)[4];
        double oldPacifist = DnaPerHourSim.levelHours(DnaPerHourSim.BEFORE, DnaPerHourSim.PACIFIST, 14)[4];
        System.out.printf("  level 5: pacifist %.1f h (was %.1f), hunter %.1f h%n", pacifist, oldPacifist, hunter);
        check("the model reproduces the 0.17.5 pacifist playtest (level 5 in 2 to 4 hours, " + String.format("%.1f", oldPacifist) + ")",
                oldPacifist >= 2 && oldPacifist <= 4);
        check("a focused pacifist takes 5+ hours to level 5 (" + String.format("%.1f", pacifist) + ")", pacifist >= 5);
        check("a focused hunter takes 5+ hours to level 5 (" + String.format("%.1f", hunter) + ")", hunter >= 5);
        check("pacifist and hunter routes reach level 5 within an hour of each other", Math.abs(pacifist - hunter) <= 1);
        // A farm or a grind (kills and meals only, no study and no instincts) is far slower than varied play.
        int grind = DnaPerHourSim.grindShare(DnaPerHourSim.NOW);
        check("kills, meals and repeat impresses are under a quarter of the DNA (" + grind + "%)", grind < 25);
    }

    /** 0.18: the study ladder pays each first once, and Daily Instincts reroll and run in the Tribe stage. */
    static void studyLadderAndInstincts() {
        int m = 0;
        int meet = dev.primordia.core.progress.StudyLadder.pay(m, dev.primordia.core.progress.StudyLadder.Rung.MEET);
        m |= dev.primordia.core.progress.StudyLadder.Rung.MEET.bit();
        check("meeting pays its rung once", meet == dev.primordia.core.progress.StudyLadder.Rung.MEET.dna
                && dev.primordia.core.progress.StudyLadder.pay(m, dev.primordia.core.progress.StudyLadder.Rung.MEET) == 0);
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values())
            if (r != dev.primordia.core.progress.StudyLadder.Rung.ALPHA && r != dev.primordia.core.progress.StudyLadder.Rung.MEET) m |= r.bit();
        check("the last rung adds the whole-ladder bonus", dev.primordia.core.progress.StudyLadder.pay(m, dev.primordia.core.progress.StudyLadder.Rung.ALPHA)
                == dev.primordia.core.progress.StudyLadder.Rung.ALPHA.dna + dev.primordia.core.progress.StudyLadder.COMPLETE_DNA);
        boolean rungsInRange = true;
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values())
            if (r != dev.primordia.core.progress.StudyLadder.Rung.MEET && r != dev.primordia.core.progress.StudyLadder.Rung.BOND) rungsInRange &= r.dna >= 20 && r.dna <= 40;
        check("study rungs pay 20 to 40 DNA", rungsInRange);
        check("a first impress pays at least five repeat impresses",
                dev.primordia.core.progress.StudyLadder.Rung.IMPRESS.dna >= 5 * dev.primordia.core.social.SocialRules.impressDna(20, 0));
        check("a first defeat pays more than ten kills", dev.primordia.core.progress.StudyLadder.Rung.DEFEAT.dna > 10 * dev.primordia.core.progress.DnaRewards.kill(20, false, true));
        // Saves from before the ladder: what they had reached counts as paid.
        var old = new dev.primordia.core.journal.SpeciesRecord("Grazer", 3, 2, 0, "ALLIED");
        check("an old record's reached rungs count as studied", old.studied(dev.primordia.core.progress.StudyLadder.Rung.MEET)
                && old.studied(dev.primordia.core.progress.StudyLadder.Rung.IMPRESS) && old.studied(dev.primordia.core.progress.StudyLadder.Rung.BOND)
                && !old.studied(dev.primordia.core.progress.StudyLadder.Rung.DEFEAT) && !old.studied(dev.primordia.core.progress.StudyLadder.Rung.ALPHA));
        var j = dev.primordia.core.journal.Journal.EMPTY.meet("g", "Grazer", 1);
        check("a species just met has no rung yet", !j.species().get("g").studied(dev.primordia.core.progress.StudyLadder.Rung.MEET));
        var j2 = j.study("g", dev.primordia.core.progress.StudyLadder.Rung.MEET);
        check("study marks a rung, and again changes nothing", j2.species().get("g").studied(dev.primordia.core.progress.StudyLadder.Rung.MEET)
                && j2.study("g", dev.primordia.core.progress.StudyLadder.Rung.MEET) == j2 && j.study("x", dev.primordia.core.progress.StudyLadder.Rung.MEET) == j);
        check("befriending keeps the study rungs", j2.befriend("g", "Grazer", 2).species().get("g").studied(dev.primordia.core.progress.StudyLadder.Rung.MEET));

        // Instincts
        boolean creatureOnly = true, tribeHasTask = true, chiefOnly = true;
        for (long day = 0; day < 60; day++) {
            for (var k : dev.primordia.core.progress.Instincts.pick(day, 42, 5, dev.primordia.core.progress.Diet.OMNIVORE)) creatureOnly &= !k.tribe;
            var t = dev.primordia.core.progress.Instincts.pickTribe(day, 42, dev.primordia.core.progress.Diet.HERBIVORE, false);
            tribeHasTask &= t.stream().anyMatch(k -> k.tribe) && t.size() == dev.primordia.core.progress.Instincts.PER_DAY
                    && t.stream().distinct().count() == t.size() && !t.contains(dev.primordia.core.progress.Instincts.Kind.HUNT);
            chiefOnly &= !t.contains(dev.primordia.core.progress.Instincts.Kind.STAKE_HUT) && !t.contains(dev.primordia.core.progress.Instincts.Kind.RIVAL_GIFT);
        }
        check("creature instincts never offer tribe tasks", creatureOnly);
        check("tribe instincts: three different, at least one tribe task, no hunting for plant-eaters", tribeHasTask);
        check("only a chief is asked to stake huts or gift rivals", chiefOnly);
        var today = dev.primordia.core.progress.Instincts.pick(7, 42, 3, dev.primordia.core.progress.Diet.OMNIVORE);
        var swap = dev.primordia.core.progress.Instincts.reroll(today, today.get(0), 7, 42, 3, dev.primordia.core.progress.Diet.OMNIVORE, false, false);
        check("a reroll gives a kind not already on today's list", swap != null && !today.contains(swap) && !swap.tribe);
        check("an instinct pays real DNA (20+)", dev.primordia.core.progress.Instincts.INSTINCT_DNA >= 20);
    }

    /**
     * Every UI text key named in full in the code is in en_us.json (0.18.1: the study ladder's keys were missing and
     * the Species page showed raw keys). Scans {@code Tidepool.tr("...")} and {@code Component.translatable("primordia...")}
     * literals, skipping prefixes that end in a dot, plus the keys built from each study rung.
     */
    static void everyUiKeyIsInTheLangFile() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        java.util.Set<String> keys = new java.util.TreeSet<>();
        var tr = java.util.regex.Pattern.compile("Tidepool\\.tr\\(\"([a-z0-9_.]+)\"");
        var translatable = java.util.regex.Pattern.compile("Component\\.translatable\\(\"(primordia\\.[a-z0-9_.]+)\"");
        // Messages through util.Notify: the first string literal in the call is the key under primordia.msg.
        var notify = java.util.regex.Pattern.compile("Notify\\.(?:text|chat|bar|toast|chatAll)\\([^\";]*?\"([a-z0-9_.]+)\"");
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java"))) {
            for (var f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                String src = java.nio.file.Files.readString(f);
                var m = tr.matcher(src);
                while (m.find()) if (!m.group(1).endsWith(".")) keys.add("primordia.ui." + m.group(1));
                m = translatable.matcher(src);
                while (m.find()) if (!m.group(1).endsWith(".")) keys.add(m.group(1));
                m = notify.matcher(src);
                while (m.find()) if (!m.group(1).endsWith(".")) keys.add("primordia.msg." + m.group(1));
            }
        } catch (java.io.IOException e) {
            check("sources readable", false);
            return;
        }
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values())
            keys.add("primordia.ui.journal.species.study." + r.name().toLowerCase(java.util.Locale.ROOT));
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String k : keys) if (!lang.contains("\"" + k + "\"")) missing.add(k);
        check("every UI key in the code is in en_us.json (" + keys.size() + " checked, missing " + missing + ")", missing.isEmpty() && keys.size() > 100);
    }

    /**
     * Lang values use the glossary's words (cohesion design, step 2): the "Banned words" table at the end of
     * docs/glossary.md lists words no player-facing text may use, so threads cannot drift back to synonyms.
     */
    static void langUsesTheGlossary() {
        String lang, glossary;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            glossary = java.nio.file.Files.readString(java.nio.file.Path.of("docs/glossary.md"));
        } catch (java.io.IOException e) {
            check("lang file and glossary readable", false);
            return;
        }
        int at = glossary.indexOf("## Banned words");
        java.util.List<String> banned = new java.util.ArrayList<>();
        if (at >= 0) {
            var row = java.util.regex.Pattern.compile("(?m)^\\|\\s*([^|]+?)\\s*\\|\\s*([^|]+?)\\s*\\|\\s*$").matcher(glossary.substring(at));
            while (row.find()) {
                String w = row.group(1);
                if (!w.equalsIgnoreCase("Banned") && !w.startsWith("-")) banned.add(w);
            }
        }
        java.util.List<String> hits = new java.util.ArrayList<>();
        var entry = java.util.regex.Pattern.compile("\"([a-z0-9_.]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(lang);
        while (entry.find()) {
            for (String w : banned) {
                // Minecraft's own villagers are called that, in lines whose key says they are about them or about pillagers, who hunt them. Everywhere else the word is banned.
                if (w.startsWith("villager") && (entry.group(1).contains("villager") || entry.group(1).contains("pillager"))) continue;
                var m = java.util.regex.Pattern.compile("(?i)\\b" + java.util.regex.Pattern.quote(w) + "\\b").matcher(entry.group(2));
                if (m.find()) hits.add(entry.group(1) + " uses \"" + w + "\"");
            }
        }
        check("lang values use the glossary's words (" + banned.size() + " banned, found " + hits + ")", banned.size() >= 10 && hits.isEmpty());
    }

    /** Cohesion step 3: every mark, style, card, town style and held-city kind has one path, and no name collides. */
    static void pathsAreOneColourEach() {
        var P = dev.primordia.core.lineage.Path.class;
        java.util.Map<String, dev.primordia.core.lineage.Path> seen = new java.util.HashMap<>();
        boolean consistent = true;
        for (var m : dev.primordia.core.lineage.LineageRules.Mark.values())
            consistent &= seen.merge(m.displayName, dev.primordia.core.lineage.Path.of(m), (a, b) -> a == b ? a : null) != null;
        for (var st : dev.primordia.core.progress.StageGoals.Style.values()) if (st != dev.primordia.core.progress.StageGoals.Style.NONE)
            consistent &= seen.merge(st.displayName, dev.primordia.core.lineage.Path.of(st), (a, b) -> a == b ? a : null) != null;
        for (var c : dev.primordia.core.tribe.TribeCard.values())
            consistent &= seen.merge(c.displayName, dev.primordia.core.lineage.Path.of(c), (a, b) -> a == b ? a : null) != null;
        for (var t : dev.primordia.core.civ.TownStyle.values())
            consistent &= seen.merge(t.displayName, dev.primordia.core.lineage.Path.of(t), (a, b) -> a == b ? a : null) != null;
        for (var k : dev.primordia.core.civ.rival.HeldKind.values())
            consistent &= seen.merge(k.displayName, dev.primordia.core.lineage.Path.of(k), (a, b) -> a == b ? a : null) != null;
        check("a path name means one path in every stage", P != null && consistent);
        boolean noBand = true;
        for (var b : dev.primordia.core.social.Reputation.Band.values()) noBand &= !seen.containsKey(b.displayName);
        check("no path name is also a standing band (\"Friendly\", \"Allied\")", noBand);
        check("a city won by influence is Befriended, not Kindred", dev.primordia.core.civ.rival.HeldKind.KINDRED.displayName.equals("Befriended"));
        check("the peaceful tribe mark is Welcoming", dev.primordia.core.lineage.LineageRules.Mark.FRIENDLY.displayName.equals("Welcoming")
                && dev.primordia.core.lineage.Path.ofName("Welcoming") == dev.primordia.core.lineage.Path.PEACEFUL);
        check("Landborn sits outside the three paths", dev.primordia.core.lineage.Path.of(dev.primordia.core.lineage.LineageRules.Mark.LANDBORN)
                == dev.primordia.core.lineage.Path.NONE);
    }

    /** Cohesion step 5: one bar, five bands, for standing and relation alike. */
    /** Cohesion step 7: one order wheel whose wedges follow the stage, and no B or K key left. */
    static void oneOrderWheel() {
        var W = dev.primordia.core.companion.OrderWheel.class;
        var creature = dev.primordia.core.companion.OrderWheel.forStage("creature");
        var tribe = dev.primordia.core.companion.OrderWheel.forStage("tribe");
        var civ = dev.primordia.core.companion.OrderWheel.forStage("civilization");
        check("wheel: a creature orders its pack and calls its team", creature.size() == 5
                && creature.contains(dev.primordia.core.companion.OrderWheel.Entry.CALL_TEAM)
                && creature.stream().allMatch(e -> e.group == dev.primordia.core.companion.OrderWheel.Group.PACK || e.group == dev.primordia.core.companion.OrderWheel.Group.TEAM));
        check("wheel: a tribe has Work, Follow, Charge and Hold, once each, Work late, its chief's two powers and two calls", tribe.size() == 9
                && !tribe.contains(dev.primordia.core.companion.OrderWheel.Entry.FOLLOW) && tribe.contains(dev.primordia.core.companion.OrderWheel.Entry.TRIBE_CHARGE)
                && tribe.contains(dev.primordia.core.companion.OrderWheel.Entry.WORK_LATE));
        check("wheel: a town orders its guards and can call the pack and team", civ.size() == 7 && civ.contains(dev.primordia.core.companion.OrderWheel.Entry.CALL_TEAM)
                && civ.contains(dev.primordia.core.companion.OrderWheel.Entry.CALL_BACK)
                && !civ.contains(dev.primordia.core.companion.OrderWheel.Entry.WORK));
        check("wheel: the chief's powers are the Tribe stage's only", tribe.contains(dev.primordia.core.companion.OrderWheel.Entry.DIET_POWER)
                && !creature.contains(dev.primordia.core.companion.OrderWheel.Entry.DIET_POWER) && !civ.contains(dev.primordia.core.companion.OrderWheel.Entry.PATH_POWER));
        check("wheel: the tide pool still has a wheel", !dev.primordia.core.companion.OrderWheel.forStage("tide_pool").isEmpty());
        check("wheel: a wedge from another stage is refused", !dev.primordia.core.companion.OrderWheel.offered("creature", dev.primordia.core.companion.OrderWheel.Entry.CHARGE)
                && !dev.primordia.core.companion.OrderWheel.offered("creature", null));
        check("wheel: a town's wheel picks who first, and each has orders of its own", dev.primordia.core.companion.OrderWheel.CREWS.stream().allMatch(c -> !c.orders().isEmpty()
                && c.orders().stream().allMatch(e -> dev.primordia.core.companion.OrderWheel.offered("civilization", e)))
                && !dev.primordia.core.companion.OrderWheel.offered("tribe", dev.primordia.core.companion.OrderWheel.Entry.WORK_HERE));
        var food = dev.primordia.core.companion.OrderWheel.crew("food").orElseThrow();
        var friends = dev.primordia.core.companion.OrderWheel.crew("friends").orElseThrow();
        check("wheel: a crew is its jobs, friends are the befriended", food.has("fisher", false) && !food.has("guard", true) && friends.has("guard", true) && !friends.has("fisher", false));
        check("wheel: a fight puts its commands on the inner ring first", dev.primordia.core.companion.OrderWheel.crews(true, List.of()).get(0).id().equals("fight")
                && dev.primordia.core.companion.OrderWheel.crews(false, List.of("builders")).size() == dev.primordia.core.companion.OrderWheel.CREWS.size());
        check("wheel: old bones can be sent for with no whistle, and from a town's pack, only while there are any",
                dev.primordia.core.companion.OrderWheel.now("creature", false, false, true).equals(List.of(dev.primordia.core.companion.OrderWheel.Entry.FETCH))
                        && dev.primordia.core.companion.OrderWheel.now("tribe", true, true, false).equals(dev.primordia.core.companion.OrderWheel.now("tribe", true, true))
                        && dev.primordia.core.companion.OrderWheel.crews(false, List.of(), true).stream().filter(c -> c.orders().contains(dev.primordia.core.companion.OrderWheel.Entry.FETCH)).map(c -> c.id()).toList().equals(List.of("pack"))
                        && dev.primordia.core.companion.OrderWheel.crews(false, List.of(), false).equals(dev.primordia.core.companion.OrderWheel.CREWS));
        check("fetch: a longer way takes longer, up to three minutes, as from another world", dev.primordia.core.remains.FetchTrip.seconds(0) == 15
                && dev.primordia.core.remains.FetchTrip.seconds(100) == 35 && dev.primordia.core.remains.FetchTrip.seconds(1e7) == 180 && dev.primordia.core.remains.FetchTrip.ANOTHER_WORLD == 180);
        check("wheel: bad index is null", dev.primordia.core.companion.OrderWheel.Entry.byIndex(99) == null && W != null);
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            boolean labels = true;
            for (var e : dev.primordia.core.companion.OrderWheel.Entry.values()) labels &= lang.contains("\"primordia.ui." + e.key() + "\"");
            for (var c : dev.primordia.core.companion.OrderWheel.crews(true, List.of("squad/2/warden", "squad/1/levy", "squad/3/watcher", "squad/4/brawler", "squad/5/guard"))) labels &= lang.contains("\"primordia.ui." + c.key() + "\"");
            check("wheel: every wedge has a label", labels);
            check("keys: B is gone", !lang.contains("\"key.primordia.status\"") && !lang.contains("[key:status]"));
            check("keys: K opens the team menu again", lang.contains("\"key.primordia.team\""));
        } catch (java.io.IOException ex) {
            check("wheel: lang readable", false);
        }
    }

    static void oneRelationshipBar() {
        var B = dev.primordia.core.social.Reputation.Band.values();
        boolean floors = true;
        for (var b : B) floors &= dev.primordia.core.social.Reputation.band(b.floor()) == b
                && (b.ordinal() == 0 || dev.primordia.core.social.Reputation.band(b.floor() - 1) == B[b.ordinal() - 1]);
        check("each band's floor is where band() starts it", floors);
        check("bands run cold to warm in five colours", B.length == 5 && java.util.Arrays.stream(B).map(b -> b.colour).distinct().count() == 5);
        check("a declared alliance is not named like the Allied band", !dev.primordia.core.faction.Stance.ALLIED.displayName.equals(
                dev.primordia.core.social.Reputation.Band.ALLIED.displayName));
    }

    /**
     * Whether a part file belongs to space: taken from ships ("space"), worn only by other planets' creatures ("alien"), or of a planet's family, whose
     * unlock names a tag some {@code planets/*.json} lists as its life's.
     */
    static boolean planetPart(String partJson) {
        if (partJson.matches("(?s).*\"type\"\\s*:\\s*\"(alien|space)\".*")) return true;
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/primordia/planets"))) {
            for (var f : files.toList()) {
                var m = java.util.regex.Pattern.compile("\"tag\"\\s*:\\s*\"([a-z_:]+)\"").matcher(java.nio.file.Files.readString(f));
                while (m.find()) if (partJson.contains("\"" + m.group(1) + "\"")) return true;
            }
        } catch (java.io.IOException e) {
            return false;
        }
        return false;
    }

    static int jsonInt(String json, String key) {
        var m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    static void fossilsRollFairly() {
        var rng = new java.util.Random(42);
        List<String> parts = List.of("a", "b");
        int unlocks = 0, n = 10_000;
        Map<String, Integer> seen = new java.util.HashMap<>();
        boolean dnaInRange = true;
        for (int i = 0; i < n; i++) {
            var f = dev.primordia.core.progress.DnaRewards.fossil(parts, rng);
            if (f.part().isPresent()) { unlocks++; seen.merge(f.part().get(), 1, Integer::sum); }
            else dnaInRange &= f.dna() >= dev.primordia.core.progress.DnaRewards.FOSSIL_MIN
                    && f.dna() <= dev.primordia.core.progress.DnaRewards.FOSSIL_MAX;
        }
        double rate = unlocks / (double) n;
        check("fossils hold a part about 35% of the time (" + rate + ")", Math.abs(rate - 0.35) < 0.02);
        check("both candidate parts can come up", seen.size() == 2 && Math.abs(seen.get("a") - seen.get("b")) < n * 0.05);
        check("otherwise fossils pay 8-20 DNA", dnaInRange);
        boolean neverPart = true;
        for (int i = 0; i < 1000; i++) neverPart &= dev.primordia.core.progress.DnaRewards.fossil(List.of(), rng).part().isEmpty();
        check("with nothing left to find, fossils only pay DNA", neverPart);
    }

    // ---- M4: wild designs and companion rules ------------------------------------------------------------

    static void wildSpeciesGrowByGeneration() {
        PartDefinition stout = new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20, new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6,
                dev.primordia.core.progress.Diet.NONE, dev.primordia.core.progress.UnlockRule.STARTER);
        PartDefinition basicMouth = mouth("primordia:mouth_basic", dev.primordia.core.progress.Diet.OMNIVORE);
        PartDefinition eyes = new PartDefinition("primordia:eyes_basic", PartSlot.EYES, 2, 5, new Stats(0, 0, 0, 0, 2, 0), Set.of(), 0.1);
        PartDefinition wing = new PartDefinition("primordia:wing_membrane", PartSlot.WING, 20, 80, new Stats(0, 0.02, 0, 0, 2, 0.1),
                Set.of("primordia:glide"), 0.9);
        PartDefinition horn = new PartDefinition("primordia:horn_ram", PartSlot.DETAIL, 4, 20, new Stats(0, 0, 1, 0, 0, 0), Set.of(), 0.2);
        PartDefinition crest = new PartDefinition("primordia:crest_fan", PartSlot.DETAIL, 4, 20, new Stats(1, 0, 0, 0, 0, 0), Set.of(), 0.2);
        Map<String, PartDefinition> all = new java.util.HashMap<>();
        for (PartDefinition d : List.of(stout, basicMouth, eyes, wing, horn, crest)) all.put(d.id(), d);
        PartLookup lookup = PartLookup.of(all);
        int last = dev.primordia.core.wild.Generations.LAST, grew = 0;
        boolean valid = true, oneLine = true, grows = true, flies = true;
        for (long seed = 1; seed <= 60; seed++) {
            Genome design = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), List.of(stout, basicMouth, eyes),
                    List.of(wing, horn, crest), lookup);
            design = dev.primordia.core.genome.GenomeEdits.addPart(dev.primordia.core.genome.GenomeEdits.addPart(design, horn), crest);
            if (!dev.primordia.core.wild.WildDesigns.valid(design, lookup)) continue;
            check("the last generation is the design itself", dev.primordia.core.wild.Generations.at(design, last, lookup) == design);
            int before = -1;
            for (int gen = 1; gen <= last; gen++) {
                Genome g = dev.primordia.core.wild.Generations.at(design, gen, lookup);
                valid &= dev.primordia.core.wild.WildDesigns.valid(g, lookup);
                oneLine &= g.id().equals(design.id()) && g.name().equals(design.name());
                grows &= g.parts().size() >= before;
                // What its parts give. Ramming by weight alone is not one of them: an earlier generation is a smaller animal (SiegeBody).
                var has = new java.util.HashSet<>(StatCalculator.profile(g, lookup).abilities());
                var had = new java.util.HashSet<>(StatCalculator.profile(design, lookup).abilities());
                has.remove(dev.primordia.core.companion.Abilities.RAM);
                had.remove(dev.primordia.core.companion.Abilities.RAM);
                flies &= has.equals(had);
                before = g.parts().size();
            }
            if (dev.primordia.core.wild.Generations.at(design, 1, lookup).parts().size() <= design.parts().size() - 2) grew++;
        }
        check("every generation of a species is a body the game accepts", valid);
        check("a species is one line at every generation", oneLine);
        check("a generation never has less on it than the one before", grows);
        check("a generation keeps what it flies, swims and fights with", flies);
        check("species start plainer than they end (" + grew + ")", grew >= 30);
    }

    static void wildDesignsAreValidAndVaried() {
        var starter = dev.primordia.core.progress.UnlockRule.STARTER;
        PartDefinition stout = new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20, new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6,
                dev.primordia.core.progress.Diet.NONE, starter);
        PartDefinition basicMouth = mouth("primordia:mouth_basic", dev.primordia.core.progress.Diet.OMNIVORE);
        PartDefinition eyes = new PartDefinition("primordia:eyes_basic", PartSlot.EYES, 2, 5, new Stats(0, 0, 0, 0, 2, 0), Set.of(), 0.1);
        PartDefinition crusher = new PartDefinition("primordia:mouth_crusher", PartSlot.MOUTH, 12, 60, new Stats(0, 0, 4, 0, 1, 0),
                Set.of("primordia:bite"), 0.3, dev.primordia.core.progress.Diet.CARNIVORE, dev.primordia.core.progress.UnlockRule.NONE);
        PartDefinition wing = new PartDefinition("primordia:wing_membrane", PartSlot.WING, 20, 80, new Stats(0, 0.02, 0, 0, 2, 0.1),
                Set.of("primordia:glide"), 0.9);
        PartDefinition fin = new PartDefinition("primordia:fin_tail", PartSlot.FIN, 8, 30, new Stats(0, 0.02, 0, 0, 0, 0), Set.of("primordia:swim"), 0.4);
        Map<String, PartDefinition> all = new java.util.HashMap<>();
        for (PartDefinition d : List.of(stout, basicMouth, eyes, crusher, wing, fin)) all.put(d.id(), d);
        PartLookup lookup = PartLookup.of(all);
        List<PartDefinition> common = List.of(stout, basicMouth, eyes);

        boolean allValid = true, nativeUsed = false;
        Set<String> names = new java.util.HashSet<>();
        Set<Integer> legCounts = new java.util.HashSet<>();
        for (int seed = 0; seed < 300; seed++) {
            Genome g = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), common, List.of(crusher, wing, fin), lookup);
            allValid &= dev.primordia.core.wild.WildDesigns.valid(g, lookup);
            nativeUsed |= g.parts().stream().anyMatch(p -> p.partId().equals("primordia:mouth_crusher"));
            names.add(g.name());
            legCounts.add((int) g.parts().stream().filter(p -> p.partId().equals("primordia:leg_stout")).count());
        }
        check("300 wild designs are all valid and can move", allValid);
        check("wild designs use the biome's native parts", nativeUsed);
        check("wild designs vary (names " + names.size() + ", leg pair counts " + legCounts + ")", names.size() > 20 && legCounts.size() >= 3);
        Genome a = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(7), common, List.of(), lookup);
        Genome b = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(7), common, List.of(), lookup);
        check("same seed gives the same design", a.parts().equals(b.parts()) && a.name().equals(b.name()));
        check("plain biomes still give valid creatures", dev.primordia.core.wild.WildDesigns.valid(a, lookup));
        boolean plansDiffer = true, shapesDiffer = true, allPlansValid = true;
        for (long world = 0; world < 50; world++) {
            for (String biome : List.of("minecraft:plains", "minecraft:forest", "minecraft:badlands")) {
                Set<Integer> plans = new java.util.HashSet<>();
                Set<List<SpineSegment>> bodies = new java.util.HashSet<>();
                for (int i = 0; i < 4; i++) {
                    int plan = dev.primordia.core.wild.BodyPlan.forSpecies(world, biome, i);
                    plans.add(plan);
                    // Neighbouring seeds, as WildSpawns uses: they used to give every species one body length.
                    // A plan sets the spine profile, so bodies differ in shape as well as size.
                    Genome s = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(world * 31 + i), plan, common, List.of(), lookup);
                    bodies.add(s.segments());
                    allPlansValid &= dev.primordia.core.wild.WildDesigns.valid(s, lookup);
                }
                plansDiffer &= plans.size() == 4;
                shapesDiffer &= bodies.size() == 4;
            }
        }
        check("a biome's four species each get a different body plan", plansDiffer);
        check("a biome's four species have different body shapes", shapesDiffer);
        check("every body plan gives valid creatures", allPlansValid);
        // Climate coats (Minecraft 1.21.5 warm/cold variants, Don't Starve's winter Koalefant).
        PartDefinition furPart = new PartDefinition("primordia:body_fur", PartSlot.BODY, 8, 60, new Stats(6, 0, 0, 0, 0, 0), Set.of(), 0.2);
        Map<String, PartDefinition> withFur = new java.util.HashMap<>(all);
        withFur.put(furPart.id(), furPart);
        PartLookup furLookup = PartLookup.of(withFur);
        boolean temperateSame = true, idsSame = true, coldPaler = true, hotWarm = true, hotNoFur = true, coldValid = true;
        int furred = 0;
        for (int seed = 0; seed < 200; seed++) {
            int plan = seed % dev.primordia.core.wild.BodyPlan.ALL.size();
            Genome plain = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), plan, common, List.of(furPart), furLookup);
            Genome temp = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), plan, dev.primordia.core.wild.Climate.TEMPERATE, common, List.of(furPart), furLookup);
            Genome cold = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), plan, dev.primordia.core.wild.Climate.COLD, common, List.of(furPart), furLookup);
            Genome hot = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), plan, dev.primordia.core.wild.Climate.HOT, common, List.of(furPart), furLookup);
            temperateSame &= plain.equals(temp);
            idsSame &= cold.id().equals(plain.id()) && hot.id().equals(plain.id()) && cold.name().equals(plain.name());
            float[] p0 = dev.primordia.core.wild.Climate.rgbToHsb(plain.paint().base()), pc = dev.primordia.core.wild.Climate.rgbToHsb(cold.paint().base()),
                    ph = dev.primordia.core.wild.Climate.rgbToHsb(hot.paint().base());
            coldPaler &= pc[1] <= p0[1] + 0.01f && pc[2] >= p0[2] - 0.01f;
            hotWarm &= ph[0] >= 0.02f && ph[0] <= 0.14f;
            hotNoFur &= hot.parts().stream().noneMatch(p -> p.partId().equals(furPart.id()));
            coldValid &= dev.primordia.core.wild.WildDesigns.valid(cold, furLookup);
            if (cold.parts().stream().anyMatch(p -> p.partId().equals(furPart.id()))) furred++;
        }
        check("temperate species are unchanged by climate coats", temperateSame);
        check("climate keeps a species' id and name", idsSame);
        check("cold species have paler coats", coldPaler);
        check("hot species have sand, ochre or rust coats", hotWarm);
        check("hot species never wear fur", hotNoFur);
        check("cold species stay valid", coldValid);
        check("most cold species wear their biome's fur (" + furred + " of 200)", furred >= 100 && furred <= 190);
        // Nether integration, step 1: each Nether biome has its own coat and keeps to its own body plans.
        boolean netherMapped = true, netherPlans = true, netherValid = true, netherIds = true, netherCoat = true;
        for (String nb : List.of("nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas")) {
            var c = dev.primordia.core.wild.NetherRules.climateOf("minecraft:" + nb);
            netherMapped &= c.isPresent() && c.get().isNether();
            if (c.isEmpty()) continue;
            for (int i = 0; i < 4; i++) {
                int plan = dev.primordia.core.wild.BodyPlan.forSpecies(99, "minecraft:" + nb, i, c.get());
                netherPlans &= c.get().plans().contains(dev.primordia.core.wild.BodyPlan.ALL.get(plan).name());
                Genome plain = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(i), plan, common, List.of(), lookup);
                Genome nat = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(i), plan, c.get(), common, List.of(), lookup);
                netherValid &= dev.primordia.core.wild.WildDesigns.valid(nat, lookup);
                netherIds &= nat.id().equals(plain.id());
                netherCoat &= !nat.paint().equals(plain.paint());
            }
        }
        check("the five Nether biomes have Nether climates", netherMapped && dev.primordia.core.wild.NetherRules.climateOf("minecraft:plains").isEmpty());
        check("Nether species keep to their biome's body plans", netherPlans);
        check("Nether species are valid and keep their ids", netherValid && netherIds);
        check("Nether species wear their biome's coat", netherCoat);
        // The four Overworld calls of forSpecies are unchanged by the Nether overload.
        check("Overworld body plans are unchanged", dev.primordia.core.wild.BodyPlan.forSpecies(5, "minecraft:plains", 2, dev.primordia.core.wild.Climate.TEMPERATE)
                == dev.primordia.core.wild.BodyPlan.forSpecies(5, "minecraft:plains", 2));
        float[] warped = dev.primordia.core.wild.Climate.rgbToHsb(dev.primordia.core.wild.Climate.WARPED.coat(dev.primordia.core.genome.Paint.DEFAULT).base());
        check("warped species are teal", warped[0] > 0.4f && warped[0] < 0.55f);
        check("Blink stops short of a wall and never passes it",
                dev.primordia.core.wild.NetherRules.blinkDistance(20) == dev.primordia.core.wild.NetherRules.BLINK_RANGE
                        && dev.primordia.core.wild.NetherRules.blinkDistance(3) == 2.5 && dev.primordia.core.wild.NetherRules.blinkDistance(1.2) == 0);
        int r = dev.primordia.core.wild.NetherRules.LAIR_RADIUS;
        int mid = dev.primordia.core.wild.NetherRules.ribHeight(0, 0, r), end = dev.primordia.core.wild.NetherRules.ribHeight(r - 1, 0, r);
        check("the Nether lair's ribs arch highest in the middle and fit its headroom (" + mid + ", " + end + ")",
                mid > end && mid < dev.primordia.core.wild.NetherRules.LAIR_HEADROOM && dev.primordia.core.wild.NetherRules.ribHeight(0, r, r) == -1
                        && dev.primordia.core.wild.NetherRules.ribHeight(0, r - 1, r) == 0);
        {
            var N = new Object() {
                boolean grows = true;
            };
            for (int t = 1; t < 3; t++) {
                N.grows &= dev.primordia.core.wild.NetherRules.heatReserveSeconds(t + 1) > dev.primordia.core.wild.NetherRules.heatReserveSeconds(t);
                N.grows &= dev.primordia.core.wild.NetherRules.blinkRange(t + 1) > dev.primordia.core.wild.NetherRules.blinkRange(t);
                N.grows &= dev.primordia.core.wild.NetherRules.lavaSpeed(t + 1) > dev.primordia.core.wild.NetherRules.lavaSpeed(t);
                N.grows &= dev.primordia.core.wild.NetherRules.hollowFall(t + 1) < dev.primordia.core.wild.NetherRules.hollowFall(t);
                N.grows &= dev.primordia.core.wild.NetherRules.slagKnockback(t + 1) > dev.primordia.core.wild.NetherRules.slagKnockback(t);
                N.grows &= dev.primordia.core.wild.NetherRules.muskSeconds(t + 1) > dev.primordia.core.wild.NetherRules.muskSeconds(t);
                N.grows &= dev.primordia.core.wild.NetherRules.thermalReach(t + 1) > dev.primordia.core.wild.NetherRules.thermalReach(t);
                N.grows &= dev.primordia.core.wild.NetherRules.howlSlowTicks(t + 1) > dev.primordia.core.wild.NetherRules.howlSlowTicks(t);
            }
            check("every Nether part's effect grows with its tier", N.grows);
            check("Blink reaches 10 blocks at tier III but still stops short of a wall",
                    dev.primordia.core.wild.NetherRules.blinkDistance(20, 3) == 10 && dev.primordia.core.wild.NetherRules.blinkDistance(4, 3) == 3.5);
            check("a campfire on hay doubles Thermal Sails' reach from tier II",
                    dev.primordia.core.wild.NetherRules.thermalReach(1, true) == 8 && dev.primordia.core.wild.NetherRules.thermalReach(2, true) == 24);
        }
        check("Nether plants are a small meal, a full one that pays DNA with a Fungal Maw",
                dev.primordia.core.wild.NetherRules.extraNutrition(false) == 0 && !dev.primordia.core.wild.NetherRules.paysDna(false)
                        && dev.primordia.core.wild.NetherRules.PLANT_NUTRITION + dev.primordia.core.wild.NetherRules.extraNutrition(true) == dev.primordia.core.wild.NetherRules.MAW_NUTRITION
                        && dev.primordia.core.wild.NetherRules.paysDna(true));
        Genome old = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(7), common, List.of(), lookup);
        java.util.Random legacy = new java.util.Random(7);
        legacy.nextDouble();
        legacy.nextDouble();
        check("species keep their id from before body plans", old.id().equals(new UUID(legacy.nextLong(), legacy.nextLong())));
    }

    /** Sky, 1 Jan 2027: no wild creature wears a Minecraft mob's part, and nobody copies one from another player's species. */
    static void mobPartsStayWithTheMob() {
        var parts = RealParts.PARTS;
        List<PartDefinition> mobs = RealParts.ALL.values().stream().filter(d -> dev.primordia.core.progress.MobParts.isMobs(d.id(), parts)).toList();
        check("every part a mob has of its own counts as the mob's, in every tier (" + mobs.size() + ")", RealParts.ALL.values().stream()
                .filter(d -> d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.MOB).allMatch(d -> mobs.containsAll(List.of(d, RealParts.ALL.getOrDefault(d.id() + "_2", d), RealParts.ALL.getOrDefault(d.id() + "_3", d))))
                && mobs.stream().anyMatch(d -> d.id().equals("primordia:wing_dragon_2")) && mobs.stream().anyMatch(d -> d.id().equals("primordia:mouth_snuffler")));
        check("plain wings are nobody's own", java.util.stream.Stream.of("wing_insect", "wing_feather", "wing_membrane").noneMatch(w -> dev.primordia.core.progress.MobParts.isMobs("primordia:" + w, parts)));
        check("no wild creature may wear a mob's part, of any tier", mobs.stream().noneMatch(d -> dev.primordia.core.wild.PlayerDesigns.wildPart(d, parts)));
        Set<String> worn = new java.util.TreeSet<>();
        for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 12; i++)
            RealParts.species(7, row, i).parts().forEach(p -> { if (dev.primordia.core.progress.MobParts.isMobs(p.partId(), parts)) worn.add(p.partId()); });
        check("no wild species wears one: " + worn, worn.isEmpty());
        Genome own = RealParts.species(7, 0, 0);
        Genome horned = dev.primordia.core.genome.GenomeEdits.addPart(dev.primordia.core.genome.GenomeEdits.addPart(own, RealParts.ALL.get("primordia:blaze_rods_2")), RealParts.ALL.get("primordia:woolly_fleece"));
        check("what goes wild leaves them behind, and nothing else", dev.primordia.core.progress.MobParts.without(horned, parts).parts().equals(own.parts())
                && dev.primordia.core.progress.MobParts.without(own, parts) == own);
        var cousin = dev.primordia.core.wild.PlayerDesigns.wildBody(dev.primordia.core.species.Species.founded(java.util.UUID.randomUUID(), horned, "Hornwalker", dev.primordia.core.stage.Stage.CREATURE), parts);
        check("a player's species in the wild leaves them off", cousin.isEmpty() || cousin.get().parts().stream().noneMatch(p -> dev.primordia.core.progress.MobParts.isMobs(p.partId(), parts)));
    }

    static void playerDesignsLiveWild() {
        var starter = dev.primordia.core.progress.UnlockRule.STARTER;
        var loot = new dev.primordia.core.progress.UnlockRule(dev.primordia.core.progress.UnlockRule.Type.LOOT, "minecraft:chests/desert_pyramid", 0.1);
        PartDefinition leg = new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20, new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6,
                dev.primordia.core.progress.Diet.NONE, starter);
        PartDefinition mouth = new PartDefinition("primordia:mouth_basic", PartSlot.MOUTH, 4, 10, new Stats(0, 0, 1, 0, 0, 0), Set.of(), 0.2,
                dev.primordia.core.progress.Diet.OMNIVORE, starter);
        PartDefinition rare = new PartDefinition("primordia:spikes_rare", PartSlot.DETAIL, 6, 40, new Stats(0, 0, 2, 0, 0, 0), Set.of(), 0.2,
                dev.primordia.core.progress.Diet.NONE, loot);
        PartDefinition rareLeg = new PartDefinition("primordia:leg_rare", PartSlot.LEG, 8, 40, new Stats(2, 0.02, 0, 1, 0, 0.02), Set.of(), 0.6,
                dev.primordia.core.progress.Diet.NONE, loot);
        Map<String, PartDefinition> all = new java.util.HashMap<>();
        for (PartDefinition d : List.of(leg, mouth, rare, rareLeg)) all.put(d.id(), d);
        PartLookup lookup = PartLookup.of(all);
        java.util.function.Function<List<PartDefinition>, Genome> body = parts -> {
            Genome g = new Genome(Genome.CURRENT_FORMAT, java.util.UUID.randomUUID(), "Body", java.util.UUID.randomUUID(),
                    List.of(new dev.primordia.core.genome.SpineSegment(0, 0.2, 0), new dev.primordia.core.genome.SpineSegment(0.5, 0.35, 0),
                            new dev.primordia.core.genome.SpineSegment(1, 0.2, 0)), 1.2, List.of(),
                    new dev.primordia.core.genome.Paint(0x806040, 0xc0a080, 0x202020, "solid"), 1, 0);
            for (PartDefinition d : parts) g = dev.primordia.core.genome.GenomeEdits.addPart(g, d);
            return g;
        };
        var P = dev.primordia.core.wild.PlayerDesigns.class;
        java.util.UUID bob = java.util.UUID.randomUUID();
        var land = dev.primordia.core.species.Species.founded(bob, body.apply(List.of(leg, leg, mouth, rare)), "Bobwalker", dev.primordia.core.stage.Stage.CREATURE);
        var swimmer = dev.primordia.core.species.Species.founded(java.util.UUID.randomUUID(), body.apply(List.of(leg, leg, mouth)), "Pooler",
                dev.primordia.core.stage.Stage.TIDE_POOL);
        var rareOnly = dev.primordia.core.species.Species.founded(java.util.UUID.randomUUID(), body.apply(List.of(rareLeg, rareLeg, mouth)), "Rarelegs",
                dev.primordia.core.stage.Stage.CREATURE);
        var wildOne = dev.primordia.core.species.Species.wild(body.apply(List.of(leg, mouth)), "Murkin");

        var cousin = dev.primordia.core.wild.PlayerDesigns.wildBody(land, lookup);
        check("a land species can live wild", cousin.isPresent() && P != null);
        check("its wild cousin drops loot-only parts", cousin.get().parts().stream().noneMatch(p -> p.partId().equals(rare.id()))
                && cousin.get().parts().size() == land.body().parts().size() - 1);
        check("its wild cousin is its own wild line, credited to the designer", !cousin.get().id().equals(land.id())
                && cousin.get().id().equals(dev.primordia.core.wild.PlayerDesigns.wildId(land.id())) && cousin.get().author().equals(bob)
                && cousin.get().name().equals("Bobwalker"));
        check("tide pool species never spawn on land", dev.primordia.core.wild.PlayerDesigns.wildBody(swimmer, lookup).isEmpty());
        check("a design that can't stand without rare parts doesn't spawn", dev.primordia.core.wild.PlayerDesigns.wildBody(rareOnly, lookup).isEmpty());
        check("wild species aren't player designs", dev.primordia.core.wild.PlayerDesigns.wildBody(wildOne, lookup).isEmpty());

        List<dev.primordia.core.species.Species> world = List.of(land, swimmer, rareOnly, wildOne);
        int hits = 0;
        boolean onlyLand = true, stable = true;
        for (long seed = 0; seed < 2000; seed++) {
            var a = dev.primordia.core.wild.PlayerDesigns.pick(seed, 0.25, world, lookup);
            var b = dev.primordia.core.wild.PlayerDesigns.pick(seed, 0.25, world, lookup);
            stable &= a.map(Genome::id).equals(b.map(Genome::id));
            if (a.isPresent()) {
                hits++;
                onlyLand &= a.get().id().equals(dev.primordia.core.wild.PlayerDesigns.wildId(land.id()));
            }
        }
        check("about a quarter of herds are player designs (" + hits + " of 2000)", hits > 400 && hits < 600);
        check("only eligible designs are picked, the same for every herd member", onlyLand && stable);
        check("0 turns player designs off", dev.primordia.core.wild.PlayerDesigns.pick(1, 0, world, lookup).isEmpty());
        int maxed = 0;
        for (long seed = 0; seed < 2000; seed++) if (dev.primordia.core.wild.PlayerDesigns.pick(seed, 1.0, world, lookup).isPresent()) maxed++;
        check("built-in wild species always remain (" + maxed + " of 2000 at the cap)", maxed < 1650);
        check("no eligible designs, no player herds", dev.primordia.core.wild.PlayerDesigns.pick(3, 0.75, List.of(swimmer, wildOne), lookup).isEmpty());
        int own = 0;
        for (long seed = 0; seed < 2000; seed++)
            if (dev.primordia.core.wild.PlayerDesigns.pick(seed, 0.75, world, java.util.Set.of(bob), lookup).isPresent()) own++;
        check("a player nearby never meets their own species wild (" + own + " of 2000)", own == 0);
    }

    static void companionRules() {
        var O = dev.primordia.core.companion.Order.class;
        check("orders cycle follow, stay, hunt, nest", dev.primordia.core.companion.Order.FOLLOW.next() == dev.primordia.core.companion.Order.STAY
                && dev.primordia.core.companion.Order.STAY.next() == dev.primordia.core.companion.Order.HUNT
                && dev.primordia.core.companion.Order.HUNT.next() == dev.primordia.core.companion.Order.NEST
                && dev.primordia.core.companion.Order.NEST.next() == dev.primordia.core.companion.Order.FOLLOW && O != null);
        check("a whole group never gets sent to the Nest", dev.primordia.core.companion.Order.HUNT.groupNext() == dev.primordia.core.companion.Order.FOLLOW
                && dev.primordia.core.companion.Order.NEST.groupNext() == dev.primordia.core.companion.Order.FOLLOW
                && !dev.primordia.core.companion.Order.NEST.inPack() && dev.primordia.core.companion.Order.STAY.inPack());
        check("unknown saved order falls back to follow", dev.primordia.core.companion.Order.parse("dance") == dev.primordia.core.companion.Order.FOLLOW);
        { // lost companions go home (Dec 2026: "befriended creatures should go back to the nest if they get lost")
            check("a companion close by is never lost", !dev.primordia.core.companion.CompanionRules.goesHome(40, 10_000, false));
            check("a far companion waits a moment before giving up",
                    !dev.primordia.core.companion.CompanionRules.goesHome(100, dev.primordia.core.companion.CompanionRules.LOST_TICKS - 1, true));
            check("a far companion goes home after a while",
                    dev.primordia.core.companion.CompanionRules.goesHome(100, dev.primordia.core.companion.CompanionRules.LOST_TICKS, true));
            check("one about to be unloaded goes home at once", dev.primordia.core.companion.CompanionRules.goesHome(100, 0, false));
        }
        check("favourite food befriends more easily", dev.primordia.core.companion.CompanionRules.befriendChance(true, 0)
                > dev.primordia.core.companion.CompanionRules.befriendChance(false, 0));
        {
            var CM = dev.primordia.core.genome.ColourMorph.class;
            java.util.Set<Integer> morphs = new java.util.HashSet<>();
            int dark = 0;
            for (long h = 0; h < 4000; h++) {
                int m = dev.primordia.core.genome.ColourMorph.morph(dev.primordia.core.genome.ColourMorph.roll(h, 1));
                morphs.add(m);
                if (m == 5) dark++;
            }
            check("herds come in every colour morph", morphs.size() == 6 && CM != null);
            check("the dark morph is rare (" + dark + " of 4000)", dark > 40 && dark < 200);
            int a = dev.primordia.core.genome.ColourMorph.roll(42, 1), b = dev.primordia.core.genome.ColourMorph.roll(42, 2);
            check("one herd shares a morph, each animal its own shade", dev.primordia.core.genome.ColourMorph.morph(a) == dev.primordia.core.genome.ColourMorph.morph(b) && a != b);
            check("no variant draws the species' own colours", dev.primordia.core.genome.ColourMorph.tint(-1) == 0xFFFFFFFF
                    && dev.primordia.core.genome.ColourMorph.apply(0xFF336699, 0xFFFFFFFF) == 0xFF336699);
        }
        check("befriending always works eventually", dev.primordia.core.companion.CompanionRules.befriendChance(false, 12) == 1.0);
        var CR = dev.primordia.core.companion.CompanionRules.class;
        check("its favourite food works far better than any other", dev.primordia.core.companion.CompanionRules.befriendChance(true, false, 6, 0)
                > 2 * dev.primordia.core.companion.CompanionRules.befriendChance(false, true, 6, 0) && CR != null);
        check("a filling meal counts more than a snack", dev.primordia.core.companion.CompanionRules.befriendChance(false, true, 8, 0)
                > dev.primordia.core.companion.CompanionRules.befriendChance(false, true, 2, 0));
        check("one snack rarely wins a creature over", dev.primordia.core.companion.CompanionRules.befriendChance(false, false, 1, 0) < 0.06);
        check("patient feeding still works in the end", dev.primordia.core.companion.CompanionRules.befriendChance(false, false, 1, 12) == 1.0);
    }

    // ---- playing as your creature ------------------------------------------------------------------------

    static void bodyRules() {
        var R = dev.primordia.core.progress.DietRules.class;
        var omni = dev.primordia.core.progress.Diet.OMNIVORE;
        var herb = dev.primordia.core.progress.Diet.HERBIVORE;
        check("right food for a specialist costs nothing", dev.primordia.core.progress.DietRules.hungerPenalty(herb, true, 8) == 0 && R != null);
        check("wrong food gives a quarter", dev.primordia.core.progress.DietRules.hungerPenalty(herb, false, 8) == 6);
        check("omnivores get a little less", dev.primordia.core.progress.DietRules.hungerPenalty(omni, true, 8) == 1);
        check("tools without graspers work at 70%", dev.primordia.core.companion.CompanionRules.mineSpeed(false, true, 1) == 0.7);
        check("graspers use tools fully", dev.primordia.core.companion.CompanionRules.mineSpeed(true, true, 1) == 1.0);
        check("strong jaws dig faster bare-handed", dev.primordia.core.companion.CompanionRules.mineSpeed(false, false, 6) > 1.4);
        var lunge = dev.primordia.core.companion.ActiveAbility.LUNGE;
        check("lunge needs bite", lunge.availableWith(Set.of("primordia:bite")) && !lunge.availableWith(Set.of()));
        check("cooldown counts down", lunge.cooldownLeft(100, 130) == 50 && lunge.cooldownLeft(100, 500) == 0);
        check("four ability slots", dev.primordia.core.companion.ActiveAbility.slot(3).isPresent()
                && dev.primordia.core.companion.ActiveAbility.slot(4).isEmpty());
        var spit = dev.primordia.core.companion.ActiveAbility.SPIT;
        check("spit needs a spit gland", spit.availableWith(Set.of(dev.primordia.core.companion.Abilities.SPIT_GLAND))
                && !spit.availableWith(Set.of("primordia:bite")));
        var C = dev.primordia.core.companion.CombatRules.class;
        check("spit is weaker than a bite but never harmless", C != null
                && dev.primordia.core.companion.CombatRules.spitDamage(1) == dev.primordia.core.companion.CombatRules.SPIT_MIN_DAMAGE
                && dev.primordia.core.companion.CombatRules.spitDamage(10) < 10 * dev.primordia.core.companion.CombatRules.LUNGE_DAMAGE
                && dev.primordia.core.companion.CombatRules.spitDamage(10) > dev.primordia.core.companion.CombatRules.spitDamage(4));
        check("big bodies spit faster and further", dev.primordia.core.companion.CombatRules.spitSpeed(3)
                > dev.primordia.core.companion.CombatRules.spitSpeed(0.5));
    }

    static void animatorMatchesOldBehaviour() {
        var rig = new CreatureRig(gravelback(), PARTS);
        var a = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < 40; i++) a.tick(rig.plan(), 0.1, 0, 0, true, 0);
        var m = a.motion(1f);
        check("walking advances the leg cycle", m.cyclePhase() > 0.5);
        check("walking blends to full movement", m.moving() > 0.95);
        var idle = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < 40; i++) idle.tick(rig.plan(), 0, 0, 0, true, 0);
        check("standing still doesn't step", idle.motion(1f).cyclePhase() == 0 && idle.motion(1f).moving() < 0.01);
        var turn = new dev.primordia.core.anim.RigAnimator();
        for (int i = 0; i < 10; i++) turn.tick(rig.plan(), 0.1, 0, 0, true, 10);
        check("turning bends the spine", Math.abs(turn.motion(1f).bend()) > 0.05);
        var step = new dev.primordia.core.anim.RigAnimator();
        step.tick(rig.plan(), 0, 0, 0.5, true, 0);
        check("a step up is smoothed", step.stepOffset(1f) < -0.1);
    }

    static void bodyGaps() {
        var C = dev.primordia.core.companion.CompanionRules.class;
        check("claws dig soft blocks like a stone shovel", dev.primordia.core.companion.CompanionRules.mineSpeed(false, false, 1, true, true) == 4.0 && C != null);
        check("claws help a little on hard blocks", dev.primordia.core.companion.CompanionRules.mineSpeed(false, false, 1, true, false) == 1.5);
        check("claws don't change tool speed", dev.primordia.core.companion.CompanionRules.mineSpeed(true, true, 1, true, true) == 1.0);
        var arm = new PartPlacement("primordia:arm_grasper", 0.7, 100, Vec3.ZERO, 1, true);
        var none = RealParts.species(1, 3, 1).withParts(List.of());
        check("a pair of arms is two hands, one arm one, a mouth none", dev.primordia.core.companion.CompanionRules.hands(none.withParts(List.of(arm)), RealParts.PARTS) == 2
                && dev.primordia.core.companion.CompanionRules.hands(none.withParts(List.of(new PartPlacement("primordia:arm_grasper", 0.7, 100, Vec3.ZERO, 1, false))), RealParts.PARTS) == 1
                && dev.primordia.core.companion.CompanionRules.hands(none, RealParts.PARTS) == 0);
        check("short legs step like a player", dev.primordia.core.companion.CompanionRules.stepHeight(0.5) == 0.6);
        check("long legs step a full block", dev.primordia.core.companion.CompanionRules.stepHeight(0.9) == 1.0);
        check("legless bodies step like a player", dev.primordia.core.companion.CompanionRules.stepHeight(0) == 0.6);

        Genome g = decorated();
        CreatureRig rig = new CreatureRig(g, PARTS);
        var pose = rig.pose(new CreatureRig.Motion(0.3, 1, 0.4, 1), CreatureRig.FLAT);
        var plates = dev.primordia.core.anim.BodyMesher.armour(rig, pose);
        var S = dev.primordia.core.anim.BodyMesher.ArmourSlot.class;
        for (var slot : S.getEnumConstants()) {
            check("armour has " + slot + " plates", plates.stream().anyMatch(p -> p.slot() == slot));
        }
        Vec3 head = pose.spine().get(pose.spine().size() - 1);
        double helmetZ = plates.stream().filter(p -> p.slot() == dev.primordia.core.anim.BodyMesher.ArmourSlot.HEAD).mapToDouble(p -> p.box().center().z()).max().orElse(-9);
        double chestZ = plates.stream().filter(p -> p.slot() == dev.primordia.core.anim.BodyMesher.ArmourSlot.CHEST).mapToDouble(p -> p.box().center().z()).max().orElse(9);
        check("the helmet sits at the head end", helmetZ > chestZ && Math.abs(helmetZ - head.z()) < 0.5);
        var body = dev.primordia.core.anim.BodyMesher.build(g, PARTS, rig, pose);
        check("plates are bigger than the boxes they cover", plates.stream().filter(p -> p.slot() == dev.primordia.core.anim.BodyMesher.ArmourSlot.LEGS)
                .allMatch(p -> body.stream().anyMatch(b -> b.center().distanceTo(p.box().center()) < 1e-6 && p.box().hx() > b.hx())));
        Genome noLegs = g.withParts(g.parts().stream().filter(p -> !p.partId().contains("leg")).toList());
        CreatureRig rig2 = new CreatureRig(noLegs, PARTS);
        var p2 = dev.primordia.core.anim.BodyMesher.armour(rig2, rig2.pose(0, CreatureRig.FLAT));
        check("a legless body wears leggings on its rear", p2.stream().anyMatch(p -> p.slot() == dev.primordia.core.anim.BodyMesher.ArmourSlot.LEGS));
    }

    static void armsMove() {
        Genome g = gravelback();
        Genome clawed = g.withParts(new java.util.ArrayList<>(g.parts()) {{ add(place("primordia:arm_claw", 0.8, 90, 1.0, true)); }});
        CreatureRig rig = new CreatureRig(clawed, PARTS);
        var M = CreatureRig.Motion.class;
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        var pose = rig.pose(still, CreatureRig.FLAT);
        int bodyOnly = dev.primordia.core.anim.BodyMesher.build(g, PARTS, new CreatureRig(g, PARTS), pose).size();
        var a = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, still, 0);
        // 2 arms x (upper + fore + paw + 3 claws x 2) = 2 x 9
        check("claw arms have a paw and three two-part claws (" + (a.size() - bodyOnly) + ")", a.size() - bodyOnly == 18 && M != null);
        var walkA = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, new CreatureRig.Motion(0.25, 1, 0, 1), 0);
        var walkB = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, new CreatureRig.Motion(0.75, 1, 0, 1), 0);
        double moved = 0;
        for (int i = bodyOnly; i < walkA.size(); i++) moved = Math.max(moved, walkA.get(i).center().distanceTo(walkB.get(i).center()));
        check("arms swing while walking", moved > 0.05);
        var idleA = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, new CreatureRig.Motion(0, 0, 0, 0), 0);
        var idleB = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, new CreatureRig.Motion(0, 1.2, 0, 0), 0);
        double sway = 0;
        for (int i = bodyOnly; i < idleA.size(); i++) sway = Math.max(sway, idleA.get(i).center().distanceTo(idleB.get(i).center()));
        check("arms sway when standing still", sway > 0.005 && sway < moved);
        var strike = dev.primordia.core.anim.BodyMesher.build(clawed, PARTS, rig, pose, still, 0.5);
        double restZ = idleA.subList(bodyOnly, idleA.size()).stream().mapToDouble(b -> b.center().z()).max().orElse(0);
        double strikeZ = strike.subList(bodyOnly, strike.size()).stream().mapToDouble(b -> b.center().z()).max().orElse(0);
        check("an attack reaches the claws forward", strikeZ > restZ + 0.05);
        var grip0 = dev.primordia.core.anim.BodyMesher.armAngles(null, 0.3, 0).grip();
        var grip1 = dev.primordia.core.anim.BodyMesher.armAngles(null, 0.9, 0).grip();
        check("the grip opens then snaps shut during an attack", grip0 < 0.25 && grip1 > 0.9);
        for (String id : new String[]{"primordia:arm_pincer", "primordia:arm_grasper"}) {
            Genome other = g.withParts(new java.util.ArrayList<>(g.parts()) {{ add(place(id, 0.8, 90, 1.0, true)); }});
            CreatureRig r = new CreatureRig(other, PARTS);
            check(id + " has its own hand shape", dev.primordia.core.anim.BodyMesher.build(other, PARTS, r, r.pose(still, CreatureRig.FLAT), still, 0).size() - bodyOnly
                    != a.size() - bodyOnly);
        }
    }

    // ---- combat feel ------------------------------------------------------------------------------------------

    static void stealthRules() {
        var R = dev.primordia.core.companion.StealthRules.class;
        double small = dev.primordia.core.companion.StealthRules.visibility(2, dev.primordia.core.companion.CombatRules.MIN_SCALE, 15, false);
        double big = dev.primordia.core.companion.StealthRules.visibility(2, dev.primordia.core.companion.CombatRules.MAX_SCALE, 15, false);
        check("small bodies hide better than big ones", small < big && R != null);
        check("the dark helps you hide", dev.primordia.core.companion.StealthRules.visibility(2, 1, 3, false)
                < dev.primordia.core.companion.StealthRules.visibility(2, 1, 15, false));
        check("creeping shows more than keeping still", dev.primordia.core.companion.StealthRules.visibility(2, 1, 15, true)
                > dev.primordia.core.companion.StealthRules.visibility(2, 1, 15, false));
        boolean bounded = true;
        for (int lv = 0; lv <= 6; lv++) for (double sc = 0.1; sc < 3; sc += 0.1) for (int l = 0; l <= 15; l++) for (boolean m : new boolean[]{false, true}) {
            double v = dev.primordia.core.companion.StealthRules.visibility(lv, sc, l, m);
            bounded &= v >= 0.06 && v <= 0.6;
        }
        check("visibility stays between 6% and 60%", bounded);
        boolean levelsHelp = true;
        for (int lv = 1; lv < 5; lv++) levelsHelp &= dev.primordia.core.companion.StealthRules.visibility(lv + 1, 1, 15, false)
                < dev.primordia.core.companion.StealthRules.visibility(lv, 1, 15, false);
        check("each stealth level lets you get closer (Spore's Sneak 1 to 5)", levelsHelp);
        check("stealth level is capped at 5", dev.primordia.core.companion.StealthRules.level(8) == 5 && dev.primordia.core.companion.StealthRules.level(0) == 0);
        near("a zombie (35 range) spots a still, lit, normal-size level 1 hider at 14 blocks",
                dev.primordia.core.companion.StealthRules.spotRange(35, dev.primordia.core.companion.StealthRules.visibility(1, 1, 15, false)), 14);
        near("...and a level 5 hider at 5.25 blocks",
                dev.primordia.core.companion.StealthRules.spotRange(35, dev.primordia.core.companion.StealthRules.visibility(5, 1, 15, false)), 5.25);
        check("anything right next to you still notices", dev.primordia.core.companion.StealthRules.spotRange(16, 0.08) == 2.0);

        var S = dev.primordia.core.companion.StealthRules.Change.class;
        var s = new dev.primordia.core.companion.StealthRules.State();
        long t = 1000;
        int ticks = 0;
        while (s.tick(true, true, false, t++) != dev.primordia.core.companion.StealthRules.Change.HIDDEN && ticks < 100) ticks++;
        check("hides after the fade time", s.hidden() && ticks + 1 == dev.primordia.core.companion.StealthRules.FADE_TICKS && S != null);
        check("standing up reveals", s.tick(true, false, false, t++) == dev.primordia.core.companion.StealthRules.Change.REVEALED);
        check("standing up has no cooldown", !s.blocked(t));
        var s2 = new dev.primordia.core.companion.StealthRules.State();
        for (int i = 0; i < 10; i++) s2.tick(true, true, false, t);
        check("sprinting breaks the fade", s2.tick(true, true, true, t) == dev.primordia.core.companion.StealthRules.Change.NONE && s2.fade() == 0);
        check("no ability, no hiding", new dev.primordia.core.companion.StealthRules.State().tick(false, true, false, t)
                == dev.primordia.core.companion.StealthRules.Change.NONE);
        for (int i = 0; i < 40; i++) s.tick(true, true, false, t);
        check("an ambush reveals", s.hidden() && s.reveal(dev.primordia.core.companion.StealthRules.Reveal.STRUCK, t) && !s.hidden());
        int waited = 0;
        while (s.tick(true, true, false, ++t) != dev.primordia.core.companion.StealthRules.Change.HIDDEN && waited < 1000) waited++;
        check("after an ambush you wait out the cooldown before hiding again",
                waited >= dev.primordia.core.companion.StealthRules.REVEAL_COOLDOWN_TICKS);
        var s3 = new dev.primordia.core.companion.StealthRules.State();
        s3.tick(true, true, false, t);
        s3.reveal(dev.primordia.core.companion.StealthRules.Reveal.HURT, t);
        check("getting hurt while fading blocks hiding for a while", s3.blocked(t + 1) && s3.fade() == 0);
        check("an ambush beats a bite on its own", dev.primordia.core.companion.StealthRules.AMBUSH_MULTIPLIER
                > dev.primordia.core.companion.CompanionRules.BITE_MULTIPLIER);
    }

    static void combatRules() {
        var C = dev.primordia.core.companion.CombatRules.class;
        double small = dev.primordia.core.companion.CombatRules.MIN_SCALE, big = dev.primordia.core.companion.CombatRules.MAX_SCALE;
        check("small bodies keep vanilla reach", dev.primordia.core.companion.CombatRules.reachBonus(small) == 0 && C != null);
        check("player-sized bodies keep vanilla reach", dev.primordia.core.companion.CombatRules.reachBonus(1.0) == 0);
        check("big bodies reach up to a block further", dev.primordia.core.companion.CombatRules.reachBonus(big) > 0.9
                && dev.primordia.core.companion.CombatRules.reachBonus(big) <= 1.0);
        check("big bodies resist knockback, but never fully", dev.primordia.core.companion.CombatRules.knockbackResistance(big) > 0.3
                && dev.primordia.core.companion.CombatRules.knockbackResistance(big) < 0.5
                && dev.primordia.core.companion.CombatRules.knockbackResistance(small) == 0);
        check("small bodies lunge faster than big ones", dev.primordia.core.companion.CombatRules.lungeSpeed(small)
                > dev.primordia.core.companion.CombatRules.lungeSpeed(big));
        check("lunge never dives into the ground", dev.primordia.core.companion.CombatRules.lungeLift(-1) > 0);
        check("roar reaches 6 to 10 blocks", dev.primordia.core.companion.CombatRules.roarRadius(small) == 6
                && Math.abs(dev.primordia.core.companion.CombatRules.roarRadius(big) - 10) < 1e-9);
        check("roar push fades to nothing at the edge", dev.primordia.core.companion.CombatRules.roarPush(1, 10, 10) == 0
                && dev.primordia.core.companion.CombatRules.roarPush(1, 0, 8) > dev.primordia.core.companion.CombatRules.roarPush(1, 4, 8));
        check("dash in the air is weaker", dev.primordia.core.companion.CombatRules.dashSpeed(false)
                < dev.primordia.core.companion.CombatRules.dashSpeed(true));
        check("shake stays small", dev.primordia.core.companion.CombatRules.shakeDegrees(1, 0, 10) <= 2.0
                && dev.primordia.core.companion.CombatRules.shakeDegrees(1, 10, 10) == 0);
        check("a clock set back stops a shake", dev.primordia.core.companion.CombatRules.shakeDegrees(1, -200, 10) == 0);
        check("shake fades", dev.primordia.core.companion.CombatRules.shakeDegrees(0.5, 2, 8)
                < dev.primordia.core.companion.CombatRules.shakeDegrees(0.5, 0, 8));
        check("roar shakes nearby players more than far ones", dev.primordia.core.companion.CombatRules.roarShake(1, 1, 8)
                > dev.primordia.core.companion.CombatRules.roarShake(1, 8, 8)
                && dev.primordia.core.companion.CombatRules.roarShake(1, 13, 8) == 0);
        check("fast legs + sprint stay under the creature chase bonus", dev.primordia.core.companion.CombatRules.PLAYER_SPRINT_BONUS
                < dev.primordia.core.companion.CompanionRules.SPRINT_MULTIPLIER - 1);
        // Against vanilla mobs (zombie 20 health 2 armour, enderman 40 health): player attack = 1 + (stat - 1).
        int starter = dev.primordia.core.companion.CombatRules.hitsToKill(1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(1), 20, 2);
        check("a starter body kills a zombie bare-handed in 6 to 7 hits", starter >= 6 && starter <= 7);
        int fangs = dev.primordia.core.companion.CombatRules.hitsToKill(5, 20, 2);
        check("fangs kill a zombie in about as many hits as an iron sword", fangs >= 4 && fangs <= 5);
        int fangsLunge = dev.primordia.core.companion.CombatRules.hitsToKill(5 * dev.primordia.core.companion.CombatRules.LUNGE_DAMAGE, 20, 2);
        check("a lunge is a strong opener but not a one-shot", fangsLunge >= 3);
        int heavy = dev.primordia.core.companion.CombatRules.hitsToKill(12 * dev.primordia.core.companion.CombatRules.LUNGE_DAMAGE, 40, 0);
        check("even a maxed-out lunge needs two hits on an enderman", heavy >= 2);
        // The body's blow is the blow, and what is held adds a little (Sky, 28 Dec 2026).
        double iron = dev.primordia.core.companion.CombatRules.held(5, false), stone = dev.primordia.core.companion.CombatRules.held(4, false);
        check("a sword adds a tenth of its own, half a point at most", iron == 0.5 && Math.abs(stone - 0.4) < 1e-9 && dev.primordia.core.companion.CombatRules.held(40, false) == 0.5);
        check("nothing with a made weapon on, and never less than nothing", dev.primordia.core.companion.CombatRules.held(5, true) == 0 && dev.primordia.core.companion.CombatRules.held(-1, false) == 0);
        for (double raw = 0; raw <= 40; raw += 0.5) {
            double bare = 1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(raw);
            check("a sword in hand is worth less than a fifth of the body's blow at " + raw, dev.primordia.core.companion.CombatRules.held(20, false) < 0.2 * bare);
            check("a better body never hits less hard at " + raw, dev.primordia.core.companion.CombatRules.playerBodyAttack(raw + 0.5) >= bare - 1);
            // Two blows a second against a sword's 1.6 of 6: from the first day the body does at least as much.
            check("a body beats an iron sword in a bare hand, at " + raw, 2 * (bare + iron) >= 0.7 * 1.6 * 6);
        }
        check("all that is learnt and worn comes to 60% at a boss", dev.primordia.core.companion.CombatRules.learnt(1, 2.5) == 1.6 && Math.abs(1.45 * dev.primordia.core.companion.CombatRules.learnt(1.45, 1.4) - 1.6) < 1e-9
                && dev.primordia.core.companion.CombatRules.learnt(1.6, 1.2) == 1 && dev.primordia.core.companion.CombatRules.learnt(1.6, 0.5) == 0.5);
        double plated = dev.primordia.core.companion.CombatRules.bodyBonusWithGear(8, 15, dev.primordia.core.companion.CombatRules.ARMOUR_OVERLAP);
        check("plated body in iron armour: armour 15 plus 4, not 23", 15 + plated == 19);
        // Tribe playtest (Dec 2026): a jungle body (scythes, beak, spines, horns: attack 20) three-shot a rival chief
        // with a stone sword. Part attack past a set of fangs now counts at half, up to a cap.
        check("a weak body has a floor to stand on, gone by fangs", dev.primordia.core.companion.CombatRules.playerBodyAttack(4) == 4
                && dev.primordia.core.companion.CombatRules.playerBodyAttack(2) == 3 && dev.primordia.core.companion.CombatRules.playerBodyAttack(-1) == 2);
        check("body attack past fangs counts at half", dev.primordia.core.companion.CombatRules.playerBodyAttack(6) == 5);
        check("a maxed-out body punches no harder than a netherite sword",
                1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(39) <= 8);
        double strongHit = 1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(19) + stone;
        check("a strong body with a stone sword hits like a netherite sword, not 21 (" + strongHit + ")", strongHit >= 8 && strongHit <= 10);
        double smallChief = 10 * dev.primordia.core.companion.CombatRules.WILD_HEALTH_MULTIPLIER;
        double chiefHealth = smallChief + dev.primordia.core.tribe.RivalRules.chiefHealthBonus(smallChief, false);
        double chiefArmour = dev.primordia.core.tribe.RivalRules.chiefArmourBonus(0, false);
        check("a small-bodied chief still has the floor health and armour", chiefHealth == dev.primordia.core.tribe.RivalRules.CHIEF_MIN_HEALTH && chiefArmour == dev.primordia.core.tribe.RivalRules.CHIEF_MIN_ARMOUR);
        check("a big-bodied chief keeps twice its body's health", dev.primordia.core.tribe.RivalRules.chiefHealthBonus(320, false) == 320
                && dev.primordia.core.tribe.RivalRules.chiefArmourBonus(8, false) == 0);
        int critHits = dev.primordia.core.companion.CombatRules.hitsToKill(strongHit * 1.5, chiefHealth, chiefArmour);
        int plainHits = dev.primordia.core.companion.CombatRules.hitsToKill(strongHit, chiefHealth, chiefArmour);
        check("the strongest body needs 6+ crits or 8+ plain sword hits on a chief (" + critHits + "/" + plainHits + ")",
                critHits >= 6 && plainHits >= 8);
        check("cooldowns: lunge < dash < roar", dev.primordia.core.companion.ActiveAbility.LUNGE.cooldownTicks
                < dev.primordia.core.companion.ActiveAbility.DASH.cooldownTicks
                && dev.primordia.core.companion.ActiveAbility.DASH.cooldownTicks < dev.primordia.core.companion.ActiveAbility.ROAR.cooldownTicks);
    }

    static void socialPath() {
        var S = dev.primordia.core.social.SocialRules.class;
        check("impress quality 0.75 at -5 (floor)", dev.primordia.core.social.SocialRules.quality(0, 5) == 0.75 && S != null);
        check("impress quality 1.0 at equal power", dev.primordia.core.social.SocialRules.quality(3, 3) == 1.0);
        check("impress quality 1.5 at +5 and capped", dev.primordia.core.social.SocialRules.quality(6, 1) == 1.5
                && dev.primordia.core.social.SocialRules.quality(6, 0) == 1.5 && dev.primordia.core.social.SocialRules.quality(0, 6) == 0.75);
        int liked = dev.primordia.core.social.SocialRules.match(1.0, true);
        check("a liked match is worth 51", liked == 51);
        int plain = dev.primordia.core.social.SocialRules.match(1.0, false);
        check("three plain matches win a creature, like Spore's short routine", 3 * plain >= 100 && 2 * plain < 100);
        int weak = dev.primordia.core.social.SocialRules.match(0.75, false);
        check("even a weak body needs at most four", 4 * weak >= 100);
        check("calm alone takes about half a minute", 100 / dev.primordia.core.social.SocialRules.CALM_PER_SECOND <= 40);
        check("two liked matches reach 100", 2 * liked >= 100 && liked < 100);
        int alpha = dev.primordia.core.social.SocialRules.goal(true), usual = dev.primordia.core.social.SocialRules.goal(false);
        check("an alpha takes twice the right answers", alpha == 2 * usual && Math.ceil(alpha / (double) liked) == 2 * Math.ceil(usual / (double) liked) && Math.ceil(alpha / (double) plain) == 2 * Math.ceil(usual / (double) plain));
        check("and stops halfway until it is fed", dev.primordia.core.social.SocialRules.held(alpha, alpha, true) == alpha / 2 && dev.primordia.core.social.SocialRules.held(alpha, alpha, false) == alpha
                && dev.primordia.core.social.SocialRules.held(5, alpha, true) == 5);
        check("disliked displays cost more", dev.primordia.core.social.SocialRules.wrong(true) < dev.primordia.core.social.SocialRules.wrong(false));

        var D = dev.primordia.core.social.Display.class;
        var bare = genome(List.of(place("primordia:leg_stout", 0.5, 90, 1.0, true)));
        var noDisplays = PartLookup.of(Map.of("primordia:leg_stout", new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20,
                new Stats(2, 0.01, 0, 1, 0, 0.02), Set.of(), 0.6)));
        var p0 = dev.primordia.core.social.SocialRules.powers(bare, noDisplays);
        check("every body can call a little", p0.get(dev.primordia.core.social.Display.CALL) == 1 && p0.get(dev.primordia.core.social.Display.DANCE) == 0 && D != null);
        var spiky = PartLookup.of(Map.of("primordia:spikes_back", new PartDefinition("primordia:spikes_back", PartSlot.DETAIL, 6, 25,
                Stats.ZERO, Set.of(), 0.4, dev.primordia.core.progress.Diet.NONE, dev.primordia.core.progress.UnlockRule.NONE,
                new dev.primordia.core.part.PartDisplay("primordia:flare", 2))));
        var lots = genome(List.of(place("primordia:spikes_back", 0.3, 0, 1, true), place("primordia:spikes_back", 0.6, 0, 1, true)));
        check("display power sums over instances and caps at 6",
                dev.primordia.core.social.SocialRules.powers(lots, spiky).get(dev.primordia.core.social.Display.FLARE) == 6);

        var powers = dev.primordia.core.social.SocialRules.powers(lots, spiky);
        var t1 = dev.primordia.core.social.Taste.generate(42, powers, dev.primordia.core.progress.Diet.HERBIVORE);
        var t2 = dev.primordia.core.social.Taste.generate(42, powers, dev.primordia.core.progress.Diet.HERBIVORE);
        check("taste is the same for the same seed", t1.equals(t2));
        boolean shapes = true;
        int flareLiked = 0;
        for (long seed = 0; seed < 200; seed++) {
            var t = dev.primordia.core.social.Taste.generate(seed, powers, dev.primordia.core.progress.Diet.CARNIVORE);
            shapes &= t.likes().size() == 2 && !t.likes().get(0).equals(t.likes().get(1)) && !t.likes().contains(t.dislike());
            shapes &= t.food().contains("beef") || t.food().contains("pork") || t.food().contains("mutton") || t.food().contains("chicken") || t.food().contains("cod");
            if (t.likes(dev.primordia.core.social.Display.FLARE)) flareLiked++;
        }
        check("tastes have two likes and a different dislike, and meat-eaters want meat", shapes);
        check("species like displays they do themselves", flareLiked > 100);

        var R = dev.primordia.core.social.Reputation.class;
        check("reputation bands", dev.primordia.core.social.Reputation.band(-50) == dev.primordia.core.social.Reputation.Band.HOSTILE
                && dev.primordia.core.social.Reputation.band(-10) == dev.primordia.core.social.Reputation.Band.WARY
                && dev.primordia.core.social.Reputation.band(29) == dev.primordia.core.social.Reputation.Band.NEUTRAL
                && dev.primordia.core.social.Reputation.band(30) == dev.primordia.core.social.Reputation.Band.FRIENDLY
                && dev.primordia.core.social.Reputation.band(70) == dev.primordia.core.social.Reputation.Band.ALLIED && R != null);
        check("reputation clamps", dev.primordia.core.social.Reputation.clamp(250) == 100 && dev.primordia.core.social.Reputation.clamp(-250) == -100);

        check("level thresholds", dev.primordia.core.progress.DnaRewards.level(499) == 1 && dev.primordia.core.progress.DnaRewards.level(500) == 2
                && dev.primordia.core.progress.DnaRewards.level(4949) == 4 && dev.primordia.core.progress.DnaRewards.level(4950) == 5 && dev.primordia.core.progress.DnaRewards.level(99999) == 5);
        check("pack slots by level", dev.primordia.core.progress.DnaRewards.packSlots(1) == 2 && dev.primordia.core.progress.DnaRewards.packSlots(3) == 3
                && dev.primordia.core.progress.DnaRewards.packSlots(4) == 4 && dev.primordia.core.progress.DnaRewards.packSlots(5) == 5);
        check("the sixth impress of a species in a day pays half",
                dev.primordia.core.social.SocialRules.impressDna(20, 5) * 2 <= dev.primordia.core.social.SocialRules.impressDna(20, 0));
        // Route parity (0.18): what bonding one species pays, per minute, by each route. Allied takes three
        // impresses (about 3 minutes each), Dominated five kills (about 2 minutes each, 30% dropping a sample).
        // Both pay the Meet rung, their first-time rung, the bond and the repeats.
        int ally = dev.primordia.core.progress.StudyLadder.Rung.IMPRESS.dna + dev.primordia.core.progress.CreatureGoals.BOND_DNA
                + dev.primordia.core.progress.CreatureGoals.ALLY_AT * dev.primordia.core.social.SocialRules.impressDna(20, 0);
        double dominate = dev.primordia.core.progress.StudyLadder.Rung.DEFEAT.dna + dev.primordia.core.progress.CreatureGoals.BOND_DNA
                + dev.primordia.core.progress.CreatureGoals.DOMINATE_AT * (dev.primordia.core.progress.DnaRewards.kill(20, false, true)
                + 0.3 * dev.primordia.core.progress.DnaRewards.DUPLICATE_SAMPLE);
        double ratio = (ally / (3.0 * dev.primordia.core.progress.CreatureGoals.ALLY_AT)) / (dominate / (2.0 * dev.primordia.core.progress.CreatureGoals.DOMINATE_AT));
        check("allying and dominating a species pay within 0.8 to 1.25 a minute of each other (" + ratio + ")", ratio >= 0.8 && ratio <= 1.25);
    }

    // ---- 0.12 editor overhaul: picking, surface drags, symmetry, undo, test pen ------------------------------

    /** Spore-style sculpting: vertebrae, spine bends and per-part Shape values, and the server's limits on them. */
    static void sculpting() {
        var E = dev.primordia.core.genome.GenomeEdits.class;
        Genome g = gravelback();
        // Vertebrae.
        Genome more = dev.primordia.core.genome.GenomeEdits.addVertebra(g, 0.25);
        check("a vertebra can be added", more.segments().size() == 4 && E != null);
        near("a new vertebra takes the body's thickness there", more.segments().get(1).radius(), 0.375, 1e-9);
        check("a vertebra too close to another is refused", dev.primordia.core.genome.GenomeEdits.addVertebra(more, 0.27) == more);
        Genome full = g;
        for (double t : new double[]{0.1, 0.2, 0.3, 0.4, 0.6, 0.7, 0.8, 0.9}) full = dev.primordia.core.genome.GenomeEdits.addVertebra(full, t);
        check("at most 8 vertebrae (" + full.segments().size() + ")", full.segments().size() == 8);
        check("a full spine still validates", GenomeValidator.validate(g, full, PARTS, new PlayerContext(ALL_UNLOCKED, 1000)).isEmpty());
        check("end vertebrae can't be removed", dev.primordia.core.genome.GenomeEdits.removeVertebra(more, 0) == more
                && dev.primordia.core.genome.GenomeEdits.removeVertebra(more, 3) == more);
        check("an inner vertebra can be removed", dev.primordia.core.genome.GenomeEdits.removeVertebra(more, 1).segments().size() == 3);
        Genome slid = dev.primordia.core.genome.GenomeEdits.moveVertebra(more, 1, 0.9);
        check("a slid vertebra stays between its neighbours", slid.segments().get(1).t() < slid.segments().get(2).t());
        check("ends don't slide", dev.primordia.core.genome.GenomeEdits.moveVertebra(more, 0, 0.3) == more);
        // Bending.
        Genome straight = g.withSegments(g.segments().stream().map(s -> new SpineSegment(s.t(), s.radius(), 0)).toList());
        Genome up = dev.primordia.core.genome.GenomeEdits.bendVertebra(straight, 1, 100);
        double headFlat = new CreatureRig(straight, PARTS).spinePoint(1).y() - new CreatureRig(straight, PARTS).spinePoint(0).y();
        double headUp = new CreatureRig(up, PARTS).spinePoint(1).y() - new CreatureRig(up, PARTS).spinePoint(0).y();
        check("bending a vertebra up raises the head (" + String.format("%.2f -> %.2f", headFlat, headUp) + ")", headUp > headFlat + 0.2);
        check("bends are capped", dev.primordia.core.genome.GenomeEdits.bendVertebra(g, 1, 999).segments().get(1).pitchDeg() == dev.primordia.core.genome.GenomeEdits.MAX_PITCH);
        Genome overBent = g.withSegments(List.of(new SpineSegment(0, 0.3, 0), new SpineSegment(0.5, 0.45, 500), new SpineSegment(1, 0.25, 0)));
        check("the server refuses an over-bent spine", GenomeValidator.validate(g, overBent, PARTS, new PlayerContext(ALL_UNLOCKED, 1000))
                .stream().anyMatch(v -> v.code().equals("bad_spine")));
        double[] rise = CreatureRig.spineRise(up);
        check("a bent spine adds height to the size check (" + String.format("%.2f", rise[1] - rise[0]) + ")", rise[1] - rise[0] > 0.2);
        // Part shape.
        var P = dev.primordia.core.genome.PartShape.DEFAULT;
        PartPlacement leg = g.parts().get(0);
        PartPlacement longLeg = leg.withShape(P.withLength(1.5));
        check("shape survives moving, turning, resizing and mirroring",
                dev.primordia.core.genome.GenomeEdits.withSeg(longLeg, 0.3).shape().equals(longLeg.shape())
                        && dev.primordia.core.genome.GenomeEdits.withAngle(longLeg, 80).shape().equals(longLeg.shape())
                        && dev.primordia.core.genome.GenomeEdits.withScale(longLeg, 1.2).shape().equals(longLeg.shape())
                        && dev.primordia.core.genome.GenomeEdits.withMirror(longLeg, false).shape().equals(longLeg.shape())
                        && dev.primordia.core.genome.EditorGeometry.moveTo(longLeg, PartSlot.LEG, new dev.primordia.core.genome.EditorGeometry.Surface(0.4, 90), false).shape().equals(longLeg.shape()));
        List<PartPlacement> ps = new ArrayList<>(g.parts());
        ps.set(0, longLeg);
        ps.set(1, g.parts().get(1).withShape(P.withLength(1.5)));
        Genome tall = g.withParts(ps);
        double legReach = GaitPlanner.extractLegs(tall, PARTS).get(0).reach();
        near("a longer leg reaches further", legReach, 0.6 * 1.5, 1e-9);
        check("longer legs stand the body higher", new CreatureRig(tall, PARTS).bodyHeight() > new CreatureRig(g, PARTS).bodyHeight() + 0.1);
        ps = new ArrayList<>(g.parts());
        ps.set(0, leg.withShape(P.withBend(0.8)));
        ps.set(1, g.parts().get(1).withShape(P.withBend(0.8)));
        Genome crouched = g.withParts(ps);
        check("bent knees stand lower", new CreatureRig(crouched, PARTS).bodyHeight() < new CreatureRig(g, PARTS).bodyHeight() - 0.05);
        ps.set(0, leg.withShape(P.withBend(-0.8)));
        ps.set(1, g.parts().get(1).withShape(P.withBend(-0.8)));
        Genome reversed = g.withParts(ps);
        var normalPose = new CreatureRig(crouched, PARTS).pose(0, CreatureRig.FLAT);
        var revPose = new CreatureRig(reversed, PARTS).pose(0, CreatureRig.FLAT);
        var nl = normalPose.legs().get(0);
        var rl = revPose.legs().get(0);
        double nKnee = nl.knee().z() - (nl.hip().z() + nl.foot().z()) / 2, rKnee = rl.knee().z() - (rl.hip().z() + rl.foot().z()) / 2;
        check("a negative bend flips the knee (" + String.format("%.2f vs %.2f", nKnee, rKnee) + ")", Math.signum(nKnee) == -Math.signum(rKnee) && nKnee != 0);
        check("Shape values clamp to their limits", P.withLength(9).length() == dev.primordia.core.genome.PartShape.MAX_LENGTH
                && P.withYaw(-400).yaw() == -dev.primordia.core.genome.PartShape.MAX_TURN);
        ps = new ArrayList<>(g.parts());
        ps.set(3, g.parts().get(3).withShape(new dev.primordia.core.genome.PartShape(5, 1, 0, 0, 0, 0)));
        check("the server refuses an out-of-range shape", GenomeValidator.validate(g, g.withParts(ps), PARTS, new PlayerContext(ALL_UNLOCKED, 1000))
                .stream().anyMatch(v -> v.code().equals("bad_shape")));
        // Dragging on the head (Sky: moving eyes around was clunky): the face maps to eye height and side.
        var head = new dev.primordia.core.anim.OrientedBox(new Vec3(0, 1, 1), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.3, 0.3, 0.25,
                dev.primordia.core.anim.OrientedBox.Paint.WHITE);
        var high = dev.primordia.core.genome.EditorGeometry.onHead(new Vec3(0.2, 1.25, 1.25), head, PartSlot.EYES);
        var low = dev.primordia.core.genome.EditorGeometry.onHead(new Vec3(0.2, 0.8, 1.25), head, PartSlot.EYES);
        var leftEye = dev.primordia.core.genome.EditorGeometry.onHead(new Vec3(-0.2, 1.0, 1.25), head, PartSlot.EYES);
        check("higher on the face reads as a smaller eye angle (higher eye)", high.angleDeg() < low.angleDeg() && high.angleDeg() < 180);
        check("the left of the face reads as the left side", leftEye.angleDeg() > 180);
        var horn = dev.primordia.core.genome.EditorGeometry.onHead(new Vec3(0.3, 1.0, 1.0), head, PartSlot.DETAIL);
        check("a horn dragged to the head's right side sits on it (" + (int) horn.angleDeg() + ")", Math.abs(horn.angleDeg() - 90) < 5 && horn.seg() >= 0.84);
        var spineLine = List.of(new Vec3(0, 1, -1), new Vec3(0, 1, 1));
        Vec3 aim = dev.primordia.core.genome.EditorGeometry.nearestOnRay(new Vec3(2, 3, 0.5), new Vec3(0, -1, 0), spineLine);
        check("a drag off the body still aims at the nearest spine spot", Math.abs(aim.y() - 1) < 1e-6 && Math.abs(aim.z() - 0.5) < 1e-6);
        check("sculpting is free: no DNA for shape or vertebrae",
                StatCalculator.editCost(g, tall, PARTS) == 0 && StatCalculator.editCost(g, full, PARTS) == 0);
    }

    static void editorManipulation() {
        var G = dev.primordia.core.genome.EditorGeometry.class;
        Genome g = gravelback();
        var rig = new CreatureRig(g, PARTS);
        var pose = rig.pose(0, CreatureRig.FLAT);
        var boxes = dev.primordia.core.anim.BodyMesher.build(g, PARTS, rig, pose);
        int body = pose.spine().size() - 1;
        // A ray straight down onto the middle of the back hits the body (or the spikes standing on it).
        Vec3 mid = pose.spine().get(body / 2);
        var hit = dev.primordia.core.genome.EditorGeometry.raycast(mid.add(new Vec3(0, 5, 0)), new Vec3(0, -1, 0), boxes);
        check("a ray down onto the back hits something", hit != null && hit.point().y() > mid.y() && G != null);
        var miss = dev.primordia.core.genome.EditorGeometry.raycast(new Vec3(10, 10, 10), new Vec3(0, 1, 0), boxes);
        check("a ray pointing away misses", miss == null);
        // Body-only picking: the point on top of the body maps back to the top centre line.
        var bodyHit = dev.primordia.core.genome.EditorGeometry.raycast(mid.add(new Vec3(0, 5, 0)), new Vec3(0, -1, 0), boxes.subList(0, body));
        var top = dev.primordia.core.genome.EditorGeometry.surfaceAt(bodyHit.point(), pose.spine());
        check("top of the body reads as angle ~0 (" + (int) top.angleDeg() + ")", Math.min(top.angleDeg(), 360 - top.angleDeg()) < 5);
        // From the right side (+x) the angle is ~90, from the left ~270.
        var right = dev.primordia.core.genome.EditorGeometry.surfaceAt(mid.add(new Vec3(0.4, 0, 0)), pose.spine());
        var left = dev.primordia.core.genome.EditorGeometry.surfaceAt(mid.add(new Vec3(-0.4, 0, 0)), pose.spine());
        check("sides read as 90 and 270 (" + (int) right.angleDeg() + ", " + (int) left.angleDeg() + ")",
                Math.abs(right.angleDeg() - 90) < 5 && Math.abs(left.angleDeg() - 270) < 5);
        // Symmetry: near the top it snaps to the centre and stays single; at the side it mirrors unless asked not to.
        var spikes = place("primordia:spikes_back", 0.5, 90, 1, true);
        var snapped = dev.primordia.core.genome.EditorGeometry.moveTo(spikes, PartSlot.DETAIL, new dev.primordia.core.genome.EditorGeometry.Surface(0.4, 350), false);
        check("dropped near the top centre: snaps to 0 and is single", snapped.angleDeg() == 0 && !snapped.mirror() && snapped.seg() == 0.4);
        var side = dev.primordia.core.genome.EditorGeometry.moveTo(spikes, PartSlot.DETAIL, new dev.primordia.core.genome.EditorGeometry.Surface(0.6, 250), false);
        check("dropped on the left side: mirrored, kept on the right (" + side.angleDeg() + ")", side.mirror() && Math.abs(side.angleDeg() - 110) < 1e-6);
        var one = dev.primordia.core.genome.EditorGeometry.moveTo(spikes, PartSlot.DETAIL, new dev.primordia.core.genome.EditorGeometry.Surface(0.6, 250), true);
        check("with the one-side key it stays where dropped, unmirrored", !one.mirror() && Math.abs(one.angleDeg() - 250) < 1e-6);
        var leg = dev.primordia.core.genome.EditorGeometry.moveTo(place("primordia:leg_stout", 0.2, 90, 1, true), PartSlot.LEG,
                new dev.primordia.core.genome.EditorGeometry.Surface(0.35, 10), false);
        check("legs only slide along the spine and stay paired", leg.angleDeg() == 90 && leg.mirror() && leg.seg() == 0.35);
        // Spine edits stay within the limits.
        Genome fat = dev.primordia.core.genome.GenomeEdits.scaleRadiusAt(g, 0.5, 10);
        check("fattening is capped at the max radius", fat.segments().get(1).radius() == dev.primordia.core.genome.GenomeEdits.MAX_RADIUS
                && fat.segments().get(0).radius() > g.segments().get(0).radius());
        check("stretch is capped", dev.primordia.core.genome.GenomeEdits.stretch(g, 10).spineLength() == dev.primordia.core.genome.GenomeEdits.MAX_LENGTH
                && dev.primordia.core.genome.GenomeEdits.stretch(g, 0.01).spineLength() == dev.primordia.core.genome.GenomeEdits.MIN_LENGTH);
        // Undo and redo.
        var h = new dev.primordia.core.editor.History<Genome>();
        Genome a = g, b = dev.primordia.core.genome.GenomeEdits.stretch(g, 1.2), c = dev.primordia.core.genome.GenomeEdits.stretch(b, 1.2);
        h.record(a);
        h.record(b);
        check("undo twice returns to the start", h.undo(h.undo(c)) == a && !h.canUndo());
        check("redo after undo goes forward", h.redo(a) == b && h.redo(b) == c && !h.canRedo());
        h.undo(c);
        h.record(b);
        check("a new edit clears redo", !h.canRedo());
        // Test pen: walks at the stat speed, turns, jumps and stays on the floor.
        var pen = new dev.primordia.core.anim.TestPen();
        for (int i = 0; i < 20; i++) pen.update(0.05, 1, 0, false, 0.1, 1.0, 2);
        check("pen walks about 4.3 blocks a second at speed 0.1 (" + String.format("%.2f", pen.z) + ")", Math.abs(pen.z - 4.3) < 0.1);
        for (int i = 0; i < 200; i++) pen.update(0.05, 1, 0, false, 0.3, 1.0, 2);
        check("the floor's edge stops it", pen.z <= dev.primordia.core.anim.TestPen.HALF_SIZE);
        double peak = 0;
        pen.update(0.05, 0, 0, true, 0.1, 1.2, 2);
        for (int i = 0; i < 40; i++) { pen.update(0.05, 0, 0, false, 0.1, 1.2, 2); peak = Math.max(peak, pen.y); }
        check("jump height follows the jump stat (" + String.format("%.2f", peak) + ")", Math.abs(peak - 1.2) < 0.25 && pen.y == 0);
    }

    // ---- 0.12.0 one hook per part -----------------------------------------------------------------------

    // ---- 0.17 lineage marks ----------------------------------------------------------------------------------

    // ---- part tiers (density check gap 1) -----------------------------------------------------------------

    static void partTiers() {
        PartDefinition claw = PARTS.get("primordia:arm_claw").orElseThrow();
        var shellStats = new Stats(4, -0.01, 0, 4, 0, 0);
        PartDefinition shell = new PartDefinition("primordia:body_shell", PartSlot.BODY, 10, 65, shellStats, Set.of(), 0.4);
        var lines = new java.util.LinkedHashMap<String, PartDefinition>();
        lines.putAll(dev.primordia.core.part.PartTiers.expand(claw, 3));
        lines.putAll(dev.primordia.core.part.PartTiers.expand(shell, 3));
        lines.putAll(dev.primordia.core.part.PartTiers.expand(PARTS.get("primordia:arm_grasper").orElseThrow(), 1));
        PartLookup tiers = PartLookup.of(lines);
        check("three tiers per line", lines.containsKey("primordia:arm_claw_2") && lines.containsKey("primordia:arm_claw_3")
                && !lines.containsKey("primordia:arm_grasper_2"));
        PartDefinition t2 = lines.get("primordia:arm_claw_2"), t3 = lines.get("primordia:arm_claw_3");
        var mixed = new java.util.ArrayList<>(lines.values());
        java.util.Collections.reverse(mixed);
        var rows = dev.primordia.core.part.PartTiers.lines(mixed);
        check("the editor lists a part's tiers in one row, lowest first", rows.size() == 3
                && rows.stream().allMatch(r -> dev.primordia.core.part.PartTiers.tierOf(r.get(0).id()) == 1)
                && rows.stream().mapToInt(java.util.List::size).sum() == lines.size()
                && rows.stream().filter(r -> r.get(0).id().endsWith("arm_claw")).findFirst().orElseThrow().size() == 4);
        check("tier ids parse", dev.primordia.core.part.PartTiers.tierOf("primordia:arm_claw_3") == 3
                && dev.primordia.core.part.PartTiers.baseOf("primordia:arm_claw_3").equals("primordia:arm_claw")
                && dev.primordia.core.part.PartTiers.tierOf("primordia:mouth_tusks") == 1);
        check("higher tiers hit harder", t2.stats().attack() > claw.stats().attack() && t3.stats().attack() > t2.stats().attack());
        check("one complexity a tier, dearer DNA", t3.complexity() == claw.complexity() + 2 && t2.cost() > claw.cost() && t3.cost() > t2.cost());
        check("drawbacks don't grow", lines.get("primordia:body_shell_3").stats().speed() == -0.01
                && lines.get("primordia:body_shell_3").stats().defence() > 4);
        check("tiers keep abilities and moves", t3.abilities().equals(claw.abilities()) && t3.slot() == claw.slot());
        check("a tier is refined, not dug up", t2.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.REFINE
                && t2.unlock().where().equals("primordia:arm_claw") && t2.unlock().hint().equals("Find arm claw again"));

        // Finding: new part first, then each repeat refines one tier, then nothing.
        java.util.Set<String> have = new java.util.HashSet<>();
        var find = (java.util.function.Function<String, String>) id -> dev.primordia.core.part.PartTiers.onFind(id, have, tiers).orElse("none");
        check("first find is tier I", find.apply("primordia:arm_claw").equals("primordia:arm_claw"));
        check("a tier III sample with nothing owned still gives tier I", find.apply("primordia:arm_claw_3").equals("primordia:arm_claw"));
        have.add("primordia:arm_claw");
        check("a repeat find refines to II", find.apply("primordia:arm_claw").equals("primordia:arm_claw_2"));
        have.add("primordia:arm_claw_2");
        check("then to III", find.apply("primordia:arm_claw").equals("primordia:arm_claw_3"));
        have.add("primordia:arm_claw_3");
        check("a full line gives nothing", find.apply("primordia:arm_claw").equals("none")
                && !dev.primordia.core.part.PartTiers.worthFinding("primordia:arm_claw", have, tiers));
        have.add("primordia:arm_grasper");
        check("an untiered part found twice gives nothing", find.apply("primordia:arm_grasper").equals("none"));

        // Ability levels follow the best tier on the body.
        Genome one = genome(List.of(place("primordia:arm_claw", 0.8, 90, 1, true), place("primordia:mouth_crusher", 1, 0, 1, false)));
        Genome best = genome(List.of(place("primordia:arm_claw", 0.8, 90, 1, true), place("primordia:arm_claw_3", 0.6, 90, 1, true)));
        PartLookup both = id -> tiers.get(id).or(() -> PARTS.get(id));
        check("tier I gives level 1", StatCalculator.profile(one, both).level("primordia:dig") == 1
                && StatCalculator.profile(one, both).level("primordia:bite") == 1
                && StatCalculator.profile(one, both).level("primordia:glide") == 0);
        check("the best tier sets the level", StatCalculator.profile(best, both).level("primordia:dig") == 3);
        check("levels shorten cooldowns and add power", dev.primordia.core.part.PartTiers.cooldownShare(3) < dev.primordia.core.part.PartTiers.cooldownShare(1)
                && Math.abs(dev.primordia.core.part.PartTiers.power(2) - 1.2) < 1e-9 && dev.primordia.core.part.PartTiers.power(9) == dev.primordia.core.part.PartTiers.power(dev.primordia.core.part.PartTiers.MAX)
                && Math.abs(dev.primordia.core.part.PartTiers.power(4) - 1.6) < 1e-9);

        // Every stat part has three tiers; ears, antennae, barbels, eyes and head and torso forms have none (tiers spec), nor do gills, lungs, slime and lures: a body has them or it hasn't.
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/primordia/parts"))) {
            var all = files.filter(f -> f.toString().endsWith(".json")).toList();
            var looks = java.util.regex.Pattern.compile("(antennae|detail_antennae|chin_barbels|ear_plates|ears_.*|eyes_.*|head_.*|torso_.*|kit_home_.*|gill_slits|lung_sac|slime_skin|side_line|lure_light|axolotl_gills|warden_horns|warden_chest|wither_heads|bee_stinger|mooshroom_caps|fox_brush|woolly_fleece|strider_bristles|hoglin_mane|golem_fists|ender_arms)\\.json");
            boolean right = true;
            int tiered = 0;
            for (var f : all) {
                int t;
                try { t = jsonInt(java.nio.file.Files.readString(f), "tiers"); } catch (java.io.IOException e) { t = -1; }
                boolean look = looks.matcher(f.getFileName().toString()).matches();
                // A planet's family has one tier: its apex gives each part once, and a first pays once. Ships teach on, so theirs have three.
                try { if (planetPart(java.nio.file.Files.readString(f)) && !java.nio.file.Files.readString(f).contains("\"space\"")) { right &= t == 0; continue; } } catch (java.io.IOException e) { right = false; }
                right &= look ? t == 0 : t == 3;
                if (t == 3) tiered++;
            }
            check("stat parts have three tiers, looks and forms none (" + tiered + " of " + all.size() + ")", right && tiered >= 50);
        } catch (java.io.IOException e) {
            check("part files readable", false);
        }
    }

    static void partCategories() {
        var C = dev.primordia.core.part.PartCategories.Category.class;
        var cat = (java.util.function.Function<String, dev.primordia.core.part.PartCategories.Category>) id ->
                dev.primordia.core.part.PartCategories.of(PARTS.get(id).orElseThrow());
        check("mouths, legs, arms, wings and fins by slot", cat.apply("primordia:mouth_crusher") == dev.primordia.core.part.PartCategories.Category.MOUTHS
                && cat.apply("primordia:leg_fast") == dev.primordia.core.part.PartCategories.Category.LEGS
                && cat.apply("primordia:arm_claw") == dev.primordia.core.part.PartCategories.Category.ARMS
                && cat.apply("primordia:wing_membrane") == dev.primordia.core.part.PartCategories.Category.WINGS
                && cat.apply("primordia:fin_tail") == dev.primordia.core.part.PartCategories.Category.FINS);
        check("spikes with only defence are armour", cat.apply("primordia:spikes_back") == dev.primordia.core.part.PartCategories.Category.ARMOUR);
        PartDefinition horn = new PartDefinition("primordia:horn_single", PartSlot.DETAIL, 5, 35, new Stats(0, 0, 2, 0, 0, 0), Set.of(), 0.4);
        PartDefinition ears = new PartDefinition("primordia:ears_long", PartSlot.DETAIL, 2, 5, new Stats(0, 0, 0, 0, 1, 0), Set.of(), 0.3);
        PartDefinition dome = new PartDefinition("primordia:head_dome", PartSlot.DETAIL, 6, 40, new Stats(0, 0, 0, 2, 0, 0), Set.of(), 0.3);
        check("a horn is a weapon, ears have their own list, and so do head shapes", dev.primordia.core.part.PartCategories.of(horn) == dev.primordia.core.part.PartCategories.Category.WEAPONS
                && dev.primordia.core.part.PartCategories.of(ears) == dev.primordia.core.part.PartCategories.Category.EARS
                && dev.primordia.core.part.PartCategories.of(dome) == dev.primordia.core.part.PartCategories.Category.HEAD);
        List<PartDefinition> all = new ArrayList<>();
        for (String id : List.of("primordia:leg_stout", "primordia:leg_fast", "primordia:mouth_crusher", "primordia:spikes_back", "primordia:wing_membrane"))
            all.add(PARTS.get(id).orElseThrow());
        all.add(horn);
        java.util.function.Function<String, String> name = id -> id.substring(id.indexOf(':') + 1).replace('_', ' ');
        check("all shows everything", dev.primordia.core.part.PartCategories.filter(all, dev.primordia.core.part.PartCategories.Category.ALL, "", "", name).size() == all.size());
        check("legs shows the two legs", dev.primordia.core.part.PartCategories.filter(all, dev.primordia.core.part.PartCategories.Category.LEGS, "", "", name).size() == 2);
        check("search finds by name, any case", dev.primordia.core.part.PartCategories.filter(all, dev.primordia.core.part.PartCategories.Category.ALL, "", "CRUSH", name).size() == 1);
        check("the ability filter keeps parts that give it", dev.primordia.core.part.PartCategories.filter(all, dev.primordia.core.part.PartCategories.Category.ALL, "primordia:sprint", "", name)
                .equals(List.of(PARTS.get("primordia:leg_fast").orElseThrow())));
        PartDefinition hide = new PartDefinition("primordia:mammoth_pelt", PartSlot.BODY, 6, 40, Stats.ZERO, Set.of(), 0.3, null,
                new dev.primordia.core.progress.UnlockRule(dev.primordia.core.progress.UnlockRule.Type.NONE, "primordia:is_brumal", 0));
        check("a part of another planet's apex is from space, a home one isn't", dev.primordia.core.part.PartCategories.fromSpace(hide) && !dev.primordia.core.part.PartCategories.fromSpace(horn));
        check("abilities listed for the filter", dev.primordia.core.part.PartCategories.abilities(all).contains("primordia:glide"));
        check("every category has a title", java.util.Arrays.stream(C.getEnumConstants()).allMatch(c -> !c.title.isEmpty()));
        String lang;
        try { lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json")); }
        catch (java.io.IOException e) { lang = ""; }
        final String l = lang;
        check("every category name is in the lang file", java.util.Arrays.stream(C.getEnumConstants()).allMatch(c -> l.contains("\"primordia.ui." + c.key() + "\"")));
    }

    static void lineageMarks() {
        var L = dev.primordia.core.lineage.LineageRules.class;
        var M = dev.primordia.core.lineage.LineageRules.Mark.class;
        check("65% plants makes a Grazer", L != null && M != null && dev.primordia.core.lineage.LineageRules.tidePool(new dev.primordia.core.tidepool.FoodLog(65, 35))
                == dev.primordia.core.lineage.LineageRules.Mark.GRAZER);
        check("65% meat makes a Stalker", dev.primordia.core.lineage.LineageRules.tidePool(new dev.primordia.core.tidepool.FoodLog(30, 70))
                == dev.primordia.core.lineage.LineageRules.Mark.STALKER);
        check("a mix makes a Forager", dev.primordia.core.lineage.LineageRules.tidePool(new dev.primordia.core.tidepool.FoodLog(50, 50))
                == dev.primordia.core.lineage.LineageRules.Mark.FORAGER);
        check("the Creature mark is the play style", dev.primordia.core.lineage.LineageRules.creature(dev.primordia.core.progress.StageGoals.Style.HUNTER)
                == dev.primordia.core.lineage.LineageRules.Mark.HUNTER
                && dev.primordia.core.lineage.LineageRules.creature(dev.primordia.core.progress.StageGoals.Style.NONE) == dev.primordia.core.lineage.LineageRules.Mark.ADAPTIVE);
        check("the Tribe mark comes from the winning card", dev.primordia.core.lineage.LineageRules.tribe("AGGRESSIVE").orElse(null)
                == dev.primordia.core.lineage.LineageRules.Mark.AGGRESSIVE && dev.primordia.core.lineage.LineageRules.tribe("HUNTER").isEmpty());
        var grazer = new dev.primordia.core.lineage.LineageRules.Row("tide_pool", dev.primordia.core.lineage.LineageRules.Mark.GRAZER, "", 1, 1);
        var hunter = new dev.primordia.core.lineage.LineageRules.Row("creature", dev.primordia.core.lineage.LineageRules.Mark.HUNTER, "", 9, 1);
        var rows = java.util.List.of(grazer, hunter);
        check("the Tide Pool mark is live in the Creature stage", dev.primordia.core.lineage.LineageRules.active(rows, "creature").orElse(null)
                == dev.primordia.core.lineage.LineageRules.Mark.GRAZER);
        check("and only there: in the Tribe the Creature mark is live", dev.primordia.core.lineage.LineageRules.active(rows, "tribe").orElse(null)
                == dev.primordia.core.lineage.LineageRules.Mark.HUNTER);
        check("skipping the Tide Pool makes a Landborn", dev.primordia.core.lineage.LineageRules.active(java.util.List.of(), "creature").orElse(null)
                == dev.primordia.core.lineage.LineageRules.Mark.LANDBORN);
        check("nothing is live in the Tide Pool", dev.primordia.core.lineage.LineageRules.active(rows, "tide_pool").isEmpty());
        check("a stage keeps its first row", dev.primordia.core.lineage.LineageRules.add(rows,
                new dev.primordia.core.lineage.LineageRules.Row("tide_pool", dev.primordia.core.lineage.LineageRules.Mark.STALKER, "", 3, 2)).equals(rows));
        check("Forager pays more for a biome", dev.primordia.core.lineage.LineageRules.FORAGER_BIOME_DNA > dev.primordia.core.progress.DnaRewards.NEW_BIOME);
    }

    static void tribeUpgrades() {
        // The song sits over the hearts: 854 x 480 at GUI scale 2 is 240 high. One row of hearts reaches 49 up, stamina and air a few more.
        for (int h : new int[]{240, 270, 360, 540}) for (int bars = 39; bars <= 200; bars++) {
            int bottom = dev.primordia.core.tribe.RhythmRules.songBottom(h, bars);
            boolean fits = dev.primordia.core.tribe.RhythmRules.fitsOverBars(h, bars, 3);
            if (bottom + 3 > h - bars + 8 || fits != bottom - dev.primordia.core.tribe.RhythmRules.LOG_HEIGHT >= 3 + dev.primordia.core.tribe.RhythmRules.TITLE_HEIGHT) check("the song clears the bars at " + h + ", " + bars, false);
        }
        check("the song fits a small window over five rows of hearts and stamina", dev.primordia.core.tribe.RhythmRules.fitsOverBars(240, 77 + 9, 3)
                && !dev.primordia.core.tribe.RhythmRules.fitsOverBars(240, 140, 3) && dev.primordia.core.tribe.RhythmRules.fitsOverBars(240, 0, 3));
        var skills = new java.util.HashMap<>(java.util.Map.of("hunter", 1.0, "builder", 1.45, "guard", 1.0));
        dev.primordia.core.tribe.TribeUpgrades.apply(skills, java.util.Optional.of(dev.primordia.core.lineage.LineageRules.Mark.HUNTER));
        check("the Hunter mark adds skill: " + skills, skills.get("hunter") > 1 && skills.get("builder") == 1.45 && skills.get("guard") == 1.0);
    }

    /** Civilization pays DNA for firsts, each once, and for no more than ten cities. */
    private static void civFirsts() {
        java.util.Set<String> had = new java.util.HashSet<>();
        int all = 0;
        for (int round = 0; round < 2; round++) {
            java.util.List<String> keys = new java.util.ArrayList<>(java.util.List.of(dev.primordia.core.progress.CivFirsts.LORD));
            for (var l : dev.primordia.core.field.FieldLand.values()) keys.add(dev.primordia.core.progress.CivFirsts.land(l));
            for (int i = 0; i < 53; i++) keys.add(dev.primordia.core.progress.CivFirsts.city(new java.util.UUID(1, i)));
            for (String k : keys) {
                all += dev.primordia.core.progress.CivFirsts.pays(had, k);
                had.add(k);
            }
        }
        check("each first pays once: " + all, all == dev.primordia.core.progress.CivFirsts.ALL);
        check("and it is a good part of the 3,150 the stage asks for, never all: " + all, all >= 1500 && all < 3150);
        check("the keys grow no body", dev.primordia.core.progress.BodyGrowth.capBonus(had) == 0);
    }

    /** Evolution levels 6 to 8: the growth of Tribe, Civilization and Space, shown on from the Creature stage's five. */
    private static void ladder() {
        var none = dev.primordia.core.progress.BodyGrowth.Ladder.NONE;
        java.util.function.Function<int[], dev.primordia.core.progress.BodyGrowth.Ladder> of = n -> new dev.primordia.core.progress.BodyGrowth.Ladder(n[0], n[1], n[2]);
        check("below level 5 the ladder is the Creature stage's own", none.level(0) == 1 && none.level(4949) == 4 && none.next(4949).isEmpty()
                && of.apply(new int[]{3, 5, 5}).level(0) == 1
                && none.progress(3000) == dev.primordia.core.progress.DnaRewards.milestoneProgress(3000));
        check("each later stage's growth is one level when full", none.level(4950) == 5 && of.apply(new int[]{2, 0, 0}).level(4950) == 5
                && of.apply(new int[]{3, 0, 0}).level(4950) == 6 && of.apply(new int[]{3, 4, 0}).level(4950) == 6
                && of.apply(new int[]{3, 5, 0}).level(4950) == 7 && of.apply(new int[]{3, 5, 5}).level(4950) == 8);
        check("a teammate with no tribe of their own isn't held back", of.apply(new int[]{0, 5, 0}).level(4950) == 7 && of.apply(new int[]{0, 5, 5}).level(4950) == 8);
        check("the ladder says what comes next and how far it is", none.next(4950).orElseThrow() == dev.primordia.core.progress.BodyGrowth.Rung.TRIBE
                && of.apply(new int[]{3, 2, 0}).next(4950).orElseThrow() == dev.primordia.core.progress.BodyGrowth.Rung.TOWN
                && Math.abs(of.apply(new int[]{3, 2, 0}).progress(4950) - 0.4) < 1e-9
                && of.apply(new int[]{3, 5, 1}).next(4950).orElseThrow() == dev.primordia.core.progress.BodyGrowth.Rung.SPACE
                && of.apply(new int[]{3, 5, 5}).next(4950).isEmpty() && of.apply(new int[]{3, 5, 5}).progress(4950) == 1);
    }

    /** Fable's review step 1: your body keeps evolving in Tribe and Civilization. */
    static void bodyGrowth() {
        var G = dev.primordia.core.progress.BodyGrowth.class;
        java.util.Set<String> none = java.util.Set.of();
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int i = 0; i < 4; i++) keys.add(dev.primordia.core.progress.BodyGrowth.rivalKey(new java.util.UUID(0, i)));
        check("each rival tribe won raises the cap by 5, for three rivals: 110 to 125", G != null
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, none) == 110
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, java.util.Set.of(dev.primordia.core.progress.BodyGrowth.rivalKey(new java.util.UUID(0, 0)))) == 115
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, keys) == 125);
        for (int l = 1; l <= 5; l++) keys.add(dev.primordia.core.progress.BodyGrowth.townLevelKey(l));
        keys.add(dev.primordia.core.progress.BodyGrowth.townLevelKey(6));
        check("each town level raises it by 3, to 140 at town level 5",
                dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, keys) == 140);
        for (int i = 0; i < 7; i++) keys.add(dev.primordia.core.progress.BodyGrowth.planetKey("kind" + i));
        check("each kind of planet raises it by 3, for five of the seven: 155, the hard cap",
                dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, keys) == 155
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000, java.util.Set.of(dev.primordia.core.progress.BodyGrowth.planetKey("mycel"))) == 113
                && dev.primordia.core.part.GenomeValidator.MAX_COMPLEXITY == 155 && dev.primordia.core.progress.BodyGrowth.MAX_CAP == 155);
        ladder();
        civFirsts();
        check("a low level stays low with Tribe wins added on top", dev.primordia.core.progress.CreatureGoals.complexityCapFor(0,
                java.util.Set.of(dev.primordia.core.progress.BodyGrowth.townLevelKey(1))) == 73);
        // Tier IV: only from a rival city, never from finding a part again.
        java.util.Map<String, dev.primordia.core.part.PartDefinition> defs = new java.util.HashMap<>();
        PARTS.get("primordia:spikes_back").ifPresent(d -> defs.putAll(dev.primordia.core.part.PartTiers.expand(d, 3)));
        PARTS.get("primordia:mouth_crusher").ifPresent(d -> defs.putAll(dev.primordia.core.part.PartTiers.expand(d, 1)));
        var lookup = dev.primordia.core.part.PartLookup.of(defs);
        var four = defs.get("primordia:spikes_back_4");
        check("a part with three tiers also has a tier IV that costs more and is a step better", four != null
                && four.complexity() == defs.get("primordia:spikes_back_3").complexity() + 1 && four.cost() > defs.get("primordia:spikes_back_3").cost()
                && dev.primordia.core.part.PartTiers.tierOf("primordia:spikes_back_4") == 4 && dev.primordia.core.part.PartTiers.numeral(4).equals("IV")
                && four.unlock().hint().startsWith("Win a rival city"));
        var line = java.util.Set.of("primordia:spikes_back", "primordia:spikes_back_2", "primordia:spikes_back_3");
        check("finding a part again stops at tier III", dev.primordia.core.part.PartTiers.onFind("primordia:spikes_back", line, lookup).isEmpty());
        check("a rival city gives tier IV of a line its species wears",
                dev.primordia.core.progress.BodyGrowth.tierFour(java.util.List.of("primordia:mouth_crusher", "primordia:spikes_back_2"), line, lookup)
                        .equals(java.util.Optional.of("primordia:spikes_back_4"))
                && dev.primordia.core.progress.BodyGrowth.tierFour(java.util.List.of("primordia:mouth_crusher"), line, lookup).isEmpty()
                && dev.primordia.core.progress.BodyGrowth.tierFour(java.util.List.of("primordia:spikes_back"), java.util.Set.of("primordia:spikes_back_4"), lookup).isEmpty());
    }

    static void creatureLoop() {
        var CG = dev.primordia.core.progress.CreatureGoals.class;
        boolean rising = true;
        for (int l = 2; l <= dev.primordia.core.progress.DnaRewards.MAX_LEVEL; l++)
            if (dev.primordia.core.progress.CreatureGoals.complexityCap(l) < dev.primordia.core.progress.CreatureGoals.complexityCap(l - 1)) rising = false;
        check("growth steps raise the cap to 105 then 110, with two hearts", dev.primordia.core.progress.CreatureGoals.complexityCapFor(3449) == 100
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(3450) == 105 && dev.primordia.core.progress.CreatureGoals.complexityCapFor(4449) == 105
                && dev.primordia.core.progress.CreatureGoals.complexityCapFor(4450) == 110 && dev.primordia.core.progress.CreatureGoals.complexityCapFor(9000) == 110
                && dev.primordia.core.progress.DnaRewards.growthHealth(3950) == 2 && dev.primordia.core.progress.DnaRewards.growthHealth(4950) == 4
                && dev.primordia.core.progress.DnaRewards.growthHealth(2000) == 0);
        var l4 = new dev.primordia.core.progress.CreatureGoals.Snapshot(4, 3600, 0, 0, true, 3, 3, null, 2, false, true, false);
        check("at level 4 the tracker shows the next growth step: " + dev.primordia.core.progress.CreatureGoals.goals(l4),
                dev.primordia.core.progress.CreatureGoals.goals(l4).stream().anyMatch(x -> x.text().equals("Growth step 2 of 3") && x.have() == 150 && x.need() == 500));
        check("after step 3 the tracker shows level 5", dev.primordia.core.progress.DnaRewards.nextMilestone(4600).equals(
                new dev.primordia.core.progress.DnaRewards.Milestone(false, 5, 4450, 4950)));
        check("the bar fills four times at level 4", Math.abs(dev.primordia.core.progress.DnaRewards.milestoneProgress(3700) - 0.5) < 1e-9);
        check("complexity cap never falls with level and tops out at 110 in the Creature stage", rising && CG != null
                && dev.primordia.core.progress.CreatureGoals.complexityCap(dev.primordia.core.progress.DnaRewards.MAX_LEVEL) == 110);
        bodyGrowth();
        boolean perks = true;
        for (int l = 2; l <= dev.primordia.core.progress.DnaRewards.MAX_LEVEL; l++) if (dev.primordia.core.progress.CreatureGoals.perks(l).isEmpty()) perks = false;
        check("every level up opens something new", perks);
        var B = dev.primordia.core.progress.CreatureGoals.Bond.class;
        check("three befriends ally a species", dev.primordia.core.progress.CreatureGoals.bond(dev.primordia.core.progress.CreatureGoals.Bond.NONE, 3, 0)
                == dev.primordia.core.progress.CreatureGoals.Bond.ALLIED && B != null);
        check("five hunts dominate a species", dev.primordia.core.progress.CreatureGoals.bond(dev.primordia.core.progress.CreatureGoals.Bond.NONE, 0, 5)
                == dev.primordia.core.progress.CreatureGoals.Bond.DOMINATED);
        check("a bond never flips", dev.primordia.core.progress.CreatureGoals.bond(dev.primordia.core.progress.CreatureGoals.Bond.ALLIED, 0, 50)
                == dev.primordia.core.progress.CreatureGoals.Bond.ALLIED);
        // A fresh creature: no nest yet, nothing affordable, nobody met.
        var fresh = new dev.primordia.core.progress.CreatureGoals.Snapshot(1, 120, 120, 0, false, 0, 0, null, 0, false, false, false);
        var g = dev.primordia.core.progress.CreatureGoals.goals(fresh);
        check("a fresh creature is told to place a Nest first: " + g, g.get(0).text().contains("Nest"));
        check("the tracker shows at most " + dev.primordia.core.progress.CreatureGoals.SHOWN + " goals", g.size() <= dev.primordia.core.progress.CreatureGoals.SHOWN);
        check("the level goal shows progress", g.stream().anyMatch(x -> x.text().equals("Reach level 2") && x.have() == 120 && x.need() == 500));
        var ready = new dev.primordia.core.progress.CreatureGoals.Snapshot(2, 700, 300, 2, true, 2, 0,
                new dev.primordia.core.progress.CreatureGoals.SpeciesStep("Skitter", 0, 3), 1, false, false, false);
        var r = dev.primordia.core.progress.CreatureGoals.goals(ready);
        check("affordable parts put evolving first: " + r, r.get(0).text().startsWith("Evolve at Nest: 2 ready"));
        check("a species mostly hunted shows the dominate route: " + r, r.stream().anyMatch(x -> x.text().equals("Dominate the Skitter") && x.have() == 3 && x.need() == 5));
        var late = new dev.primordia.core.progress.CreatureGoals.Snapshot(3, 1500, 0, 0, true, 3, 3, null, 2, false, true, false);
        check("after level 3 the apex lair is the goal", dev.primordia.core.progress.CreatureGoals.goals(late).stream().anyMatch(x -> x.text().contains("apex")));
        var noMap = new dev.primordia.core.progress.CreatureGoals.Snapshot(3, 1500, 0, 0, true, 3, 3, null, 2, false, false, false);
        check("without the lair map the scent leads to a fossil", dev.primordia.core.progress.CreatureGoals.goals(noMap).stream()
                .anyMatch(x -> x.text().contains("lair map") && x.where() == dev.primordia.core.progress.CreatureGoals.Where.FOSSIL));
        check("with the lair map the scent leads to the lair", dev.primordia.core.progress.CreatureGoals.goals(late).stream()
                .anyMatch(x -> x.where() == dev.primordia.core.progress.CreatureGoals.Where.LAIR));
        check("the species goal names its species for the scent", r.stream().anyMatch(x -> x.where() == dev.primordia.core.progress.CreatureGoals.Where.SPECIES && x.subject().equals("Skitter")));
        check("level 3 promises the lair map outright", dev.primordia.core.progress.CreatureGoals.perks(dev.primordia.core.progress.StageGoals.LAIR_MAP_LEVEL).contains("Your next fossil holds the apex lair map"));
        var done = new dev.primordia.core.progress.CreatureGoals.Snapshot(dev.primordia.core.progress.DnaRewards.MAX_LEVEL, 6000, 0, 0, true, 3, 3, null, 2, true, true, false);
        var I = dev.primordia.core.progress.Instincts.class;
        var day1 = dev.primordia.core.progress.Instincts.pick(7, 42, 1);
        check("three different instincts a day", I != null && day1.size() == 3 && new java.util.HashSet<>(day1).size() == 3);
        check("the same day gives the same instincts", day1.equals(dev.primordia.core.progress.Instincts.pick(7, 42, 1)));
        boolean noNight = true, varied = false;
        for (int d = 0; d < 50; d++) {
            var k = dev.primordia.core.progress.Instincts.pick(d, 42, 1);
            if (k.contains(dev.primordia.core.progress.Instincts.Kind.NIGHT_HUNT)) noNight = false;
            if (!k.equals(day1)) varied = true;
        }
        check("no night hunts at level 1, and days differ", noNight && varied);
        boolean herbNeverHunts = true, herbGrazes = false, carnNeverGrazes = true;
        for (int d = 0; d < 60; d++) {
            var h = dev.primordia.core.progress.Instincts.pick(d, 42, 3, dev.primordia.core.progress.Diet.HERBIVORE);
            var c = dev.primordia.core.progress.Instincts.pick(d, 42, 3, dev.primordia.core.progress.Diet.CARNIVORE);
            if (h.contains(dev.primordia.core.progress.Instincts.Kind.HUNT) || h.contains(dev.primordia.core.progress.Instincts.Kind.NIGHT_HUNT)) herbNeverHunts = false;
            if (h.contains(dev.primordia.core.progress.Instincts.Kind.GRAZE)) herbGrazes = true;
            if (c.contains(dev.primordia.core.progress.Instincts.Kind.GRAZE)) carnNeverGrazes = false;
        }
        check("herbivores are never told to hunt, and do get grazing", herbNeverHunts && herbGrazes);
        check("only plant-eaters are told to graze", carnNeverGrazes && dev.primordia.core.progress.Grazing.grazes(dev.primordia.core.progress.Diet.HERBIVORE)
                && !dev.primordia.core.progress.Grazing.grazes(dev.primordia.core.progress.Diet.OMNIVORE));
        int gz = 0;
        for (int i = 0; i < 9; i++) gz = dev.primordia.core.progress.Grazing.advance(gz, 2, true, 0);
        check("grazing builds up, and a short wander keeps it", gz == 18 && dev.primordia.core.progress.Grazing.advance(gz, 2, false, 4) == 18
                && !dev.primordia.core.progress.Grazing.accepted(gz));
        check("staying 20 seconds gets you in; leaving 10 loses it", dev.primordia.core.progress.Grazing.accepted(dev.primordia.core.progress.Grazing.advance(gz, 2, true, 0))
                && dev.primordia.core.progress.Grazing.advance(gz, 2, false, 10) == 0);
        check("bonded species give pack slots at 3 and 10", dev.primordia.core.progress.Instincts.bonusPackSlots(2) == 0
                && dev.primordia.core.progress.Instincts.bonusPackSlots(3) == 1 && dev.primordia.core.progress.Instincts.bonusPackSlots(10) == 2);
        check("night pays a little more", dev.primordia.core.progress.Instincts.atNight(20, true) == 23 && dev.primordia.core.progress.Instincts.atNight(20, false) == 20);
        check("a finished stage says so", dev.primordia.core.progress.CreatureGoals.goals(done).get(0).text().contains("Tribe"));
    }

    static void partHooks() {
        var R = dev.primordia.core.companion.CompanionRules.class;
        // Facing +z (yaw 0): something at -z is behind, at +z or to the side is not.
        check("behind: straight back", dev.primordia.core.companion.CompanionRules.isBehind(0, 0, -2) && R != null);
        check("not behind: in front or beside", !dev.primordia.core.companion.CompanionRules.isBehind(0, 0, 2)
                && !dev.primordia.core.companion.CompanionRules.isBehind(0, 2, 0) && !dev.primordia.core.companion.CompanionRules.isBehind(0, -2, 0));
        // Yaw 90 faces -x, so +x is behind.
        check("behind follows the facing", dev.primordia.core.companion.CompanionRules.isBehind(90, 2, 0)
                && !dev.primordia.core.companion.CompanionRules.isBehind(90, -2, 0));
        int ticks = dev.primordia.core.companion.CompanionRules.flightTicks();
        check("a pounce stays in the air 8 to 16 ticks (" + ticks + ")", ticks >= 8 && ticks <= 16);
        boolean lands = true;
        for (double d = dev.primordia.core.companion.CompanionRules.POUNCE_MIN; d <= dev.primordia.core.companion.CompanionRules.POUNCE_MAX; d += 1) {
            double v = dev.primordia.core.companion.CompanionRules.pounceSpeed(d), x = 0;
            for (int i = 0; i < ticks; i++) { x += v; v *= 0.91; }
            if (Math.abs(x - d) > 0.5) { lands = false; System.out.println("  pounce for " + d + " lands at " + x); }
        }
        check("pounces land within half a block of the aim, 4 to 9 blocks", lands);
        // Every part with a hook names an ability the game knows.
        var known = java.util.Set.of(dev.primordia.core.companion.Abilities.BITE, dev.primordia.core.companion.Abilities.SPRINT,
                dev.primordia.core.companion.Abilities.GLIDE, dev.primordia.core.companion.Abilities.SWIM, dev.primordia.core.companion.Abilities.INTIMIDATE,
                dev.primordia.core.companion.Abilities.DIG, dev.primordia.core.companion.Abilities.THORNS, dev.primordia.core.companion.Abilities.TAIL_SWIPE,
                dev.primordia.core.companion.Abilities.POUNCE, dev.primordia.core.companion.Abilities.NIGHT_EYES,
                dev.primordia.core.companion.Abilities.STEALTH, dev.primordia.core.companion.Abilities.SPIT_GLAND,
                dev.primordia.core.companion.Abilities.HEATPROOF, dev.primordia.core.companion.Abilities.FUNGIVORE,
                dev.primordia.core.companion.Abilities.BLINK, dev.primordia.core.companion.Abilities.HOLLOW_BONES,
                dev.primordia.core.companion.Abilities.LAVA_WALK, dev.primordia.core.companion.Abilities.SOUL_HOWL,
                dev.primordia.core.companion.Abilities.SLAG, dev.primordia.core.companion.Abilities.THERMAL,
                dev.primordia.core.companion.Abilities.SEALED, dev.primordia.core.companion.Abilities.DEEP_BODY,
                dev.primordia.core.companion.Abilities.INSULATED, dev.primordia.core.companion.Abilities.TOUCH_SHOCK,
                dev.primordia.core.companion.Abilities.INK_PUFF, dev.primordia.core.companion.Abilities.DRAIN_BITE,
                dev.primordia.core.companion.Shot.QUILLS.ability, dev.primordia.core.companion.Shot.ACID.ability,
                dev.primordia.core.companion.Shot.BEAM.ability, dev.primordia.core.companion.Shot.RAIL.ability,
                dev.primordia.core.companion.Shot.STUN.ability, dev.primordia.core.companion.Shot.SPARKS.ability,
                dev.primordia.core.companion.Abilities.STUN_TOUCH, dev.primordia.core.companion.EarthThrow.ABILITY,
                dev.primordia.core.companion.Abilities.GILLS, dev.primordia.core.companion.Abilities.LUNGS, dev.primordia.core.companion.Abilities.SLIME_SKIN,
                dev.primordia.core.companion.Abilities.LIDDED_EYES, dev.primordia.core.companion.Abilities.GLOW, dev.primordia.core.companion.Abilities.SIDE_LINE, dev.primordia.core.companion.Abilities.ECHO,
                dev.primordia.core.companion.Abilities.CLIMB, dev.primordia.core.companion.Abilities.RAM);
        boolean allKnown = true;
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/primordia/parts"))) {
            for (var f : files.toList()) {
                var m = java.util.regex.Pattern.compile("\"(primordia:[a-z_]+)\"").matcher(java.nio.file.Files.readString(f));
                String json = java.nio.file.Files.readString(f);
                int ab = json.indexOf("\"abilities\"");
                if (ab < 0) continue;
                var am = java.util.regex.Pattern.compile("\"(primordia:[a-z_]+)\"").matcher(json.substring(ab, json.indexOf(']', ab)));
                while (am.find()) if (!known.contains(am.group(1))) { allKnown = false; System.out.println("  unknown ability " + am.group(1) + " in " + f.getFileName()); }
            }
        } catch (java.io.IOException e) { allKnown = false; }
        check("every part ability is one the game implements", allKnown);
    }

    // ---- 0.10.0 creature-stage goal ------------------------------------------------------------------------

    static void roamingGiants() throws java.io.IOException {
        var R = dev.primordia.core.progress.GiantRules.class;
        // Fight: a level-3 player with a pack of two.
        var places = List.of(dev.primordia.core.companion.PackPlaces.Place.FLANK, dev.primordia.core.companion.PackPlaces.Place.CIRCLE);
        for (var giant : FightModel.giants()) for (var second : places) {
            double t = FightModel.fight(giant, List.of(FightModel.young(dev.primordia.core.companion.PackPlaces.Place.FRONT, second))).seconds();
            check("a " + giant.name() + " with a pack takes 30 to 75 s (" + (int) t + ")", t >= 30 && t <= 75 && R != null);
        }
        double stomp = dev.primordia.core.progress.StageGoals.afterArmour(dev.primordia.core.progress.GiantRules.ATTACK * dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.STOMP).damage(), 15, 0);
        check("its stomp takes about a third of the 24 health of a level-3 body in iron (" + stomp + ")", stomp >= 6.5 && stomp <= 10);
        check("a giant is much bigger than an apex but within vanilla's scale cap",
                dev.primordia.core.progress.GiantRules.SCALE > dev.primordia.core.progress.StageGoals.Rank.APEX.scale
                        && dev.primordia.core.progress.GiantRules.SCALE < 16);
        check("a giant goes for a stranger close by", dev.primordia.core.progress.GiantRules.notices(false, false, 5));
        check("it never notices a sneaking player", !dev.primordia.core.progress.GiantRules.notices(false, true, 2));
        check("it lets players Allied with its species walk alongside", !dev.primordia.core.progress.GiantRules.notices(true, false, 2));
        check("it ignores players further off", !dev.primordia.core.progress.GiantRules.notices(false, false, 20));
        check("a giant can't be impressed", dev.primordia.core.progress.StageGoals.Rank.GIANT.impressGain == 0);
        check("the giant rank keeps older ranks' save numbers", dev.primordia.core.progress.StageGoals.Rank.GIANT.ordinal() == 3
                && dev.primordia.core.progress.StageGoals.Rank.of(3) == dev.primordia.core.progress.StageGoals.Rank.GIANT);
        // Spawning: everything has to line up, and it stays rare.
        check("a giant can appear for a level-2 creature in the overworld",
                dev.primordia.core.progress.GiantRules.shouldSpawn(2, true, true, 0, false, false, 0.0));
        check("never below level 2", !dev.primordia.core.progress.GiantRules.shouldSpawn(1, true, true, 0, false, false, 0.0));
        check("never outside the overworld", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, false, true, 0, false, false, 0.0));
        check("never for a Spawnling or a human", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, true, false, 0, false, false, 0.0));
        check("never past the world cap", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, true, true,
                dev.primordia.core.progress.GiantRules.WORLD_CAP, false, false, 0.0));
        check("never with one already nearby", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, true, true, 0, true, false, 0.0));
        check("never on cooldown", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, true, true, 0, false, true, 0.0));
        check("a failed roll means no giant", !dev.primordia.core.progress.GiantRules.shouldSpawn(5, true, true, 0, false, false, 0.99));
        double perHour = 3600.0 * 20 / dev.primordia.core.progress.GiantRules.CHECK_TICKS * dev.primordia.core.progress.GiantRules.SPAWN_CHANCE;
        check("about one to three giant rolls succeed per hour of play (" + perHour + ")", perHour >= 1 && perHour <= 3);
        // Leaving.
        long days = dev.primordia.core.progress.GiantRules.ROAM_TICKS;
        check("a giant stays while its days last", !dev.primordia.core.progress.GiantRules.mayLeave(0, days - 1, false));
        check("it never vanishes in front of a player", !dev.primordia.core.progress.GiantRules.mayLeave(0, days * 4, true));
        check("it leaves once its days are up and nobody watches", dev.primordia.core.progress.GiantRules.mayLeave(0, days, false));
        // Shake and directions.
        check("the tremor reaches 24 blocks", dev.primordia.core.progress.GiantRules.TREMOR_RANGE == 24);
        check("the shake is full at its feet and gone at range", dev.primordia.core.progress.GiantRules.shake(0.8, 0, 20) == 0.8
                && dev.primordia.core.progress.GiantRules.shake(0.8, 20, 20) == 0
                && dev.primordia.core.progress.GiantRules.shake(0.8, 5, 20) > dev.primordia.core.progress.GiantRules.shake(0.8, 15, 20));
        check("directions: -z is north", dev.primordia.core.progress.GiantRules.direction(0, -10).equals("north"));
        check("directions: +x is east", dev.primordia.core.progress.GiantRules.direction(10, 0).equals("east"));
        check("directions: +x +z is south-east", dev.primordia.core.progress.GiantRules.direction(10, 10).equals("south-east"));
        check("directions: -x -z is north-west", dev.primordia.core.progress.GiantRules.direction(-10, -10).equals("north-west"));
    }

    /** Rival chiefs as champions. */
    static void champions() throws java.io.IOException {
        for (var chief : FightModel.chiefs()) {
            boolean city = chief.plan() == dev.primordia.core.companion.BossPhases.Plan.CITY_CHAMPION;
            // A tribe's chief was set for a player with 90 points of Claws and jaws, 13.5% more damage. Every body has 9% now (SkillRules.PRACTISED, which the
            // apexes were set for), so a war party of four takes 45.4 s where it took under 45: the limit is 46.
            int least = city ? 45 : 30, most = city ? 75 : 46;
            var pack = FightModel.fight(chief, List.of(FightModel.pack(chief)));
            check("the " + chief.name() + " champion takes " + least + " to " + most + " s with a pack (" + pack.seconds() + ")", pack.seconds() >= least && pack.seconds() <= most);
            check(chief.name() + ": it falls a few times (" + pack.falls() + ")", pack.falls() >= 1.5 && pack.falls() <= 5);
            check(chief.name() + ": the player it hunts has the stamina to answer it (" + pack.stamina() + ")", pack.stamina() > 25);
            double shortest = Double.MAX_VALUE, longest = 0;
            for (int kin : FightModel.PARTIES) {
                double t = FightModel.fight(chief, List.of(FightModel.kin(FightModel.stage(chief))), FightModel.war(chief, kin)).seconds();
                check(chief.name() + ": a war party of " + kin + " takes as long (" + t + ")", t >= least && t <= most);
                shortest = Math.min(shortest, t);
                longest = Math.max(longest, t);
            }
            check(chief.name() + ": parties of 4, 10 and 16 are within 20% of each other (" + shortest + " to " + longest + ")", shortest >= 0.8 * longest);
        }
        for (var chief : FightModel.chiefs()) {
            boolean city = chief.plan() == dev.primordia.core.companion.BossPhases.Plan.CITY_CHAMPION;
            double usual = FightModel.fight(chief, List.of(FightModel.stage(chief))).seconds(), best = FightModel.fight(chief, List.of(FightModel.finished())).seconds(), bow = FightModel.fight(chief, List.of(FightModel.archer())).seconds();
            check(chief.name() + ": even with everything learnt it is a fight (" + best + ")", best >= (city ? 28 : 15));
            check(chief.name() + ": the best bow is no way round it (" + bow + " against " + usual + ")", bow > 1.2 * usual);
        }
        // How hard they hit: a heavy hit's share of the health of the player they are balanced for.
        double stomp = dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.STOMP).damage(), charge = dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.CHARGE).damage();
        for (double move : new double[] {stomp, charge}) {
            double iron = dev.primordia.core.progress.StageGoals.afterArmour(dev.primordia.core.tribe.RivalRules.CHIEF_MIN_ATTACK * move, 15, 0) / 24;
            double diamond = dev.primordia.core.progress.StageGoals.afterArmour(dev.primordia.core.companion.ChampionRules.CITY_ATTACK * move, 20, 8) / 30;
            double apex = dev.primordia.core.progress.StageGoals.afterArmour(dev.primordia.core.progress.StageGoals.APEX_ATTACK * move, 20, 8) / 30;
            System.out.printf("champion heavy hits: tribe %.1f%%, city %.1f%%, apex %.1f%%%n", 100 * iron, 100 * diamond, 100 * apex);
            check("a heavy hit from a tribe's champion takes 20 to 25% (" + iron + ")", iron >= 0.2 && iron <= 0.25);
            check("one from a city's takes 25 to 30%, less than an apex's (" + diamond + ", " + apex + ")", diamond >= 0.25 && diamond <= 0.3 && diamond < apex);
        }
        check("a stronger body keeps its own attack, and a won chief has only its body's", dev.primordia.core.tribe.RivalRules.chiefAttackBonus(9, false) == 0
                && dev.primordia.core.tribe.RivalRules.chiefAttackBonus(2, true) == 0);
        check("a won chief has the health and armour chiefs had before champions", dev.primordia.core.tribe.RivalRules.chiefHealthBonus(20, true) == 60
                && dev.primordia.core.tribe.RivalRules.chiefArmourBonus(0, true) == 4);
        // Guards and kin pair off.
        java.util.function.ToDoubleBiFunction<Integer, Integer> gap = (g, k) -> Math.abs(g - k);
        var pairs = dev.primordia.core.companion.ChampionRules.pair(Map.<Integer, Integer>of(), List.of(1, 5, 9), List.of(4, 6, 10, 20), gap);
        check("each guard takes the nearest free one of the kin " + pairs, pairs.equals(Map.of(1, 4, 5, 6, 9, 10)));
        var kept = dev.primordia.core.companion.ChampionRules.pair(Map.of(1, 20, 5, 7), List.of(1, 5, 9), List.of(4, 6, 10, 20), gap);
        check("a pair that still stands is kept, and nobody has two guards " + kept, kept.get(1) == 20 && new java.util.HashSet<>(kept.values()).size() == 3);
        check("more guards than kin: the others get nobody", dev.primordia.core.companion.ChampionRules.pair(Map.<Integer, Integer>of(), List.of(1, 2, 3), List.of(9), gap).size() == 1);
        // Phases.
        var tribe = dev.primordia.core.companion.BossPhases.Plan.TRIBE_CHAMPION;
        var city = dev.primordia.core.companion.BossPhases.Plan.CITY_CHAMPION;
        check("a tribe's chief has one phase", dev.primordia.core.companion.BossPhases.phase(tribe, 0.01) == 1 && !dev.primordia.core.companion.BossPhases.chains(tribe, 2));
        check("a city's chief has a second from 60%, with chains", dev.primordia.core.companion.BossPhases.phase(city, 0.61) == 1 && dev.primordia.core.companion.BossPhases.phase(city, 0.6) == 2
                && dev.primordia.core.companion.BossPhases.phase(city, 0.26) == 2 && dev.primordia.core.companion.BossPhases.chains(city, 2) && !dev.primordia.core.companion.BossPhases.chains(city, 1));
        check("its second phase starts well before it yields", dev.primordia.core.companion.ChampionRules.CITY_SECOND > dev.primordia.core.civ.war.SiegeRules.CHIEF_YIELDS + 0.2);
        // What the Look card says of them to a player of that stage alone, and with three companions.
        for (var c : FightModel.chiefs()) {
            boolean big = c.plan() == city;
            double boss = dev.primordia.core.companion.Might.of(c.health(), c.attack(), c.armour(), 0, 0.3, 1, List.of());
            var strikes = FightModel.stage(c);
            double you = big ? dev.primordia.core.companion.Might.of(30, strikes.hit(), 20, 8, 0.2, 1 / strikes.interval(), List.of()) : dev.primordia.core.companion.Might.of(24, strikes.hit(), 15, 0, 0.2, 1 / strikes.interval(), List.of());
            double kin = dev.primordia.core.companion.Might.of(40, 5, 4, 0, 0.3, 1, List.of());
            var alone = dev.primordia.core.companion.Might.odds(you, boss);
            var three = dev.primordia.core.companion.Might.odds(you + 3 * kin, boss);
            // As with an apex, a city's chief is a fair fight with a pack and too much alone.
            check("the Look card on the " + c.name() + " champion (" + alone + " alone, " + three + " with a pack)", big
                    ? alone == dev.primordia.core.companion.Might.Odds.OUTMATCHED && three == dev.primordia.core.companion.Might.Odds.EVEN
                    : alone == dev.primordia.core.companion.Might.Odds.EVEN && three == dev.primordia.core.companion.Might.Odds.STRONG);
        }
    }

    static void stageGoal() throws java.io.IOException {
        var G = dev.primordia.core.progress.StageGoals.class;
        // Apex fight: a grown creature with a bone weapon and a pack of three.
        var front = dev.primordia.core.companion.PackPlaces.Place.FRONT;
        var flank = dev.primordia.core.companion.PackPlaces.Place.FLANK;
        List<String> designs = new ArrayList<>(FightModel.LAIRS);
        designs.addAll(FightModel.OTHERS);
        for (String d : designs) {
            var apex = FightModel.apex(d);
            var pack = FightModel.grown(front, flank, flank);
            var one = FightModel.fight(apex, List.of(pack));
            check("the " + d + " apex takes 60 to 120 s with a pack (" + one.seconds() + ")", one.seconds() >= 60 && one.seconds() <= 120 && G != null);
            check(d + ": it falls a few times, not all the time (" + one.falls() + ")", one.falls() >= 3 && one.falls() <= 8);
            check(d + ": the player it hunts has the stamina to answer it (" + one.stamina() + ")", one.stamina() > 25);
            check(d + ": no apex only snaps (" + one.heavies() + " big moves a minute)", one.heavies() >= 4);
            double alone = FightModel.fight(apex, List.of(FightModel.grown())).seconds();
            check(d + ": alone it is a longer fight, but not endless (" + (int) alone + " s)", alone > 1.2 * one.seconds() && alone <= 240);
            double bow = FightModel.fight(apex, List.of(FightModel.archer())).seconds();
            check(d + ": the best bow is slower than claws (" + (int) bow + " s)", bow > alone);
            var two = FightModel.fight(apex, List.of(pack, pack));
            var four = FightModel.fight(apex, List.of(pack, pack, pack, pack));
            check(d + ": friends neither drag it out nor end it at once (" + (int) two.seconds() + ", " + (int) four.seconds() + " s)", two.seconds() <= one.seconds() * 1.1 && four.seconds() >= 50);
            check(d + ": four bring it down as often as two (" + two.falls() + ", " + four.falls() + ")", four.falls() / four.seconds() > 0.75 * two.falls() / two.seconds());
        }
        double heavy = dev.primordia.core.progress.StageGoals.APEX_ATTACK * dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.STOMP).damage();
        double inDiamond = dev.primordia.core.progress.StageGoals.afterArmour(heavy, 20, 8);
        check("a heavy hit takes about a third of the 30 health of a level-4 body in diamond (" + inDiamond + ")", inDiamond >= 8.5 && inDiamond <= 11.5);
        check("and leaves one in iron standing", dev.primordia.core.progress.StageGoals.afterArmour(heavy, 15, 0) < 24);
        // Claws make two swipes for one bite: against armour and against none they are worth about the same.
        double swipe = dev.primordia.core.companion.MoveRules.shape(dev.primordia.core.companion.MoveRules.Kind.DOUBLE_SWIPE).damage();
        for (double[] at : new double[][] {{7.25, 20, 12}, {7.25, 0, 0}, {15, 20, 8}, {7.25, 15, 0}}) {
            double bite = dev.primordia.core.progress.StageGoals.afterArmour(at[0], at[1], at[2]), pair = 2 * dev.primordia.core.progress.StageGoals.afterArmour(at[0] * swipe, at[1], at[2]);
            check("a double swipe of " + at[0] + " into armour " + at[1] + " is worth a bite: " + bite + ", " + pair, pair > bite * 0.75 && pair < bite * 1.15);
        }
        // Play style.
        var S = dev.primordia.core.progress.StageGoals.Style.class;
        check("kills only: Hunter", dev.primordia.core.progress.StageGoals.style(0, 10) == dev.primordia.core.progress.StageGoals.Style.HUNTER && S != null);
        check("befriends only: Kindred", dev.primordia.core.progress.StageGoals.style(12, 1) == dev.primordia.core.progress.StageGoals.Style.KINDRED);
        check("a mix: Adaptive", dev.primordia.core.progress.StageGoals.style(9, 6) == dev.primordia.core.progress.StageGoals.Style.ADAPTIVE);
        check("each style has its ability", dev.primordia.core.progress.StageGoals.Style.KINDRED.ability.equals("Lullaby Call")
                && dev.primordia.core.progress.StageGoals.Style.ADAPTIVE.ability.equals("Rally Cry")
                && dev.primordia.core.progress.StageGoals.Style.HUNTER.ability.equals("Dread Roar"));
        check("complete needs level 5 and the apex", dev.primordia.core.progress.StageGoals.complete(5, true)
                && !dev.primordia.core.progress.StageGoals.complete(5, false) && !dev.primordia.core.progress.StageGoals.complete(4, true));
    }

    /** What stands in an apex's lair, and how far out its fight goes. */
    private static void arenas() {
        int r = dev.primordia.core.companion.ArenaRules.RADIUS, ridges = 0, ferns = 0;
        boolean inside = true, middle = true, apart = true, gaps = true;
        var pillars = dev.primordia.core.companion.ArenaRules.PILLARS;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            boolean ridge = dev.primordia.core.companion.ArenaRules.ridge(x, z), pillar = dev.primordia.core.companion.ArenaRules.pillar(x, z);
            if (ridge) ridges++;
            if (dev.primordia.core.companion.ArenaRules.fern(x, z)) ferns++;
            if (!ridge && !pillar) continue;
            double d = Math.hypot(x, z);
            inside &= d < r - 3;
            middle &= d > dev.primordia.core.companion.ArenaRules.CLEAR;
            gaps &= !ridge || Math.min(Math.abs(x), Math.abs(z)) > 2;
        }
        for (int[] a : pillars) for (int[] b : pillars) apart &= a == b || Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1])) >= 5;
        check("arenas: six pillars, with room for an apex between any two", pillars.size() == 6 && apart);
        check("arenas: nothing stands against the ring or in the middle", inside && middle);
        check("arenas: an ice ridge in each quarter, clear of the gaps", ridges > 0 && ridges % 4 == 0 && gaps);
        check("arenas: a jungle floor is full of ferns, not solid with them", ferns > 60 && ferns < 200);
        int fallen = 0;
        boolean clear = true;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (dev.primordia.core.companion.ArenaRules.fallen(x, z)) {
            fallen++;
            clear &= Math.hypot(x, z) < r - 2 && Math.hypot(x, z) > dev.primordia.core.companion.ArenaRules.CLEAR;
        }
        check("arenas: six fallen pillars in the desert, whole, off the ring and out of the middle (" + fallen + ")", fallen == 60 && clear);
        check("arenas: the fight reaches six blocks past the ring", !dev.primordia.core.companion.ArenaRules.outside(20, 0, r)
                && dev.primordia.core.companion.ArenaRules.outside(20.1, 0, r) && dev.primordia.core.companion.ArenaRules.outside(15, 15, r)
                && dev.primordia.core.companion.ArenaRules.outside(13.5, 0, 7));
        int bars = 0, archs = 0, steepest = 0;
        boolean turned = true, wet = true;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            int depth = dev.primordia.core.companion.ArenaRules.depth(x, z);
            boolean bar = dev.primordia.core.companion.ArenaRules.sandbar(x, z);
            var arch = dev.primordia.core.companion.ArenaRules.arch(x, z);
            if (bar) bars++;
            if (arch != dev.primordia.core.companion.ArenaRules.Arch.NONE) archs++;
            turned &= depth == dev.primordia.core.companion.ArenaRules.depth(-z, x) && arch == dev.primordia.core.companion.ArenaRules.arch(-z, x);
            for (int[] by : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
                int beside = dev.primordia.core.companion.ArenaRules.depth(x + by[0], z + by[1]);
                if (x * x + z * z > 0 && (x + by[0] != 0 || z + by[1] != 0) && !bar && !dev.primordia.core.companion.ArenaRules.sandbar(x + by[0], z + by[1])) steepest = Math.max(steepest, Math.abs(depth - beside));
                if (bar && !dev.primordia.core.companion.ArenaRules.sandbar(x + by[0], z + by[1])) wet &= beside > 0;
            }
        }
        check("arenas: a tide pool has a sandbar in each quarter with water all round it", bars == 36 && wet);
        check("arenas: a pool's bed goes down a block at a time, so nothing is shut in it", steepest == 1);
        check("arenas: an arch in each quarter of a sky shelf, the same turned", archs == 4 * 16 && turned);
        check("arenas: a ledge lies three below an edge, or a stair down to it", dev.primordia.core.companion.ArenaRules.ledgeBelow(1, false) == 3
                && dev.primordia.core.companion.ArenaRules.ledgeBelow(1, true) == 1 && dev.primordia.core.companion.ArenaRules.ledgeBelow(4, true) == 3);
    }
}

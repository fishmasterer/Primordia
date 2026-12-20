package dev.primordia.core;

import dev.primordia.core.nest.MigrationRules;
import dev.primordia.core.nest.RaidRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.HerdNestRules;

import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Dependency-free checks for Nest migration and raids (0.11.0). Run with {@code ./gradlew nestTests}. */
public final class NestTests {
    private static int passed, failed;

    public static void main(String[] args) {
        scentsComeAtLevelsTwoToFour();
        sitesAreThreeToSixHundredBlocksAway();
        migrationNeedsHalfThePackInThreeDays();
        raidsFollowTheNightRules();
        raidersComeFromAngeredSpecies();
        rewardsFitTheDnaBudget();
        herdNestsFollowTheCatalogue();
        nestLevelsFollowTheTable();
        jobsPayAtDawn();
        System.out.println("Nest tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Nest levels design, step 2: residents 2 to 6, radius 16 to 48, one Nest level per evolution level. */
    static void nestLevelsFollowTheTable() {
        check("level 1 holds 2 and roams 16", dev.primordia.core.nest.NestLevels.residents(1) == 2 && dev.primordia.core.nest.NestLevels.radius(1) == 16);
        check("level 5 holds 6 and roams 48", dev.primordia.core.nest.NestLevels.residents(5) == 6 && dev.primordia.core.nest.NestLevels.radius(5) == 48);
        check("level 1 is free", dev.primordia.core.nest.NestLevels.dna(1) == 0 && dev.primordia.core.nest.NestLevels.items(1).isEmpty());
        check("level 2 costs 50 DNA, logs and wheat", dev.primordia.core.nest.NestLevels.dna(2) == 50 && dev.primordia.core.nest.NestLevels.items(2).size() == 2);
        check("max can't go up", dev.primordia.core.nest.NestLevels.refusal(5, 5, true, 5, 999, true).equals("nest.level.max"));
        check("needs the evolution level", dev.primordia.core.nest.NestLevels.refusal(1, 1, true, 1, 999, true).equals("nest.level.evolve"));
        check("an outpost stays a level below home", dev.primordia.core.nest.NestLevels.refusal(2, 5, false, 3, 999, true).equals("nest.level.outpost")
                && dev.primordia.core.nest.NestLevels.refusal(1, 5, false, 3, 999, true).isEmpty());
        check("needs the DNA", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, 49, true).equals("nest.level.dna"));
        check("needs the items", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, 50, false).equals("nest.level.items"));
        check("home can go up", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, 50, true).isEmpty());
        check("an old Nest starts at its owner's level", dev.primordia.core.nest.NestLevels.startingLevel(3, 0, 0) == 3);
        check("never below its residents", dev.primordia.core.nest.NestLevels.startingLevel(1, 5, 0) == 4
                && dev.primordia.core.nest.NestLevels.startingLevel(1, 5, 2) == 2 && dev.primordia.core.nest.NestLevels.startingLevel(9, 0, 0) == 5);
    }

    /** Nest levels design, step 3: jobs by level and diet, worked out at dawn from the saved list. */
    static void jobsPayAtDawn() {
        dev.primordia.core.nest.NestJobs.Job G = dev.primordia.core.nest.NestJobs.Job.GUARD, F = dev.primordia.core.nest.NestJobs.Job.FORAGE,
                B = dev.primordia.core.nest.NestJobs.Job.BROOD, H = dev.primordia.core.nest.NestJobs.Job.HUNT, E = dev.primordia.core.nest.NestJobs.Job.ELDER;
        check("forage needs level 2", !dev.primordia.core.nest.NestJobs.allowed(F, 1, true, false) && dev.primordia.core.nest.NestJobs.allowed(F, 2, true, false));
        check("only plant eaters forage", !dev.primordia.core.nest.NestJobs.allowed(F, 5, false, true));
        check("only meat eaters hunt", !dev.primordia.core.nest.NestJobs.allowed(H, 5, true, false) && dev.primordia.core.nest.NestJobs.allowed(H, 4, false, true));
        check("next job skips what isn't allowed", dev.primordia.core.nest.NestJobs.next(G, 3, false, true) == B
                && dev.primordia.core.nest.NestJobs.next(B, 3, false, true) == G);
        var forager = new dev.primordia.core.nest.NestJobs.Worker(F, true, false, "a", 1);
        var hunter = new dev.primordia.core.nest.NestJobs.Worker(H, false, true, "b", 1);
        var lone = dev.primordia.core.nest.NestJobs.dawn(2, java.util.List.of(forager), 1);
        check("a forager brings food", lone.food() == 5 && lone.dna() == 0);
        check("more at a higher level", dev.primordia.core.nest.NestJobs.dawn(5, java.util.List.of(forager), 1).food() > lone.food());
        check("a job above the Nest's level does nothing", dev.primordia.core.nest.NestJobs.dawn(3, java.util.List.of(hunter), 1).equals(dev.primordia.core.nest.NestJobs.Dawn.NONE));
        var hunt = dev.primordia.core.nest.NestJobs.dawn(4, java.util.List.of(hunter), 1);
        check("a hunter brings food and a little DNA", hunt.food() == 6 && hunt.dna() == 1);
        var elder = new dev.primordia.core.nest.NestJobs.Worker(E, true, true, "c", 1);
        check("an elder boosts the others", dev.primordia.core.nest.NestJobs.dawn(5, java.util.List.of(forager, elder), 1).food()
                > dev.primordia.core.nest.NestJobs.dawn(5, java.util.List.of(forager), 1).food());
        var b1 = new dev.primordia.core.nest.NestJobs.Worker(B, true, true, "s", 1);
        var b2 = new dev.primordia.core.nest.NestJobs.Worker(B, true, true, "s", 1);
        var other = new dev.primordia.core.nest.NestJobs.Worker(B, true, true, "t", 1);
        check("a pair of one species raises a young every few days", dev.primordia.core.nest.NestJobs.dawn(3, java.util.List.of(b1, b2), 3).young() == 1
                && dev.primordia.core.nest.NestJobs.dawn(3, java.util.List.of(b1, b2), 4).young() == 0);
        check("two species aren't a pair", dev.primordia.core.nest.NestJobs.dawn(3, java.util.List.of(b1, other), 3).young() == 0);
        check("guards thin a raid", dev.primordia.core.nest.NestJobs.raidersAfterGuards(4, 2) == 3
                && dev.primordia.core.nest.NestJobs.raidersAfterGuards(2, 6) == 1);
    }

    static void scentsComeAtLevelsTwoToFour() {
        var row = new dev.primordia.core.journal.JournalPages.NestRow("minecraft:overworld", 100, 64, -200, true, 10, 200, 1, 16, java.util.List.of("Mossy"), 6);
        check("nest row: distance ignores height", row.distanceFrom(100.5, -99.5) == 100);
        check("nest row: north is -z", row.directionFrom(100.5, -100.5).equals("north"));
        check("nest row: south-west", row.directionFrom(200.5, -300.5).equals("south_west"));
        check("level 1 gives none", MigrationRules.newScentLevel(0, 1) == 0);
        check("level 2 gives one", MigrationRules.newScentLevel(0, 2) == 2);
        check("given already", MigrationRules.newScentLevel(2, 2) == 0);
        check("skipping 3 gives only 4", MigrationRules.newScentLevel(2, 4) == 4);
        check("level 5 gives none new", MigrationRules.newScentLevel(4, 5) == 0);
        check("a level-5 save gets the level 4 scent once", MigrationRules.newScentLevel(0, 5) == 4);
        check("rewards grow", MigrationRules.rewardDna(2) < MigrationRules.rewardDna(3) && MigrationRules.rewardDna(3) < MigrationRules.rewardDna(4));
    }

    static void sitesAreThreeToSixHundredBlocksAway() {
        Random rng = new Random(7);
        boolean ok = true;
        for (int i = 0; i < 2000; i++) {
            int[] o = MigrationRules.siteOffset(rng);
            double d = Math.sqrt((double) o[0] * o[0] + (double) o[1] * o[1]);
            if (d < MigrationRules.MIN_DISTANCE - 1 || d > MigrationRules.MAX_DISTANCE + 1) ok = false;
        }
        check("sites 300 to 600 blocks away", ok);
        check("herbivores look for plants", MigrationRules.fittingTags(Diet.HERBIVORE).contains("minecraft:is_forest"));
        check("carnivores look for hunting grounds", MigrationRules.fittingTags(Diet.CARNIVORE).contains("minecraft:is_taiga"));
        check("omnivores take any land", MigrationRules.fittingTags(Diet.OMNIVORE).isEmpty());
        check("water is avoided", MigrationRules.AVOID_TAGS.contains("minecraft:is_ocean"));
    }

    static void migrationNeedsHalfThePackInThreeDays() {
        check("lone player needs no pack", MigrationRules.requiredPack(0) == 0);
        check("half of 1 rounds up", MigrationRules.requiredPack(1) == 1);
        check("half of 4", MigrationRules.requiredPack(4) == 2);
        check("half of 5 rounds up", MigrationRules.requiredPack(5) == 3);
        check("on the spot", MigrationRules.arrived(10, -20));
        check("too far", !MigrationRules.arrived(40, 0));
        check("in time", !MigrationRules.expired(1000, 1000 + MigrationRules.WINDOW_TICKS));
        check("too late", MigrationRules.expired(1000, 1001 + MigrationRules.WINDOW_TICKS));
    }

    static void raidsFollowTheNightRules() {
        check("dusk is night", RaidRules.isNight(13000));
        check("noon is not", !RaidRules.isNight(6000));
        check("day 2 night", RaidRules.isNight(2 * 24000 + 18000) && RaidRules.day(2 * 24000 + 18000) == 2);
        long never = Long.MIN_VALUE / 2;
        check("level 1 is never raided", !RaidRules.eligible(true, 1, 10, 5, never));
        check("level 2 near the Nest can be", RaidRules.eligible(true, 2, 10, 5, never));
        check("owner away", !RaidRules.eligible(true, 3, 129, 5, never));
        check("config off", !RaidRules.eligible(false, 3, 10, 5, never));
        check("never two nights running", !RaidRules.eligible(true, 3, 10, 5, 4));
        check("two nights later is fine", RaidRules.eligible(true, 3, 10, 6, 4));
        check("10% chance", RaidRules.rolls(0.099) && !RaidRules.rolls(0.1));
        check("raid sizes", RaidRules.raiders(2) == 3 && RaidRules.raiders(5) == 4);
        check("a stack of food", RaidRules.foodTaken(200) == 64 && RaidRules.foodTaken(20) == 20 && RaidRules.foodTaken(0) == 0);
        check("30 s warning", RaidRules.WARNING_TICKS == 600);
    }

    static void raidersComeFromAngeredSpecies() {
        var rep = Map.of("a", -20, "b", -70, "c", 50, "d", -90);
        check("lowest known angered species", RaidRules.raidingSpecies(rep, Set.of("a", "b", "c")).orElse("").equals("b"));
        check("unknown bodies are skipped", RaidRules.raidingSpecies(rep, Set.of("c")).isEmpty());
        check("neutral species don't raid", RaidRules.raidingSpecies(Map.of("x", -5), Set.of("x")).isEmpty());
        check("wary species do", RaidRules.raidingSpecies(Map.of("x", -10), Set.of("x")).orElse("").equals("x"));
    }

    static void rewardsFitTheDnaBudget() {
        // Simulated: 10% a night, never two in a row, three nights an hour.
        Random rng = new Random(3);
        int raids = 0, nights = 300_000;
        boolean last = false;
        for (int i = 0; i < nights; i++) {
            boolean raid = !last && rng.nextDouble() < RaidRules.NIGHTLY_CHANCE;
            if (raid) raids++;
            last = raid;
        }
        double perHour = raids * 3.0 / nights;
        check("raids per hour matches the model (" + perHour + " vs " + RaidRules.raidsPerHour() + ")",
                Math.abs(perHour - RaidRules.raidsPerHour()) < 0.01);
        // Both together stay a small part of the 400 to 700 DNA an hour target.
        double extra = RaidRules.dnaPerHour() + MigrationRules.dnaPerHour(8);
        check("migration and raids add 30 to 80 DNA an hour (" + extra + ")", extra >= 30 && extra <= 80);
        check("both raid routes pay the same", RaidRules.DEFENDED_DNA == RaidRules.CALMED_DNA);
    }

    static void herdNestsFollowTheCatalogue() {
        check("allied herd heals you", HerdNestRules.welcome(dev.primordia.core.progress.CreatureGoals.Bond.ALLIED, dev.primordia.core.social.Reputation.Band.HOSTILE) == HerdNestRules.Welcome.REST);
        check("dominated herd's nest heals you", HerdNestRules.welcome(dev.primordia.core.progress.CreatureGoals.Bond.DOMINATED, dev.primordia.core.social.Reputation.Band.NEUTRAL) == HerdNestRules.Welcome.REST);
        check("friendly standing heals", HerdNestRules.welcome(dev.primordia.core.progress.CreatureGoals.Bond.NONE, dev.primordia.core.social.Reputation.Band.FRIENDLY) == HerdNestRules.Welcome.REST);
        check("neutral is watched", HerdNestRules.welcome(dev.primordia.core.progress.CreatureGoals.Bond.NONE, dev.primordia.core.social.Reputation.Band.NEUTRAL) == HerdNestRules.Welcome.WATCH);
        check("wary is attacked", HerdNestRules.welcome(dev.primordia.core.progress.CreatureGoals.Bond.NONE, dev.primordia.core.social.Reputation.Band.WARY) == HerdNestRules.Welcome.DEFEND);
        check("lays when short", HerdNestRules.shouldLay(1, 0, 0, HerdNestRules.RAISE_TICKS, false));
        check("waits between eggs", !HerdNestRules.shouldLay(1, 0, 0, HerdNestRules.RAISE_TICKS - 1, false));
        check("eggs count toward the herd", !HerdNestRules.shouldLay(HerdNestRules.HERD_SIZE - 1, 1, 0, 99999, false));
        check("nest holds at most three eggs", !HerdNestRules.shouldLay(0, HerdNestRules.MAX_EGGS, 0, 99999, false));
        check("emptied nest lays none", !HerdNestRules.shouldLay(0, 0, 0, 99999, true));
        check("eggs hatch in time", !HerdNestRules.hatches(0, HerdNestRules.HATCH_TICKS - 1) && HerdNestRules.hatches(0, HerdNestRules.HATCH_TICKS));
        check("meat-eaters eat eggs", HerdNestRules.eatsEggs(Diet.CARNIVORE) && HerdNestRules.eatsEggs(Diet.OMNIVORE) && !HerdNestRules.eatsEggs(Diet.HERBIVORE));
        check("eating an egg costs like a kill", HerdNestRules.EGG_PENALTY == dev.primordia.core.social.Reputation.KILL);
        check("no rest just after a hit", !HerdNestRules.canRest(10) && HerdNestRules.canRest(HerdNestRules.CALM_TICKS));
        check("territory", HerdNestRules.inTerritory(9 * 9) && !HerdNestRules.inTerritory(11 * 11));
        int[] seen = new int[3];
        for (int x = -200; x < 200; x += 7) for (int z = -200; z < 200; z += 11) seen[HerdNestRules.speciesIndex(x, z, 3)]++;
        check("nests spread over all three species", seen[0] > 100 && seen[1] > 100 && seen[2] > 100);
        check("species fixed by spot", HerdNestRules.speciesIndex(40, -12, 3) == HerdNestRules.speciesIndex(40, -12, 3));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
}

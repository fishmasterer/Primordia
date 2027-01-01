package dev.primordia.core;

import dev.primordia.core.nest.MigrationRules;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestPlace;
import dev.primordia.core.nest.NestShots;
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
        aNestStandsInALayer();
        thePagesLookAtTheNest();
        System.out.println("Nest tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** A home in any layer: what makes a Reef Nest and a Den, where none may stand, what they cost and who sees to work. */
    static void aNestStandsInALayer() {
        var land = dev.primordia.core.dwell.Dwelling.LAND;
        var water = dev.primordia.core.dwell.Dwelling.WATER;
        var rock = dev.primordia.core.dwell.Dwelling.UNDERGROUND;
        check("a Nest under open sky is on land", NestPlace.of(0, true, 0) == land);
        check("three deep is wet feet, four a reef", NestPlace.of(3, true, 0) == land && NestPlace.of(4, true, 0) == water);
        check("a flooded cave is a reef too", NestPlace.of(4, false, 20) == water);
        check("dark and under four of rock is a Den", NestPlace.of(0, false, 4) == rock);
        check("a thin roof or a window is no Den", NestPlace.of(0, false, 3) == land && NestPlace.of(0, true, 9) == land);
        check("no Reef Nest by a monument, and only that one minds", !NestPlace.refusal(water, true, false).isEmpty() && NestPlace.refusal(land, true, false).isEmpty());
        check("no Den in the deep dark", !NestPlace.refusal(rock, false, true).isEmpty() && NestPlace.refusal(rock, false, false).isEmpty());
        check("in an unlit Den who can't see works at half speed", NestPlace.speed(rock, false, 0) == 0.5 && NestPlace.speed(rock, true, 0) == 1
                && NestPlace.speed(rock, false, NestPlace.LIT) == 1 && NestPlace.speed(land, false, 0) == 1 && NestPlace.speed(water, false, 0) == 1);
        for (int level = 2; level <= NestLevels.MAX; level++) {
            check("level " + level + " costs something in every layer", !NestLevels.items(level, water).isEmpty() && !NestLevels.items(level, rock).isEmpty());
            var under = new java.util.ArrayList<>(NestLevels.items(level, water));
            under.addAll(NestLevels.items(level, rock));
            check("level " + level + " asks for no wood under water or rock", under.stream().noneMatch(c -> c.item().contains("log")));
            check("level " + level + " on land costs what it did", NestLevels.items(level).equals(NestLevels.items(level, land)));
        }
    }

    /** Nest levels design, step 2: residents 2 to 6, radius 16 to 48, one Nest level per evolution level. */
    static void nestLevelsFollowTheTable() {
        check("level 1 holds 2 and roams 16", dev.primordia.core.nest.NestLevels.residents(1) == 2 && dev.primordia.core.nest.NestLevels.radius(1) == 16);
        check("level 5 holds 6 and roams 48", dev.primordia.core.nest.NestLevels.residents(5) == 6 && dev.primordia.core.nest.NestLevels.radius(5) == 48);
        check("level 1 is free", dev.primordia.core.nest.NestLevels.dna(1) == 0 && dev.primordia.core.nest.NestLevels.items(1).isEmpty());
        check("level 2 costs 50 DNA, logs and wheat", dev.primordia.core.nest.NestLevels.dna(2) == 50 && dev.primordia.core.nest.NestLevels.items(2).size() == 2);
        check("max can't go up", dev.primordia.core.nest.NestLevels.refusal(5, 5, true, 5, true, 999, true).equals("nest.level.max"));
        check("needs the evolution level", dev.primordia.core.nest.NestLevels.refusal(1, 1, true, 1, true, 999, true).equals("nest.level.evolve"));
        check("an outpost stays a level below home", dev.primordia.core.nest.NestLevels.refusal(2, 5, false, 3, true, 999, true).equals("nest.level.outpost")
                && dev.primordia.core.nest.NestLevels.refusal(1, 5, false, 3, true, 999, true).isEmpty());
        check("needs the goals before the cost", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, false, 0, false).equals("nest.level.goals"));
        check("needs the DNA", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, true, 49, true).equals("nest.level.dna"));
        check("needs the items", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, true, 50, false).equals("nest.level.items"));
        check("home can go up", dev.primordia.core.nest.NestLevels.refusal(1, 2, true, 1, true, 50, true).isEmpty());
        check("an old Nest starts at its owner's level", dev.primordia.core.nest.NestLevels.startingLevel(3, 0, 0) == 3);
        check("never below its residents", dev.primordia.core.nest.NestLevels.startingLevel(1, 5, 0) == 4
                && dev.primordia.core.nest.NestLevels.startingLevel(1, 5, 2) == 2 && dev.primordia.core.nest.NestLevels.startingLevel(9, 0, 0) == 5);
        check("a moved home stands as it was", dev.primordia.core.nest.NestLevels.standing(5, 5, true, 1) == 5);
        check("never past its owner", dev.primordia.core.nest.NestLevels.standing(5, 2, true, 5) == 2 && dev.primordia.core.nest.NestLevels.standing(5, 0, true, 5) == 1);
        check("an outpost stays below the home", dev.primordia.core.nest.NestLevels.standing(5, 5, false, 5) == 4
                && dev.primordia.core.nest.NestLevels.standing(3, 5, false, 5) == 3 && dev.primordia.core.nest.NestLevels.standing(4, 5, false, 0) == 1);
        check("home again only from a lower one", dev.primordia.core.nest.NestLevels.homeAgain(true, 5, 4)
                && !dev.primordia.core.nest.NestLevels.homeAgain(true, 4, 4) && !dev.primordia.core.nest.NestLevels.homeAgain(false, 5, 1));
        check("one Nest plus one per evolution level", dev.primordia.core.nest.NestLevels.maxNests(1) == 2 && dev.primordia.core.nest.NestLevels.maxNests(5) == 6);
        check("too many Nests", dev.primordia.core.nest.NestLevels.placeRefusal(2, 1, 500).equals("entity.nest_block.too_many"));
        check("too close to your own Nest", dev.primordia.core.nest.NestLevels.placeRefusal(1, 1, 31.9).equals("entity.nest_block.too_close"));
        check("far enough, or the first", dev.primordia.core.nest.NestLevels.placeRefusal(1, 1, 32).isEmpty()
                && dev.primordia.core.nest.NestLevels.placeRefusal(0, 1, -1).isEmpty());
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

    /** Where a spot is in a view, 0 to 1 each way from the top left, in a window {@code wide} times as wide as it is high; null behind the viewer. */
    private static double[] seen(dev.primordia.core.tribe.CampShots.Shot s, double wide, double x, double y, double z) {
        double ax = s.at()[0] - s.eye()[0], ay = s.at()[1] - s.eye()[1], az = s.at()[2] - s.eye()[2], flat = Math.hypot(ax, az), len = Math.hypot(flat, ay);
        double vx = x - s.eye()[0], vy = y - s.eye()[1], vz = z - s.eye()[2], along = (vx * ax + vz * az) / flat;
        double ahead = (along * flat + vy * ay) / len, up = (vy * flat - along * ay) / len, right = (vz * ax - vx * az) / flat;
        if (ahead <= 0) return null;
        double tall = Math.tan(Math.toRadians(s.fov()) / 2) * ahead;
        return new double[]{(1 + right / (tall * wide)) / 2, (1 - up / tall) / 2};
    }

    private static boolean in(double[] at, double left, double top, double right, double low) {
        return at != null && at[0] >= left && at[0] <= right && at[1] >= top && at[1] <= low;
    }

    /** The Nest's pages: everybody and everything they show is in the picture, clear of each other and of the words. */
    static void thePagesLookAtTheNest() {
        double[] nest = {10.5, 64, -4.5};
        for (int eighth = 0; eighth < 8; eighth++) for (double size : new double[]{0.4, 1, 1.8, 3}) {
            double[] dir = dev.primordia.core.tribe.CampShots.turned(new double[]{0, 1}, eighth);
            String of = " (from " + eighth + ", " + size + " blocks)";
            var home = NestShots.home(nest, dir, size);
            var all = new java.util.ArrayList<>(NestShots.residents(nest, dir, NestShots.RESIDENTS, size));
            check("six live round the Nest" + of, all.size() == 6 && NestShots.residents(nest, dir, 9, size).size() == 6);
            all.add(NestShots.you(nest, dir, size));
            boolean framed = in(seen(home, 16 / 9.0, nest[0], nest[1] + 0.5, nest[2]), 0.3, 0.2, 0.7, 0.8);
            for (double[] a : all) framed &= in(seen(home, 16 / 9.0, a[0], a[1], a[2]), 0.02, 0.1, 0.98, 0.92) && in(seen(home, 16 / 9.0, a[0], a[1] + size * 0.8, a[2]), 0.02, 0.02, 0.98, 0.92);
            check("everybody at home is in the picture" + of, framed);
            double least = 99;
            for (int i = 0; i < all.size(); i++) {
                least = Math.min(least, Math.hypot(all.get(i)[0] - nest[0], all.get(i)[2] - nest[2]));
                for (int j = 0; j < i; j++) least = Math.min(least, Math.hypot(all.get(i)[0] - all.get(j)[0], all.get(i)[2] - all.get(j)[2]));
            }
            check("nobody at home stands in another or in the Nest: " + least + of, least > size * 0.6 + 0.6);
            var stores = NestShots.stores(nest, dir);
            var goods = NestShots.goods(nest, dir, 40);
            boolean over = in(seen(stores, 16 / 9.0, nest[0], nest[1] + 0.4, nest[2]), 0.3, 0.05, 0.7, 0.5);
            for (double[] a : goods) over &= in(seen(stores, 16 / 9.0, a[0], a[1], a[2]), 0.1, 0.2, 0.9, 0.62);
            check("what is kept lies over the slots, under the Nest" + of, goods.size() == NestShots.GOODS && over);
        }
        double[] dir = {0, 1};
        for (double reach : new double[]{2, 9, 15}) {
            var work = NestShots.work(nest, dir, reach);
            boolean all = true;
            for (double a = 0; a < 6.2; a += 0.4) all &= in(seen(work, 16 / 9.0, nest[0] + Math.cos(a) * reach * 0.9, nest[1], nest[2] + Math.sin(a) * reach * 0.9), 0, 0.02, 1, 1);
            check("work is seen from above as far as they go: " + reach, all && work.eye()[1] > work.at()[1] + 5);
        }
        check("nothing lies there when nothing came", NestShots.goods(nest, dir, 0).isEmpty());
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
}

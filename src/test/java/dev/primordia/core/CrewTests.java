package dev.primordia.core;

import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.CrewSeats;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.JobDef;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dependency-free checks for a town's crews: how shares become head counts, and leaders. Run with {@code ./gradlew crewTests}. */
public final class CrewTests {
    private static int passed, failed;

    private static final RoleAssignment.Unlocks ALL = new RoleAssignment.Unlocks(Diet.OMNIVORE,
            Map.of(JobDef.TOWN, 1, "watch_post", 1, "larder", 1, "mender", 1));

    public static void main(String[] args) {
        everyoneWorks();
        shares();
        small();
        needs();
        bodies();
        held();
        seats();
        leaders();
        houseNames();
        goals();
        System.out.println("Crew tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static AutoCounts.Needs needs(int members, double days, boolean raid, int fish) {
        return new AutoCounts.Needs(members, days, 0, raid, Diet.OMNIVORE, fish);
    }

    private static Map<String, Integer> plain(int members, Map<String, Integer> shares) {
        return CrewShares.targets(needs(members, 9, false, 0), ALL, Map.of(), Set.of(), shares, Map.of());
    }

    private static int sum(Map<String, Integer> m) {
        return m.values().stream().mapToInt(Integer::intValue).sum();
    }

    static void everyoneWorks() {
        boolean all = true, positive = true;
        for (int n = 0; n <= 220; n++)
            for (double days : new double[]{0.5, 9}) for (boolean raid : new boolean[]{false, true}) for (int fish : new int[]{0, 3, 50}) {
                var t = CrewShares.targets(needs(n, days, raid, fish), ALL, Map.of(), Set.of(), Map.of(), Map.of());
                all &= sum(t) == n;
                positive &= t.values().stream().allMatch(v -> v >= 0);
            }
        check("from 0 to 220 citizens, whatever the need, everyone has a job and no more than everyone", all);
        check("no count is below zero", positive);
        check("every job of the tribe is in a big or a small crew", new java.util.HashSet<>(join()).equals(new java.util.HashSet<>(JobCatalogue.tribeIds())));
        check("with every block out nobody is sent to work", sum(plain(50, none())) == 0);
    }

    private static List<String> join() {
        List<String> all = new java.util.ArrayList<>(CrewShares.BIG);
        all.addAll(CrewShares.SMALL);
        return all;
    }

    private static Map<String, Integer> none() {
        Map<String, Integer> m = new HashMap<>();
        for (String j : JobCatalogue.tribeIds()) m.put(j, 0);
        return m;
    }

    private static Map<String, Integer> only(Object... jobs) {
        Map<String, Integer> m = none();
        for (int i = 0; i < jobs.length; i += 2) m.put((String) jobs[i], (Integer) jobs[i + 1]);
        return m;
    }

    static void shares() {
        var t = plain(80, only(Roles.GATHERER, 3, Roles.BUILDER, 1));
        check("three blocks to one is three hands to one", t.get(Roles.GATHERER) == 60 && t.get(Roles.BUILDER) == 20);
        t = plain(100, only(Roles.GATHERER, 1, Roles.BUILDER, 1, Roles.GUARD, 1));
        check("equal shares come out equal, the odd one to the first", t.get(Roles.GATHERER) == 34 && t.get(Roles.BUILDER) == 33 && t.get(Roles.GUARD) == 33);
        t = plain(3, only(Roles.GATHERER, 4, Roles.HUNTER, 1, Roles.BUILDER, 1, Roles.GUARD, 1));
        check("too few to go round: food first, one each", t.get(Roles.GATHERER) == 1 && t.get(Roles.HUNTER) == 1 && t.get(Roles.BUILDER) == 1 && t.get(Roles.GUARD) == 0);
        t = plain(20, only(Roles.GATHERER, 4, Roles.GUARD, 1, Roles.BUILDER, 4));
        check("a crew with a share always has someone", t.get(Roles.GUARD) >= 1);
        int was = plain(60, Map.of(Roles.GUARD, 1)).get(Roles.GUARD), now = plain(60, Map.of(Roles.GUARD, 4)).get(Roles.GUARD);
        check("more blocks, more hands", now > was);
        check("a job that isn't open gets nobody", CrewShares.targets(needs(40, 9, false, 0), new RoleAssignment.Unlocks(Diet.OMNIVORE, Map.of(JobDef.TOWN, 1)),
                Map.of(), Set.of(), Map.of(Roles.GUARD, 4), Map.of()).get(Roles.GUARD) == 0);
        check("shares keep to 0 to 4", CrewShares.clamp(-2) == 0 && CrewShares.clamp(9) == 4);
    }

    static void small() {
        var t = plain(130, Map.of());
        check("a big town needs only a few healers and traders", t.get(JobCatalogue.HEALER) == 4 && t.get(Roles.TRADER) == 4 && t.get(Roles.EARTHWORKS) == 0);
        t = plain(8, Map.of());
        check("in a small town they are at most a quarter, the healer first", t.get(JobCatalogue.HEALER) == 1 && t.get(Roles.TRADER) == 1 && t.get(JobCatalogue.SCOUT) == 0);
        check("street diggers stay few", plain(200, Map.of(Roles.EARTHWORKS, 4)).get(Roles.EARTHWORKS) == CrewShares.MOST_EARTHWORKS);
    }

    static void needs() {
        var hungry = CrewShares.targets(needs(100, 1, false, 0), ALL, Map.of(), Set.of(), Map.of(Roles.GATHERER, 1, Roles.HUNTER, 0, Roles.BUILDER, 4, Roles.GUARD, 4), Map.of());
        check("short of food, half the big crews' hands go to food", hungry.get(Roles.GATHERER) * 2 >= 100 - hungry.get(JobCatalogue.HEALER) - 1);
        check("and nobody trades", hungry.get(Roles.TRADER) == 0);
        var raid = CrewShares.targets(needs(100, 9, true, 0), ALL, Map.of(), Set.of(), Map.of(), Map.of());
        check("in a raid a good part stands guard", raid.get(Roles.GUARD) >= 20 && raid.get(Roles.GUARD) > plain(100, Map.of()).get(Roles.GUARD));
        check("a crew at nothing stays at nothing in a raid", CrewShares.targets(needs(100, 9, true, 0), ALL, Map.of(), Set.of(), Map.of(Roles.GUARD, 0), Map.of()).get(Roles.GUARD) == 0);
        check("no water, no fishers", plain(100, Map.of(JobCatalogue.FISHER, 4)).get(JobCatalogue.FISHER) == 0);
        check("three spots hold three fishers", CrewShares.targets(needs(100, 9, false, 3), ALL, Map.of(), Set.of(), Map.of(JobCatalogue.FISHER, 4), Map.of()).get(JobCatalogue.FISHER) == 3);
    }

    static void bodies() {
        var t = CrewShares.targets(needs(40, 9, false, 0), ALL, Map.of(), Set.of(), Map.of(Roles.BUILDER, 4), Map.of(Roles.BUILDER, 2));
        check("no more builders than can build, and the others take other work", t.get(Roles.BUILDER) == 2 && sum(t) == 40);
        t = CrewShares.targets(needs(40, 9, false, 0), ALL, Map.of(), Set.of(), only(Roles.BUILDER, 4), Map.of(Roles.BUILDER, 2));
        check("with no other crew asked for, the rest stay free", t.get(Roles.BUILDER) == 2 && sum(t) == 2);
    }

    static void held() {
        var t = CrewShares.targets(needs(50, 9, false, 0), ALL, Map.of(Roles.GUARD, 17), Set.of(Roles.GUARD), Map.of(), Map.of());
        check("a number you hold is kept, and the rest is shared out", t.get(Roles.GUARD) == 17 && sum(t) == 50);
        t = CrewShares.targets(needs(5, 9, false, 0), ALL, Map.of(Roles.GUARD, 9), Set.of(Roles.GUARD), Map.of(), Map.of());
        check("holding more than there are leaves none for the others", t.get(Roles.GUARD) == 9 && sum(t) == 9);
    }

    private static TownBuilding.Placed built(TownBuilding b, int at, int level) {
        return new TownBuilding.Placed(b, CityPlan.plots(3).get(at), new java.util.UUID(0, at), true, false, false, "", level);
    }

    private static Map<String, Integer> asked(int members, double days, boolean raid, TownBuilding... has) {
        List<TownBuilding.Placed> placed = new java.util.ArrayList<>();
        for (int i = 0; i < has.length; i++) placed.add(built(has[i], i, 1));
        return CrewSeats.targets(needs(members, days, raid, 3), ALL, Map.of(), Set.of(), CrewSeats.asks(placed, Map.of(), Map.of()), Map.of());
    }

    static void seats() {
        String miner = JobCatalogue.MINER, hauler = JobCatalogue.HAULER, crier = JobCatalogue.CRIER, healer = JobCatalogue.HEALER;
        boolean all = true, positive = true;
        for (int n = 0; n <= 220; n++) for (double days : new double[]{0.5, 9}) for (boolean raid : new boolean[]{false, true})
            for (TownBuilding[] has : new TownBuilding[][]{{}, {TownBuilding.WORKS}, TownBuilding.values()}) {
                var t = asked(n, days, raid, has);
                all &= sum(t) == n;
                positive &= t.values().stream().allMatch(v -> v >= 0);
            }
        check("whatever a town has built, everyone finds work", all);
        check("and no count is below zero", positive);
        var t = asked(40, 9, false);
        check("without buildings they bring food in and build", t.get(miner) + t.get(hauler) + t.get(crier) + t.get(Roles.TRADER) + t.get(Roles.GUARD) == 0 && t.get(Roles.BUILDER) > 1);
        t = asked(40, 9, false, TownBuilding.WORKS, TownBuilding.BARRACKS, TownBuilding.MARKET, TownBuilding.TEMPLE, TownBuilding.PLAYHOUSE);
        check("each building gets what it asks for", t.get(miner) == 3 && t.get(hauler) == 2 && t.get(Roles.GUARD) == 4 && t.get(Roles.TRADER) == 3 && t.get(healer) == 2 && t.get(crier) == 2);
        t = asked(9, 9, false, TownBuilding.WORKSHOP, TownBuilding.WORKS);
        check("the Works fills its five before the Workshop gets one", t.get(miner) == 3 && t.get(hauler) == 2);
        t = asked(40, 1, false, TownBuilding.MARKET, TownBuilding.PLAYHOUSE, TownBuilding.WORKS);
        check("short of food, half go after it and nobody trades or plays", t.get(Roles.GATHERER) + t.get(Roles.HUNTER) + t.get(JobCatalogue.FISHER) >= 20 && t.get(Roles.TRADER) + t.get(crier) == 0);
        t = asked(40, 9, true, TownBuilding.BARRACKS);
        check("in a raid a quarter stand guard, those of the Barracks among them", t.get(Roles.GUARD) == 10);
        check("a Granary sends more after food", food(asked(40, 9, false, TownBuilding.GRANARY)) > food(asked(40, 9, false)));
        var asks = CrewSeats.asks(List.of(), Map.of(HutKind.WATCH_POST.id(), 2, HutKind.MENDER.id(), 1), Map.of(miner, 1));
        check("the tribe's huts and a tool on a board ask too", CrewSeats.asked(asks, Roles.GUARD) == 2 && CrewSeats.asked(asks, healer) == 1 && CrewSeats.asked(asks, miner) == 1);
        check("a building of a higher level asks for more", CrewSeats.asked(CrewSeats.asks(List.of(built(TownBuilding.WORKS, 0, 3)), Map.of(), Map.of()), miner) > 3);
        t = CrewSeats.targets(needs(40, 9, false, 0), ALL, Map.of(Roles.GUARD, 9), Set.of(Roles.GUARD), List.of(), Map.of(Roles.BUILDER, 2));
        check("a number held in an older world is kept, and only those with arms build", t.get(Roles.GUARD) == 9 && t.get(Roles.BUILDER) == 2 && sum(t) == 40);
        check("the page can say which building asks", CrewSeats.buildings(miner).equals(List.of(TownBuilding.WORKS, TownBuilding.WORKSHOP)) && CrewSeats.buildings(Roles.HUNTER).equals(List.of(TownBuilding.GRANARY))
                && CrewSeats.buildings(Roles.BUILDER).isEmpty());
    }

    private static int food(Map<String, Integer> t) {
        return CrewShares.FOOD.stream().mapToInt(t::get).sum();
    }

    static void leaders() {
        check("a leader helps by a twentieth to three twentieths", CrewShares.leaderBonus(0.5) == 0.05 && Math.abs(CrewShares.leaderBonus(1.5) - 0.15) < 1e-9
                && Math.abs(CrewShares.leaderBonus(1) - 0.10) < 1e-9 && CrewShares.leaderBonus(9) <= 0.15 + 1e-9);
        check("a crew's group id names its job, a squad's is guarding, and other groups name none", CrewShares.jobOf(CrewShares.group(Roles.GUARD)).equals(Roles.GUARD)
                && CrewShares.jobOf(CrewShares.SQUAD + 1).equals(Roles.GUARD) && CrewShares.jobOf("troops/line").isEmpty());
    }

    static void houseNames() {
        List<String> plots = new java.util.ArrayList<>();
        for (int i = 0; i < 70; i++) plots.add("1," + i % 9 + "," + i / 9);
        var names = HouseNames.of(plots);
        check("no two Houses share a name, however many", names.size() == 70 && Set.copyOf(names).size() == 70 && names.get(69).nth() == 3);
        check("a new House renames none", HouseNames.of(plots.subList(0, 40)).equals(names.subList(0, 40)));
        var mine = new HouseNames.Name(names.get(3).word(), 1);
        var kept = HouseNames.of(plots, Map.of(plots.get(60), mine));
        check("a family's own name goes before a House's", kept.get(60).equals(mine) && Set.copyOf(kept).size() == 70);
        boolean lines = false;
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            lines = HouseNames.WORDS.stream().allMatch(w -> lang.contains("\"primordia.ui.people.house." + w + "\""));
        } catch (java.io.IOException e) { System.out.println(e); }
        check("every House name has its words", lines);
    }

    static void goals() {
        check("a goal asks at least a day's fair work of each hand", CrewGoals.target(Roles.GATHERER, 5, 0) == 60 && CrewGoals.target(JobCatalogue.MINER, 1, 0) == 25);
        check("or as much as yesterday, if that was more", CrewGoals.target(Roles.GATHERER, 5, 203) == 205);
        check("nobody at it, or a job without an amount: no amount", CrewGoals.target(Roles.GATHERER, 0, 300) == 0 && CrewGoals.target(Roles.BUILDER, 5, 300) == 0
                && CrewGoals.target(Roles.GUARD, 5, 300) == 0);
        check("until dusk", CrewGoals.open(0) && CrewGoals.open(dev.primordia.core.job.DayRoutine.DUSK_FROM - 1) && !CrewGoals.open(dev.primordia.core.job.DayRoutine.DUSK_FROM));
        for (String job : List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, JobCatalogue.MINER, JobCatalogue.HAULER))
            check(job + " picks from two, and can have goals to earn them", Specialty.of(job).size() == 2 && CrewGoals.JOBS.contains(job));
        check("guards have none", Specialty.of(Roles.GUARD).isEmpty() && !CrewGoals.JOBS.contains(Roles.GUARD));
        boolean words = false;
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            words = java.util.Arrays.stream(Specialty.values()).allMatch(s -> Specialty.byId(s.id()).orElseThrow() == s
                    && lang.contains("\"primordia.ui.crews.special." + s.id() + "\"") && lang.contains("\"primordia.ui.crews.special_does." + s.id() + "\""))
                    && CrewGoals.JOBS.stream().allMatch(j -> lang.contains("\"primordia.ui.crews.goal_of." + j + "\""));
        } catch (java.io.IOException e) { System.out.println(e); }
        check("every speciality and goal has its words", words);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}

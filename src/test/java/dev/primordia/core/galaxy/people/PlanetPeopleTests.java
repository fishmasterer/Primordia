package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.people.Camp.Meeting;
import dev.primordia.core.galaxy.people.PeopleRules.Land;
import dev.primordia.core.galaxy.people.PeopleSim.Event;
import dev.primordia.core.galaxy.people.PlanetPeople.Bond;
import dev.primordia.core.galaxy.people.PlanetPeople.Tie;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalPersonality.Trait;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dependency-free checks for a planet's people (docs/planet-peoples.md, brief P5-a): the record, the dawns (food,
 * births, hunger, raids between camps, the floor), the first meeting by temper and the catch-up cap. Run with
 * {@code ./gradlew peopleTests}.
 */
public final class PlanetPeopleTests {
    private static int passed, failed;

    public static void main(String[] args) {
        List<PlanetRecipe> tribes = tribeWorlds();
        record(tribes);
        bonds();
        food();
        births();
        hunger();
        raids();
        gifts();
        meetings();
        catchUp();
        memories();
        kit(tribes);
        System.out.println("Planet people tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    static List<PlanetRecipe> tribeWorlds() {
        Galaxy g = Galaxy.generate(42, 300);
        List<PlanetRecipe> out = new ArrayList<>();
        for (Star s : g.stars().stream().filter(s -> s.turn() >= 0).sorted(Comparator.comparingInt(Star::turn)).limit(60).toList())
            for (PlanetRecipe r : StarPlanets.roll(s)) if (r.character().tech() == PlanetCharacter.Tech.TRIBE) out.add(r);
        return out;
    }

    static Camp camp(int index, int pop, int room, int food) {
        return new Camp(index, index * 300, 0, 0, "Camp" + index, Trait.AUSTERE, room, pop, food, PeopleRules.HUTS, PeopleRules.TOOLS, 0, true, 0,
                List.of(), Map.of(), List.of(), Map.of());
    }

    static PlanetPeople people(List<Camp> camps, List<Bond> bonds) {
        return new PlanetPeople("primordia:galaxy/test/0", 7, 0, camps, bonds);
    }

    // ---- the record -------------------------------------------------------------------------------------------

    static void record(List<PlanetRecipe> tribes) {
        check(tribes.size() >= 3, "the stars near home have tribe worlds: " + tribes.size());
        for (PlanetRecipe r : tribes) {
            var found = PeopleRules.found(r);
            check(found.isPresent(), r.id() + " has a people");
            if (found.isEmpty()) continue;
            PlanetPeople p = found.get();
            var places = r.character().people().orElseThrow().places();
            check(p.camps().size() == places.size(), "a camp for each place on " + r.id());
            check(p.day() == -1 && p.planet().equals(r.id().dimension()), "it has not lived yet, and knows its planet");
            Set<String> names = new HashSet<>();
            for (Camp c : p.camps()) {
                check(c.population() >= PeopleRules.FEWEST && c.population() <= PeopleRules.MOST && c.room() == c.population(), "6 to 14 at a camp: " + c.population());
                check(c.food() == 2 * c.population() && !c.built() && c.huts() == PeopleRules.HUTS, "it starts fed, unbuilt, all huts standing");
                check(c.x() == places.get(c.index()).x() && c.z() == places.get(c.index()).z(), "where P1 put it");
                names.add(c.name());
            }
            check(names.size() == p.camps().size() && !names.contains(""), "each camp has a name of its own: " + names);
            check(p.bonds().size() == p.camps().size() * (p.camps().size() - 1) / 2, "a bond for each two camps");
            check(PeopleRules.found(r).orElseThrow().equals(p), "founded the same every time");
        }
        PlanetRecipe wild = null;
        Galaxy g = Galaxy.generate(42, 300);
        for (Star s : g.stars()) {
            for (PlanetRecipe r : StarPlanets.roll(s)) if (r.character().tech() == PlanetCharacter.Tech.WILD) { wild = r; break; }
            if (wild != null) break;
        }
        check(wild != null && PeopleRules.found(wild).isEmpty(), "a wild planet has no people");
    }

    static void bonds() {
        for (long seed = 0; seed < 200; seed++)
            for (int n = 2; n <= 4; n++) {
                List<Bond> b = PeopleRules.bonds(n, seed);
                check(b.size() == n * (n - 1) / 2, "one bond a pair");
                if (n >= 3) check(b.stream().anyMatch(x -> x.tie() == Tie.FEUD), "three or more camps have a feud (seed " + seed + ")");
                check(b.equals(PeopleRules.bonds(n, seed)), "bonds by seed");
            }
        Set<Tie> seen = new HashSet<>();
        for (long seed = 0; seed < 50; seed++) for (Bond x : PeopleRules.bonds(2, seed)) seen.add(x.tie());
        check(seen.size() == 3, "two camps may be friends, wary or feuding: " + seen);
    }

    // ---- the dawns --------------------------------------------------------------------------------------------

    static void food() {
        PlanetPeople p = people(List.of(camp(0, 10, 10, 10), camp(1, 10, 10, 10), camp(2, 4, 4, 10)), List.of());
        List<Land> lands = List.of(new Land(false, false), new Land(true, true), new Land(true, true));
        PlanetPeople after = PeopleSim.dawn(p, 1, lands).people();
        check(after.camps().get(0).food() == 10 + PeopleSim.PLENTY, "gathered, the land's plenty, eaten: " + after.camps().get(0).food());
        check(after.camps().get(1).food() == 10 + PeopleSim.PLENTY + PeopleSim.FISH + PeopleSim.HUNT, "fish where a sea is near, a hunt where there are herds: " + after.camps().get(1).food());
        check(after.camps().get(2).food() == 10 + PeopleSim.PLENTY + PeopleSim.FISH, "a camp too small for a hunting party only fishes: " + after.camps().get(2).food());
        PlanetPeople full = people(List.of(camp(0, 10, 10, 40)), List.of());
        check(PeopleSim.dawn(full, 1, List.of(new Land(true, true))).people().camps().get(0).food() == 10 * PeopleSim.STORE_DAYS, "the store holds four days a head");
    }

    static void births() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 30)), List.of());
        PeopleSim.Result r = PeopleSim.dawn(p, 1, List.of(new Land(false, false)));
        check(r.people().camps().get(0).population() == 9, "food over twice the population: a party and a baby");
        check(r.events().stream().anyMatch(e -> e.kind() == Event.Kind.PARTY) && r.events().stream().anyMatch(e -> e.kind() == Event.Kind.BIRTH), "both are told");
        PlanetPeople full = people(List.of(camp(0, 12, 12, 40)), List.of());
        PeopleSim.Result f = PeopleSim.dawn(full, 1, List.of(new Land(false, false)));
        check(f.people().camps().get(0).population() == 12 && f.events().stream().anyMatch(e -> e.kind() == Event.Kind.PARTY), "a party but no baby past the camp's room");
        // Left alone, a fed camp grows to its room and no further.
        PlanetPeople grow = people(List.of(camp(0, 6, 11, 12)), List.of());
        for (int d = 1; d <= 60; d++) grow = PeopleSim.dawn(grow, d, List.of(new Land(false, false))).people();
        check(grow.camps().get(0).population() == 11, "it grows to its room: " + grow.camps().get(0).population());
    }

    static void hunger() {
        PlanetPeople p = people(List.of(camp(0, 12, 12, 0)), List.of());
        int[] pops = new int[6];
        for (int d = 1; d <= 6; d++) {
            // Its store raided bare every dawn: only what it gathers that day to eat.
            p = PeopleSim.dawn(p.camp(0, c -> c.withFood(0)), d, List.of(new Land(false, false))).people();
            pops[d - 1] = p.camps().get(0).population();
        }
        check(pops[0] == 12 && pops[1] == 11 && pops[2] == 11 && pops[3] == 10, "under half, one lost every other dawn: " + java.util.Arrays.toString(pops));
        PlanetPeople floor = people(List.of(new Camp(0, 0, 0, 0, "F", Trait.AUSTERE, 8, PeopleRules.FLOOR, 0, 5, 1, 0, true, 9, List.of(), Map.of(), List.of(), Map.of())), List.of());
        // Even a camp whose store is raided bare every dawn keeps its floor.
        for (int d = 1; d <= 20; d++) floor = PeopleSim.dawn(floor.camp(0, c -> c.withFood(0)), d, List.of(new Land(false, false))).people();
        check(floor.camps().get(0).population() == PeopleRules.FLOOR, "never below the floor by hunger");
    }

    static void raids() {
        PlanetPeople p = people(List.of(camp(0, 12, 12, 20), camp(1, 10, 10, 20)), List.of(new Bond(0, 1, Tie.FEUD)));
        List<Land> lands = List.of(new Land(false, false), new Land(false, false));
        int raids = 0, minPop = Integer.MAX_VALUE;
        Set<Integer> raiders = new HashSet<>();
        for (int d = 1; d <= 60; d++) {
            PeopleSim.Result r = PeopleSim.dawn(p, d, lands);
            for (Event e : r.events())
                if (e.kind() == Event.Kind.RAID) {
                    raids++;
                    raiders.add(e.camp());
                    check(e.amount() <= PeopleSim.RAID_TAKE, "a raid carries home at most " + PeopleSim.RAID_TAKE);
                }
            p = r.people();
            for (Camp c : p.camps()) minPop = Math.min(minPop, c.population());
        }
        check(raids >= 30 && raids <= 45, "each side of a feud raids once every three dawns: " + raids);
        check(raiders.size() == 2, "both sides raid");
        check(minPop >= PeopleRules.FLOOR, "a camp can't be wiped out by another");
        // A camp at the floor stops raiding and is left alone.
        PlanetPeople low = people(List.of(camp(0, 12, 12, 20), camp(1, PeopleRules.FLOOR, 10, 20)), List.of(new Bond(0, 1, Tie.FEUD)));
        boolean any = false;
        for (int d = 1; d <= 9; d++) {
            PeopleSim.Result r = PeopleSim.dawn(low.camp(1, c -> c.withPopulation(PeopleRules.FLOOR)), d, lands);
            any |= r.events().stream().anyMatch(e -> e.kind() == Event.Kind.RAID);
            low = r.people();
        }
        check(!any, "nobody raids, or is raided, at the floor");
        // Wary camps leave each other be.
        PlanetPeople wary = people(List.of(camp(0, 12, 12, 20), camp(1, 10, 10, 20)), List.of(new Bond(0, 1, Tie.WARY)));
        boolean met = false;
        for (int d = 1; d <= 12; d++) {
            PeopleSim.Result r = PeopleSim.dawn(wary, d, lands);
            met |= r.events().stream().anyMatch(e -> e.kind() == Event.Kind.RAID || e.kind() == Event.Kind.GIFT);
            wary = r.people();
        }
        check(!met, "wary camps neither raid nor gift");
    }

    static void gifts() {
        PlanetPeople p = people(List.of(camp(0, 6, 6, 24), camp(1, 12, 12, 0)), List.of(new Bond(0, 1, Tie.FRIENDS)));
        List<Land> lands = List.of(new Land(true, true), new Land(false, false));
        boolean gift = false;
        for (int d = 1; d <= 4 && !gift; d++) {
            PeopleSim.Result r = PeopleSim.dawn(p.camp(1, c -> c.withFood(0)), d, lands);
            gift = r.events().stream().anyMatch(e -> e.kind() == Event.Kind.GIFT && e.camp() == 0 && e.other() == 1);
            p = r.people();
        }
        check(gift, "a fed camp sends its hungry friend a gift party");
    }

    // ---- a ship comes down ------------------------------------------------------------------------------------

    static void meetings() {
        List<String> teams = new ArrayList<>();
        for (int i = 0; i < 40; i++) teams.add("team:" + i);
        for (Trait t : Trait.values()) {
            Set<Meeting> got = new HashSet<>();
            for (String team : teams) {
                Meeting m = PeopleRules.meeting(t, 99, 1, team);
                got.add(m);
                check(m == PeopleRules.meeting(t, 99, 1, team), "the same team gets the same first meeting");
            }
            Set<Meeting> want = switch (t) {
                case CURIOUS, FORGIVING, GREEDY -> Set.of(Meeting.AWE);
                case CAUTIOUS -> Set.of(Meeting.AWE, Meeting.FEAR);
                case AUSTERE -> Set.of(Meeting.FEAR);
                case STUBBORN -> Set.of(Meeting.FEAR, Meeting.SPEARS);
                case WARLIKE, PROUD -> Set.of(Meeting.SPEARS);
            };
            check(got.equals(want), t + " meets ships with " + want + ": " + got);
        }
        check(PeopleRules.memoryOf(Meeting.AWE, 3).orElseThrow().weight() > 0, "awe is remembered kindly");
        check(PeopleRules.memoryOf(Meeting.SPEARS, 3).orElseThrow().weight() < 0, "spears warily");
        check(PeopleRules.memoryOf(Meeting.FEAR, 3).isEmpty(), "fear leaves nothing");
    }

    static void catchUp() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
        List<Land> lands = List.of(new Land(false, false));
        PeopleSim.Result first = PeopleSim.catchUp(p.withDay(-1), 50, lands);
        check(first.steps() == 0 && first.people().day() == 50 && first.people().camps().equals(p.camps()), "a people that never lived starts today");
        PeopleSim.Result far = PeopleSim.catchUp(p.withDay(10), 50, lands);
        check(far.steps() == PeopleRules.CATCH_UP && far.people().day() == 50, "away forty days: three caught up, " + far.steps());
        PeopleSim.Result near = PeopleSim.catchUp(p.withDay(48), 50, lands);
        check(near.steps() == 2, "away two days: two");
        check(PeopleSim.catchUp(p.withDay(50), 50, lands).steps() == 0, "nothing on the same day");
        PlanetPeople three = p.withDay(47);
        for (long d = 48; d <= 50; d++) three = PeopleSim.dawn(three, d, lands).people();
        check(far.people().camps().equals(three.camps()), "the three caught up are the last three dawns");
    }

    static void memories() {
        Camp c = camp(0, 8, 8, 8).meeting("team:a", Meeting.AWE).meeting("team:a", Meeting.SPEARS);
        check(c.met().get("team:a") == Meeting.AWE, "a first meeting is never replaced");
        c = c.remember("team:a", new Memory(Memory.STOLE_ONE, PeopleRules.STOLE_ONE, 1)).remember("team:a", new Memory(Memory.RETURNED, PeopleRules.RETURNED, 2));
        check(c.regard("team:a") == PeopleRules.STOLE_ONE / 2 && c.regard("team:b") == 0, "returning one takes half the grudge back, and only that team's");
        check(c.seenBy("x").seenBy("x").seen().size() == 1, "seen once");
    }

    static void kit(List<PlanetRecipe> tribes) {
        for (PlanetRecipe r : tribes) {
            PlanetPeople p = PeopleRules.found(r).orElseThrow();
            Camp c = p.camps().get(0);
            var plan = CampKit.plan(r, c, p.seed());
            check(CampKit.FIRE.equals(plan.get(new CampPlan.Pos(0, 1, 0))) && CampKit.UNDER_FIRE.equals(plan.get(new CampPlan.Pos(0, 0, 0))), "a signal fire on a hay bale at the middle");
            check(plan.values().stream().noneMatch(b -> b.contains("glass")), "nothing of glass");
            check(plan.values().stream().anyMatch(b -> b.contains("rival_totem")), "a totem");
        }
    }
}

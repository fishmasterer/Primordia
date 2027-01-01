package dev.primordia.core.galaxy.people;

import dev.primordia.core.RealParts;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.dwell.Dwelling;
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
        // P5-b: dealing with them.
        eachKind();
        sideTaking();
        needs();
        gaps(tribes);
        feudNeed();
        rewards();
        floorBetweenTeams();
        fading();
        fearAndCalm();
        rekey();
        mending();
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
                0, 0, Need.NONE, List.of(), Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of(), List.of());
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
        PlanetPeople floor = people(List.of(camp(0, PeopleRules.FLOOR, 8, 0).withHungry(9)), List.of());
        // Even a camp whose store is raided bare every dawn keeps its floor.
        for (int d = 1; d <= 20; d++) floor = PeopleSim.dawn(floor.camp(0, c -> c.withFood(0)), d, List.of(new Land(false, false))).people();
        check(floor.camps().get(0).population() >= PeopleRules.FLOOR, "never below the floor by hunger");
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
        check(PeopleMemory.row(PeopleRules.memoryOf(Meeting.AWE).orElseThrow()).base() > 0, "awe is remembered kindly");
        check(PeopleMemory.row(PeopleRules.memoryOf(Meeting.SPEARS).orElseThrow()).base() < 0, "spears warily");
        check(PeopleRules.memoryOf(Meeting.FEAR).isEmpty(), "fear leaves nothing");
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
        PlanetPeople p = people(List.of(c), List.of());
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.STOLE_ONE, 1, 1).people();
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.RETURNED, 1, 2).people();
        check(PeopleMood.mood(p.camps().get(0), "team:a") == -10 && PeopleMood.mood(p.camps().get(0), "team:b") == 0,
                "returning one takes half the grudge back, and only that team's");
        check(c.seenBy("x").seenBy("x").seen().size() == 1, "seen once");
    }

    // ---- P5-b: dealing with them ------------------------------------------------------------------------------

    static PlanetPeople three() {
        return people(List.of(camp(0, 8, 12, 16), camp(1, 8, 12, 16), camp(2, 8, 12, 16)),
                List.of(new Bond(0, 1, Tie.FEUD), new Bond(0, 2, Tie.FRIENDS), new Bond(1, 2, Tie.WARY)));
    }

    static int mood(PlanetPeople p, int camp, String team) {
        return PeopleMood.mood(p.camps().get(camp), team);
    }

    static void eachKind() {
        for (var e : PeopleMemory.ROWS.entrySet()) {
            PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
            double size = e.getKey().equals(PeopleMemory.GIFT) ? 20 : 1;
            int m = mood(PeopleMood.remember(p, 0, "team:a", e.getKey(), size, 1).people(), 0, "team:a");
            double base = e.getValue().base();
            check(base > 0 ? m > 0 : base < 0 ? m < 0 : m == 0, e.getKey() + " moves the mood the way its row says: " + m);
        }
        // Spore's ten, the ship's three, and ours: every kind the brief names has a row.
        for (String k : List.of(PeopleMemory.GIFT, PeopleMemory.SOCIAL, PeopleMemory.RECRUIT, PeopleMemory.CONVERT, PeopleMemory.ATTACK,
                PeopleMemory.KILL, PeopleMemory.RAID, PeopleMemory.STEAL_BABY, PeopleMemory.HARM, PeopleMemory.DESTROY_TOOL,
                PeopleMemory.FROM_SKY, PeopleMemory.SPEARS, PeopleMemory.STOLE_ONE, PeopleMemory.NEED_MET))
            check(PeopleMemory.ROWS.containsKey(k), k + " has a row");
        // Gifts alone can't win a camp: they stop at their cap, and each one the same day is worth less.
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
        double first = PeopleMood.remember(p, 0, "team:a", PeopleMemory.GIFT, 20, 1).added();
        PlanetPeople once = PeopleMood.remember(p, 0, "team:a", PeopleMemory.GIFT, 20, 1).people();
        double second = PeopleMood.remember(once, 0, "team:a", PeopleMemory.GIFT, 20, 1).added();
        check(second < first, "a second gift the same day is worth less: " + first + " then " + second);
        for (int d = 1; d <= 40; d++) p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.GIFT, 64, d).people();
        check(mood(p, 0, "team:a") <= 30 && PeopleMood.band(p.camps().get(0), "team:a") == PeopleMood.Band.LIKED, "gifts stop at Liked: " + mood(p, 0, "team:a"));
        // Meeting needs is the strongest good: it takes a camp the rest of the way.
        check(PeopleMemory.row(PeopleMemory.NEED_MET).base() > PeopleMemory.row(PeopleMemory.SOCIAL).base()
                && PeopleMemory.row(PeopleMemory.NEED_MET).base() > PeopleMemory.row(PeopleMemory.GIFT).worth(64), "a need met is the strongest good memory");
        // A team's memories are its own.
        check(mood(once, 0, "team:b") == 0, "another team's mood is untouched");
    }

    static void sideTaking() {
        PeopleMood.Result r = PeopleMood.remember(three(), 0, "team:a", PeopleMemory.SOCIAL, 1, 1);
        check(r.added() == 8, "a performance is worth 8: " + r.added());
        check(mood(r.people(), 1, "team:a") == -4, "the camp it feuds with takes it half as badly: " + mood(r.people(), 1, "team:a"));
        check(mood(r.people(), 2, "team:a") == 0, "a friendly camp isn't moved");
        PeopleMood.Result bad = PeopleMood.remember(three(), 0, "team:a", PeopleMemory.ATTACK, 1, 1);
        check(mood(bad.people(), 1, "team:a") == 0, "harm done to its enemy is not a good memory");
        PeopleMood.Result sides = PeopleMood.remember(three(), 1, "team:a", PeopleMemory.TOOK_SIDES, 10, 1);
        check(mood(sides.people(), 0, "team:a") == 0, "taking sides doesn't spread further");
    }

    static void needs() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 4)), List.of());
        Need n = PeopleNeeds.dawn(p, p.camps().get(0), 5, PeopleNeeds.Options.NONE);
        check(n.kind() == Need.Kind.HUNGRY && n.open(), "a camp short of food asks for food");
        p = p.camp(0, c -> c.withNeed(n));
        PlanetPeople part = PeopleNeeds.fed(p, 0, "team:a", 3, 5);
        check(part.camps().get(0).need().open() && part.camps().get(0).need().progress() == 3 && part.camps().get(0).food() == 7, "food short of a day's counts toward it");
        PlanetPeople met = PeopleNeeds.fed(part, 0, "team:a", 5, 5);
        check(!met.camps().get(0).need().open() && met.camps().get(0).need().paid().equals(List.of("team:a")), "a day's food meets it");
        check(met.camps().get(0).of("team:a").containsKey(PeopleMemory.NEED_MET), "and the camp remembers who did");
        PlanetPeople berry = PeopleNeeds.fed(met, 0, "team:b", 1, 5);
        check(!berry.camps().get(0).need().paid().contains("team:b") && !berry.camps().get(0).of("team:b").containsKey(PeopleMemory.NEED_MET),
                "a second team isn't paid for a berry: it must bring a day's food itself");
        PlanetPeople both = PeopleNeeds.fed(met, 0, "team:b", 8, 5);
        check(both.camps().get(0).need().paid().equals(List.of("team:a", "team:b")) && both.camps().get(0).of("team:b").containsKey(PeopleMemory.NEED_MET),
                "a second team that brought it the same dawn is paid too");
        check(PeopleNeeds.meet(both, 0, "team:a", 5).isEmpty(), "each team is paid once");
        check(PeopleNeeds.meet(met, 0, "team:c", 6).isEmpty(), "but not a team that comes the day after");
        Need next = PeopleNeeds.dawn(both, both.camps().get(0).withFood(40), 6, PeopleNeeds.Options.NONE);
        check(next.kind() != Need.Kind.HUNGRY || next.open(), "a met need is over at the next dawn");
        // An open need never fails, however long nobody comes.
        PlanetPeople wait = p;
        for (int d = 6; d <= 40; d++) wait = PeopleSim.dawn(wait.camp(0, c -> c.withFood(0)), d, PeopleSim.World.of(List.of(new Land(false, false)))).people();
        check(wait.camps().get(0).need().kind() == Need.Kind.HUNGRY && wait.camps().get(0).need().since() == 5, "an open need waits: " + wait.camps().get(0).need());
        // Over many dawns a fed camp asks for each of the others the planet, and its people's body, allow.
        Set<Need.Kind> seen = new HashSet<>();
        PeopleNeeds.Options all = new PeopleNeeds.Options(List.of("minecraft:fern"), List.of(DEEP, FIND, DRIVE));
        PlanetPeople fed = three();
        for (int d = 1; d <= 300; d++) {
            Need x = PeopleNeeds.dawn(fed, fed.camps().get(0), d, all);
            seen.add(x.kind());
            if (x.kind() == Need.Kind.SICK) check(x.item().equals("minecraft:fern"), "a sick camp asks for a plant of another land");
            if (x.kind() == Need.Kind.FEUD) check(x.other() == 1, "peace with the camp it feuds with");
            if (x.kind() == Need.Kind.FETCH) check(x.item().equals("deep|minecraft:kelp"), "a fetch says from where and what");
        }
        check(seen.containsAll(Set.of(Need.Kind.BEAST, Need.Kind.FEUD, Need.Kind.LOST, Need.Kind.SICK, Need.Kind.FETCH, Need.Kind.NONE)), "every need comes up: " + seen);
        Set<Need.Kind> none = new HashSet<>();
        PlanetPeople small = people(List.of(camp(0, PeopleRules.FLOOR, 12, 16)), List.of());
        for (int d = 1; d <= 200; d++) none.add(PeopleNeeds.dawn(small, small.camps().get(0), d, PeopleNeeds.Options.NONE).kind());
        check(none.equals(Set.of(Need.Kind.NONE)), "a camp at its floor on a planet with no hunters or other plants asks nothing: " + none);
        check(asked(small, List.of(FIND)).equals(Set.of(Need.Kind.NONE)), "at its floor it has no young one to lose");
    }

    private static final CityMissions.Ask DEEP = new CityMissions.Ask(CityMissions.Kind.FETCH, "deep|minecraft:kelp"), FIND = new CityMissions.Ask(CityMissions.Kind.FIND, ""),
            DRIVE = new CityMissions.Ask(CityMissions.Kind.DRIVE, "");

    private static Set<Need.Kind> asked(PlanetPeople p, List<CityMissions.Ask> gaps) {
        Set<Need.Kind> out = new HashSet<>();
        for (int d = 1; d <= 300; d++) out.add(PeopleNeeds.dawn(p, p.camps().get(0), d, new PeopleNeeds.Options(List.of(), gaps)).kind());
        return out;
    }

    /** What a camp asks for because its people's body can't do it: a city's rule, read off the body. */
    static void gaps(List<PlanetRecipe> tribes) {
        PlanetPeople one = people(List.of(camp(0, 8, 12, 16)), List.of());
        check(asked(one, List.of(DEEP, DRIVE)).equals(Set.of(Need.Kind.NONE, Need.Kind.FETCH, Need.Kind.BEAST)), "a people with a nose loses nobody");
        check(asked(one, List.of(FIND)).equals(Set.of(Need.Kind.NONE, Need.Kind.LOST)), "a people no hunter goes for asks to be rid of none");
        for (Need.Kind k : Need.Kind.values()) check(k.gap() == PeopleNeeds.ask(Need.of(k, 1, -1, "deep|minecraft:kelp")).isPresent(), "only what a body lacks is a city's ask too: " + k);
        // What it teaches: once a kind, a team and a camp.
        Camp c = one.camps().get(0), then = PeopleNeeds.taught(c, "town:a", Need.Kind.FETCH);
        check(PeopleNeeds.teaches(c, "town:a", Need.Kind.FETCH) && !PeopleNeeds.teaches(then, "town:a", Need.Kind.FETCH), "the first time only");
        check(PeopleNeeds.teaches(then, "town:b", Need.Kind.FETCH) && PeopleNeeds.teaches(then, "town:a", Need.Kind.LOST), "each team and each kind has its own");
        check(!PeopleNeeds.teaches(c, "town:a", Need.Kind.HUNGRY), "food teaches nothing");
        int all = 0, deep = 0, dark = 0, lost = 0, hunted = 0, none = 0;
        for (PlanetRecipe r : tribes) {
            var body = r.character().people().flatMap(pp -> PeopleLook.of(r, pp, RealParts.PARTS));
            if (body.isEmpty()) continue;
            var f = CityNeeds.Folk.of(body.get(), RealParts.PARTS, Dwelling.LAND);
            all++;
            if (CityNeeds.reaches(f).contains(CityNeeds.Reach.DEEP)) deep++;
            if (CityNeeds.reaches(f).contains(CityNeeds.Reach.DARK)) dark++;
            if (CityNeeds.loses(f)) lost++;
            if (CityNeeds.hunted(f)) hunted++;
            if (CityNeeds.asks(f, true).isEmpty()) none++;
        }
        System.out.printf("Bodies of %d tribe worlds: no swimming %d, no night eyes %d, no nose %d, hunted %d, none of these %d%n", all, deep, dark, lost, hunted, none);
        check(all > 0 && none < all, "the peoples of other planets lack something");
    }

    static void feudNeed() {
        PlanetPeople p = three().camp(0, c -> c.withNeed(Need.of(Need.Kind.FEUD, 3, 1, "")));
        check(!PeopleNeeds.peaceAllowed(p, 0, "team:a"), "no peace gift for a team not Liked by both");
        for (int d = 1; d <= 3; d++) {
            p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, d).people();
            p = PeopleMood.remember(p, 1, "team:a", PeopleMemory.NEED_MET, 1, d).people();
        }
        check(PeopleNeeds.peaceAllowed(p, 0, "team:a"), "Liked by both, a team may carry it");
        PlanetPeople peace = PeopleNeeds.meet(p, 0, "team:a", 4).orElseThrow();
        check(peace.tie(0, 1) == Tie.WARY, "making peace ends the feud");
        check(mood(peace, 1, "team:a") >= mood(p, 1, "team:a") && peace.camps().get(0).need().paid().contains("team:a"), "the need is met, and the other camp holds nothing against it");
    }

    static void rewards() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16), camp(1, 8, 12, 16)), List.of(new Bond(0, 1, Tie.WARY)));
        check(PeopleMood.owed(p.camps().get(0), "team:a").isEmpty(), "nothing owed at Neutral");
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, 1).people();
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.FROM_SKY, 1, 1).people();
        check(PeopleMood.owed(p.camps().get(0), "team:a").equals(List.of(PeopleMood.Band.LIKED)), "Liked is owed its reward");
        p = p.camp(0, c -> PeopleMood.rewardedTo(c, "team:a"));
        check(PeopleMood.owed(p.camps().get(0), "team:a").isEmpty(), "and paid once");
        for (int d = 2; d <= 3; d++) p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, d).people();
        check(PeopleMood.owed(p.camps().get(0), "team:a").equals(List.of(PeopleMood.Band.FRIENDLY)), "then Friendly: " + mood(p, 0, "team:a"));
        check(!PeopleMood.allFriendly(p, "team:a"), "one camp of two Friendly isn't the people won");
        for (int d = 1; d <= 3; d++) p = PeopleMood.remember(p, 1, "team:a", PeopleMemory.NEED_MET, 1, d).people();
        p = PeopleMood.remember(p, 1, "team:a", PeopleMemory.FROM_SKY, 1, 1).people();
        check(PeopleMood.allFriendly(p, "team:a") && !PeopleMood.allFriendly(p, "team:b"), "every camp Friendly: the people are the team's");
        // Fallen and climbed again, a band is not paid twice.
        Camp paid = PeopleMood.rewardedTo(p.camps().get(0), "team:a");
        PlanetPeople fell = people(List.of(paid), List.of());
        for (int d = 4; d <= 6; d++) fell = PeopleMood.remember(fell, 0, "team:a", PeopleMemory.KILL, 1, d).people();
        fell = PeopleMood.remember(fell, 0, "team:a", PeopleMemory.KILL, 1, 7).people();
        check(PeopleMood.owed(fell.camps().get(0), "team:a").isEmpty(), "a band is rewarded once");
    }

    static void floorBetweenTeams() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
        for (int d = 1; d <= 2; d++) p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, d).people();
        Camp c = p.camps().get(0);
        check(PeopleMood.shielded(c, "team:b", (x, y) -> false), "a camp Liked by one team is shielded from another");
        check(!PeopleMood.shielded(c, "team:b", (x, y) -> true), "unless the two are at war");
        check(!PeopleMood.shielded(c, "team:a", (x, y) -> false), "never from the team that likes it");
        check(!PeopleMood.shielded(camp(0, 8, 12, 16), "team:b", (x, y) -> false), "a camp nobody is Liked by has no shield");
        // Fights never take a camp below its floor, for anyone; and a raid on it still happens and still pays.
        PlanetPeople low = people(List.of(camp(0, PeopleRules.FLOOR, 12, 0)), List.of());
        for (int d = 1; d <= 10; d++) low = PeopleSim.dawn(low.camp(0, x -> x.withFood(0)), d, List.of(new Land(false, false))).people();
        check(low.camps().get(0).population() >= PeopleRules.FLOOR, "the floor holds");
    }

    static void fading() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.SOCIAL, 1, 1).people();
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.ATTACK, 1, 1).people();
        int before = mood(p, 0, "team:a");
        PlanetPeople away = p;
        for (int d = 2; d <= 4; d++) away = PeopleMood.fade(away, Set.of(), d);
        check(away.camps().get(0).of("team:a").get(PeopleMemory.SOCIAL).value() == 8, "nobody online: good memories keep");
        check(away.camps().get(0).of("team:a").get(PeopleMemory.ATTACK).value() > -6, "but grudges fade");
        check(mood(away, 0, "team:a") >= before, "so no mood falls toward Hated while a team is away");
        PlanetPeople here = PeopleMood.fade(p, Set.of("team:a"), 2);
        check(here.camps().get(0).of("team:a").get(PeopleMemory.SOCIAL).value() < 8, "online, good memories fade too");
        PlanetPeople same = PeopleMood.fade(p, Set.of("team:a"), 1);
        check(same.camps().get(0).of("team:a").get(PeopleMemory.SOCIAL).value() == 8, "nothing fades the day it happened");
    }

    static void fearAndCalm() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16)), List.of());
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.RAID, 1, 1).people().camp(0, c -> c.with(e -> e.feared.add("team:a")));
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.KILL, 1, 1).people();
        check(p.camps().get(0).fears("team:a"), "a raided camp fears the team");
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, 2).people();
        check(p.camps().get(0).fears("team:a"), "still, while its mood is below Neutral: " + mood(p, 0, "team:a"));
        p = PeopleMood.remember(p, 0, "team:a", PeopleMemory.NEED_MET, 1, 3).people();
        check(!p.camps().get(0).fears("team:a"), "until it climbs back: " + mood(p, 0, "team:a"));
    }

    static void rekey() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 16).meeting("player:x", Meeting.AWE)), List.of());
        p = PeopleMood.remember(p, 0, "player:x", PeopleMemory.SOCIAL, 1, 1).people();
        p = PeopleMood.remember(p, 0, "town:t", PeopleMemory.SOCIAL, 1, 1).people();
        p = PeopleMood.remember(p, 0, "player:x", PeopleMemory.ATTACK, 1, 1).people();
        PlanetPeople moved = PeopleMood.rekey(p, "player:x", "town:t");
        Camp c = moved.camps().get(0);
        check(!c.memories().containsKey("player:x") && c.met().get("town:t") == Meeting.AWE, "a player's memories go with them into their town");
        check(c.of("town:t").get(PeopleMemory.SOCIAL).value() == 8 && c.of("town:t").get(PeopleMemory.ATTACK).value() == -6,
                "kind by kind, nothing counts twice: " + c.of("town:t"));
        check(PeopleMood.rekey(moved, "player:x", "town:t") == moved, "nothing to move twice");
    }

    static void mending() {
        PlanetPeople p = people(List.of(camp(0, 8, 12, 40).with(e -> {
            e.harm = 25;
            e.huts = PeopleRules.HUTS - 2;
            e.tools = 0;
            e.young = 2;
        })), List.of());
        List<Land> lands = List.of(new Land(true, true));
        PlanetPeople next = PeopleSim.dawn(p, 1, lands).people();
        check(next.camps().get(0).harm() == 23 && next.camps().get(0).huts() == PeopleRules.HUTS - 2, "harm mends a little each dawn");
        for (int d = 2; d <= 14; d++) next = PeopleSim.dawn(next, d, lands).people();
        check(next.camps().get(0).harm() == 0 && next.camps().get(0).huts() == PeopleRules.HUTS && next.camps().get(0).tools() == PeopleRules.TOOLS, "until all is mended");
        check(next.camps().get(0).young() <= next.camps().get(0).population(), "the young are some of the population");
        PlanetPeople born = people(List.of(camp(0, 6, 12, 40)), List.of());
        born = PeopleSim.dawn(born, 2, lands).people();
        check(born.camps().get(0).young() == 1, "a birth is a young one: " + born.camps().get(0).young());
        PlanetPeople beaten = people(List.of(camp(0, PeopleRules.FLOOR, 12, 40)), List.of());
        for (int d = 1; d <= 2; d++) beaten = PeopleSim.dawn(beaten.camp(0, c -> c.withFood(Math.max(c.food(), c.population()))), d, List.of(new Land(false, false))).people();
        check(beaten.camps().get(0).population() > PeopleRules.FLOOR, "a camp beaten down to its floor regrows: " + beaten.camps().get(0).population());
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

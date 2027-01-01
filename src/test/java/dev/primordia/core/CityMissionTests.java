package dev.primordia.core;

import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityMissions.Standing;
import dev.primordia.core.civ.rival.CityMissions.State;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Build;
import dev.primordia.core.civ.rival.CityNeeds.Folk;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.civ.rival.CityNeeds.Suit;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.wild.WildPool;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.core.CivTests.check;

/** What rival cities ask of a town ({@link CityMissions}). Run by {@link CivTests}. */
final class CityMissionTests {
    private CityMissionTests() {}

    private static final UUID TOWN = new UUID(7, 9);
    private static final List<String> WANTS = List.of("minecraft:sand", "minecraft:wheat");

    static void run() {
        offers();
        missions();
        numbers();
        spirits();
        gaps();
        drawn();
        bodies();
        places();
        lessons();
        shares();
    }

    private static Standing free(UUID city, int relation, boolean festive, boolean near, List<String> targets) {
        return new Standing(city, false, Optional.empty(), relation, WANTS, targets, festive, near);
    }

    private static Set<Kind> kinds(int relation, boolean festive, boolean near, List<String> targets) {
        Set<Kind> out = EnumSet.noneOf(Kind.class);
        for (int i = 0; i < 40; i++) for (long w = 0; w < 20; w++) CityMissions.offer(free(new UUID(3, i), relation, festive, near, targets), TOWN, w).ifPresent(a -> out.add(a.kind()));
        return out;
    }

    private static void offers() {
        int asked = 0;
        for (int i = 0; i < 50; i++)
            for (long w = 0; w < 40; w++) {
                Standing s = free(new UUID(i, i * 31L + 5), 30, true, true, List.of("x"));
                Optional<Ask> a = CityMissions.offer(s, TOWN, w);
                if (!a.equals(CityMissions.offer(s, TOWN, w))) throw new AssertionError("the same ask each time");
                if (a.isPresent()) asked++;
                if (a.isPresent() && a.get().kind() == Kind.DELIVER && !WANTS.contains(a.get().target())) throw new AssertionError("a delivery is of a wanted good");
            }
        check("a city asks in about six windows in ten: " + asked, asked > 1000 && asked < 1400);
        check("all four kinds are asked", kinds(30, true, true, List.of("x")).equals(EnumSet.of(Kind.DELIVER, Kind.ESCORT, Kind.FESTIVAL, Kind.SIEGE)));
        check("no festival without a Temple, no escort from too far, no war without a city to take", kinds(30, false, false, List.of()).equals(EnumSet.of(Kind.DELIVER)));
        check("war is asked only of a friend", !kinds(10, true, true, List.of("x")).contains(Kind.SIEGE));
        check("a city that dislikes the town asks nothing", kinds(-1, true, true, List.of("x")).isEmpty());
        Standing held = new Standing(TOWN, true, Optional.empty(), -40, WANTS, List.of(), true, true);
        check("a held city that is content asks nothing", CityMissions.offer(held, TOWN, 1).isEmpty());
        check("an unhappy one asks for what it lacks", CityMissions.offer(new Standing(TOWN, true, Optional.of("minecraft:bread"), -40, WANTS, List.of(), true, true), TOWN, 1)
                .equals(Optional.of(new Ask(Kind.DELIVER, "minecraft:bread"))));
        check("windows are three online days", CityMissions.window(0) == 0 && CityMissions.window(2) == 0 && CityMissions.window(3) == 1);
    }

    private static void missions() {
        UUID city = new UUID(1, 2), other = new UUID(1, 3);
        Mission m = Mission.taken(new Ask(Kind.DELIVER, "minecraft:sand"), city, 2, 6, 0);
        check("three days for a delivery", m.active() && m.due() == 9 && m.left(6) == 3 && !m.late(9) && m.late(10) && m.left(20) == 0);
        Mission done = m.ended(State.DONE);
        check("an ended mission stays as it ended", !done.active() && done.ended(State.FAILED).state() == State.DONE && !done.late(99));
        check("robbers come once", m.spring().sprung() && m.at(5).at() == 5 && m.spring().at(5).sprung());
        List<Mission> all = new ArrayList<>(List.of(m));
        check("one at a time from each city", CityMissions.answered(all, city, 9) && !CityMissions.answered(all, other, 2));
        check("not asked twice in a window", CityMissions.answered(List.of(done), city, 2) && !CityMissions.answered(List.of(done), city, 3));
        check("a refusal is an answer", CityMissions.answered(List.of(Mission.refused(new Ask(Kind.ESCORT, ""), city, 2)), city, 2));
        all.add(m);
        check("two leave room", CityMissions.room(all));
        all.add(Mission.spirits(TOWN, "food", -5, 1));
        check("the town's own doesn't count", CityMissions.room(all));
        all.add(m);
        check("three are the most", !CityMissions.room(all));
        check("old answers are dropped, open missions kept", CityMissions.kept(List.of(m, done), 3).equals(List.of(m)) && CityMissions.kept(List.of(m, done), 2).size() == 2);
        check("the town's own never runs out", !Mission.spirits(TOWN, "food", -5, 1).late(100_000));
    }

    private static void numbers() {
        List<String> problems = new ArrayList<>();
        var t = CityMissions.Tuning.read(Map.of("pay_siege", 3000.0, "most", -1.0, "nonsense", 1.0, "relation_failed", -9.0), problems);
        check("the file's numbers are used", t.whole("pay_siege") == 3000 && t.whole("relation_failed") == -9 && t.whole("most") == 3);
        check("wrong ones are named", problems.size() == 2);
        check("each kind has its days and pay", List.of(Kind.DELIVER, Kind.ESCORT, Kind.FESTIVAL, Kind.SIEGE).stream().allMatch(k -> CityMissions.pay(k) > 0 && CityMissions.now().whole("days_" + CityMissions.id(k)) > 0));
        check("the town pays itself nothing", CityMissions.pay(Kind.SPIRITS) == 0);
    }

    private static void spirits() {
        check("the mood goes up one band, no further", MoodState.of(10).lifted().band() == TownMood.Band.WEARY && MoodState.of(22).lifted().band() == TownMood.Band.RESTLESS
                && MoodState.of(36).lifted().band() == TownMood.Band.CONTENT);
        check("every line citizens ask for in a city has a remedy", TownMood.forCity(0, 100, 0, true, 0, 0).stream().filter(r -> r.source() != TownMood.Source.WAYS).allMatch(r -> CityMissions.remedy(r.source()).isPresent()));
    }

    private static Folk folk(Dwelling home, WayOfLife way, Diet diet, Set<String> abilities, Sense... senses) {
        return new Folk(home, way, diet, abilities, Set.of(senses));
    }

    /** Each new kind comes from what a people lacks: its home, its senses, its way of life. */
    private static void gaps() {
        Set<String> none = Set.of(), all = Set.of(Abilities.SWIM, Abilities.NIGHT_EYES);
        check("the sea wants what is high and dry", CityNeeds.reaches(folk(Dwelling.WATER, WayOfLife.SCHOOL, Diet.OMNIVORE, all)).equals(List.of(Reach.HIGH)));
        check("the caves want what the sun shines on", CityNeeds.reaches(folk(Dwelling.UNDERGROUND, WayOfLife.BURROWER, Diet.OMNIVORE, all)).equals(List.of(Reach.SKY)));
        check("the land wants the deep and the dark", CityNeeds.reaches(folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, none)).equals(List.of(Reach.DEEP, Reach.DARK)));
        check("gills or fins take the deep", CityNeeds.reaches(folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, Set.of(Abilities.GILLS))).equals(List.of(Reach.DARK))
                && CityNeeds.reaches(folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, Set.of(Abilities.SWIM))).equals(List.of(Reach.DARK)));
        check("who goes anywhere asks for nothing from there", CityNeeds.reaches(folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, all)).isEmpty());
        for (Dwelling d : Dwelling.values()) {
            boolean low = d == Dwelling.WATER || d == Dwelling.UNDERGROUND;
            check("a nose finds its own, at home in the open: " + d, CityNeeds.loses(folk(d, WayOfLife.TANK, Diet.OMNIVORE, none, Sense.NOSE)) == low && CityNeeds.loses(folk(d, WayOfLife.TANK, Diet.OMNIVORE, none, Sense.EYES)));
        }
        Set<WayOfLife> prey = EnumSet.of(WayOfLife.HERD, WayOfLife.SCHOOL, WayOfLife.SCAVENGER, WayOfLife.BURROWER);
        for (WayOfLife w : WayOfLife.values()) for (Diet d : Diet.values())
            check("who is hunted: " + w + " " + d, CityNeeds.hunted(folk(Dwelling.LAND, w, d, none)) == (prey.contains(w) && d != Diet.CARNIVORE));
        Folk herd = folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, none);
        check("no hunter where nothing hostile comes", CityNeeds.asks(herd, true).stream().anyMatch(a -> a.kind() == Kind.DRIVE) && CityNeeds.asks(herd, false).stream().noneMatch(a -> a.kind() == Kind.DRIVE));
        check("a thing and its ground", CityNeeds.reach("deep|minecraft:kelp") == Reach.DEEP && CityNeeds.item("deep|minecraft:kelp").equals("minecraft:kelp") && CityNeeds.item("minecraft:sand").equals("minecraft:sand"));
        check("a people that lacks nothing asks as before", CityNeeds.asks(folk(Dwelling.LAND, WayOfLife.TANK, Diet.OMNIVORE, all, Sense.NOSE), true).isEmpty());
    }

    /** Half of what a city asks is what its people lack, the other half exactly as it was; the same each time it is looked at. */
    private static void drawn() {
        List<Ask> needs = CityNeeds.asks(folk(Dwelling.LAND, WayOfLife.HERD, Diet.HERBIVORE, Set.of()), true);
        int old = 0, gap = 0;
        Set<Ask> seen = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) for (long w = 0; w < 40; w++) {
            UUID city = new UUID(i, i * 31L + 5);
            Standing s = new Standing(city, false, Optional.empty(), 30, WANTS, List.of("x"), true, true, needs);
            Optional<Ask> a = CityMissions.offer(s, TOWN, w), plain = CityMissions.offer(free(city, 30, true, true, List.of("x")), TOWN, w);
            if (!a.equals(CityMissions.offer(s, TOWN, w))) throw new AssertionError("the same ask each time");
            if (a.isPresent() != plain.isPresent()) throw new AssertionError("a city asks no more often than it did");
            if (a.isEmpty()) continue;
            if (a.get().kind().gap()) gap++;
            else if (a.equals(plain)) old++;
            else throw new AssertionError("the old asks are as they were");
            if (a.get().kind().gap()) seen.add(a.get());
        }
        check("half and half: " + old + " and " + gap, Math.abs(old - gap) < (old + gap) / 12);
        check("everything they lack is asked for some time: " + seen.size() + " of " + needs.size(), seen.equals(Set.copyOf(needs)));
        check("a city the town holds asks as before", CityMissions.offer(new Standing(TOWN, true, Optional.empty(), 30, WANTS, List.of(), true, true, needs), TOWN, 1).isEmpty());
    }

    private static void bodies() {
        check("days", CityMissions.now().whole("days_fetch") == 3 && CityMissions.now().whole("days_find") == 3 && CityMissions.now().whole("days_drive") == 4);
        check("pay", CityMissions.pay(Kind.FETCH) == 750 && CityMissions.pay(Kind.FIND) == 1000 && CityMissions.pay(Kind.DRIVE) == 1500);
        check("guarding pays two thirds", CityMissions.pay(Kind.FIND, true) == 667 && CityMissions.pay(Kind.FIND, false) == 1000);
        Build plain = new Build(Set.of(), Set.of(Sense.EYES), true, false, false), fish = new Build(Set.of(Abilities.GILLS), Set.of(Sense.HEAT), false, true, false);
        check("whom the ground suits", CityNeeds.suits(Reach.HIGH, plain) && !CityNeeds.suits(Reach.DEEP, plain) && CityNeeds.suits(Reach.DEEP, fish) && !CityNeeds.suits(Reach.SKY, fish) && !CityNeeds.suits(Reach.DARK, fish));
        check("marks", Suit.HEAT.of(fish) && Suit.STRONG.of(fish) && !Suit.NOSE.of(fish) && !Suit.CHARM.of(fish));
        for (Kind k : Kind.values()) check("three marks at most: " + k, k.gap() ? !CityNeeds.suits(new Ask(k, "dark|x")).isEmpty() && CityNeeds.suits(new Ask(k, "dark|x")).size() <= 3 : CityNeeds.suits(new Ask(k, "")).isEmpty());
        check("any body can, a friend halves it, the right one is quickest", CityNeeds.pace(false, false) == 1 && CityNeeds.pace(false, true) == 2 && CityNeeds.pace(true, false) > 2);
        check("the open sky only by day", !CityNeeds.now(Reach.SKY, true) && CityNeeds.now(Reach.SKY, false) && CityNeeds.now(Reach.DEEP, true));
        check("who carries whom", CityNeeds.carries(1.5, 1) && !CityNeeds.carries(1.4, 1));
        check("a hunter runs when hurt, or from a giant", CityNeeds.frightens(0.49, 1, 2) && !CityNeeds.frightens(0.5, 1, 1) && CityNeeds.frightens(1, 3, 2));
    }

    private static void places() {
        for (int n = 0; n < 300; n++) {
            int[] at = CityNeeds.spot(77, n, 120, 300);
            double d = Math.hypot(at[0], at[1]);
            if (d < 119 || d > 301) throw new AssertionError("in its ring: " + d);
            int x = at[0], z = at[1];
            int[] c = CityNeeds.circle(x, z);
            double off = Math.hypot(c[0] - x, c[1] - z);
            if (off > CityNeeds.CIRCLE - 8 || off < 8) throw new AssertionError("the circle holds them, and they are not in its middle: " + off);
            var way = CityNeeds.scent(x, z);
            double edge = Math.hypot(way.get(0).x() - c[0], way.get(0).z() - c[1]), last = Math.hypot(way.get(way.size() - 1).x() - x, way.get(way.size() - 1).z() - z);
            if (Math.abs(edge - CityNeeds.CIRCLE) > 2 || last > CityNeeds.SEEN || way.size() > 12) throw new AssertionError("the scent leads from the edge to them: " + edge + ", " + last + ", " + way.size());
            for (int i = 1; i < way.size(); i++) if (Math.hypot(way.get(i).x() - way.get(i - 1).x(), way.get(i).z() - way.get(i - 1).z()) > CityNeeds.SMELT) throw new AssertionError("from each stretch the next is smelt");
        }
        UUID city = new UUID(1, 2);
        check("two towns, two places", CityNeeds.seed(city, TOWN, 3, Kind.FIND) != CityNeeds.seed(city, new UUID(7, 10), 3, Kind.FIND));
    }

    /** A step to a part once for each town, city and kind. */
    private static void lessons() {
        CityStanding s = CityStanding.fresh(new UUID(1, 2), TOWN, 0), other = CityStanding.fresh(new UUID(1, 3), TOWN, 0);
        check("old kinds teach nothing", List.of(Kind.DELIVER, Kind.ESCORT, Kind.FESTIVAL, Kind.SIEGE, Kind.SPIRITS).stream().noneMatch(k -> CityNeeds.teaches(s, k)));
        CityStanding then = CityNeeds.taught(s, Kind.FETCH);
        check("each new kind once", CityNeeds.teaches(s, Kind.FETCH) && !CityNeeds.teaches(then, Kind.FETCH) && CityNeeds.teaches(then, Kind.FIND) && CityNeeds.teaches(then, Kind.DRIVE));
        check("and for each city", CityNeeds.teaches(other, Kind.FETCH));
    }

    /** How many of the peoples that worlds make ask for each. */
    private static void shares() {
        for (WildPool era : List.of(WildPool.FIRST, WildPool.THIRD)) for (Dwelling home : List.of(Dwelling.LAND, Dwelling.WATER, Dwelling.UNDERGROUND)) {
            int all = 0, deep = 0, dark = 0, lost = 0, drive = 0, none = 0;
            for (long world = 1; world <= 100; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
                Folk f = Folk.of(PeopleTests.people(world, row, i, era), RealParts.PARTS, home);
                all++;
                if (CityNeeds.reaches(f).contains(Reach.DEEP)) deep++;
                if (CityNeeds.reaches(f).contains(Reach.DARK)) dark++;
                if (CityNeeds.loses(f)) lost++;
                if (CityNeeds.hunted(f)) drive++;
                if (CityNeeds.asks(f, true).isEmpty()) none++;
            }
            System.out.printf(java.util.Locale.ROOT, "Asks of %d %s cities, parts %s: fetch from the deep %.1f%%, from the dark %.1f%%, find %.1f%%, drive off %.1f%%, nothing of these %.1f%%%n", all, home, era,
                    100.0 * deep / all, 100.0 * dark / all, 100.0 * lost / all, 100.0 * drive / all, 100.0 * none / all);
            check("most peoples lack something", none < all / 4);
        }
    }
}

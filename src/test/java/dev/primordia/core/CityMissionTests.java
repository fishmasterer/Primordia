package dev.primordia.core;

import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityMissions.Standing;
import dev.primordia.core.civ.rival.CityMissions.State;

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
}

package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.civ.act.ActVote;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.act.GrandActRules.Held;
import dev.primordia.core.civ.act.GrandActRules.Need;
import dev.primordia.core.civ.act.GrandActTuning;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.rival.Bar;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the grand acts and the vote on a last one ({@code core.civ.act}). Run with {@code ./gradlew actTests}. */
public final class GrandActTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        tuningFile();
        sporesNumbers();
        earned();
        vote();
        quietDay();
        System.out.println("GrandActTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tuningFile() throws Exception {
        Map<String, Double> section = new LinkedHashMap<>();
        JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/primordia/civ_tuning.json"))).getAsJsonObject()
                .getAsJsonObject("acts").entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
        List<String> problems = new ArrayList<>();
        check("the file holds every number, at its usual value", GrandActTuning.read(section, problems).equals(GrandActTuning.USUAL)
                && section.keySet().equals(GrandActTuning.USUAL.numbers().keySet()) && problems.isEmpty());
        GrandActTuning odd = GrandActTuning.read(Map.of("nope", 1.0, "last_price", -5.0, "stonefall_rest", 9.0), problems);
        check("a wrong name or number is told and left out", problems.size() == 2 && odd.whole("last_price") == 12000 && odd.whole("stonefall_rest") == 9);
    }

    static void sporesNumbers() {
        check("the first of each route", is(GrandAct.STONEFALL, 2, 4000) && is(GrandAct.QUIET_DAY, 1, 2000) && is(GrandAct.FAT_PURSE, 2, 4000));
        check("the second of each route", is(GrandAct.BROKEN_GATES, 4, 16000) && is(GrandAct.DARK_SKY, 4, 16000) && is(GrandAct.GOLDEN_WEEK, 4, 16000));
        boolean three = true;
        for (Bar b : Bar.values()) three &= GrandActRules.of(b).size() == 3 && GrandActRules.of(b).stream().filter(GrandAct::last).count() == 1;
        check("three a route, one of them a last act", three && GrandAct.values().length == 9);
        check("a last act is paid by the city", is(GrandAct.LAST_MARCH, 6, 12000) && GrandActRules.lastPrice(GrandAct.LAST_MARCH, 3) == 36000);
        check("each rests for days of the town's own", GrandActRules.readyAgain(GrandAct.STONEFALL, 10) == 13 && GrandActRules.readyAgain(GrandAct.DARK_SKY, 10) == 15);
        for (GrandAct a : GrandAct.values()) check("its id finds " + a, GrandAct.byId(a.id).orElseThrow() == a);
    }

    private static boolean is(GrandAct a, int cities, int price) {
        return a.cities() == cities && a.price() == price;
    }

    static void earned() {
        check("one city by Influence earns the Quiet Day and nothing else", earns(held(0, 1, 0, 0)).equals(Set.of(GrandAct.QUIET_DAY)));
        check("cities count together, but one must be won the act's way", lacks(GrandAct.STONEFALL, held(0, 2, 0, 0)) == Need.ROUTE
                && lacks(GrandAct.STONEFALL, held(1, 1, 0, 0)) == null && lacks(GrandAct.STONEFALL, held(1, 0, 0, 0)) == Need.CITIES);
        check("a city that joined unasked counts, for no route", lacks(GrandAct.FAT_PURSE, held(0, 0, 1, 1)) == null && lacks(GrandAct.FAT_PURSE, held(0, 0, 0, 2)) == Need.ROUTE);
        check("a last act takes six, by the way that won most", lacks(GrandAct.LAST_MARCH, held(5, 0, 0, 0)) == Need.CITIES && lacks(GrandAct.LAST_MARCH, held(4, 2, 0, 0)) == null
                && lacks(GrandAct.GREAT_CHORUS, held(4, 2, 0, 0)) == Need.MOST && lacks(GrandAct.GRAND_BARGAIN, held(4, 2, 0, 0)) == Need.ROUTE);
        check("ways that are level both lead", lacks(GrandAct.LAST_MARCH, held(3, 3, 0, 0)) == null && lacks(GrandAct.GREAT_CHORUS, held(3, 3, 0, 0)) == null);
    }

    private static Held held(int force, int sway, int trade, int joined) {
        List<Optional<Bar>> l = new ArrayList<>();
        l.addAll(Collections.nCopies(force, Optional.of(Bar.FORCE)));
        l.addAll(Collections.nCopies(sway, Optional.of(Bar.SWAY)));
        l.addAll(Collections.nCopies(trade, Optional.of(Bar.TRADE)));
        l.addAll(Collections.nCopies(joined, Optional.empty()));
        return Held.of(l);
    }

    private static Need lacks(GrandAct a, Held h) {
        return GrandActRules.lacks(a, h).orElse(null);
    }

    private static Set<GrandAct> earns(Held h) {
        Set<GrandAct> out = new java.util.HashSet<>();
        for (GrandAct a : GrandAct.values()) if (lacks(a, h) == null) out.add(a);
        return out;
    }

    static void vote() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3), d = new UUID(0, 4), late = new UUID(0, 5);
        List<UUID> cities = List.of(new UUID(1, 1));
        check("a town of one needs no vote", ActVote.call(GrandAct.LAST_MARCH, a, cities, Set.of(a), 100).result(0) == ActVote.Result.PASSED);
        check("a steward alone can't call it, a leader can", !GrandActRules.mayCallVote(false, 3, 1) && GrandActRules.mayCallVote(true, 3, 1)
                && GrandActRules.mayCallVote(false, 3, 2) && GrandActRules.mayCallVote(true, 1, 1));
        ActVote two = ActVote.call(GrandAct.LAST_MARCH, a, cities, Set.of(a, b), 100);
        check("half is not enough", two.needed() == 2 && two.result(0) == ActVote.Result.OPEN && two.result(100) == ActVote.Result.FAILED);
        check("of two, a no ends it and a yes passes it", two.answer(b, false).result(0) == ActVote.Result.FAILED && two.answer(b, true).result(0) == ActVote.Result.PASSED);
        ActVote four = ActVote.call(GrandAct.LAST_MARCH, a, cities, Set.of(a, b, c, d), 100);
        check("of four it takes three", four.needed() == 3 && four.answer(b, true).result(99) == ActVote.Result.OPEN && four.answer(b, true).answer(c, true).result(0) == ActVote.Result.PASSED);
        check("no answer is a no", four.answer(b, true).result(100) == ActVote.Result.FAILED);
        check("someone who came online later has no vote", four.answer(late, true).equals(four));
        check("an answer can change, and counts once", four.answer(b, false).answer(b, true).equals(four.answer(b, true)) && four.answer(b, true).answer(b, true).yes().size() == 2);
        check("two of four against end it early", four.answer(b, false).result(0) == ActVote.Result.OPEN && four.answer(b, false).answer(c, false).result(0) == ActVote.Result.FAILED);
    }

    static void quietDay() {
        MoodState riot = new MoodState(12, 3, 4, dev.primordia.core.civ.mood.TownMood.Civic.NONE, false, MoodState.Timed.NONE,
                new MoodState.Unrest(MoodState.Kind.RIOT, 5, 0, false, dev.primordia.core.civ.mood.TownMood.Source.FOOD, 0), Optional.empty());
        MoodState q = riot.quieted(60);
        check("a Quiet Day ends a riot and lifts the mood to its floor", q.mood() == 60 && q.unrest().equals(MoodState.Unrest.NONE) && q.angry() == 0 && q.low() == 0);
        check("a happier town keeps its mood", MoodState.of(85).quieted(60).mood() == 85);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}

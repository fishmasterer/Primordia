package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.civ.act.ActVote;
import dev.primordia.core.civ.act.ActRow;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.act.GrandActRules.Held;
import dev.primordia.core.civ.act.GrandActRules.Need;
import dev.primordia.core.civ.act.GrandActTuning;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.lineage.LineageRules.Mark;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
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
        row();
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
        check("the one that asks for no city but the town", is(GrandAct.HARD_HULLS, 1, 2000) && is(GrandAct.QUIET_DAY, 1, 2000) && is(GrandAct.DEAD_CALM, 1, 2000) && is(GrandAct.GOOD_WORD, 2, 4000));
        check("the last small one of each route", is(GrandAct.BROKEN_GATES, 4, 16000) && is(GrandAct.DARK_SKY, 4, 16000) && is(GrandAct.GOLDEN_WEEK, 4, 16000));
        boolean four = true;
        for (Bar b : Bar.values()) four &= GrandActRules.of(b).size() == 4 && GrandActRules.of(b).stream().filter(GrandAct::last).count() == 1;
        check("four a route, one of them a last act", four && GrandAct.values().length == 12);
        List<Mark> given = new ArrayList<>();
        for (GrandAct a : GrandAct.values()) given.addAll(a.past);
        Set<Mark> before = java.util.EnumSet.allOf(Mark.class);
        before.removeIf(m -> m.stage.equals(dev.primordia.core.stage.Stage.CIVILIZATION) || m == Mark.KINDLER);
        check("each mark of the three stages before gives one", given.size() == 10 && Set.copyOf(given).equals(before));
        check("a last act is paid by the city", is(GrandAct.LAST_MARCH, 6, 12000) && GrandActRules.lastPrice(GrandAct.LAST_MARCH, 3) == 36000);
        check("each rests for days of the town's own", GrandActRules.readyAgain(GrandAct.STONEFALL, 10) == 13 && GrandActRules.readyAgain(GrandAct.DARK_SKY, 10) == 15);
        for (GrandAct a : GrandAct.values()) check("its id finds " + a, GrandAct.byId(a.id).orElseThrow() == a);
    }

    /** The row of stones an act is picked from: every act has something of its own on its stone, and nothing stands in anything else. */
    private static void row() {
        for (GrandAct a : GrandAct.values()) {
            List<ActRow.Piece> model = ActRow.model(a);
            boolean way = false, over = true, within = true;
            for (ActRow.Piece p : model) {
                way |= p.of() == ActRow.Stuff.WAY;
                over &= p.y() + p.high() / 2 >= ActRow.STONE;
                within &= Math.abs(p.x()) + Math.min(p.reach(), p.wide() / 2) < ActRow.APART * ActRow.UNITS / 2 && p.y() < ActRow.STONE + 72;
            }
            check("something in its way's colour stands on the stone of " + a, way && over && within);
        }
        Set<List<ActRow.Piece>> all = new HashSet<>();
        for (GrandAct a : GrandAct.values()) all.add(ActRow.model(a));
        check("each looks different, but for the last ones", all.size() == 10);
        for (int n = 1; n <= ActRow.SHOWN; n++) {
            List<double[]> spots = ActRow.spots(n);
            double[] you = ActRow.you(n);
            boolean clear = spots.size() == n;
            for (double[] at : spots) clear &= Math.abs(at[1]) + 1 < ActRow.HALF && Math.abs(at[1] - you[1]) > 1.3;
            check("a stone for each of " + n + ", and you hide none", clear);
        }
        check("a long row turns by whole pages", ActRow.first(0, 4) == 0 && ActRow.first(3, 4) == 0 && ActRow.first(3, 9) == 0 && ActRow.first(4, 9) == 4 && ActRow.first(8, 9) == 8);
        check("sparks go up and start again", ActRow.sparks(0).size() == ActRow.sparks(99).size() && ActRow.sparks(1).get(0)[1] != ActRow.sparks(0).get(0)[1]);
        check("a town has the acts of its marks, the nearest first", GrandActRules.given(List.of(Mark.AGGRESSIVE, Mark.KINDRED, Mark.FORAGER)).equals(List.of(GrandAct.DEAD_CALM, GrandAct.GOOD_WORD, GrandAct.BROKEN_GATES)));
        Map<GrandAct, Long> ready = Map.of(GrandAct.DARK_SKY, 15L, GrandAct.STONEFALL, 13L); // both called on day 10
        check("one big act in five days, and the small ones by themselves", GrandActRules.rest(GrandAct.BROKEN_GATES, ready, 11) == 4 && GrandActRules.rest(GrandAct.BROKEN_GATES, ready, 15) == 0
                && GrandActRules.rest(GrandAct.STONEFALL, ready, 11) == 2 && GrandActRules.rest(GrandAct.GOOD_WORD, ready, 11) == 0);
        List<Optional<Bar>> won = java.util.Collections.nCopies(5, Optional.of(Bar.TRADE));
        check("and the last act of its way with enough cities", GrandActRules.lasts(Held.of(won)).equals(List.of(GrandAct.GRAND_BARGAIN)) && GrandActRules.lasts(Held.of(won.subList(0, 4))).isEmpty());
    }

    private static boolean is(GrandAct a, int cities, int price) {
        return a.cities() == cities && a.price() == price;
    }

    static void earned() {
        Set<Mark> hunter = Set.of(Mark.GRAZER, Mark.HUNTER, Mark.AGGRESSIVE);
        check("the first comes with the town itself, by how it ate", earns(held(0, 0, 0, 0), hunter).equals(Set.of(GrandAct.QUIET_DAY))
                && earns(held(0, 0, 0, 0), Set.of(Mark.LANDBORN)).equals(Set.of(GrandAct.DEAD_CALM)));
        check("one city more brings the second, and three the third, won any way", earns(held(0, 0, 1, 0), hunter).equals(Set.of(GrandAct.QUIET_DAY, GrandAct.STONEFALL))
                && earns(held(0, 2, 0, 1), hunter).equals(Set.of(GrandAct.QUIET_DAY, GrandAct.STONEFALL, GrandAct.BROKEN_GATES)));
        check("without the mark no number of cities is enough", GrandActRules.lacks(GrandAct.FAT_PURSE, held(3, 3, 3, 0), hunter).equals(Optional.of(Need.PAST)));
        check("people of every past bring them all", earns(held(1, 1, 1, 0), java.util.EnumSet.allOf(Mark.class)).size() == 9);
        check("a last act takes six, the town among them, by the way that won most", lacks(GrandAct.LAST_MARCH, held(4, 0, 0, 0)) == Need.CITIES && lacks(GrandAct.LAST_MARCH, held(3, 2, 0, 0)) == null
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
        return GrandActRules.lacks(a, h, Set.of()).orElse(null);
    }

    private static Set<GrandAct> earns(Held h, Set<Mark> marks) {
        Set<GrandAct> out = new java.util.HashSet<>();
        for (GrandAct a : GrandAct.values()) if (GrandActRules.lacks(a, h, marks).isEmpty()) out.add(a);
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
        MoodState riot = new MoodState(12, 3, 4, dev.primordia.core.civ.mood.TownMood.Civic.NONE, MoodState.Timed.NONE,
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

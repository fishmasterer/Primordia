package dev.primordia.core.civ.sheet;

import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.war.TownRaidRules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Dependency-free checks for the town sheet ({@code core.civ.sheet}). Run with {@code ./gradlew sheetTests}. */
public final class SheetTests {
    private static int passed, failed;

    public static void main(String[] args) {
        security();
        work();
        people();
        food();
        loyalty();
        militia();
        kept();
        steps();
        System.out.println("Sheet tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static LoopStep.Facts facts(int springs, int works, double day, boolean yard, int vehicles, int held, String way) {
        return new LoopStep.Facts(springs, true, works, day, yard, vehicles, 6, held, 8, true, true, way);
    }

    private static void steps() {
        check("a new town needs a Works first", LoopStep.next(facts(0, 0, 0, false, 0, 0, "")) == LoopStep.INCOME && LoopStep.INCOME.advice(facts(0, 0, 0, false, 0, 0, "")).equals("income.works"));
        check("then a wellspring", LoopStep.next(facts(0, 1, 400, false, 0, 0, "")) == LoopStep.SPICE);
        check("no wellspring known: it isn't sent to one", LoopStep.next(new LoopStep.Facts(0, false, 1, 400, false, 0, 6, 0, 8, true, true, "")) == LoopStep.BUILD);
        check("a fund that shrinks comes before vehicles", LoopStep.next(facts(1, 1, -50, true, 0, 0, "")) == LoopStep.INCOME && LoopStep.INCOME.advice(facts(1, 1, -50, true, 0, 0, "")).equals("income.loss"));
        check("then a Workshop, and a vehicle", LoopStep.next(facts(1, 1, 400, false, 0, 0, "")) == LoopStep.BUILD && LoopStep.next(facts(1, 1, 400, true, 0, 0, "")) == LoopStep.BUILD);
        check("with those it is about cities", LoopStep.next(facts(1, 1, 400, true, 1, 0, "trade")) == LoopStep.CITIES && LoopStep.CITIES.advice(facts(1, 1, 400, true, 1, 0, "trade")).equals("cities.trade"));
        check("a city won asks for one more vehicle", LoopStep.next(facts(1, 1, 400, true, 1, 1, "")) == LoopStep.BUILD);
        check("but not past the limit", LoopStep.next(facts(1, 1, 400, true, 6, 7, "")) == LoopStep.CITIES && LoopStep.BUILD.advice(facts(1, 1, 400, true, 6, 7, "")).equals("build.full"));
        check("every city won", LoopStep.CITIES.advice(facts(1, 1, 400, true, 6, 8, "")).equals("cities.all"));
        check("all doors shut", LoopStep.CITIES.advice(facts(1, 1, 400, true, 6, 1, "")).equals("cities.shut"));
    }

    private static void security() {
        check("a village needs two guards", Security.needed(0) == 2 && Security.needed(12) == 2 && Security.needed(13) == 3);
        check("guards on posts make it safe", Security.target(2, 0, 12) == 100 && Security.target(1, 0, 12) == 50);
        check("without a post they count a quarter", Security.target(0, 2, 12) == 25);
        check("no guards, no security", Security.target(0, 0, 40) == 0);
        check("never past 100", Security.target(50, 50, 12) == 100);
        check("a fifth of the way each dawn", near(Security.dawn(0, 100), 20) && near(Security.dawn(20, 100), 36) && near(Security.dawn(100, 0), 80));
        check("at 0 a loss is what it always was", Security.losses(0) == 1 && TownRaidRules.kept(200, 0) == 200);
        check("at 100 half of it", Security.losses(100) == 0.5 && TownRaidRules.kept(200, 100) == 100);
        check("nonsense changes nothing", Security.losses(Double.NaN) == 1 && Security.losses(-5) == 1 && Security.losses(900) == 0.5);
        for (TradeRoute.Grade g : TradeRoute.Grade.values()) for (double roll = 0; roll < 1; roll += 0.01) {
            if (RobberyRules.robs(g, roll, 0) != RobberyRules.robs(g, roll) || RobberyRules.robs(g, roll, 100) && !RobberyRules.robs(g, roll)) {
                check("robbers never come more often for it: " + g + " " + roll, false);
                return;
            }
        }
        check("robbers never come more often for it", true);
        for (int citizens = 0; citizens < 90; citizens += 7) for (int posted = 0; posted < 12; posted += 3) for (int others = 0; others < 9; others += 4) {
            SheetRow r = SheetRules.security(30, posted, others, citizens);
            if (!near(sum(r.causes()), r.heading())) {
                check("what makes security adds up: " + r, false);
                return;
            }
        }
        check("what makes security adds up", true);
    }

    private static void work() {
        check("five builders at most", StandingWork.FIELDS.gives(3) == 12 && StandingWork.FIELDS.gives(9) == 20 && StandingWork.FIELDS.gives(-1) == 0);
        check("coin is 100 a day at most", StandingWork.COIN.gives(100) == 100);
        check("an unknown one is the fields", StandingWork.byId("dance") == StandingWork.FIELDS && StandingWork.byId("coin") == StandingWork.COIN);
    }

    private static void people() {
        for (TownMood.Band band : TownMood.Band.values()) for (int places = 1; places < 60; places += 3) for (boolean comfort : new boolean[]{false, true}) {
            SheetRow r = SheetRules.people(20, 2, Optional.empty(), places, band, comfort, false);
            if (r.change() != 2 + Newcomers.coming(places, band, comfort)) {
                check("those who come are those the dawn brings: " + r, false);
                return;
            }
        }
        check("those who come are those the dawn brings", true);
        SheetRow none = SheetRules.people(20, 0, Optional.of(Newcomers.Stop.values()[0]), 9, TownMood.Band.JOYFUL, true, true);
        check("what stops them is said, and who leaves", none.change() == -1 && none.causes().size() == 2 && none.causes().get(0).key().startsWith("people.stop."));
    }

    private static void food() {
        Map<String, Integer> in = new LinkedHashMap<>();
        in.put("gatherer", 30);
        in.put("hunter", 0);
        SheetRow r = SheetRules.food(100, 200, in, 12, 4, 0, 0);
        check("nothing is said of who brings nothing", r.causes().stream().noneMatch(c -> c.key().equals("food.hunter")));
        check("its causes add up", near(sum(r.causes()), r.change()));
        SheetRow jail = SheetRules.food(100, 200, in, 12, 4, 10, 0);
        check("captives eat with the troops", near(sum(jail.causes()), jail.change()) && jail.change() < r.change() && jail.causes().stream().anyMatch(c -> c.key().equals("food.captives")));
        SheetRow away = SheetRules.food(100, 200, in, 12, 4, 0, 6);
        check("the first six soldiers are said to eat nothing", r.causes().stream().anyMatch(c -> c.key().equals("food.troops.free") && c.args().equals(List.of(4))));
        check("with six on the road, those at home eat", away.change() < r.change() && away.causes().stream().anyMatch(c -> c.key().equals("food.troops")));
        SheetRow full = SheetRules.food(195, 200, Map.of("gatherer", 90), 2, 0, 0, 0), empty = SheetRules.food(1, 200, Map.of(), 40, 9, 0, 0), over = SheetRules.food(260, 200, Map.of("gatherer", 90), 2, 0, 0, 0);
        check("a store holds only so much", full.value() + full.change() == 200 && near(sum(full.causes()), full.change()));
        check("and never less than nothing", empty.value() + empty.change() == 0);
        check("what is past its cap isn't thrown away", over.change() == 0);
    }

    private static void loyalty() {
        List<TownMood.Row> rows = TownMood.rows(new TownMood.Needs(new TownMood.Faces(1, 0), 4, 8, 0, 0, TownMood.Civic.NONE, false, 0, 3), dev.primordia.core.civ.mood.MoodState.NEW, 0);
        SheetRow r = SheetRules.loyalty(40, 44, rows);
        check("the feast is one of its causes", r.causes().stream().anyMatch(c -> c.key().equals("loyalty.party") && c.n() == 3));
        check("they add up to where it heads", r.heading() == TownMood.target(rows) && r.change() == 4 && (near(sum(r.causes()), r.heading()) || r.heading() == 100 || r.heading() == 0));
        check("without a feast nothing is said of one", SheetRules.loyalty(50, 50, TownMood.rows(new TownMood.Needs(new TownMood.Faces(0, 0), 2, 6, 0, 0, TownMood.Civic.NONE), dev.primordia.core.civ.mood.MoodState.NEW, 0))
                .causes().stream().noneMatch(c -> c.key().equals("loyalty.party")));
    }

    private static void militia() {
        for (int citizens = 0; citizens < 90; citizens += 9) for (int free = 0; free <= citizens; free += 5) for (int loyal = 0; loyal <= 100; loyal += 10) for (int drill = 0; drill <= 5; drill += 5) {
            SheetRow r = SheetRules.militia(citizens, citizens, free, loyal, loyal, drill);
            if (r.value() > free || r.change() != 0 || !near(sum(r.causes()), r.value())) {
                check("what makes the militia adds up: " + r, false);
                return;
            }
        }
        check("what makes the militia adds up", true);
        check("the drill adds to it", SheetRules.militia(40, 40, 50, 5) == SheetRules.militia(40, 40, 50, 0) + 5);
    }

    private static void kept() {
        check("a town that never had a sheet starts where it is heading", TownSheet.NEW.security(75) == 75 && TownSheet.NEW.work() == StandingWork.FIELDS);
        TownSheet after = TownSheet.NEW.dawn(75, Map.of("hunter", 3));
        check("and stays there", after.security(0) == 75 && after.food().get("hunter") == 3);
        check("then moves a fifth of the way", near(after.dawn(0, Map.of()).security(0), 60));
        check("nonsense in the save is no number", new TownSheet(Double.NaN, StandingWork.COIN, Map.of()).security() == TownSheet.UNSEEN && new TownSheet(400, StandingWork.COIN, Map.of()).security() == 100);
    }

    private static double sum(List<Cause> causes) {
        return new ArrayList<>(causes).stream().mapToDouble(Cause::n).sum();
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}

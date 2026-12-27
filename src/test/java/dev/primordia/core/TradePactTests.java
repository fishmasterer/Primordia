package dev.primordia.core;

import dev.primordia.core.civ.rival.TradePacts;
import dev.primordia.core.civ.rival.TradePacts.Event;
import dev.primordia.core.civ.rival.TradePacts.Land;
import dev.primordia.core.civ.rival.TradePacts.State;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.core.civ.rival.WarRules.Side;
import dev.primordia.core.civ.rival.Wars;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Trade agreements ({@link TradePacts}): Bannerlord's score, checked by hand. */
final class TradePactTests {
    private TradePactTests() {}

    private static final UUID A = new UUID(1, 1), B = new UUID(1, 2), C = new UUID(1, 3), D = new UUID(1, 4), TOWN = new UUID(2, 1);

    private static void check(String name, boolean ok) {
        CivTests.check("trade agreements: " + name, ok);
    }

    private static Land land(UUID id, int cities, double wealth) {
        return new Land(id, cities, wealth, 100, id.equals(TOWN));
    }

    static void run() {
        Land a = land(A, 3, 2_000), b = land(B, 2, 2_000);
        check("alike in wealth alone isn't enough", TradePacts.score(a, b, 0, 0) == 47.5 && !TradePacts.agrees(47.5));
        check("with a fifth of the border it is", TradePacts.score(a, b, 0.2, 0) == 57.5);
        check("the border counts for 30 at most", TradePacts.score(a, b, 1, 0) == 77.5);
        check("wealth 1,250 apart takes half of its part, either way", TradePacts.score(a, land(B, 2, 3_250), 0.2, 0) == 35 && TradePacts.score(land(B, 2, 3_250), a, 0.2, 0) == 35);
        check("friendship counts for 10, and unsafe cities take 5 at most", TradePacts.score(a, b, 0.2, 100) == 67.5 && TradePacts.score(a, new Land(B, 2, 2_000, 0, false), 0.2, 0) == 52.5);
        check("wealth further apart than 2,500 adds nothing and takes nothing, and the sum is never under 0", TradePacts.score(a, land(B, 2, 9_000), 0.2, 0) == 12.5 && TradePacts.score(a, land(B, 2, 9_000), 0, -100) == 0);

        State one = State.NONE.with(A, B, 10), two = one.with(A, C, 10);
        check("two each, one with the same land, and only with a neighbour", TradePacts.allowed(one, a, land(C, 2, 0), 0.5) && !TradePacts.allowed(two, a, land(D, 2, 0), 0.5) && !TradePacts.allowed(two, land(D, 2, 0), a, 0.5)
                && !TradePacts.allowed(one, b, a, 0.5) && !TradePacts.allowed(State.NONE, a, b, 0));
        State war = two.war(A, B, 20, true);
        check("a war ends it, and only the one attacked holds that against the other", war.between(A, B).isEmpty() && war.between(A, C).isPresent() && war.grudge(A, B, 21) == -50 && war.grudge(B, A, 21) == 0 && war.grudge(A, B, 104) == 0);
        check("a war on anyone else costs nothing", two.war(B, C, 20, true).equals(two));
        check("a land that is no more has none", two.only(Set.of(A, C)).pacts().size() == 1);

        List<Land> three = List.of(a, b, land(TOWN, 1, 2_000));
        var made = TradePacts.dawn(State.NONE, List.of(a, b), (x, y) -> 1, (x, y) -> 0, (x, y) -> true, 10, () -> 0);
        check("two rulers agree at dawn, for 84 days", made.events().equals(List.of(new Event(Event.Kind.MADE, A, B))) && made.state().between(B, A).orElseThrow().until() == 94);
        check("which are then over", TradePacts.dawn(made.state(), List.of(a, b), (x, y) -> 1, (x, y) -> 0, (x, y) -> true, 94, () -> 1).equals(new TradePacts.Dawn(State.NONE, List.of(new Event(Event.Kind.OVER, A, B)))));
        check("a town is asked, and never asks by itself", TradePacts.dawn(State.NONE, List.of(land(TOWN, 1, 2_000), b), (x, y) -> 1, (x, y) -> 0, (x, y) -> true, 10, () -> 0).events().stream().allMatch(e -> e.kind() == Event.Kind.OFFERED && e.by().equals(B)));
        check("not in the first days, nor between lands at war", TradePacts.dawn(State.NONE, three, (x, y) -> 1, (x, y) -> 0, (x, y) -> true, 4, () -> 0).events().isEmpty()
                && TradePacts.dawn(State.NONE, three, (x, y) -> 1, (x, y) -> 0, (x, y) -> false, 10, () -> 0).events().isEmpty());

        // A war on a partner: what there is to win counts 0.7, what there is to lose stays.
        Side large = new Side(3, 3), small = new Side(2, 2);
        double plain = WarRules.war(large, small, 0, 0.5, 0, 0, 0), partner = WarRules.war(large, small, 0, 0.5, 0, 0, 0, TradePacts.WAR_GAIN), won = 2 * WarRules.pull(2 / 3.0) * 1.3;
        check("a war on a partner is worth less, and still possible", Math.abs(plain - partner - 0.3 * won) < 1e-9 && WarRules.declares(small, partner));
        check("a doubtful one isn't begun", WarRules.declares(small, WarRules.war(small, small, 0, 0.5, 100, 0, 0)) && !WarRules.declares(small, WarRules.war(small, small, 0, 0.5, 100, 0, 0, TradePacts.WAR_GAIN)));
        worlds();
    }

    /** 400 made-up worlds of 3, 2 and 2 cities, with their wars: how many agreements stand. */
    private static void worlds() {
        double[] level = {2_000, 2_500, 3_000};
        List<Land> lands = List.of(new Land(A, 3, level[0], 70, false), new Land(B, 2, level[1], 70, false), new Land(C, 2, level[2], 70, false));
        List<Wars.Realm> realms = List.of(new Wars.Realm(A, 3, 3, 60, 3, 0, 0), new Wars.Realm(B, 2, 2, 40, 2, 0, 0), new Wars.Realm(C, 2, 2, 40, 2, 0, 0));
        int runs = 400, days = 200, first = 0, broken = 0;
        long standing = 0;
        for (int i = 0; i < runs; i++) {
            Random r = new Random(i);
            State s = State.NONE;
            Wars.State wars = Wars.State.NONE;
            boolean any = false;
            for (int day = 0; day < days; day++) {
                Wars.State at = wars;
                s = TradePacts.dawn(s, lands, (x, y) -> 0.5, (x, y) -> 0, (x, y) -> at.war(x, y).isEmpty(), day, r::nextDouble).state();
                State now = s;
                Wars.Dawn w = Wars.dawn(wars, realms, (x, y) -> 0.5, (x, y) -> 0, (x, y) -> now.between(x, y).isPresent() ? TradePacts.WAR_GAIN : 1, day, r::nextDouble);
                wars = w.state();
                for (Wars.Event e : w.events()) if (e.kind() == Wars.Event.Kind.WAR && s.between(e.by(), e.with()).isPresent()) {
                    s = s.war(e.by(), e.with(), day, true);
                    broken++;
                }
                standing += s.pacts().size();
                if (!any && !s.pacts().isEmpty()) {
                    any = true;
                    first += day;
                }
            }
            if (!any) first += days;
        }
        double each = standing / (double) (runs * days), day = first / (double) runs, broke = broken / (double) runs;
        System.out.printf("Trade agreements over %d worlds and %d days: %.2f stand, the first on day %.0f, %.2f broken by war%n", runs, days, each, day, broke);
        check("some stand and some don't: " + each + " from day " + day, each > 0.4 && each < 2.9 && day > 6 && day < 60);
    }
}

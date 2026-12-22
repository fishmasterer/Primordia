package dev.primordia.core;

import dev.primordia.core.nest.NestRoles.Rating;
import dev.primordia.core.nest.NestScouting;
import dev.primordia.core.nest.NestScouting.Kind;
import dev.primordia.core.nest.NestScouting.Sight;
import dev.primordia.core.nest.NestService;
import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Map;

/** A Nest's Scout and long service: run with {@code ./gradlew nestServiceTests}. */
public final class NestServiceTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) {
        check("ten days make it Seasoned", NestService.seasoned(Map.of(Roles.GUARD, NestService.DAYS, Roles.HUNTER, NestService.DAYS - 1)).equals(List.of(Roles.GUARD)));
        var body = Map.of(Roles.GUARD, new Rating(Roles.GUARD, 0.8, 1), Roles.HUNTER, new Rating(Roles.HUNTER, 0.5, 0), Roles.GATHERER, new Rating(Roles.GATHERER, 1, 3));
        var better = NestService.with(body, List.of(Roles.GUARD, Roles.HUNTER, Roles.GATHERER));
        check("one more pip and a little skill", better.get(Roles.GUARD).pips() == 2 && better.get(Roles.GUARD).skill() > 0.8);
        check("nothing for what the body can't do", better.get(Roles.HUNTER).pips() == 0);
        check("three become four", better.get(Roles.GATHERER).pips() == 4);
        check("others as they were", NestService.with(body, List.of()).equals(body));
        check("days add up", NestService.plus(Map.of(Roles.GUARD, 4), Map.of(Roles.GUARD, 2, Roles.HUNTER, 1)).equals(Map.of(Roles.GUARD, 6, Roles.HUNTER, 1)));

        Sight near = new Sight(Kind.FOSSIL, "", 60, 20, 0), far = new Sight(Kind.FOSSIL, "", 0, 20, 120), herd = new Sight(Kind.HERD, "Mossback", -30, 64, 30),
                fresh = new Sight(Kind.NEW_SPECIES, "Odd | Name", -90, 64, 0);
        check("a new species first", NestScouting.choose(List.of(near, far, herd, fresh), List.of(), 0, 0).orElseThrow().equals(fresh));
        check("then the nearest of a kind", NestScouting.choose(List.of(far, near, herd), List.of(), 0, 0).orElseThrow().equals(near));
        check("not the same kind twice running if there is another", NestScouting.choose(List.of(far, herd), List.of(near), 0, 0).orElseThrow().equals(herd));
        check("but better than nothing", NestScouting.choose(List.of(far), List.of(near), 0, 0).orElseThrow().equals(far));
        check("never a place it told of lately", NestScouting.choose(List.of(near), List.of(near, herd), 0, 0).isEmpty());
        check("nothing seen, nothing told", NestScouting.choose(List.of(), List.of(), 0, 0).isEmpty());
        for (Sight s : List.of(near, herd, fresh)) check("reads back: " + s, Sight.parse(s.line()).orElseThrow().equals(s));
        check("junk is no lead", Sight.parse("").isEmpty() && Sight.parse("CAKE|1|2|3|").isEmpty() && Sight.parse("FOSSIL|a|2|3|").isEmpty());
        check("a better Scout sees farther", NestScouting.range(1) == 64 && NestScouting.range(3) == 128 && NestScouting.range(4) > NestScouting.range(3));
        System.out.println("Nest service tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

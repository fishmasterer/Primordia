package dev.primordia.core;

import dev.primordia.core.nest.NestGrowth;
import dev.primordia.core.nest.NestGrowth.Deeds;
import dev.primordia.core.nest.NestGrowth.Home;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestNeeds;
import dev.primordia.core.nest.NestNeeds.Look;
import dev.primordia.core.nest.NestNeeds.Need;

/** A Nest's needs and the goals before each level: run with {@code ./gradlew nestNeedsTests}. */
public final class NestNeedsTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) {
        Look good = new Look(3, 2, 12, 3, 3, 3);
        check("all met thrives", good.thrives() && good.shortOf().isEmpty());
        check("a quarter faster", NestNeeds.speed(true) == 1.25 && NestNeeds.speed(false) == 1);
        check("a day of meals for each worker", good.meals() == 12 && good.days() == 1);
        check("one point short of a day", new Look(3, 2, 11, 3, 3, 3).shortOf().orElseThrow() == Need.FOOD);
        check("a bed for everyone, working or not", new Look(3, 2, 12, 2, 3, 3).shortOf().orElseThrow() == Need.BEDS);
        check("guards match the raid", new Look(3, 2, 12, 3, 2, 3).shortOf().orElseThrow() == Need.SAFETY);
        check("safe where no raid comes", new Look(3, 2, 12, 3, 0, 0).thrives());
        check("an empty Nest doesn't thrive", !new Look(0, 0, 200, 5, 0, 0).thrives());
        check("nobody working eats nothing", new Look(1, 0, 0, 1, 0, 0).thrives());

        Look none = new Look(0, 0, 0, 0, 0, 0);
        var nothing = new Deeds(0, 0, 0, 0, 0, 1, 0, false);
        var home = new Home(none, 0, 0, 0, 0);
        for (int level = 2; level <= NestLevels.MAX; level++) {
            var goals = NestGrowth.goals(level, nothing, home);
            check("level " + level + " has goals and a new owner hasn't met them", !goals.isEmpty() && !NestGrowth.met(level, nothing, home));
            check("at most three fit the card", goals.size() <= 3);
            // The Nest grows by what its owner does out there: what it asks of the home alone stands last, and there is one at most.
            int l = level;
            check("at most one home goal", goals.stream().filter(g -> java.util.Set.of("beds", "guard", "hatch").contains(g.key())).count() == (l == 2 ? 0 : 1));
        }
        check("no goals past the ends", NestGrowth.goals(1, nothing, home).isEmpty() && NestGrowth.goals(6, nothing, home).isEmpty());
        check("level 2", NestGrowth.met(2, new Deeds(2, 1, 3, 0, 0, 1, 0, false), home) && !NestGrowth.met(2, new Deeds(2, 1, 2, 0, 0, 1, 0, false), home));
        var hunter = new Deeds(2, 2, 3, 1, 0, 1, 0, false);
        check("level 3 needs a bed each", NestGrowth.met(3, hunter, new Home(new Look(3, 3, 0, 3, 0, 0), 0, 0, 0, 0)) && !NestGrowth.met(3, hunter, new Home(new Look(3, 3, 0, 2, 0, 0), 0, 0, 0, 0)));
        check("two of one species are not two kinds", !NestGrowth.met(3, new Deeds(5, 1, 3, 1, 0, 1, 0, false), new Home(new Look(1, 1, 0, 1, 0, 0), 0, 0, 0, 0)));
        var moved = new Deeds(2, 2, 3, 1, 1, 1, 3, false);
        var second = new Deeds(2, 2, 3, 1, 0, 2, 3, false);
        check("level 4 by a migration and a raid held off", NestGrowth.met(4, moved, new Home(none, 1, 0, 0, 0)));
        check("or a second Nest and five guarded nights", NestGrowth.met(4, second, new Home(none, 0, 5, 0, 0)) && !NestGrowth.met(4, second, new Home(none, 0, 4, 0, 0)));
        check("level 5", NestGrowth.met(5, new Deeds(0, 0, 0, 0, 0, 1, 0, true), new Home(none, 0, 0, 1, 1)) && !NestGrowth.met(5, nothing, new Home(none, 0, 0, 1, 1)));
        System.out.println("Nest needs tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

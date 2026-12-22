package dev.primordia.core;

import dev.primordia.core.nest.NestGrowth;
import dev.primordia.core.nest.NestGrowth.So;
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
        So fresh = new So(none, 0, 0, 0, 0, 1, 0, 0);
        for (int level = 2; level <= NestLevels.MAX; level++) {
            check("level " + level + " has goals and a new Nest hasn't met them", !NestGrowth.goals(level, fresh).isEmpty() && !NestGrowth.met(level, fresh));
            check("at most three fit the card", NestGrowth.goals(level, fresh).size() <= 3);
        }
        check("no goals past the ends", NestGrowth.goals(1, fresh).isEmpty() && NestGrowth.goals(6, fresh).isEmpty());
        check("level 2", NestGrowth.met(2, new So(new Look(2, 2, 12, 0, 0, 0), 0, 0, 0, 0, 1, 0, 1)) && !NestGrowth.met(2, new So(new Look(2, 2, 11, 0, 0, 0), 0, 0, 0, 0, 1, 0, 1)));
        check("level 3 needs beds too", NestGrowth.met(3, new So(new Look(3, 3, 36, 3, 0, 0), 0, 0, 0, 0, 1, 0, 1)) && !NestGrowth.met(3, new So(new Look(3, 3, 36, 2, 0, 0), 0, 0, 0, 0, 1, 0, 1)));
        check("level 4 by a raid held off", NestGrowth.met(4, new So(none, 1, 3, 1, 0, 1, 0, 1)));
        check("or by five guarded nights", NestGrowth.met(4, new So(none, 1, 3, 0, 5, 1, 0, 1)) && !NestGrowth.met(4, new So(none, 1, 3, 0, 4, 1, 0, 1)));
        check("level 5", NestGrowth.met(5, new So(none, 0, 0, 0, 0, 2, 1, 1)) && !NestGrowth.met(5, new So(none, 0, 0, 0, 0, 1, 1, 1)));
        // A level's goals can be met with the room the level before gives.
        for (int level = 2; level <= NestLevels.MAX; level++)
            for (var g : NestGrowth.goals(level, fresh)) if (g.key().equals("settle")) check("room to settle for level " + level, g.need() <= NestLevels.residents(level - 1));
        System.out.println("Nest needs tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

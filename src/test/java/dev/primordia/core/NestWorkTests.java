package dev.primordia.core;

import dev.primordia.core.nest.NestOnPlanet;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.nest.NestWork.Worker;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who does what at a Nest: pins, Auto, the levels that open roles, and the dawn meal. */
public final class NestWorkTests {
    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    /** A worker with these pips for guard, hauler, gatherer, hunter, builder, scout and healer; none for those left out. */
    private static Worker worker(int who, String role, boolean pinned, int... pips) {
        Map<String, NestRoles.Rating> r = new LinkedHashMap<>();
        for (int i = 0; i < NestWork.WORKING.size(); i++) {
            String id = NestWork.WORKING.get(i);
            int n = i < pips.length ? pips[i] : 0;
            r.put(id, new NestRoles.Rating(id, 0.5 + 0.2 * n, n));
        }
        return new Worker(new UUID(1, who), r, role, pinned);
    }

    private static String role(Map<UUID, String> out, int n) {
        return out.get(new UUID(1, n));
    }

    public static void main(String[] args) {
        check(NestWork.open(1).equals(List.of("guard", "hauler")), "Level 1 opens Guard and Hauler: " + NestWork.open(1));
        check(NestWork.open(2).size() == 4 && NestWork.open(3).contains("builder"), "Gatherer and Hunter at 2, Builder at 3");
        check(NestWork.open(5).equals(NestWork.WORKING), "All seven at the highest");

        var two = NestWork.assign(List.of(worker(1, "", false, 1, 3, 3, 0, 0), worker(2, "", false, 3, 1, 1, 0, 0)), 1, true);
        check(role(two, 1).equals("hauler") && role(two, 2).equals("guard"), "Each takes what it is best at: " + two);

        var food = NestWork.assign(List.of(worker(1, "", false, 3, 1, 1, 0, 0)), 2, true);
        check(role(food, 1).equals("gatherer"), "The first of a level 2 Nest brings food, even a born guard: " + food);

        var spread = NestWork.assign(List.of(worker(1, "", false, 1, 1, 3, 0, 0), worker(2, "", false, 1, 1, 3, 0, 0), worker(3, "", false, 1, 2, 3, 0, 0)), 2, true);
        check(spread.values().stream().distinct().count() == 3, "Three gatherers born still cover three roles: " + spread);

        var pin = NestWork.assign(List.of(worker(1, "guard", true, 1, 3, 3, 0, 0), worker(2, "", false, 3, 1, 1, 0, 0)), 2, true);
        check(role(pin, 1).equals("guard") && !role(pin, 2).equals("guard"), "A pin holds and Auto fills round it: " + pin);
        var shut = NestWork.assign(List.of(worker(1, "builder", true, 1, 3, 1, 0, 3)), 1, true);
        check(role(shut, 1).equals("hauler"), "A pin to a role that isn't open waits, and it works meanwhile: " + shut);
        var cannot = NestWork.assign(List.of(worker(1, "hunter", true, 0, 0, 0, 0, 0)), 5, true);
        check(role(cannot, 1).isEmpty(), "A body that can do nothing has no role");

        var kept = NestWork.assign(List.of(worker(1, "hauler", false, 2, 2, 0, 0, 0), worker(2, "", false, 2, 2, 0, 0, 0)), 1, true);
        check(role(kept, 1).equals("hauler") && role(kept, 2).equals("guard"), "Even skill keeps the role it has: " + kept);
        var off = NestWork.assign(List.of(worker(1, "hauler", false, 3, 1, 0, 0, 0), worker(2, "", false, 3, 1, 0, 0, 0)), 1, false);
        check(role(off, 1).equals("hauler") && role(off, 2).isEmpty(), "Without Auto roles stay as they are: " + off);

        check(NestWork.mealDay(23_199) + 1 == NestWork.mealDay(23_200) && NestWork.mealDay(23_200) == NestWork.mealDay(24_000 + 23_199), "One meal a day, at dawn");
        check(NestWork.fed(NestWork.MEAL * 2 + 1, 3) == 2 && NestWork.fed(0, 3) == 0 && NestWork.fed(999, 3) == 3, "The food feeds as many as it can");

        var stages = dev.primordia.core.voyage.TerraRules.Stage.values();
        var salt = java.util.Optional.of(dev.primordia.core.voyage.Spice.MOONSALT);
        check(!NestOnPlanet.works(stages[0], false) && NestOnPlanet.works(stages[0], true) && NestOnPlanet.works(stages[1], false), "On a Barren planet only its own creatures work");
        check(NestOnPlanet.spice(salt, stages[0], 1, false) == 1 && NestOnPlanet.spice(salt, stages[0], 9, false) == dev.primordia.core.voyage.SpiceRules.GATHERED, "Builders find a spice a pip, up to what a colony finds by hand");
        check(NestOnPlanet.spice(salt, stages[3], 9, true) == 0 && NestOnPlanet.spice(java.util.Optional.empty(), stages[3], 9, false) == 0, "None once a colony stands, or where none grows");

        tending();
        System.out.println("Nest work tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Chores at vanilla blocks (Palworld audit, ideas 1, 2 and 9): the audit's balance notes as numbers. */
    private static void tending() {
        check(dev.primordia.core.nest.Tending.chores(List.of(List.of("kindle"), List.of("water", "nonsense"), List.of()))
                .equals(java.util.EnumSet.allOf(dev.primordia.core.nest.Tending.Chore.class)), "Chores from part lists, unknown names skipped");
        check(dev.primordia.core.nest.Tending.chores(List.of()).isEmpty(), "No parts, no chores");
        check(dev.primordia.core.nest.Tending.keeps(0) == 1 && dev.primordia.core.nest.Tending.keeps(3) == 3
                && dev.primordia.core.nest.Tending.keeps(4) == 4 && dev.primordia.core.nest.Tending.keeps(9) == 4, "One block for each work pip, the fourth for service");
        check(dev.primordia.core.nest.Tending.craftTicks(1) == 160 && dev.primordia.core.nest.Tending.craftTicks(2) == 120
                && dev.primordia.core.nest.Tending.craftTicks(3) == 80 && dev.primordia.core.nest.Tending.craftTicks(4) == 80, "A craft every 8 s at one pip, 4 s at three");
        check(dev.primordia.core.nest.Tending.heatTicks(200) == 1600, "A visit gives a coal's worth of heat: 8 items");
        check(dev.primordia.core.nest.Tending.fuelFor(8, 200, 1600) == 1 && dev.primordia.core.nest.Tending.fuelFor(9, 200, 1600) == 2
                && dev.primordia.core.nest.Tending.fuelFor(3, 200, 300) == 2 && dev.primordia.core.nest.Tending.fuelFor(0, 200, 1600) == 0, "Kin load real fuel for what they cook");
        int patch = (2 * dev.primordia.core.nest.Tending.PATCH_REACH + 1);
        check(patch * patch < 81, "A watering patch is smaller than what a water block keeps wet");
    }
}

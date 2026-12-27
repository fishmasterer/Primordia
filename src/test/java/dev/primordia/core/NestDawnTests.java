package dev.primordia.core;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestDawn.Land;
import dev.primordia.core.nest.NestDawn.Worker;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Map;

/** What a Nest brings in while nobody is near: run with {@code ./gradlew nestDawnTests}. */
public final class NestDawnTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static int sum(Map<String, Integer> m) {
        return m.values().stream().mapToInt(Integer::intValue).sum();
    }

    public static void main(String[] args) {
        Land farm = new Land(Map.of(Roles.GATHERER, Map.of("wheat", 30, "sugar_cane", 10), Roles.BUILDER, Map.of("oak_log", 5, "cobblestone", 15),
                Roles.HUNTER, Map.of("beef", 2, "leather", 1, "bone", 1)), "beetroot");
        var two = List.of(new Worker(Roles.GATHERER, 2));
        check("two pips bring eight, in the land's proportions", NestDawn.made(two, farm, 1, 1).equals(Map.of("wheat", 6, "sugar_cane", 2)));
        check("half a day brings half", sum(NestDawn.made(two, farm, 0.5, 1)) == 4);
        check("a watched day brings nothing more", NestDawn.made(two, farm, NestDawn.share(NestDawn.WORK_TICKS + 40), 1).isEmpty());
        check("an unwatched one brings all", NestDawn.share(0) == 1);
        check("a quarter faster", sum(NestDawn.made(two, farm, 1, 1.25)) == 10);
        check("one in the dark brings half", sum(NestDawn.made(List.of(new Worker(two.get(0).role(), two.stream().mapToInt(Worker::pips).sum(), 0.5)), farm, 1, 1)) == 4);
        check("builders bring wood and stone as the land has them", NestDawn.made(List.of(new Worker(Roles.BUILDER, 1)), farm, 1, 1).equals(Map.of("oak_log", 1, "cobblestone", 3)));
        check("hunters bring meat, leather and bone", NestDawn.made(List.of(new Worker(Roles.HUNTER, 1)), farm, 1, 1).equals(Map.of("beef", 2, "leather", 1, "bone", 1)));
        check("no more is picked than grows, then they forage at half", NestDawn.made(two, new Land(Map.of(Roles.GATHERER, Map.of("wheat", 2)), "beetroot"), 1, 1).equals(Map.of("wheat", 2, "beetroot", 3)));
        check("bare ground gives nothing", NestDawn.made(List.of(new Worker(Roles.GATHERER, 3), new Worker(Roles.HUNTER, 3), new Worker(Roles.BUILDER, 3)), Land.UNSEEN, 1, 1).isEmpty());
        check("guards and haulers bring nothing in", NestDawn.made(List.of(new Worker(Roles.GUARD, 3), new Worker(JobCatalogue.HAULER, 3)), farm, 1, 1).isEmpty());
        check("haulers carry by their pips", NestDawn.hauled(List.of(new Worker(JobCatalogue.HAULER, 2), new Worker(Roles.GUARD, 3))) == 64);
        check("top goods, most first", farm.top(Roles.GATHERER, 1).equals(List.of("wheat")) && Land.UNSEEN.top(Roles.GATHERER, 3).isEmpty()
                && new Land(Map.of(), "cod").top(Roles.GATHERER, 3).equals(List.of("cod")));
        for (int n = 1; n < 40; n++) check("all shared out " + n, sum(NestDawn.made(List.of(new Worker(Roles.BUILDER, n)), farm, 1, 1)) == n * NestDawn.UNITS_PER_PIP);
        check("store slots by level", NestLevels.storeSlots(1) == 9 && NestLevels.storeSlots(2) == 9 && NestLevels.storeSlots(3) == 18 && NestLevels.storeSlots(5) == 27);
        System.out.println("Nest dawn tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

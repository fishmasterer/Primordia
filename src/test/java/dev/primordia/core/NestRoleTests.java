package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestRoles.Rating;
import dev.primordia.core.sim.Roles;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Dependency-free checks for the Nest roles and work pips (Nest system design). Run with {@code ./gradlew nestRoleTests}. */
public final class NestRoleTests {
    private static int passed, failed;

    public static void main(String[] args) throws IOException {
        pips();
        best();
        wildSpecies(args.length > 0);
        System.out.println("Nest role tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void pips() {
        check("seven roles, each opened by a level", NestRoles.ALL.size() == 7
                && NestRoles.ALL.stream().map(NestRoles::opensAt).toList().equals(List.of(1, 1, 2, 2, 3, 4, 5)));
        check("every role is a job with weights", NestRoles.ALL.stream().allMatch(r -> !JobCatalogue.BUILTIN.get(r).weights().weights().isEmpty()));
        check("one to three pips", NestRoles.ALL.stream().allMatch(r -> NestRoles.pips(r, 0.5) == 1 && NestRoles.pips(r, 1.5) == 3)
                && NestRoles.pips(Roles.GUARD, 1.0) == 2);
        check("no body, no ratings", NestRoles.rate(null, LookPreview.PARTS, Map.of()).isEmpty());
    }

    static void best() {
        Map<String, Rating> m = new LinkedHashMap<>();
        m.put(Roles.GUARD, new Rating(Roles.GUARD, 0.9, 2));
        m.put(Roles.HUNTER, new Rating(Roles.HUNTER, 1.4, 0));
        m.put(Roles.GATHERER, new Rating(Roles.GATHERER, 1.2, 3));
        m.put(JobCatalogue.HAULER, new Rating(JobCatalogue.HAULER, 1.0, 2));
        check("best first, and never a role it can't do", NestRoles.best(m, 2).stream().map(Rating::role).toList()
                .equals(List.of(Roles.GATHERER, JobCatalogue.HAULER)));
        check("a small card leaves out a one-pip role beside a better one", NestRoles.shown(m).size() == 2
                && NestRoles.shown(Map.of(Roles.GUARD, new Rating(Roles.GUARD, 1, 2), Roles.GATHERER, new Rating(Roles.GATHERER, 0.6, 1))).size() == 1);
        Map<String, Rating> none = Map.of(), poor = Map.of(Roles.GUARD, new Rating(Roles.GUARD, 0.6, 1)), good = m;
        var by = new LinkedHashMap<String, Map<String, Rating>>();
        by.put("a", none);
        by.put("b", poor);
        by.put("c", good);
        by.put("d", none);
        check("best at sorts best first and keeps the order of the rest",
                NestRoles.bestAt(new ArrayList<>(by.keySet()), by::get, Roles.GUARD).equals(List.of("c", "b", "a", "d")));
    }

    /** Over the wild species of 13 biomes in three worlds: every role has good workers, and no pip count is the only one. */
    static void wildSpecies(boolean print) throws IOException {
        Map<String, int[]> spread = new LinkedHashMap<>();
        Map<String, List<Double>> skills = new LinkedHashMap<>();
        int n = 0, noGood = 0;
        for (long world : new long[] {20261216L, 7L, 99L}) for (int row = 0; row < WildSheet.BIOMES.length; row++) {
            for (Genome g : WildSheet.species(world, row, 4)) {
                var rated = NestRoles.rate(g, LookPreview.PARTS, Map.of());
                n++;
                for (Rating r : rated.values()) spread.computeIfAbsent(r.role(), k -> new int[4])[r.pips()]++;
                for (Rating r : rated.values()) if (r.pips() > 0) skills.computeIfAbsent(r.role(), k -> new ArrayList<>()).add(r.skill());
                if (NestRoles.best(rated, 1).get(0).pips() < 2) noGood++;
            }
        }
        for (var e : spread.entrySet()) {
            int[] c = e.getValue();
            if (print) {
                List<Double> v = skills.get(e.getKey());
                v.sort(null);
                System.out.printf("%s pips %s, skill at 50%% %.2f, 60%% %.2f, 80%% %.2f, 88%% %.2f, 95%% %.2f%n", e.getKey(), java.util.Arrays.toString(c),
                        v.get(v.size() / 2), v.get(v.size() * 60 / 100), v.get(v.size() * 80 / 100), v.get(v.size() * 88 / 100), v.get(v.size() * 95 / 100));
            }
            check(e.getKey() + ": some wild species are three-pip workers, but not most", c[3] >= n / 50 && c[3] <= n * 2 / 5);
        }
        if (print) System.out.println("species " + n + ", without a two-pip role " + noGood);
        check("nearly every wild species is good at something", noGood <= n / 5);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}

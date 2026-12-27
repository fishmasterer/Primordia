package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;

/**
 * The Tribe stage's six jobs (Tribe plan, step 6). Fisher, hauler and scout are jobs of a town and a Nest only: in a tribe
 * a gatherer fishes the water near it, a builder with nothing to build hauls, and the Watch Post sees raids coming. A
 * tribe from before keeps what it had under the job that does the work now. Folding jobs, counts, holds or ranks twice
 * changes nothing; {@link #learnt} and {@link #served} add up, so they are only ever read from what was saved.
 */
public final class JobFold {
    private JobFold() {}

    /** The jobs a tribe without a town no longer has, and who does their work. */
    public static final Map<String, String> INTO = Map.of(JobCatalogue.FISHER, Roles.GATHERER, JobCatalogue.HAULER, Roles.BUILDER, JobCatalogue.SCOUT, Roles.GUARD);

    /** The job that does {@code job}'s work in a tribe: itself, unless it was folded. */
    public static String of(String job) {
        return INTO.getOrDefault(job, job);
    }

    /** The same for a member: one whose body can't build gathers in place of hauling. */
    public static String of(String job, boolean canBuild) {
        String to = of(job);
        return to.equals(Roles.BUILDER) && !to.equals(job) && !canBuild ? Roles.GATHERER : to;
    }

    /** Head counts: a folded job's hands join the job that does its work. */
    public static Map<String, Integer> counts(Map<String, Integer> counts) {
        return gather(counts, Integer::sum);
    }

    /**
     * The same for a tribe whose members are known: {@code went} says which job each one at a folded job goes to, and its
     * place goes with it, so nobody is left without one. A place nobody held goes to the job that does the work now. A
     * place in a job that isn't {@code open} (guards need a Watch Post) becomes a gatherer's. While Auto runs, a count
     * the chief holds by hand stays the number they set, unless they held the folded job too.
     */
    public static Map<String, Integer> seats(Map<String, Integer> counts, Set<String> locked, boolean auto, Map<String, List<String>> went, Predicate<String> open) {
        Map<String, Integer> out = new HashMap<>();
        counts.forEach((job, n) -> { if (!INTO.containsKey(job)) out.merge(job, n, Integer::sum); });
        for (String job : INTO.keySet()) {
            List<String> to = went.getOrDefault(job, List.of());
            for (int i = 0; i < counts.getOrDefault(job, 0); i++) {
                String dest = i < to.size() ? to.get(i) : of(job);
                if (!open.test(dest)) dest = Roles.GATHERER;
                if (auto && locked.contains(dest) && !locked.contains(job)) continue; // Auto finds it another place
                out.merge(dest, 1, Integer::sum);
            }
        }
        return out;
    }

    /** Ticks spent at each job: what was learnt at a folded job counts toward its new one, which keeps the old entry too. */
    public static Map<String, Long> learnt(Map<String, Long> by) {
        return keep(by, Long::sum);
    }

    /** The same for whole days served. */
    public static Map<String, Integer> served(Map<String, Integer> days) {
        return keep(days, Integer::sum);
    }

    /** Ranks bought for each job: the better of the two, with the old entry kept for the town to come. */
    public static Map<String, Integer> ranks(Map<String, Integer> ranks) {
        return keep(ranks, Integer::max);
    }

    /** Counts the chief holds by hand: a folded job's hold only stays where its new job is held as well, or that one would stop following need. */
    public static Set<String> held(Set<String> locked) {
        Set<String> out = new HashSet<>(locked);
        out.removeAll(INTO.keySet());
        return out;
    }

    private static <V> Map<String, V> gather(Map<String, V> in, BinaryOperator<V> both) {
        Map<String, V> out = new HashMap<>();
        in.forEach((job, v) -> out.merge(of(job), v, both));
        return out;
    }

    private static <V> Map<String, V> keep(Map<String, V> in, BinaryOperator<V> both) {
        Map<String, V> out = new HashMap<>(in);
        INTO.forEach((from, to) -> {
            if (in.containsKey(from)) out.merge(to, in.get(from), both);
        });
        return out;
    }
}

package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;

/**
 * The Tribe stage's six jobs (Tribe plan, step 6). Fisher, hauler and scout are jobs of a town and a Nest only: in a tribe
 * a gatherer fishes the water near it, a builder with nothing to build hauls, and the Watch Post sees raids coming. A
 * tribe from before keeps what it had under the job that does the work now. Folding twice changes nothing.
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

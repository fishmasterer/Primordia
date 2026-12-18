package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who gets which job (job system redesign, "Who gets which job"). The chief sets a head count per job; underneath:
 * <ul>
 *   <li><b>Pins</b> fill their job's seats first and are never moved by the tribe.</li>
 *   <li><b>Job order:</b> with fewer members than seats, jobs higher in the order fill first.</li>
 *   <li><b>Best fit:</b> open seats and members pair up by skill, highest first. A member keeps its job unless the
 *   swap gains at least {@link #KEEP_MARGIN} skill, so jobs don't shuffle every time someone hatches.</li>
 * </ul>
 * The whole tribe is assigned at once, so a change applies straight away.
 */
public final class Allocation {
    private Allocation() {}

    /** Skill a member's current job is worth on top of its real skill when seats are handed out. */
    public static final double KEEP_MARGIN = 0.2;

    /**
     * Every member's job. {@code pins} map members to the job they were pinned to; {@code order} lists job ids, first
     * filled first (jobs missing from it come after, in the default job order).
     */
    public static Map<UUID, String> assign(List<RoleAssignment.Member> members, Map<String, Integer> targets,
                                           Map<UUID, String> pins, List<String> order, RoleAssignment.Unlocks u) {
        Map<UUID, String> out = new LinkedHashMap<>();
        Map<String, Integer> open = new LinkedHashMap<>();
        for (String j : fullOrder(fullOrder(order, JobCatalogue.tribeIds()), targets.keySet())) open.put(j, Math.max(0, targets.getOrDefault(j, 0)));
        List<RoleAssignment.Member> free = new ArrayList<>();
        // Pins first: they take their seat whatever the count says, and use one up if there is one.
        for (RoleAssignment.Member m : members) {
            String pin = pins.get(m.id());
            if (pin != null && RoleAssignment.eligible(m, pin, u)) {
                out.put(m.id(), pin);
                open.computeIfPresent(pin, (k, v) -> Math.max(0, v - 1));
            } else free.add(m);
        }
        // With fewer members than seats, the jobs at the top of the order get theirs.
        Map<String, Integer> seats = new LinkedHashMap<>();
        int left = free.size();
        for (var e : open.entrySet()) {
            int n = Math.min(e.getValue(), left);
            seats.put(e.getKey(), n);
            left -= n;
        }
        Map<UUID, String> first = new LinkedHashMap<>();
        fill(free, seats, u, first);
        out.putAll(first);
        // Seats the order held back but nobody eligible took (a builder needs arms): offer them to whoever is left.
        if (!free.isEmpty()) {
            Map<String, Integer> rest = new LinkedHashMap<>(open);
            for (String j : first.values()) rest.merge(j, -1, Integer::sum);
            fill(free, rest, u, out);
        }
        for (RoleAssignment.Member m : free) out.put(m.id(), Roles.IDLE);
        return out;
    }

    /** Greedy best fit: the highest-scoring (member, seat) pair first; a member's current job scores {@link #KEEP_MARGIN} more. */
    private static void fill(List<RoleAssignment.Member> free, Map<String, Integer> seats, RoleAssignment.Unlocks u, Map<UUID, String> out) {
        record Pair(RoleAssignment.Member m, String job, double score, int rank) {}
        List<String> jobs = new ArrayList<>(seats.keySet());
        List<Pair> pairs = new ArrayList<>();
        for (RoleAssignment.Member m : free)
            for (int i = 0; i < jobs.size(); i++) {
                String j = jobs.get(i);
                if (seats.get(j) <= 0 || !RoleAssignment.eligible(m, j, u)) continue;
                pairs.add(new Pair(m, j, m.skill(j) + (j.equals(m.role()) ? KEEP_MARGIN : 0), i));
            }
        pairs.sort(Comparator.comparingDouble((Pair p) -> -p.score).thenComparingInt(Pair::rank)
                .thenComparing(p -> p.m.id()));
        Map<String, Integer> left = new HashMap<>(seats);
        for (Pair p : pairs) {
            if (out.containsKey(p.m.id()) || left.get(p.job) <= 0) continue;
            out.put(p.m.id(), p.job);
            left.merge(p.job, -1, Integer::sum);
        }
        free.removeIf(m -> out.containsKey(m.id()));
    }

    /** {@code order} with any job it misses appended, without repeats. */
    public static List<String> fullOrder(List<String> order, java.util.Collection<String> jobs) {
        List<String> out = new ArrayList<>();
        for (String j : order) if (!out.contains(j)) out.add(j);
        for (String j : jobs) if (!out.contains(j)) out.add(j);
        return out;
    }

    /** {@code order} with {@code job} moved one place up ({@code by} -1) or down (+1). */
    public static List<String> move(List<String> order, String job, int by) {
        List<String> out = new ArrayList<>(order);
        int i = out.indexOf(job);
        int to = i + Integer.signum(by);
        if (i < 0 || to < 0 || to >= out.size()) return out;
        out.set(i, out.get(to));
        out.set(to, job);
        return out;
    }
}

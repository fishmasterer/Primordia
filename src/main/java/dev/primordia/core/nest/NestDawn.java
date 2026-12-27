package dev.primordia.core.nest;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Nest's residents bring in while nobody is near (Nest system design, step 4), worked out once each dawn from the
 * Nest's saved list and the last look at its land. A Nest is not a {@code SimGroup}: those hatch and lose members on
 * their own and keep four abstract amounts, while a Nest's residents are the player's creatures, who never leave, and
 * bring real items. Repeats exactly for the same input.
 */
public final class NestDawn {
    private NestDawn() {}

    /** Items one fed worker brings in a whole day, for each of its pips. */
    public static final int UNITS_PER_PIP = 4;
    /** Foraging, where nothing grows that can be picked, brings half. */
    public static final double FORAGE = 0.5;
    /** Most dawns made up for at once, after the world jumps ahead. */
    public static final int CATCH_UP = 3;
    /** Working hours in a day, in ticks: morning and afternoon ({@code DayRoutine}). */
    public static final int WORK_TICKS = 10_500;
    /** Items a Hauler at an outpost carries home each dawn, for each of its pips. */
    public static final int HAUL_PER_PIP = 32;

    /** The roles that bring something in, in the order they are paid. */
    public static final List<String> EARNERS = List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER);

    /**
     * What a Nest's ground holds, by the role that brings it in: item id to how much of it there is. For Gatherers the
     * amount is also the most a day can give. {@code forage} is what they find when nothing can be picked, "" for nothing.
     */
    public record Land(Map<String, Map<String, Integer>> gives, String forage) {
        public static final Land UNSEEN = new Land(Map.of(), "");

        public Map<String, Integer> of(String role) {
            return gives.getOrDefault(role, Map.of());
        }

        /** The ids a role brings from here, most first. */
        public List<String> top(String role, int n) {
            List<String> out = of(role).entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                    .thenComparing(Map.Entry.comparingByKey())).limit(n).map(Map.Entry::getKey).toList();
            return out.isEmpty() && role.equals(Roles.GATHERER) && !forage.isEmpty() ? List.of(forage) : out;
        }
    }

    /** One worker that was fed: its role, how good it is at it, and how much of a day's work it gets done where it is ({@link NestPlace#speed}). */
    public record Worker(String role, int pips, double share) {
        public Worker(String role, int pips) { this(role, pips, 1); }
    }

    /** How much of a day nobody was near for, given the working ticks the Nest was watched. */
    public static double share(int watched) {
        return Math.max(0, Math.min(1, 1 - watched / (double) WORK_TICKS));
    }

    /** What the workers bring in over {@code share} of a day at {@code speed} (1 is normal): item id to count. */
    public static Map<String, Integer> made(List<Worker> workers, Land land, double share, double speed) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String role : EARNERS) {
            double pips = workers.stream().filter(w -> w.role().equals(role)).mapToDouble(w -> w.pips() * w.share()).sum();
            int units = (int) Math.round(pips * UNITS_PER_PIP * Math.max(0, share) * speed);
            if (units <= 0) continue;
            Map<String, Integer> gives = land.of(role);
            int there = gives.values().stream().mapToInt(Integer::intValue).sum();
            int picked = role.equals(Roles.GATHERER) ? Math.min(units, there) : there > 0 ? units : 0;
            split(gives, picked).forEach((id, n) -> out.merge(id, n, Integer::sum));
            int foraged = role.equals(Roles.GATHERER) && !land.forage().isEmpty() ? (int) ((units - picked) * FORAGE) : 0;
            if (foraged > 0) out.merge(land.forage(), foraged, Integer::sum);
        }
        return out;
    }

    /** Shares {@code n} items out over the weights, keeping their proportions; what is left over goes to the largest remainders. */
    static Map<String, Integer> split(Map<String, Integer> weights, int n) {
        Map<String, Integer> out = new LinkedHashMap<>();
        long total = weights.values().stream().mapToLong(Integer::longValue).sum();
        if (total <= 0 || n <= 0) return out;
        List<String> ids = new ArrayList<>(weights.keySet());
        int left = n;
        for (String id : ids) {
            int k = (int) ((long) n * weights.get(id) / total);
            out.put(id, k);
            left -= k;
        }
        ids.sort(Comparator.<String>comparingLong(id -> -((long) n * weights.get(id) % total)).thenComparing(Comparator.naturalOrder()));
        for (int i = 0; i < left; i++) out.merge(ids.get(i), 1, Integer::sum);
        out.values().removeIf(k -> k == 0);
        return out;
    }

    /** How many items the outpost's fed Haulers carry home. */
    public static int hauled(List<Worker> workers) {
        return workers.stream().filter(w -> w.role().equals(JobCatalogue.HAULER)).mapToInt(Worker::pips).sum() * HAUL_PER_PIP;
    }
}

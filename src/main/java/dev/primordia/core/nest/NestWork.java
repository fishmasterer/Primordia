package dev.primordia.core.nest;

import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeRules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who does what at a Nest, and what it costs (Nest system design, step 3). Works from the Nest's saved list of
 * residents, so it gives the same answer whether they are loaded or not.
 */
public final class NestWork {
    private NestWork() {}

    /** The roles that do something so far, in {@link NestRoles#ALL} order; the rest open with their own step. */
    public static final List<String> WORKING = List.of(Roles.GUARD, JobCatalogue.HAULER, Roles.GATHERER, Roles.HUNTER, Roles.BUILDER);

    /** Food points a working resident eats each dawn: what a tribe member does. */
    public static final int MEAL = TribeRules.UPKEEP_PER_MEMBER;
    /** Chests and barrels this close to the Nest are the residents' stores. */
    public static final int CHEST_RANGE = 12;
    /** Hunters range this far past the Nest's ground. */
    public static final int HUNT_BEYOND = 16;
    /** A resident that isn't a guard fights only what comes this close to it. */
    public static final int SELF_DEFENCE = 8;

    /** What a resident's present role is worth on top of its score, so a newcomer doesn't shuffle everyone. */
    static final double KEEP = 0.5;

    /** One resident: its ratings, the role it has now ("" for none), and whether its owner pinned it there. */
    public record Worker(UUID id, Map<String, NestRoles.Rating> ratings, String role, boolean pinned) {
        int pips(String r) {
            NestRoles.Rating x = ratings.get(r);
            return x == null ? 0 : x.pips();
        }

        double score(String r) {
            return pips(r) + ratings.get(r).skill() + (r.equals(role) ? KEEP : 0);
        }
    }

    /** The roles a Nest of this level has open. */
    public static List<String> open(int level) {
        return WORKING.stream().filter(r -> NestRoles.opensAt(r) <= level).toList();
    }

    /**
     * Every resident's role, "" for none. A pin holds while its role is open and the body can do it. With Auto, the
     * others share out what is left: first someone on food if a food role is open, then each role the Nest lacks to
     * whoever is best at it, round by round. Without Auto they keep the role they have.
     */
    public static Map<UUID, String> assign(List<Worker> residents, int level, boolean auto) {
        List<String> open = open(level);
        Map<UUID, String> out = new LinkedHashMap<>();
        Map<String, Integer> count = new LinkedHashMap<>();
        for (String r : open) count.put(r, 0);
        List<Worker> free = new ArrayList<>();
        for (Worker w : residents) {
            boolean holds = open.contains(w.role()) && w.pips(w.role()) > 0 && (w.pinned() || !auto);
            out.put(w.id(), holds ? w.role() : "");
            if (holds) count.merge(w.role(), 1, Integer::sum);
            else if (auto) free.add(w);
        }
        List<String> food = open.stream().filter(NestWork::bringsFood).toList();
        if (food.stream().allMatch(r -> count.get(r) == 0)) give(free, food, count, out);
        while (!free.isEmpty()) {
            // The roles with the fewest hands among those someone free can still take.
            int least = Integer.MAX_VALUE;
            for (String r : open) if (free.stream().anyMatch(w -> w.pips(r) > 0)) least = Math.min(least, count.get(r));
            int want = least;
            if (!give(free, open.stream().filter(r -> count.get(r) == want).toList(), count, out)) break;
        }
        return out;
    }

    private static boolean bringsFood(String role) {
        return role.equals(Roles.GATHERER) || role.equals(Roles.HUNTER);
    }

    /** Gives one of {@code roles} to the free resident best at it. False if none can do any of them. */
    private static boolean give(List<Worker> free, List<String> roles, Map<String, Integer> count, Map<UUID, String> out) {
        Worker best = null;
        String role = "";
        double top = 0;
        for (Worker w : free)
            for (String r : roles) {
                if (w.pips(r) == 0 || w.score(r) <= top) continue;
                best = w;
                role = r;
                top = w.score(r);
            }
        if (best == null) return false;
        out.put(best.id(), role);
        count.merge(role, 1, Integer::sum);
        free.remove(best);
        return true;
    }

    /** Which day's meal is due: the count goes up at dawn. */
    public static long mealDay(long dayTime) {
        return Math.floorDiv(dayTime - DayRoutine.DAWN_FROM, (long) DayRoutine.DAY);
    }

    /** How many of {@code workers} the stored food feeds. */
    public static int fed(int food, int workers) {
        return Math.min(workers, Math.max(0, food) / MEAL);
    }
}

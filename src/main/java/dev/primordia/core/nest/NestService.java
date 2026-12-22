package dev.primordia.core.nest;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Long service (Nest system design, step 6): a creature that has worked enough fed days in one Nest role is Seasoned in
 * it, one extra work pip there for good. The days are kept on the creature, so they go with it into storage and beyond.
 */
public final class NestService {
    private NestService() {}

    /** Fed working days in a role that make a creature Seasoned. */
    public static final int DAYS = 10;
    /** What Seasoned adds to its skill, so it works faster too. */
    public static final double SKILL = 0.1;

    /** The roles these days have made it Seasoned in. */
    public static List<String> seasoned(Map<String, Integer> days) {
        return NestRoles.ALL.stream().filter(r -> days.getOrDefault(r, 0) >= DAYS).toList();
    }

    /** The body's ratings with the extra pip. A body that can't do a role gains nothing there. */
    public static Map<String, NestRoles.Rating> with(Map<String, NestRoles.Rating> ratings, Collection<String> seasoned) {
        if (seasoned.isEmpty()) return ratings;
        Map<String, NestRoles.Rating> out = new LinkedHashMap<>(ratings);
        for (String role : seasoned)
            out.computeIfPresent(role, (k, r) -> r.pips() == 0 ? r : new NestRoles.Rating(role, r.skill() + SKILL, r.pips() + 1));
        return out;
    }

    /** Two tallies of days together. */
    public static Map<String, Integer> plus(Map<String, Integer> a, Map<String, Integer> b) {
        if (b.isEmpty()) return a;
        Map<String, Integer> out = new LinkedHashMap<>(a);
        b.forEach((role, n) -> out.merge(role, n, Integer::sum));
        return Map.copyOf(out);
    }
}

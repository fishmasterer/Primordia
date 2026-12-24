package dev.primordia.core.job;

import dev.primordia.core.sim.Roles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Nobody idles while the tribe needs something (job system redesign, step 4): the urgent-need rung, when a blocked
 * member shows its bubble, and the grouped alert that names the fix.
 */
public final class Needs {
    private Needs() {}

    /** Below this many days of food every non-guard takes food tasks (the urgent-need rung). */
    public static final double URGENT_FOOD_DAYS = 1.0;
    /** A member blocked this long shows a bubble over its head (ten seconds). */
    public static final int STUCK_TICKS = 200;
    /** At most one grouped alert a minute per tribe. */
    public static final int ALERT_TICKS = 1200;

    /** Does this member drop its job for food work? Guards keep watch, and hunters and fishers already bring food. */
    public static boolean onFood(String job, double foodDays) {
        if (foodDays >= URGENT_FOOD_DAYS) return false;
        return !job.equals(Roles.GUARD) && !job.equals(Roles.HUNTER) && !job.equals(JobCatalogue.FISHER);
    }

    /** Has it been blocked long enough to show a bubble? */
    public static boolean stuck(Activity a, long now) {
        return a.blocked() && a.ticks(now) >= STUCK_TICKS;
    }

    /** Members of one job held up by one reason. */
    public record Group(String job, String reason, int count) {}

    /**
     * The blocked members grouped by job and reason (the detail kept, so "waiting for oak planks" and "for cobblestone"
     * are two groups), biggest first. Only reasons the chief can fix are grouped ({@link #fixable}).
     */
    public static List<Group> group(List<Activity> blocked) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Activity a : blocked) {
            if (!a.blocked() || !fixable(a.reason())) continue;
            counts.merge(a.job() + "\n" + a.reason(), 1, Integer::sum);
        }
        List<Group> out = new ArrayList<>();
        counts.forEach((k, n) -> {
            int i = k.indexOf('\n');
            out.add(new Group(k.substring(0, i), k.substring(i + 1), n));
        });
        out.sort(Comparator.comparingInt((Group g) -> -g.count()));
        return out;
    }

    /** The alert to send this minute, if any. */
    public static Optional<Group> alert(List<Activity> blocked) {
        List<Group> g = group(blocked);
        return g.isEmpty() ? Optional.empty() : Optional.of(g.get(0));
    }

    /** Reasons the chief can do something about, each with an alert line naming the fix. */
    public static boolean fixable(String reason) {
        String code = Reason.code(reason);
        return code.equals(Reason.NO_MATERIALS) || code.equals(Reason.NOTHING_RIPE) || code.equals(Reason.STORE_FULL)
                || code.equals(Reason.NO_ROUTE) || code.equals(Reason.CANT_REACH);
    }
}

package dev.primordia.core.civ.crew;

import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.Map;
import java.util.Set;

/**
 * A town's goal for the day: one crew, one thing to get done by dusk. Met, the town gains {@link #CHEER} Cheer and the
 * crew works better the next day; missed, nothing is lost. Goals met under a leader count towards the crew's
 * {@link Specialty}. The numbers are starting values, not playtested.
 */
public final class CrewGoals {
    private CrewGoals() {}

    /** What a met goal adds to the crew's skill the next day. */
    public static final double NEXT_DAY = 0.1;
    public static final int CHEER = 1;
    /** Goals met under a leader before a crew picks its specialty. */
    public static final int FULL = 10;

    /** The least a goal asks of each worker: food, stone and things carried in. */
    private static final Map<String, Integer> EACH = Map.of(Roles.GATHERER, 12, Roles.HUNTER, 12, JobCatalogue.FISHER, 12,
            JobCatalogue.MINER, 24, JobCatalogue.HAULER, 12);
    /** Crews a goal can be set for. A builder's is a building to finish. */
    public static final Set<String> JOBS = Set.of(Roles.GATHERER, Roles.HUNTER, JobCatalogue.FISHER, JobCatalogue.MINER, JobCatalogue.HAULER, Roles.BUILDER);

    /**
     * How much a goal asks of a crew of {@code hands}: what it did yesterday, or the least for its size if that is more.
     * 0 for a crew whose goal isn't an amount, or one with nobody in it.
     */
    public static int target(String job, int hands, int yesterday) {
        int each = EACH.getOrDefault(job, 0);
        if (each == 0 || hands <= 0) return 0;
        int n = Math.max(each * hands, yesterday);
        return (n + 4) / 5 * 5;
    }

    /** Whether there is still time to set or meet a goal: until dusk. */
    public static boolean open(int time) {
        return time < DayRoutine.DUSK_FROM;
    }
}

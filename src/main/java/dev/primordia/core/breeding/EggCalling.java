package dev.primordia.core.breeding;

import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestService;

import java.util.Map;
import java.util.Optional;

/**
 * The hatchery, part three ({@code docs/hatchery.md}): the Nest job an egg takes up from the work it hears in the last
 * third of its time. The hatchling has some of the fed days that make it Seasoned there ({@link NestService}) behind it.
 */
public final class EggCalling {
    private EggCalling() {}

    /** How far off it hears, in blocks: as far as a sculk sensor. */
    public static final int RANGE = 8;
    /** The same kind of work counts once in this many ticks, so nobody has to hammer at it. */
    public static final int EVERY = 40;
    /** How often it has to hear a kind of work. */
    public static final int LEAST = 10;
    /** The days in the job it hatches with: half of what makes it Seasoned. */
    public static final int DAYS = NestService.DAYS / 2;

    /** The job heard most, enough or not. In {@link NestRoles#ALL} order when two are level. */
    public static Optional<String> loudest(Map<String, Integer> heard) {
        String best = null;
        for (String r : NestRoles.ALL) if (heard.getOrDefault(r, 0) > (best == null ? 0 : heard.get(best))) best = r;
        return Optional.ofNullable(best);
    }

    /** Whether no kind of work makes up more than half of what it heard. */
    public static boolean muddled(Map<String, Integer> heard) {
        int all = 0;
        for (String r : NestRoles.ALL) all += heard.getOrDefault(r, 0);
        int most = loudest(heard).map(heard::get).orElse(0);
        return all > 0 && most * 2 <= all;
    }

    /** The job it hatches with: heard {@link #LEAST} times or more, and more than all others together. */
    public static Optional<String> of(Map<String, Integer> heard) {
        return muddled(heard) ? Optional.empty() : loudest(heard).filter(r -> heard.get(r) >= LEAST);
    }
}

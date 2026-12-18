package dev.primordia.core.job;

import java.util.List;
import java.util.UUID;

/**
 * What a member does next: one ladder, read top down (job system redesign, "What a member does next"). Each rung
 * offers zero or more tasks with their {@link TaskCheck}; the first ready task wins. A member that reaches
 * {@link Rung#FREE_TIME} records why its job's tasks could not run, so "idle" always comes with a cause.
 *
 * <p>In game the rungs are goal priorities ({@link Rung#priority()}): Minecraft's goal selector already runs the
 * highest ready goal, so the ladder here is the rule the goals follow and what the activity record is built from.
 */
public final class Ladder {
    private Ladder() {}

    /** Ticks between two looks at the ladder for one member (about two seconds). */
    public static final int THINK_TICKS = 40;

    /** The rungs, top first. {@code priority} is the goal-selector priority the rung's goals use (lower runs first). */
    public enum Rung {
        /** The chief's direct word: rally, defend, follow, stay. */
        ORDER(3),
        /** Fight back, back off when badly hurt, go to the healer. */
        SURVIVE(4),
        /** A raid is seen: guards and hunters fight, everyone else falls back to the Totem. */
        ALARM(4),
        /** The tribe's urgent need: food under a day, a damaged hut. */
        URGENT(5),
        /** The daily routine: the dusk fire and sleep. */
        ROUTINE(5),
        /** The member's own job's tasks, in order. */
        JOB(5),
        /** Shared by every job: carry dropped items and full loads to the stores, forage. */
        HELP_OUT(5),
        /** Chat, play, sit by the fire. */
        FREE_TIME(6);

        private final int priority;

        Rung(int priority) { this.priority = priority; }

        public int priority() { return priority; }
    }

    /** One task offered on a rung. */
    public record Option(Rung rung, String task, TaskCheck check) {
        public static Option of(Rung rung, String task, boolean ready, String reasonIfNot) {
            return new Option(rung, task, TaskCheck.of(ready, reasonIfNot));
        }
    }

    /** The ladder's answer: the rung and task to run, and the reason when it fell to free time. */
    public record Choice(Rung rung, String task, String reason) {
        public static final Choice FREE = new Choice(Rung.FREE_TIME, "", Reason.NONE);
    }

    /**
     * Picks the first ready task, top rung first and in the order given within a rung. When none is ready the member
     * has free time, with the reason of the first blocked {@link Rung#JOB} task (or else of any blocked task).
     */
    public static Choice pick(List<Option> options) {
        Option best = null;
        for (Option o : options) {
            if (!o.check().ready()) continue;
            if (best == null || o.rung().ordinal() < best.rung().ordinal()) best = o;
        }
        if (best != null) return new Choice(best.rung(), best.task(), Reason.NONE);
        String why = Reason.NONE;
        for (Option o : options) {
            if (o.rung() == Rung.JOB) {
                why = o.check().reason();
                break;
            }
        }
        if (why.isEmpty()) for (Option o : options) if (!o.check().reason().isEmpty()) {
            why = o.check().reason();
            break;
        }
        return new Choice(Rung.FREE_TIME, "", why);
    }

    /** Is it this member's tick to think? Staggered by id so members don't all think on the same tick. */
    public static boolean due(long tick, UUID member) {
        int offset = Math.floorMod(member.hashCode(), THINK_TICKS);
        return Math.floorMod(tick - offset, THINK_TICKS) == 0;
    }
}

package dev.primordia.core.stage;

import java.util.HashSet;
import java.util.Set;

/**
 * Moving a player between stages. Pure rules: the mod calls {@link #complete} when a stage's goal is met
 * (for the creature stage, {@link dev.primordia.core.progress.StageGoals#complete}) and {@link #catchUp} on
 * login, so a player who finished a stage before the next one shipped moves on once it exists.
 */
public final class StageFlow {
    private StageFlow() {}

    /**
     * Where a player stands after a transition step.
     *
     * @param current   their stage now
     * @param completed every stage they have finished
     * @param finished  true if this step finished a stage that wasn't finished before (announce it once)
     * @param advanced  true if this step moved them into a new stage
     */
    public record Result(String current, Set<String> completed, boolean finished, boolean advanced) {
        public Result {
            completed = Set.copyOf(completed);
        }

        public boolean changed() {
            return finished || advanced;
        }
    }

    /**
     * The current stage's goal is met: record it as finished and, if the next stage is playable, move there.
     * Calling it again for a stage already finished changes nothing, so it is safe to call on every check.
     */
    public static Result complete(String current, Set<String> completed) {
        if (Stage.byId(current).isEmpty()) return new Result(current, completed, false, false);
        boolean firstTime = !completed.contains(current);
        Set<String> done = new HashSet<>(completed);
        done.add(current);
        Result moved = catchUp(current, done);
        return new Result(moved.current(), moved.completed(), firstTime, moved.advanced());
    }

    /** Moves past every finished stage whose next stage is playable (stages that shipped since they finished). */
    public static Result catchUp(String current, Set<String> completed) {
        String at = current;
        boolean moved = false;
        for (int guard = 0; guard < Stage.ALL.size(); guard++) {
            if (!completed.contains(at)) break;
            var next = Stage.byId(at).flatMap(Stage::nextStage);
            if (next.isEmpty() || !next.get().playable()) break;
            at = next.get().id();
            moved = true;
        }
        return new Result(at, completed, false, moved);
    }

    /** Whether a player in {@code current} has finished it and is waiting for the next stage to ship. */
    public static boolean waitingForNext(String current, Set<String> completed) {
        return completed.contains(current) && Stage.byId(current).flatMap(Stage::nextStage).map(s -> !s.playable()).orElse(false);
    }
}

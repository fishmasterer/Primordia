package dev.primordia.core.stage;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Moving a player between stages. Pure rules: the mod calls {@link #complete} when a stage's goal is met
 * (for the creature stage, {@link dev.primordia.core.progress.StageGoals#complete}) and {@link #catchUp} on
 * login, so a player who finished a stage before the next one shipped moves on once it exists. Both only move
 * players into {@link Stage.Entry#AUTO} stages; an {@link Stage.Entry#ACT} stage is entered with {@link #enter}
 * when the player does its act.
 *
 * <p>The stage a player is in is the furthest they have reached, and never goes back. What their body is (a
 * Spawnling or a land creature) and what they hold (a tribe) are separate; see {@link StageRules.Holdings}.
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
        return complete(current, completed, Stage.ALL);
    }

    public static Result complete(String current, Set<String> completed, List<Stage> stages) {
        if (Stage.byId(current).isEmpty()) return new Result(current, completed, false, false);
        boolean firstTime = !completed.contains(current);
        Set<String> done = new HashSet<>(completed);
        done.add(current);
        Result moved = catchUp(current, done, stages);
        return new Result(moved.current(), moved.completed(), firstTime, moved.advanced());
    }

    /**
     * Moves past every finished stage whose next stage is playable and starts on its own (stages that shipped since
     * they finished). Stops before an ACT stage: that one waits for its act.
     */
    public static Result catchUp(String current, Set<String> completed) {
        return catchUp(current, completed, Stage.ALL);
    }

    /** {@link #catchUp(String, Set)} over a given stage list (tests use one where later stages have shipped). */
    public static Result catchUp(String current, Set<String> completed, List<Stage> stages) {
        String at = current;
        boolean moved = false;
        for (int guard = 0; guard < stages.size(); guard++) {
            if (!completed.contains(at)) break;
            var next = next(stages, at);
            if (next.isEmpty() || !next.get().playable() || next.get().entry() != Stage.Entry.AUTO) break;
            at = next.get().id();
            moved = true;
        }
        return new Result(at, completed, false, moved);
    }

    /**
     * Whether a player in {@code current} has finished it and the next stage is an ACT stage that has shipped, so
     * they may do its act ("Ready to found a tribe").
     */
    public static boolean readyToEnter(String current, Set<String> completed) {
        return readyToEnter(current, completed, Stage.ALL);
    }

    public static boolean readyToEnter(String current, Set<String> completed, List<Stage> stages) {
        return completed.contains(current) && next(stages, current)
                .map(s -> s.playable() && s.entry() == Stage.Entry.ACT).orElse(false);
    }

    /**
     * The act that starts an ACT stage (placing a Totem). Moves the player into {@code target} only if it is the next
     * stage after one they finished, it has shipped, and it is entered by an act; otherwise nothing changes. A player
     * already in or past {@code target} stays where they are (a chief founding a second tribe after the first died out).
     */
    public static Result enter(String current, Set<String> completed, String target) {
        return enter(current, completed, target, Stage.ALL);
    }

    public static Result enter(String current, Set<String> completed, String target, List<Stage> stages) {
        if (Stage.order(current) >= Stage.order(target) && Stage.order(target) >= 0) return new Result(current, completed, false, false);
        if (!readyToEnter(current, completed, stages)) return new Result(current, completed, false, false);
        var next = next(stages, current);
        if (next.isEmpty() || !next.get().id().equals(target)) return new Result(current, completed, false, false);
        return new Result(target, completed, false, true);
    }

    /**
     * The furthest stage a player has reached: the later of the stage they are in and every stage they finished. A
     * new generation's Spawnling is in the Tide Pool but has reached the creature stage.
     */
    public static String furthest(String current, Set<String> completed) {
        String at = current;
        for (String s : completed) at = StageRules.later(at, s);
        return at;
    }

    private static Optional<Stage> next(List<Stage> stages, String id) {
        String n = null;
        for (Stage s : stages) if (s.id().equals(id)) n = s.next();
        if (n == null || n.isEmpty()) return Optional.empty();
        for (Stage s : stages) if (s.id().equals(n)) return Optional.of(s);
        return Optional.empty();
    }

    /**
     * The line shown when {@code stage} is finished. Says where the player went, what act starts the next stage, or
     * that the next stage isn't built yet (before, finishing Civilization would have read "ready to found a voyage").
     */
    public static String completionLine(String stage, Result r) {
        var here = Stage.byId(stage);
        String title = here.map(Stage::title).orElse(stage);
        var next = here.flatMap(Stage::nextStage);
        String name = next.map(s -> s.title().toLowerCase(java.util.Locale.ROOT)).orElse("");
        String tail;
        if (next.isEmpty()) tail = "";
        else if (r.advanced()) tail = " Welcome to the " + Stage.byId(r.current()).map(s -> s.title().toLowerCase(java.util.Locale.ROOT)).orElse(name) + " stage.";
        else if (!next.get().playable()) tail = " The " + name + " stage comes in a later version.";
        else tail = " You are ready to " + act(next.get().id(), name) + ".";
        return title + " stage complete." + tail;
    }

    /** The act that starts an ACT stage, for the completion line: placing a Launch Pad starts Voyage. */
    static String act(String stage, String name) {
        return Stage.VOYAGE.equals(stage) ? "launch: craft a Launch Pad from your Star Core" : "found a " + name;
    }

    /** Whether a player in {@code current} has finished it and is waiting for the next stage to ship. */
    public static boolean waitingForNext(String current, Set<String> completed) {
        return completed.contains(current) && Stage.byId(current).flatMap(Stage::nextStage).map(s -> !s.playable()).orElse(false);
    }
}

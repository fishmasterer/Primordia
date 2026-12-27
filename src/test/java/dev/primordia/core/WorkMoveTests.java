package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.FightPose.Ch;
import dev.primordia.core.anim.WorkMoves;

import java.util.List;

/** The moves of kin at work ({@link WorkMoves}): each loops without a jump, never snaps, and lands once a round. */
public final class WorkMoveTests {
    private static final List<Activity> WORK = List.of(Activity.FISH, Activity.CATCH, Activity.HARVEST, Activity.HAMMER, Activity.HEW, Activity.DRUM, Activity.CRAFT,
            Activity.POUR, Activity.KINDLE, Activity.HEAL, Activity.LIFT, Activity.DRILL, Activity.WAVE, Activity.GIVE, Activity.PAVE), QUIET = List.of(Activity.LIFT, Activity.WAVE, Activity.GIVE);
    /** The most any channel may move in half a tick: more is a jump, not a swing. */
    private static final double SNAP = 0.45;

    private static int failed;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private static double apart(FightPose a, FightPose b) {
        double most = 0;
        for (Ch c : Ch.values()) most = Math.max(most, Math.abs(a.get(c) - b.get(c)));
        return most;
    }

    public static void main(String[] args) {
        for (Activity a : Activity.values()) check(a + (WORK.contains(a) ? " has a move" : " has none"), WorkMoves.has(a) == WORK.contains(a));
        for (Activity a : WORK) {
            int n = WorkMoves.length(a), blows = 0;
            double step = 0, moved = 0;
            for (int i = 1; i <= 2 * n; i++) step = Math.max(step, apart(WorkMoves.pose(a, i / 2.0), WorkMoves.pose(a, (i - 1) / 2.0)));
            for (int t = 0; t < n; t++) {
                if (WorkMoves.strikes(a, t)) blows++;
                moved = Math.max(moved, apart(WorkMoves.pose(a, t), WorkMoves.pose(a, 0)));
            }
            check(a + " lands once a round, if it lands at all: " + blows, blows == (QUIET.contains(a) ? 0 : 1));
            check(a + " can be seen from afar: " + moved, moved > 0.5);
            check(a + " never snaps: " + step, step < SNAP);
            if (a != Activity.CATCH && a != Activity.GIVE) check(a + " comes round without a jump", apart(WorkMoves.pose(a, n - 1e-6), WorkMoves.pose(a, n)) < 0.01);
        }
        check("A catch ends where the fishing begins", apart(WorkMoves.pose(Activity.CATCH, WorkMoves.CATCH_TICKS), WorkMoves.pose(Activity.FISH, 0)) < 1e-9);
        check("A catch is done once, not over and over", !WorkMoves.strikes(Activity.CATCH, WorkMoves.length(Activity.CATCH) + 3));
        check("Nothing is held before it is pulled up", !WorkMoves.holds(0) && WorkMoves.holds(20) && !WorkMoves.holds(35));
        if (failed > 0) throw new AssertionError(failed + " failed");
        System.out.println("All work move tests passed");
    }
}

package dev.primordia.core;

import dev.primordia.core.anim.Eased;
import dev.primordia.core.companion.StuckLadder;
import dev.primordia.core.companion.StuckLadder.Step;
import dev.primordia.core.sim.Cadence;

import java.util.ArrayList;
import java.util.List;

/**
 * Dependency-free checks for the shared systems every creature and HUD bar goes through: the tick cadence, the stuck
 * ladder and the eased HUD values. Run with {@code ./gradlew foundationSystemsTests}.
 */
public final class FoundationSystemsTests {
    private static int passed, failed;

    public static void main(String[] args) {
        cadenceRunsOncePerPeriod();
        cadenceSpreadsAHerd();
        ladderClimbsInOrder();
        ladderResetsOnProgress();
        ladderCatchesCircling();
        ladderRestsAfterGivingUp();
        ladderStartsFreshOnANewGoal();
        easedSnapsFirstThenEases();
        easedLossHoldsATrail();
        easedGainLeadsWithATrail();
        easedFlashFades();
        System.out.println("Foundation systems tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- cadence -----------------------------------------------------------------------------------------

    static void cadenceRunsOncePerPeriod() {
        for (int seed : new int[]{0, 1, 7, 123456, -5, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            int hits = 0;
            for (long t = 0; t < 200; t++) if (Cadence.due(t, seed, 20)) hits++;
            check("seed " + seed + " runs 10 times in 200 ticks at every 20", hits == 10);
            boolean sameTick = true;
            for (long t = 0; t < 40; t++) sameTick &= Cadence.due(t, seed, 20) == Cadence.due(t + 20, seed, 20);
            check("seed " + seed + " keeps its own tick", sameTick);
        }
        check("every 1 is every tick", Cadence.due(5, 3, 1) && Cadence.due(6, 3, 0));
        boolean untilOk = true;
        for (long t = 0; t < 60; t++) {
            int u = Cadence.untilDue(t, 42, 20);
            untilOk &= u >= 0 && u < 20 && Cadence.due(t + u, 42, 20);
        }
        check("untilDue names the next due tick", untilOk);
    }

    static void cadenceSpreadsAHerd() {
        // Twelve creatures with neighbouring ids, all spawned on the same tick: the old tick % 20 put all twelve on
        // one tick. Spread, no tick should carry more than a few.
        int[] perTick = new int[20];
        for (int id = 1000; id < 1012; id++) {
            for (long t = 0; t < 20; t++) if (Cadence.due(t, id, 20)) perTick[(int) t]++;
        }
        int max = 0;
        for (int n : perTick) max = Math.max(max, n);
        check("a herd of 12 spreads to at most 3 per tick (was 12), got " + max, max <= 3);
    }

    // ---- stuck ladder ------------------------------------------------------------------------------------

    static List<Step> run(StuckLadder l, long goal, double distance, boolean moved, int checks) {
        List<Step> out = new ArrayList<>();
        for (int i = 0; i < checks; i++) {
            Step s = l.check(goal, distance, moved);
            if (s != Step.NONE) out.add(s);
        }
        return out;
    }

    static void ladderClimbsInOrder() {
        StuckLadder l = new StuckLadder();
        List<Step> steps = run(l, 99, 20, false, StuckLadder.GIVE_UP_AT);
        check("climbs skip, pit, hop, repath, hop, teleport, give up: " + steps, steps.equals(List.of(
                Step.SKIP_NODE, Step.PIT_CHECK, Step.HOP_ASIDE, Step.REPATH, Step.HOP_ASIDE, Step.TELEPORT, Step.GIVE_UP)));
        StuckLadder m = new StuckLadder();
        run(m, 99, 20, false, StuckLadder.HOP_AT);
        boolean first = m.hopLeft();
        run(m, 99, 20, false, StuckLadder.HOP_AGAIN_AT - StuckLadder.HOP_AT);
        check("the two hops go to opposite sides", first != m.hopLeft());
        check("no goal, no steps", run(new StuckLadder(), 0, 0, false, 50).isEmpty());
    }

    static void ladderResetsOnProgress() {
        StuckLadder l = new StuckLadder();
        run(l, 7, 30, false, StuckLadder.HOP_AT);
        check("stalled to the hop", l.stalls() == StuckLadder.HOP_AT);
        l.check(7, 29, true);
        check("moving closer resets the ladder", l.stalls() == 0);
        List<Step> again = run(l, 7, 29, false, StuckLadder.SKIP_AT);
        check("and it starts from the bottom: " + again, again.equals(List.of(Step.SKIP_NODE)));
        l.escaped();
        check("escaping resets it too", l.stalls() == 0);
    }

    static void ladderCatchesCircling() {
        StuckLadder l = new StuckLadder();
        // Moving every check but never getting closer: counts as progress at first, as stuck after CIRCLING_CHECKS.
        List<Step> early = run(l, 5, 12, true, StuckLadder.CIRCLING_CHECKS - 1);
        check("pacing is fine for a while", early.isEmpty());
        List<Step> late = run(l, 5, 12, true, StuckLadder.SKIP_AT + 1);
        check("pacing without getting closer climbs the ladder: " + late, late.contains(Step.SKIP_NODE));
        StuckLadder m = new StuckLadder();
        boolean quiet = true;
        for (int i = 0; i < 200; i++) quiet &= m.check(5, 200 - i, true) == Step.NONE;
        check("walking steadily closer never trips it", quiet);
    }

    static void ladderRestsAfterGivingUp() {
        StuckLadder l = new StuckLadder();
        run(l, 3, 40, false, StuckLadder.GIVE_UP_AT);
        check("resting after giving up", l.resting());
        check("quiet while resting", run(l, 3, 40, false, StuckLadder.REST_CHECKS).isEmpty());
        List<Step> after = run(l, 3, 40, false, StuckLadder.SKIP_AT);
        check("then tries again from the bottom: " + after, after.equals(List.of(Step.SKIP_NODE)));
    }

    static void ladderStartsFreshOnANewGoal() {
        StuckLadder l = new StuckLadder();
        run(l, 3, 40, false, StuckLadder.GIVE_UP_AT);
        List<Step> fresh = run(l, 4, 40, false, StuckLadder.SKIP_AT);
        check("a new goal ends the rest and starts at the bottom: " + fresh, fresh.equals(List.of(Step.SKIP_NODE)) && !l.resting());
    }

    // ---- eased HUD values --------------------------------------------------------------------------------

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void easedSnapsFirstThenEases() {
        Eased e = new Eased().update(0.4, 0);
        check("the first value snaps", near(e.shown(), 0.4) && !e.moving());
        e.update(0.4, 1000);
        check("no change, no movement", near(e.shown(), 0.4));
        e.update(0.8, 1016);
        check("one frame later it is on its way, not there", e.shown() > 0.4 && e.shown() < 0.8);
        for (long t = 1032; t <= 2000; t += 16) e.update(0.8, t);
        check("within a second it arrives", near(e.shown(), 0.8) && !e.moving());
        Eased lag = new Eased().update(0, 0);
        lag.update(1, 60_000); // a long pause (a menu, a lag spike) moves at most a quarter second's worth
        check("a long gap doesn't jump to the end", lag.shown() < 1);
    }

    static void easedLossHoldsATrail() {
        Eased e = new Eased().update(1.0, 0);
        e.update(0.3, 100);
        check("a loss drops the bar at once", near(e.shown(), 0.3));
        check("and leaves a trail where it was", near(e.trail(), 1.0));
        e.update(0.3, 100 + Eased.HOLD_MS - 20);
        check("the trail holds", near(e.trail(), 1.0));
        for (long t = 100 + Eased.HOLD_MS; t < 3000; t += 16) e.update(0.3, t);
        check("then drains to the bar", near(e.trail(), 0.3) && !e.moving());
    }

    static void easedGainLeadsWithATrail() {
        Eased e = new Eased().update(0.2, 0);
        e.update(0.9, 16);
        check("a gain shows its trail at the new value", near(e.trail(), 0.9));
        check("while the bar fills up toward it", e.shown() > 0.2 && e.shown() < 0.9);
        for (long t = 32; t < 2000; t += 16) e.update(0.9, t);
        check("bar and trail meet", near(e.shown(), 0.9) && near(e.trail(), 0.9));
    }

    static void easedFlashFades() {
        Eased e = new Eased().update(1, 0);
        check("no glow before a flash", e.glow(0) == 0);
        e.flash(1000);
        check("full glow at the flash", near(e.glow(1000), 1));
        check("half way through", near(e.glow(1000 + Eased.FLASH_MS / 2), 0.5));
        check("gone after", e.glow(1000 + Eased.FLASH_MS) == 0);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}

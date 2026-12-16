package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.core.tribe.TribeLifeRules.Phase;

/** Dependency-free checks for tribe camp life: the day, the ring at the hearth, the drum and the welcome home. Run with {@code ./gradlew tribeLifeTests}. */
public final class TribeLifeTests {
    private static int passed, failed;

    public static void main(String[] args) {
        day();
        ring();
        hearth();
        welcome();
        System.out.println("Tribe life tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void day() {
        check("morning is day", TribeLifeRules.phase(1000) == Phase.DAY);
        check("just before sunset the tribe gathers", TribeLifeRules.phase(11_600) == Phase.GATHER);
        check("full dark is night", TribeLifeRules.phase(15_000) == Phase.NIGHT);
        check("up before sunrise", TribeLifeRules.phase(23_500) == Phase.DAY);
        check("later days work the same", TribeLifeRules.phase(24_000L * 7 + 12_000) == Phase.GATHER);
    }

    static void ring() {
        check("a small tribe keeps 3 blocks from the fire", TribeLifeRules.ringRadius(2) == 3.0);
        check("a big tribe widens the ring", TribeLifeRules.ringRadius(20) > 5 && TribeLifeRules.ringRadius(100) == 9.0);
        check("sleepers lie outside the ring", TribeLifeRules.sleepRadius(6) > TribeLifeRules.ringRadius(6));
        int n = 8;
        double r = TribeLifeRules.ringRadius(n), minGap = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            double[] a = TribeLifeRules.ringSlot(i, n, r), b = TribeLifeRules.ringSlot((i + 1) % n, n, r);
            check("slot " + i + " sits on the ring", Math.abs(Math.hypot(a[0], a[1]) - r) < 1e-9);
            minGap = Math.min(minGap, Math.hypot(a[0] - b[0], a[1] - b[1]));
        }
        check("neighbours stand at least a block and a half apart", minGap >= 1.5);
    }

    static void hearth() {
        // Over a whole turn, each member dances for a while, and at any moment some but not all are dancing.
        int n = 9;
        for (int i = 0; i < n; i++) {
            int dance = 0, eats = 0;
            for (int t = 0; t < TribeLifeRules.TURN_TICKS; t++) {
                if (TribeLifeRules.atHearth(i, t) == Activity.CELEBRATE) dance++;
                if (TribeLifeRules.eatsAt(i, t)) eats++;
            }
            check("member " + i + " dances once a turn", dance == TribeLifeRules.DANCE_TICKS);
            check("member " + i + " eats once a turn", eats == 1);
        }
        boolean someNotAll = true;
        for (int t = 0; t < TribeLifeRules.TURN_TICKS; t++) {
            int dancing = 0;
            for (int i = 0; i < n; i++) if (TribeLifeRules.atHearth(i, t) == Activity.CELEBRATE) dancing++;
            if (dancing == 0 || dancing == n) someNotAll = false;
        }
        check("someone is always dancing, never everyone", someNotAll);
        int beats = 0;
        for (int t = 0; t < 40; t++) if (TribeLifeRules.drum(t) > 0) beats++;
        check("five drum beats a bar", beats == 5 && TribeLifeRules.drum(0) == 2 && TribeLifeRules.drum(40) == 2 && TribeLifeRules.drum(5) == 0);
    }

    static void welcome() {
        int away = 0;
        for (int s = 0; s < 150; s++) away = TribeLifeRules.away(away, true, 100, 20); // 150 s out exploring
        check("far away counts up", away == 3000);
        check("coming home after a trip earns a cheer", TribeLifeRules.welcomes(away, true, 10));
        check("not while still in the band between", !TribeLifeRules.welcomes(away, true, 30) && TribeLifeRules.away(away, true, 30, 20) == away);
        check("home resets the timer", TribeLifeRules.away(away, true, 10, 20) == 0);
        check("a short walk doesn't", !TribeLifeRules.welcomes(1000, true, 10));
        check("offline counts as away", TribeLifeRules.away(0, false, 0, 20) == 20);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}

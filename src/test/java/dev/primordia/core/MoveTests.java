package dev.primordia.core;

import dev.primordia.core.anim.Carriage;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.companion.JumpGrace;
import dev.primordia.core.companion.JumpGrace.Does;

/** How a body carries itself on its feet, on a ladder and at the water's surface, and which jumps are forgiven. */
public final class MoveTests {
    private static int failures;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  ok  " : " FAIL ") + what);
        if (!ok) failures++;
    }

    private static final dev.primordia.core.genome.Genome G = FlightPreview.flier();
    private static final CreatureRig RIG = new CreatureRig(G, LookPreview.PARTS);

    private static void step(RigAnimator a, double ahead, double dy, boolean ground, double turn, boolean water, boolean climbs) {
        a.tick(RIG.plan(), G.spineLength(), new RigAnimator.Move(0, Math.abs(ahead), dy, ground, turn, 1, water, false, false, ahead, climbs));
    }

    public static void main(String[] args) {
        var a = new RigAnimator();
        double low = 0, most = 0, was = 0;
        for (int t = 0; t < 40; t++) {
            step(a, 0.28, 0, true, 0, false, false);
            Carriage c = a.motion(1).carriage();
            low = Math.min(low, c.tilt());
            most = Math.max(most, Math.abs(c.tilt() - was));
            was = c.tilt();
        }
        check("setting off tips it nose down (" + low + ")", low < -0.03);
        check("and it runs on level", Math.abs(was) < 0.01);
        double high = 0;
        for (int t = 0; t < 30; t++) {
            step(a, 0, 0, true, 0, false, false);
            high = Math.max(high, a.motion(1).carriage().tilt());
            most = Math.max(most, Math.abs(a.motion(1).carriage().tilt() - was));
            was = a.motion(1).carriage().tilt();
        }
        check("stopping sits it back (" + high + ")", high > 0.03);
        check("nothing jerks (" + most + " in a tick)", most < 0.06);

        for (int t = 0; t < 20; t++) step(a, 0.28, 0, true, 8, false, false);
        var m = a.motion(1);
        double lean = RIG.lean(m);
        check("a right turn at a run leans it right (" + lean + ")", lean > 0.1 && lean <= Carriage.MOST_LEAN * 1.2);
        double sunk = 0;
        for (var leg : RIG.pose(m, CreatureRig.FLAT).legs()) // where the foot comes to when the whole body is leant
            if (leg.planted()) sunk = Math.max(sunk, Math.abs(leg.foot().y() * Math.cos(lean) - leg.foot().x() * Math.sin(lean)));
        check("its feet stay on the ground as it leans (" + sunk + ")", sunk < 0.03);
        for (int t = 0; t < 40; t++) step(a, 0, 0, true, 0, false, false);
        check("standing it leans no way", Math.abs(RIG.lean(a.motion(1))) < 1e-3);

        double from = a.cyclePhase(1);
        for (int t = 0; t < 20; t++) step(a, -0.2, 0, true, 0, false, false);
        check("backing up, it steps backwards", a.cyclePhase(1) < from - 0.3);

        var c = new RigAnimator();
        for (int t = 0; t < 30; t++) step(c, 0, 0.12, false, 0, false, true);
        var up = c.motion(1);
        check("a climber doesn't leap", up.airborne() < 0.01 && up.carriage().climb() > 0.99);
        check("it stands up along the ladder", RIG.hang(up, 0.3).pitch() > 0.8);
        from = c.cyclePhase(1);
        for (int t = 0; t < 20; t++) step(c, 0, 0, false, 0, false, true);
        check("holding on, its feet hold still", c.cyclePhase(1) - from < 0.15);
        from = c.cyclePhase(1);
        for (int t = 0; t < 20; t++) step(c, 0, -0.15, false, 0, false, true);
        check("coming down, it steps down", c.cyclePhase(1) < from);
        for (int t = 0; t < 40; t++) step(c, 0, 0, true, 0, false, false);
        check("back on the ground it hangs on nothing", RIG.hang(c.motion(1), 0.3) == null);

        var s = new RigAnimator();
        for (int t = 0; t < 40; t++) step(s, 0.1, 0, false, 0, true, false);
        double leapt = 0;
        for (int t = 0; t < 60; t++) {
            boolean out = t % 8 < 4;
            step(s, 0.1, out ? 0.1 : -0.1, false, 0, !out, false);
            leapt = Math.max(leapt, s.motion(1).airborne());
        }
        check("bobbing at the surface it swims on (" + leapt + ")", leapt < 0.01);
        step(s, 0.1, 0.4, false, 0, false, false);
        step(s, 0.1, 0.35, false, 0, false, false);
        check("a real leap out of the water still is one", s.motion(1).airborne() > 0.3);

        grace();
        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("All movement tests passed");
    }

    private static void grace() {
        var g = new JumpGrace();
        g.tick(false, true, true, false, -0.08);
        g.tick(false, false, true, false, -0.08);
        g.tick(false, false, true, false, -0.15);
        check("just off an edge, Jump still jumps", g.tick(true, false, true, false, -0.23) == Does.JUMP_NOW);
        g.tick(false, false, true, false, 0.3);
        check("once", g.tick(true, false, true, false, 0.2) == Does.NOTHING);

        g = new JumpGrace();
        g.tick(true, true, true, false, -0.08);
        g.tick(false, false, true, false, 0.33);
        g.tick(false, false, true, false, -0.01);
        check("a jump is never two", g.tick(true, false, true, false, -0.08) == Does.NOTHING);
        g.tick(false, false, true, false, -0.3);
        check("pressed just before landing, it jumps on landing", g.tick(false, true, true, false, -0.08) == Does.PRESS);
        check("and only then", g.tick(false, true, true, false, -0.08) == Does.NOTHING);

        g = new JumpGrace();
        g.tick(false, true, true, false, -0.08);
        for (int i = 0; i < 6; i++) g.tick(false, false, true, false, -0.3);
        check("too late is too late", g.tick(true, false, true, false, -0.5) == Does.NOTHING);
        for (int i = 0; i < 6; i++) g.tick(false, false, true, false, -0.5);
        check("too early is too early", g.tick(false, true, true, false, -0.08) == Does.NOTHING);

        g = new JumpGrace();
        g.tick(false, true, true, true, -0.08);
        g.tick(false, false, true, true, -0.08);
        g.tick(false, false, true, true, -0.15);
        check("the third tick in the air is the wings'", g.tick(true, false, true, true, -0.2) == Does.NOTHING);
        check("and a wingbeat isn't kept for the landing", g.tick(false, true, true, true, -0.08) == Does.NOTHING);
        g.tick(false, true, false, false, 0);
        check("not off a ladder or out of the water", g.tick(true, false, true, false, -0.08) == Does.NOTHING);
    }
}

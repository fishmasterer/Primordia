package dev.primordia.core;

import dev.primordia.core.companion.WingRules;
import dev.primordia.core.companion.WingRules.Flight;
import dev.primordia.core.companion.WingRules.Wings;

import java.util.Random;

/** The glide's rules ({@link WingRules}): it swoops, it turns, and it always comes down. */
public final class WingTests {
    private static int failures;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  ok  " : " FAIL ") + what);
        if (!ok) failures++;
    }

    /** What {@code ticks} of looking this far up (degrees) come to: the flight, how far it went, how high, and how far up from its lowest. */
    private record Run(Flight end, double far, double high, double top, double climb) {}

    private static Run fly(Flight f, Wings w, double pitch, int ticks, boolean brake) {
        double far = 0, high = 0, top = 0, low = 0, climb = 0;
        for (int i = 0; i < ticks; i++) {
            f = WingRules.step(f, f.yaw(), pitch, brake, w);
            far += f.fore();
            high += f.up();
            top = Math.max(top, high);
            low = Math.min(low, high);
            climb = Math.max(climb, high - low);
        }
        return new Run(f, far, high, top, climb);
    }

    /** What the wings and legs of a gliding body do: nothing jumps, even when a wingbeat begins in the middle of another. */
    private static void body() {
        var g = FlightPreview.flier();
        var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
        var a = new dev.primordia.core.anim.RigAnimator();
        double arm = 0, most = 0, top = 0, low = 0, bank = 0, rolled = 0;
        for (int t = 0; t < 120; t++) {
            if (t == 40 || t == 47 || t == 54) a.flap();
            a.tick(rig.plan(), g.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0.5, -0.1, false, t >= 80 && t < 100 ? 5 : 0, 1, false, false, true));
            var s = a.motion(1).soar();
            most = Math.max(most, Math.abs(s.arm() - arm));
            rolled = Math.max(rolled, Math.abs(s.bank() - bank));
            arm = s.arm();
            bank = s.bank();
            top = Math.max(top, arm);
            low = Math.min(low, arm);
            if (t == 38 || t == 78) {
                var pose = rig.pose(a.motion(1), dev.primordia.core.anim.CreatureRig.FLAT);
                for (var leg : pose.legs())
                    check("legs stream out behind in a glide", leg.foot().z() < leg.hip().z() - 0.5 * leg.leg().reach() && leg.foot().y() > leg.hip().y() - 0.35 * leg.leg().reach());
                check("spread wings are level again", Math.abs(arm) < 3);
            }
            if (t == 99) check("a turn leans the body (" + bank + ")", bank > 0.5 && bank < 1);
        }
        check("a wingbeat goes high and low (" + top + ", " + low + ")", top > 45 && low < -35);
        check("wings never jump (" + most + " degrees in a tick)", most < 50);
        check("the body rolls smoothly (" + rolled + ")", rolled < 0.12);
        check("it comes level after the turn (" + bank + ")", Math.abs(bank) < 0.1);
        a.landing(true);
        for (int t = 0; t < 12; t++) a.tick(rig.plan(), g.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, 0.4, -0.1, false, 0, 1, false, false, true));
        for (var leg : rig.pose(a.motion(1), dev.primordia.core.anim.CreatureRig.FLAT).legs())
            check("near the ground the feet come out", leg.foot().y() < leg.hip().y() - 0.6 * leg.leg().reach());
    }

    public static void main(String[] args) {
        Flight still = new Flight(0, 0.1, 0, 0);
        double lastRatio = 0;
        for (int l = 1; l <= 4; l++) {
            Wings w = new Wings(l, 0);
            Run settled = fly(still, w, 0, 200, false), glide = fly(settled.end, w, 0, 200, false);
            double ratio = -glide.far / glide.high;
            Run dive = fly(settled.end, w, -50, 30, false), swoop = fly(dive.end, w, 45, 60, false);
            Run flap = fly(still.flap(w), w, 0, 12, false);
            System.out.printf("  level %d: %.1f blocks/s, %.1f along for 1 down; dives %.0f down to %.1f blocks/s and climbs %.1f back; a flap lifts %.1f%n",
                    l, glide.end.speed() * 20, ratio, -dive.high, dive.end.speed() * 20, swoop.climb, flap.top);
            check("level " + l + " glides near its ratio", Math.abs(ratio - w.ratio()) < 0.4);
            check("better wings go further", ratio > lastRatio);
            check("a dive is much faster than a glide", dive.end.speed() > 1.5 * glide.end.speed());
            check("pulling up out of it climbs, but not all the way back", swoop.climb > 0.2 * -dive.high && swoop.climb < -dive.high);
            check("a flap lifts about two blocks", flap.top > 1.5 && flap.top < 3.2);
            lastRatio = ratio;
        }

        // No free flying: whatever the player does, without a flap or a push nothing gains height for good.
        Random r = new Random(5);
        double worst = Double.NEGATIVE_INFINITY, slowest = 0;
        for (int run = 0; run < 400; run++) {
            Wings w = new Wings(1 + r.nextInt(4), r.nextInt(3) * 0.15);
            Flight f = new Flight(0, r.nextDouble() * 0.6, -r.nextDouble(), 0);
            double high = 0, pitch = 0, yaw = 0, start = f.speed() * f.speed() / (2 * 0.05);
            for (int i = 0; i < 600; i++) {
                if (i % 15 == 0) { pitch = r.nextDouble() * 180 - 90; yaw = r.nextDouble() * 360; }
                f = WingRules.step(f, yaw, pitch, r.nextInt(20) == 0, w);
                high += f.up();
                worst = Math.max(worst, high - start);
            }
            slowest = Math.min(slowest, high) == high ? high : slowest;
            if (high > -20) { check("30 seconds of anything ends well below the start, not at " + high, false); break; }
        }
        check("nothing ever climbs above what its first speed was worth (" + worst + ")", worst < 0.3);
        Run mush = fly(new Flight(0, 0.55, 0, 0), new Wings(4, 0.3), 90, 600, false);
        check("looking straight up only stalls (" + mush.high + ")", mush.high < -20 && mush.top < 1.5);

        Wings w = new Wings(1, 0);
        Flight f = new Flight(0, 0.5, -0.1, 0);
        int ticks = 0;
        while (Math.abs(f.yaw() - 90) > 5 && ticks < 100) { f = WingRules.step(f, 90, 0, false, w); ticks++; }
        check("a quarter turn takes about a second (" + ticks + " ticks)", ticks >= 12 && ticks <= 26);
        check("it takes the short way round", WingRules.step(new Flight(170, 0.5, 0, 0), -170, 0, false, w).yaw() > 170);
        Run braked = fly(new Flight(0, 1.2, -0.4, 0), w, 0, 40, true);
        check("braking comes down slowly", braked.end.fore() < 0.4 && braked.end.up() >= -0.25);
        Flight fallen = fly(Flight.open(0, 0, -1.2, 0), w, 0, 30, false).end;
        check("a long fall turns into speed (" + fallen.fore() + ")", fallen.fore() > 0.75);
        check("a wall takes the speed", new Flight(0, 1, 0, 0).stopped(0.05, false).fore() == 0.05);
        check("a blow turns it aside", Math.abs(new Flight(0, 0.5, 0, 0).pushed(0.5, 0, 0).yaw() + 45) < 1e-6);
        double[] right = WingRules.beside(0, 0), left = WingRules.beside(0, 1);
        check("two companions fly either side and behind", right[0] * left[0] < 0 && right[2] < 0 && left[2] < 0);

        body();

        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("Wing tests passed.");
    }
}

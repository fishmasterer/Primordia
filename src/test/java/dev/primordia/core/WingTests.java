package dev.primordia.core;

import dev.primordia.core.companion.SkidRules;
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

    /** Skidding on water until the speed is spent. */
    private static double skid(Flight f, double look, boolean brake, double hold) {
        f = SkidRules.touch(f);
        double far = 0, speed = f.fore();
        int t = 0;
        for (; t < 400 && !SkidRules.over(f); t++) {
            f = SkidRules.step(f, look, brake, hold);
            if (f.fore() > speed || f.up() != 0) return Double.NaN; // it only ever slows, on the water
            speed = f.fore();
            far += speed;
        }
        return t == 400 ? Double.NaN : far;
    }

    private static void skids() {
        Wings w = new Wings(1, 0);
        Flight level = fly(new Flight(0, w.cruise(), 0, 0), w, 0, 60, false).end();
        check("a level glide comes down in a skid", SkidRules.begins(level));
        check("a steep dive goes straight in", !SkidRules.begins(new Flight(0, 0.6, -0.8, 0)));
        check("so does a slow fall", !SkidRules.begins(new Flight(0, 0.2, -0.05, 0)));
        check("and nobody skids on the way up", !SkidRules.begins(new Flight(0, 0.6, 0.1, 0)));
        double plain = skid(level, 0, false, 1), fast = skid(new Flight(0, 1.2, -0.2, 0), 0, false, 1);
        check("a level glide skids some blocks (" + plain + ")", plain > 5 && plain < 12);
        check("a swoop skids much further (" + fast + ")", fast > 1.8 * plain && fast < 30);
        check("braking stops it sooner", skid(level, 0, true, 1) < 0.5 * plain);
        check("turning costs some of it", skid(level, 90, false, 1) < plain);
        check("a long slim body goes further than a round one", skid(level, 0, false, SkidRules.hold(6, 1.8)) > skid(level, 0, false, SkidRules.hold(1.5, 1.8)));
        Flight turned = SkidRules.touch(level);
        for (int i = 0; i < 20; i++) turned = SkidRules.step(turned, 60, false, 1);
        check("it steers a little (" + turned.yaw() + ")", turned.yaw() > 20 && turned.yaw() < 60);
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

    /** However a body stands, in a glide it and its wings are level with the ground, and it stands up again to land without a jump. */
    private static void level() {
        double[][] bends = {{0, 40, 120, 120, 20}, {120, 120, 120, 120, 120}, {0, 0, 85, 90, 95}, {60, 100, 100, -100, -20}, {8, 4, 0, 3, 6}};
        for (double[] bend : bends) for (String wing : java.util.List.of("wing_membrane", "wing_feather", "wing_stub", "wing_dragon", "wing_great", "wing_insect")) for (double at : new double[]{0.4, 0.75}) {
            String what = java.util.Arrays.toString(bend) + " with " + wing + " at " + at + ": ";
            java.util.List<dev.primordia.core.genome.SpineSegment> spine = new java.util.ArrayList<>();
            for (int i = 0; i < 5; i++) spine.add(new dev.primordia.core.genome.SpineSegment(i / 4.0, 0.25, bend[i]));
            var f = FlightPreview.flier();
            var g = new dev.primordia.core.genome.Genome(f.format(), f.id(), f.name(), f.author(), spine, 1.5,
                    java.util.List.of(LookPreview.p("leg_stout", 0.3, 90, true), LookPreview.p(wing, at, 70, true)), f.paint(), 1, 0);
            var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
            var look = dev.primordia.core.look.CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
            var a = new dev.primordia.core.anim.RigAnimator();
            java.util.List<dev.primordia.core.anim.Vec3> was = null;
            double jump = 0;
            for (int t = 0; t < 110; t++) {
                boolean ground = t < 5 || t >= 90;
                a.landing(t >= 70);
                a.tick(rig.plan(), g.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(0, ground ? 0 : 0.5, ground ? 0 : -0.08, ground, 0, 1, false, false, !ground));
                var m = a.motion(1);
                var pose = rig.pose(m, dev.primordia.core.anim.CreatureRig.FLAT);
                if (was != null) for (int i = 0; i < was.size(); i++) jump = Math.max(jump, pose.spine().get(i).sub(was.get(i)).length());
                was = pose.spine();
                if (t != 60) continue;
                double steep = 0;
                for (int i = 1; i < was.size(); i++) {
                    var d = was.get(i).sub(was.get(i - 1));
                    steep = Math.max(steep, Math.toDegrees(Math.atan2(Math.abs(d.y()), d.z())));
                }
                check(what + "the body is level (" + steep + " degrees)", steep < 10);
                var boxes = dev.primordia.core.anim.BodyMesher.build(g, LookPreview.PARTS, rig, pose, m, 0, look, dev.primordia.core.look.FaceInput.NONE);
                double low = 9, high = -9, out = 0;
                for (var b : boxes) if (Math.abs(b.center().x()) > 0.5) { // only wings reach so far out
                    low = Math.min(low, b.center().y());
                    high = Math.max(high, b.center().y());
                    out = Math.max(out, Math.abs(b.center().x()));
                }
                check(what + "the wings are level (" + (high - low) + " high, " + out + " out)", high - low < 0.3 * out);
            }
            check(what + "nothing jumps (" + jump + ")", jump < 0.45);
            double up = 0;
            for (int i = 0; i <= 8; i++) up = Math.max(up, was.get(i).sub(rig.spinePoint(i / 8.0)).length());
            check(what + "it stands as before once it is down (" + up + ")", up < 0.15);
        }
    }

    /** Every kind of wing goes on a starter without making it too big, whatever its drawing's span. */
    private static void fits() {
        var base = LookPreview.starter(dev.primordia.core.genome.Paint.DEFAULT);
        var all = new dev.primordia.core.part.GenomeValidator.PlayerContext(RealParts.ALL.keySet(), 100_000);
        for (var d : RealParts.ALL.values()) if (d.slot().is(dev.primordia.core.part.PartSlot.WING)) {
            var wrong = dev.primordia.core.part.GenomeValidator.validate(base, dev.primordia.core.genome.GenomeEdits.addPart(base, d), RealParts.PARTS, all);
            check(d.id() + " fits on a starter " + wrong, wrong.stream().noneMatch(v -> v.code().equals("too_big")));
        }
    }

    /** The joints of each kind of wing: a beat runs out from the shoulder, the wing folds up small, and both sides do the same. */
    private static void joints() {
        var move = new dev.primordia.core.anim.RigAnimator.Move(0, 0.5, -0.1, false, 0, 1, false, false, true);
        var rest = new dev.primordia.core.anim.RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false);
        for (String id : java.util.List.of("wing_membrane", "wing_feather", "wing_stub", "wing_dragon", "wing_great", "wing_insect")) {
            var f = FlightPreview.flier();
            java.util.List<dev.primordia.core.genome.PartPlacement> parts = new java.util.ArrayList<>();
            for (var p : f.parts()) parts.add(p.partId().contains("wing_") ? LookPreview.p(id, p.seg(), p.angleDeg(), true) : p);
            var g = f.withParts(parts);
            var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
            var look = dev.primordia.core.look.CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
            var a = new dev.primordia.core.anim.RigAnimator();
            double[] wide = new double[2];
            for (int air = 1; air >= 0; air--) {
                for (int t = 0; t < 60; t++) a.tick(rig.plan(), g.spineLength(), air == 1 ? move : rest);
                var m = new dev.primordia.core.anim.CreatureRig.Motion(0, 0, 0, 0, 1, air, 0, 0, 0, air);
                var built = dev.primordia.core.anim.BodyMesher.built(g, LookPreview.PARTS, rig, rig.pose(m, dev.primordia.core.anim.CreatureRig.FLAT), m, 0, look,
                        dev.primordia.core.look.FaceInput.NONE);
                // The wings alone: folded, they are no wider than the stance of the legs.
                var boxes = java.util.stream.IntStream.range(0, built.owners().size()).filter(i -> built.owners().get(i) >= 0 && parts.get(built.owners().get(i)).partId().contains("wing_")).mapToObj(i -> built.boxes().get(i)).toList();
                var right = dev.primordia.core.anim.Soar.tip(boxes, 1);
                var left = dev.primordia.core.anim.Soar.tip(boxes, -1);
                wide[air] = right.x();
                if (air == 1) check(id + ": both sides reach as far", Math.abs(right.x() + left.x()) < 0.1 * right.x());
            }
            check(id + ": folds up small (" + wide[1] + " to " + wide[0] + ")", wide[0] < 0.7 * wide[1]);
        }
        var g = FlightPreview.flier();
        var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
        var a = new dev.primordia.core.anim.RigAnimator();
        for (int t = 0; t < 40; t++) a.tick(rig.plan(), g.spineLength(), move);
        a.flap();
        // The middle of the time each joint hangs down behind the wing coming up: the elbow first, the tip last.
        double[] when = new double[3], hung = new double[3], least = new double[3];
        for (int t = 0; t < 60; t++) {
            if (t % 10 == 0) a.tick(rig.plan(), g.spineLength(), move);
            var s = a.motion((t % 10) / 10f).soar();
            double[] now = {s.fore(), s.hand(), s.tip()};
            for (int i = 0; i < 3; i++) {
                least[i] = Math.min(least[i], now[i]);
                when[i] += t / 10.0 * Math.max(0, -now[i]);
                hung[i] += Math.max(0, -now[i]);
            }
        }
        for (int i = 0; i < 3; i++) when[i] /= hung[i];
        check("a beat runs out along the wing (" + java.util.Arrays.toString(when) + ")", when[0] < when[1] && when[1] < when[2]);
        check("every joint bends in a beat (" + java.util.Arrays.toString(least) + ")", least[0] < -5 && least[1] < -5 && least[2] < -5);
    }

    public static void main(String[] args) {
        fits();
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

        // Creative: the game counts 7 ticks from a press, and a second press in them switches flying.
        for (int apart = 1; apart <= 10; apart++) {
            int count = 0;
            boolean flew = false;
            for (int t = 0; t < 60; t++) {
                if (count > 0) count--;
                if (t % (apart + 1) != 0) continue;
                flew |= WingRules.switchesFlying(true, true, count);
                count = 7;
            }
            check("wingbeats " + apart + " ticks apart never switch creative flying on", !flew);
        }
        check("two presses off the wings do", WingRules.switchesFlying(true, false, 5) && !WingRules.switchesFlying(true, false, 0));
        check("in survival none do", !WingRules.switchesFlying(false, false, 5));

        // Under a flat ceiling, whatever the wings, the speed and the look: down and away from it, with a wall in front or without.
        int longest = 0;
        for (int level = 1; level <= 4; level++) for (int pitch = -80; pitch <= 80; pitch += 10) for (double fore = 0; fore <= WingRules.FASTEST; fore += 0.2)
            for (boolean wall : new boolean[]{false, true}) {
                WingRules.Wings on = new WingRules.Wings(level, 0);
                WingRules.Flight fl = new WingRules.Flight(0, fore, 0, 0).flap(on);
                double y = 0;
                int t = 0;
                for (; t < 200 && y > -1; t++) {
                    fl = WingRules.step(fl, 0, pitch, false, on);
                    y += fl.up();
                    if (y >= 0 || wall) fl = fl.stopped(wall ? 0 : fl.fore(), y >= 0);
                    y = Math.min(0, y);
                }
                longest = Math.max(longest, t);
            }
        check("a ceiling holds no glider: a block below it after " + longest + " ticks at most", longest <= 60);

        skids();
        body();
        level();
        joints();

        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("Wing tests passed.");
    }
}

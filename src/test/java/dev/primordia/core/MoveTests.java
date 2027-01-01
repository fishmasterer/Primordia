package dev.primordia.core;

import dev.primordia.core.anim.Carriage;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.companion.JumpGrace;
import dev.primordia.core.companion.JumpGrace.Does;
import dev.primordia.core.companion.Momentum;
import dev.primordia.core.companion.MoveTuning;
import dev.primordia.core.companion.Pace;
import dev.primordia.core.companion.Pounce;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.companion.Scramble;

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

        flow();
        for (int who : new int[]{0, 5, 7, 11, 21, 31, 41, 51, 61, 77, 93}) runs(who);
        grace();
        momentum();
        ledges();
        pounces();
        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("All movement tests passed");
    }

    private static void go(RigAnimator a, CreatureRig rig, double len, double ahead, double dy, boolean ground, double turn) {
        a.tick(rig.plan(), len, new RigAnimator.Move(0, ahead, dy, ground, turn, 1, false, false, false, ahead, false));
    }

    /** What goes on in a body after the thing that set it going. */
    private static void flow() {
        double len = G.spineLength();
        var a = new RigAnimator();
        for (int t = 0; t < 60; t++) go(a, RIG, len, 0.07, 0, true, 0);
        check("at a stroll it walks (" + a.motion(1).flow().run() + ")", a.motion(1).flow().run() < 0.1);
        for (int t = 0; t < 60; t++) go(a, RIG, len, 0.29, 0, true, 0);
        check("at a sprint it runs", a.motion(1).flow().run() > 0.95);
        double late = 0;
        for (int t = 0; t < 2; t++) go(a, RIG, len, 0.29, 0, true, 8);
        var f = a.motion(1).flow();
        check("into a turn the neck goes first and the tail last (" + f + ")", Math.abs(f.look()) > Math.abs(f.mid()) && Math.abs(f.mid()) > Math.abs(f.tip()));
        for (int t = 0; t < 30; t++) go(a, RIG, len, 0.29, 0, true, 8);
        double held = a.motion(1).flow().tip();
        for (int t = 0; t < 30; t++) {
            go(a, RIG, len, 0.29, 0, true, 0);
            late = Math.min(late, a.motion(1).flow().tip() * Math.signum(held));
        }
        check("out of it the tail swings past the middle (" + late + ")", late < -0.03);
        for (int t = 0; t < 12; t++) go(a, RIG, len, 0.29, 0.4 - 0.08 * t, false, 0);
        double down = 0, back = 0;
        for (int t = 0; t < 40; t++) {
            go(a, RIG, len, 0.29, 0, true, 0);
            down = Math.max(down, a.motion(1).flow().sink());
            back = Math.min(back, a.motion(1).flow().sink());
        }
        check("landing presses it down (" + down + ") and it springs back up past where it stood (" + back + ")", down > 0.08 && back < -0.01);
        check("and it comes to rest", Math.abs(a.motion(1).flow().sink()) < 0.005);
    }

    /** Any body: its planted feet stay where they are, and no part of it jumps. */
    private static void runs(int who) {
        var g = RealParts.species(who, who / 10 % 10, 0);
        var rig = new CreatureRig(g, RealParts.PARTS);
        double len = g.spineLength(), size = len + rig.bodyHeight(), slid = 0, most = 0, deep = 0, low = 9, high = 0;
        var a = new RigAnimator();
        CreatureRig.Pose was = null, before = null;
        for (int t = 0; t < 120; t++) {
            double v = t < 40 ? 0.1 : 0.29;
            go(a, rig, len, v, 0, true, 0);
            for (int i = 1; i <= 4; i++) {
                var pose = rig.pose(a.motion(i / 4f), CreatureRig.FLAT);
                if (before != null) {
                    for (int k = 0; k < pose.spine().size(); k++)
                        most = Math.max(most, pose.spine().get(k).add(before.spine().get(k)).sub(was.spine().get(k).scale(2)).length() / size);
                    for (int k = 0; k < pose.legs().size(); k++) {
                        var now = pose.legs().get(k);
                        if (now.planted() && now.foot().y() < 0.02 && was.legs().get(k).planted() && (t > 90 || t > 25 && t < 40)) slid = Math.max(slid, Math.abs(now.foot().z() - was.legs().get(k).foot().z() + v / 4) / (v / 4));
                        deep = Math.max(deep, -now.foot().y() * Math.cos(rig.lean(a.motion(i / 4f))) + now.foot().x() * Math.sin(rig.lean(a.motion(i / 4f))));
                    }
                }
                if (t > 20 && t < 40) {
                    low = Math.min(low, pose.spine().get(8).y());
                    high = Math.max(high, pose.spine().get(8).y());
                }
                before = was;
                was = pose;
            }
        }
        String of = who + " (" + rig.plan().gait() + ")";
        check(of + ": no part of the back twitches (" + most + " of its size from one quarter tick to the next)", most < 0.025);
        check(of + ": its head doesn't bob like a toy's as it walks (" + (high - low) + ")", high - low < 0.2 * rig.bodyHeight());
        check(of + ": planted feet stay put (" + slid + " of its speed)", slid < (who == 51 ? 0.65 : 0.5)); // 51 is long and heavy on stubs of legs
        check(of + ": and out of the ground (" + deep + ")", deep < 0.03);
    }

    /** A made-up player: Minecraft's own step on plain ground round {@link Momentum}. */
    private static final class Runner {
        final Momentum m = new Momentum();
        final Momentum.Body body;
        double vx, vz, ux, uz, x, z;

        Runner(Momentum.Body body) { this.body = body; }

        /** @param speed the speed its legs would hold, blocks a tick, towards {@code way} degrees */
        double go(double speed, double way, boolean sprints, boolean blow) {
            double a = speed * (1 - Momentum.PLAIN), ax = a * Math.sin(Math.toRadians(way)), az = a * Math.cos(Math.toRadians(way));
            double[] v = m.tick(body, vx, vz, new Momentum.Tick(ax, az, true, Momentum.PLAIN, sprints, false, blow));
            ux = v[0] + ax;
            uz = v[1] + az;
            x += ux;
            z += uz;
            vx = ux * Momentum.PLAIN;
            vz = uz * Momentum.PLAIN;
            return Math.hypot(ux, uz);
        }

        /** Ticks until it has nine tenths of a speed from standing. */
        int starts(double speed) {
            int t = 1;
            while (go(speed, 0, false, false) < 0.9 * speed) t++;
            return t;
        }

        /** Blocks it runs on once told to stop. */
        double stops() {
            double from = z;
            for (int i = 0; i < 60; i++) go(0, 0, false, false);
            return z - from;
        }
    }

    private static Momentum.Body body(int who) {
        var g = RealParts.species(who, who / 10 % 10, 0);
        return Momentum.Body.of(new CreatureRig(g, RealParts.PARTS).plan(), g.spineLength(), g.maxRadius());
    }

    private static void momentum() {
        double walk = 0.216, sprint = 0.28;
        var four = new Momentum.Body(0.7, true);
        var plain = new Runner(Momentum.Body.PLAYER);
        check("a light body moves just as Minecraft's player", plain.starts(walk) == 4 && Math.abs(plain.stops() - walk * 1.2) < 0.05);
        var giant = new Runner(new Momentum.Body(MoveTuning.USUAL.heaviest(), false));
        int slow = giant.starts(walk);
        double on = giant.stops();
        check("a giant takes half a second to its speed (" + slow + " ticks) and a stride or two to stop (" + on + " blocks)", slow >= 9 && slow <= 14 && on > 0.7 && on < 1.4);
        for (int i = 0; i < 100; i++) giant.go(walk, 0, false, false);
        check("and walks no slower and no faster than any other", Math.abs(giant.go(walk, 0, false, false) - walk) < 1e-3);

        var r = new Runner(four);
        for (int i = 0; i < 15; i++) r.go(sprint, 0, true, false);
        check("a short sprint is only a sprint", r.m.gallop() == 0 && r.go(sprint, 0, true, false) < sprint * 1.001);
        for (int i = 0; i < 40; i++) r.go(sprint, 0, true, false);
        double gallop = r.go(sprint, 0, true, false);
        check("a long straight one is a gallop (" + gallop / sprint + ")", r.m.gallop() > 0.99 && gallop > 1.1 * sprint && gallop < 1.13 * sprint);
        double most = 0, least = 1;
        for (int i = 0; i < 30; i++) {
            double ox = r.ux, oz = r.uz;
            r.go(sprint, 90, true, false);
            most = Math.max(most, Math.hypot(r.ux - ox, r.uz - oz));
            least = Math.min(least, r.m.gallop());
        }
        check("a sharp turn costs the gallop and swings wide without a jerk (" + most / sprint + ", " + least + " of it left)", least < 0.7 && most < 0.5 * sprint);
        for (int i = 0; i < 60; i++) r.go(sprint, 90, true, false);
        r.go(sprint, 90, true, true);
        check("a blow ends it at once", r.m.gallop() == 0);
        check("and in a fight it turns as sharply as ever", r.go(sprint, -90, true, false) < 0.12 && r.go(sprint, -90, true, false) > 0.1);
        r = new Runner(four);
        for (int i = 0; i < 400; i++) r.go(sprint, 0, true, false);
        check("nobody gallops for ever", r.m.gallop() < 0.01);

        double low = 1, high = 0;
        for (int who = 0; who < 100; who++) {
            double keep = body(who).keep();
            low = Math.min(low, keep);
            high = Math.max(high, keep);
        }
        check("bodies differ (" + low + " to " + high + ")", low < 0.6 && high > 0.7 && high <= MoveTuning.USUAL.heaviest());
    }

    private static void ledges() {
        check("a body of a player's height gets over two blocks, a small one over less, and nothing over three",
                Scramble.reach(1.8, true) == 2 && Scramble.reach(0.6, true) < 1.3 && Scramble.reach(0.6, true) > 1 && Scramble.reach(4, true) == 2);
        check("from the top of a jump too", 1.25 + Scramble.reach(1.8, false) >= 2);
        for (int who : new int[]{5, 41, 61, 51}) {
            var plan = new CreatureRig(RealParts.species(who, who / 10 % 10, 0), RealParts.PARTS).plan();
            var s = new Scramble();
            s.takes(2, 0.28, 0.6, 0.8, Scramble.climbs(plan, 1.8), 0);
            double y = 0, jump = 0;
            int t = 0;
            double[] v = null;
            while (s.on() && t++ < 40) {
                double from = y;
                v = s.tick(y, true);
                if (v != null) y += v[1];
                jump = Math.max(jump, y - from);
            }
            check(who + " (" + plan.gait() + "): over two blocks in half a second (" + t + " ticks), and on as fast as it came",
                    t <= 11 && y > 2 && y < 2.1 && jump < 0.4 && Math.abs(Math.hypot(v[0], v[2]) - 0.28) < 1e-9 && v[2] > v[0]);
        }
        var s = new Scramble();
        s.takes(2, 0.28, 0, 1, 0.28, 0);
        s.tick(0, true);
        check("it lets go when told to, and doesn't take hold again at once", s.tick(0.3, false) == null && !s.on() && !s.ready());
        s = new Scramble();
        s.takes(2, 0.28, 0, 1, 0.28, 0);
        for (int i = 0; i < 40; i++) s.tick(0.5, true);
        check("under something it can't pass it gives up", !s.on());
        double off = Scramble.before(1.8, 0.28), z = 0, y = 0;
        s = new Scramble();
        s.takes(2, 0.28, 0, 1, 0.28, off);
        while (y < 1.9) {
            double[] v = s.tick(y, true);
            z += v[2];
            y += v[1];
            check("it never goes as fast as a jump, by which others know a climb", v[2] <= Scramble.AHEAD);
        }
        check("a sprinting body begins a head's length off the wall (" + off + ") and is at it as it gets to the top (" + z + ")", off > 0.9 && z > 0.8 * off && z < off + 0.2);
    }

    private static double stands;

    /** With where it stands after a tick at a speed: nothing is told how fast it went. */
    private static Pounce.Tick keys(boolean ground, boolean sneak, boolean jump, double speed, double look, boolean builds) {
        stands += speed;
        return new Pounce.Tick(true, ground, sneak, jump, true, speed > 0.25, 0, stands, look, 0, builds);
    }

    /**
     * A player's tick in the game's own order: the old position is set to where it stands ({@code ClientLevel.tickNonPassenger}), the keys are read
     * and our moves told ({@code LocalPlayer.aiStep}), and only then does it move ({@code LivingEntity.travel}). It runs on for 20 ticks and then sneaks.
     *
     * @return how far it got after that, and the furthest in one tick
     */
    private static double[] played(boolean slides, int jumps) {
        var p = new Pounce();
        var body = new Pounce.Body(MoveTuning.USUAL.slideKeep(), 1);
        double z = 0, zo, v = 0, y = 0, vy = 0, from = 0, most = 0;
        for (int t = 0; t < 60; t++) {
            zo = z;
            boolean sneak = t >= 20, ground = y <= 0, jump = t == jumps;
            if (t == 20) from = z;
            var d = slides ? p.tick(body, new Pounce.Tick(true, ground, sneak, jump, true, true, 0, z, 0, 0, false)) : null;
            if (d != null) {
                v = d.z();
                if (d.leaps()) vy = d.up();
            }
            v += (ground ? 0.13 : 0.026) * (sneak ? 0.3 : 1) * 0.98;
            z += v;
            y = Math.max(0, y + vy);
            v *= ground ? 0.546 : 0.91;
            vy = y <= 0 ? 0 : (vy - 0.08) * 0.98;
            if (t >= 20) most = Math.max(most, z - zo);
        }
        return new double[]{z - from, most};
    }

    /** How far a slide goes that begins at a speed, and how fast a pounce out of it a few ticks later. */
    private static double[] slid(Pounce.Body body, double v) {
        double far = 0, leap = 0;
        for (int k = 0; k < 2; k++) {
            var p = new Pounce();
            double at = v;
            p.tick(body, keys(true, false, false, at, 0, false));
            for (int t = 0; t < 400; t++) {
                var d = p.tick(body, keys(true, true, k == 1 && t == 3, at, 0, false));
                if (d == null) break;
                at = Math.hypot(d.x(), d.z());
                if (k == 0) far += at;
                if (d.leaps()) {
                    leap = at;
                    break;
                }
            }
        }
        return new double[]{far, leap};
    }

    /** What the techniques of Running change of a slide and of a pounce out of one. */
    private static void learnt(Pounce.Body legs) {
        for (var body : new Pounce.Body[]{legs, new Pounce.Body(MoveTuning.USUAL.slideBelly(), 1)}) {
            double[] plain = slid(body, 0.28), lasts = slid(body.knows(TechniqueRules.SLIDE_FURTHER, 1), 0.28), springs = slid(body.knows(1, TechniqueRules.SPRING), 0.28);
            check("a long slide goes half as far again (" + plain[0] + " to " + lasts[0] + ")", Math.abs(lasts[0] / plain[0] - TechniqueRules.SLIDE_FURTHER) < 0.08);
            check("and a slide spring is as long a slide with a longer pounce (" + plain[1] + " to " + springs[1] + ")", Math.abs(springs[0] - plain[0]) < 1e-9 && Math.abs(springs[1] / plain[1] - TechniqueRules.SPRING) < 1e-9);
        }
        for (int k = 0; k < 2; k++) {
            var p = new Pounce();
            var body = k == 0 ? legs : legs.knows(1, TechniqueRules.SPRING);
            Pounce.Does d = null;
            for (int t = 0; t < 10; t++) d = p.tick(body, keys(true, true, t == 9, 0, 0, false));
            check("out of a crouch it pounces as it did", d != null && d.leaps() && Math.abs(d.z() - MoveTuning.USUAL.pounce()) < 1e-9);
        }
    }

    private static void pounces() {
        var legs = new Pounce.Body(MoveTuning.USUAL.slideKeep(), 1);
        double[] far = new double[2];
        for (int k = 0; k < 2; k++) {
            var body = new Pounce.Body(k == 0 ? MoveTuning.USUAL.slideKeep() : MoveTuning.USUAL.slideBelly(), 1);
            var p = new Pounce();
            double v = 0.28;
            p.tick(body, keys(true, false, false, v, 0, false));
            for (int t = 0; t < 80; t++) {
                var d = p.tick(body, keys(true, true, false, v, 0, false));
                if (d == null) break;
                v = Math.hypot(d.x(), d.z());
                far[k] += v;
            }
            check("a slide comes to an end", !p.slides());
        }
        check("it slides a few blocks (" + far[0] + "), and without legs much further (" + far[1] + ")", far[0] > 2.5 && far[0] < 5 && far[1] > 1.5 * far[0]);

        learnt(legs);

        var p = new Pounce();
        p.tick(legs, keys(true, false, false, 0.2, 0, false));
        check("sneaking at a walk is only sneaking", p.tick(legs, keys(true, true, false, 0.2, 0, false)) == null);
        p = new Pounce();
        p.tick(legs, keys(true, false, false, 0.28, 0, false));
        var d = p.tick(legs, keys(true, true, false, 0.28, 0, false));
        for (int t = 0; t < 4; t++) d = p.tick(legs, keys(true, true, false, 0.28, Math.PI / 2, false));
        double way = Math.toDegrees(Math.atan2(d.x(), d.z()));
        check("it steers a little (" + way + ")", way > 10 && way < 25);
        double v = Math.hypot(d.x(), d.z());
        d = p.tick(legs, keys(true, true, true, v, Math.PI / 2, false));
        double leap = Math.hypot(d.x(), d.z());
        check("Jump out of a slide pounces with its speed and more (" + v + " to " + leap + ")", d.leaps() && leap > v + 0.2 && leap <= MoveTuning.USUAL.pounceMost() && !p.slides());
        d = p.tick(legs, keys(false, false, true, leap, 0, false));
        check("and the ground doesn't eat it", d != null && !d.leaps() && Math.abs(Math.hypot(d.x(), d.z()) - leap * 0.91) < 1e-9);
        check("then it flies as any jump does", p.tick(legs, keys(false, false, true, leap, 0, false)) == null);
        d = p.tick(legs, keys(true, true, false, 0.1, 0, false));
        for (int t = 0; t < 8; t++) p.tick(legs, keys(true, true, false, 0, 0, false));
        check("it can't pounce again at once", p.tick(legs, keys(true, true, true, 0, 0, false)) == null);
        for (int t = 0; t < 20; t++) p.tick(legs, keys(true, true, false, 0, 0, false));
        check("with a block in hand a crouch and a jump are what they were", p.tick(legs, keys(true, true, true, 0, 0, true)) == null);
        p.tick(legs, keys(true, true, false, 0, 0, false));
        d = p.tick(legs, keys(true, true, true, 0, 0, false));
        check("out of a crouch it pounces", d != null && d.leaps() && d.z() > 0.5);
        double[] sneaks = played(false, -1), slid = played(true, -1), leapt = played(true, 26);
        check("in the game's own order Sneak in a sprint slides (" + slid[0] + " blocks, " + sneaks[0] + " without)", slid[0] > sneaks[0] + 1.5 && slid[1] > 0.33);
        check("and Jump pounces out of it (" + leapt[0] + ")", leapt[0] > slid[0] + 3 && leapt[1] > 0.65);
        var pace = new Pace();
        for (int t = 0; t < 5; t++) pace.tick(0.3 * t, -0.4 * t);
        check("a pace is told from where it stood", Math.abs(pace.speed() - 0.5) < 1e-9 && Math.abs(pace.way() - Math.atan2(0.3, -0.4)) < 1e-9);
        pace.tick(500, 0);
        check("and being put elsewhere is none", pace.speed() == 0);
        for (int who : new int[]{5, 11, 41, 61, 51}) {
            var genome = RealParts.species(who, who / 10 % 10, 0);
            var rig = new CreatureRig(genome, RealParts.PARTS);
            var a = new RigAnimator();
            for (int t = 0; t < 30; t++) a.tick(rig.plan(), genome.spineLength(), new RigAnimator.Move(0, 0.28, 0, true, 0, 1, false, false, false, 0.28, false));
            double stood = rig.pose(a.motion(1), CreatureRig.FLAT).bodyHeight();
            a.slides(true);
            for (int t = 0; t < 8; t++) a.tick(rig.plan(), genome.spineLength(), new RigAnimator.Move(0, 0.3, 0, true, 0, 1, false, true, false, 0.3, false));
            var pose = rig.pose(a.motion(1), CreatureRig.FLAT);
            check(who + ": a slide is low (" + stood + " to " + pose.bodyHeight() + "), and nothing of its back is in the ground", pose.bodyHeight() < 0.85 * stood && pose.spine().stream().allMatch(s -> s.y() > 0));
            a.slides(false);
            for (int t = 0; t < 4; t++) a.tick(rig.plan(), genome.spineLength(), new RigAnimator.Move(0, 0.6 - 0.05 * t, 0.35 - 0.08 * t, false, 0, 1, false, false, false, 0.6, false));
            check(who + ": a pounce stretches it out", a.motion(1).flow().pounce() > 0.7);
        }
        var problems = new java.util.ArrayList<String>();
        var read = MoveTuning.read(java.util.Map.of("pounce", 0.6, "heaviest", 7.0, "nonsense", 1.0), problems);
        check("the tuning file is read by name, within bounds", read.pounce() == 0.6 && read.heaviest() == 0.9 && read.gallop() == MoveTuning.USUAL.gallop() && problems.size() == 1);
        try (var in = MoveTests.class.getResourceAsStream("/data/primordia/movement_tuning.json")) {
            var numbers = new java.util.HashMap<String, Double>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().entrySet().forEach(e -> numbers.put(e.getKey(), e.getValue().getAsDouble()));
            problems.clear();
            check("and ours has every number as it is", MoveTuning.read(numbers, problems).equals(MoveTuning.USUAL) && problems.isEmpty() && numbers.size() == MoveTuning.class.getRecordComponents().length);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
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

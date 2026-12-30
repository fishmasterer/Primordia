package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.RigAnimator.Move;
import dev.primordia.core.anim.Tread;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.util.List;

/** How feet tip and turn on their step, and how a body's weight leans as it starts, stops and turns. */
public final class TreadTests {
    private static int failures;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  ok  " : " FAIL ") + what);
        if (!ok) failures++;
    }

    private static final Paint PAINT = new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes");

    private static double lowest(CreatureLook look, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion) {
        double low = 9;
        for (OrientedBox b : look.mesh(LookPreview.PARTS, rig, pose, motion, 0, FaceInput.NONE).boxes())
            low = Math.min(low, b.center().y() - Math.abs(b.ax().y()) * b.hx() - Math.abs(b.ay().y()) * b.hy() - Math.abs(b.az().y()) * b.hz());
        return low;
    }

    /** No foot goes into the ground, however it is tipped, and each one does tip. */
    private static void ground() {
        for (String leg : List.of("leg_stout", "leg_fast", "leg_jumper", "leg_armored", "leg_strider", "leg_paddle", "leg_talon", "leg_insect")) {
            Genome g = LocomotionSheet.body(LocomotionSheet.legs(leg), PAINT);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
            double deeper = 0, down = 0, up = 0;
            for (double v : new double[]{0.1, 0.3, -0.1}) {
                RigAnimator a = new RigAnimator();
                for (int t = 0; t < 80; t++) {
                    a.tick(rig.plan(), g.spineLength(), new Move(0, v, 0, true, 0, 1, false, false, false, 0));
                    if (t < 20) continue;
                    CreatureRig.Pose pose = rig.pose(a.motion(1), CreatureRig.FLAT);
                    CreatureRig.Pose level = new CreatureRig.Pose(pose.spine(), pose.legs().stream().map(l ->
                            new CreatureRig.LegPose(l.leg(), l.shoulder(), l.hip(), l.knee(), l.foot(), l.planted(), l.trail(), Tread.FLAT)).toList(), pose.bodyHeight());
                    deeper = Math.max(deeper, Math.min(0, lowest(look, rig, level, a.motion(1))) - lowest(look, rig, pose, a.motion(1)));
                    for (var l : pose.legs()) {
                        down = Math.max(down, l.tread().pitch());
                        up = Math.min(up, l.tread().pitch());
                        if (l.planted() && l.tread().pitch() != 0) check(leg + ": a foot that stands is flat", false);
                    }
                }
            }
            check(leg + " goes no deeper than a foot held flat: " + deeper, deeper < 0.012);
            check(leg + " tips toes down, then up: " + down + ", " + up, down > 0.3 && up < -0.1);
        }
    }

    /** A foot that stands keeps its place in the world whichever way the body goes. */
    private static void still() {
        Genome g = LocomotionSheet.body(LocomotionSheet.legs("leg_fast"), PAINT);
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        for (double[] way : new double[][]{{0, 0.12}, {0, -0.12}, {0.12, 0}, {-0.08, 0.08}}) {
            RigAnimator a = new RigAnimator();
            double worst = 0;
            List<CreatureRig.LegPose> was = null;
            for (int t = 0; t < 120; t++) {
                a.tick(rig.plan(), g.spineLength(), new Move(way[0], way[1], 0, true, 0, 1, false, false, false, 0));
                var legs = rig.pose(a.motion(1), CreatureRig.FLAT).legs();
                if (t > 60) for (int i = 0; i < legs.size(); i++) {
                    if (!legs.get(i).planted() || !was.get(i).planted()) continue;
                    Vec3 d = legs.get(i).foot().sub(was.get(i).foot());
                    worst = Math.max(worst, Math.hypot(d.x() + way[0], d.z() + way[1]));
                }
                was = legs;
            }
            check("feet hold the ground going " + way[0] + ", " + way[1] + ": slides " + worst, worst < 0.03);
        }
    }

    private static void lean() {
        Genome g = LocomotionSheet.body(LocomotionSheet.legs("leg_stout"), PAINT);
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        RigAnimator a = new RigAnimator();
        double start = 0, stop = 0, jump = 0, was = 0;
        for (int t = 0; t < 120; t++) {
            boolean runs = t >= 10 && t < 60;
            a.tick(rig.plan(), g.spineLength(), new Move(0, runs ? 0.25 : 0, 0, true, 0, 1, false, false, false, 0));
            double now = a.motion(1).going().surge();
            if (runs) start = Math.max(start, now);
            else stop = Math.min(stop, now);
            jump = Math.max(jump, Math.abs(now - was));
            was = now;
            if (t == 59) check("at an even pace it stands straight: " + now, Math.abs(now) < 0.05);
        }
        check("it leans into a start: " + start, start > 0.4);
        check("and back as it stops: " + stop, stop < -0.4);
        check("it settles: " + was, Math.abs(was) < 0.01);
        check("without a jerk: " + jump, jump < 0.35);

        // Turning to its right (yaw goes up) at a run: its right is -x.
        a = new RigAnimator();
        double yaw = 0;
        for (int t = 0; t < 60; t++) {
            yaw += 6;
            double r = Math.toRadians(yaw);
            a.tick(rig.plan(), g.spineLength(), new Move(-0.25 * Math.sin(r), 0.25 * Math.cos(r), 0, true, 6, 1, false, false, false, yaw));
        }
        var going = a.motion(1).going();
        check("it leans into a turn: " + going.sway(), going.sway() < -0.3);
        check("and goes the way it faces: " + going, going.ahead() > 4.5 && Math.abs(going.side()) < 0.3);

        // Put somewhere else, it doesn't lurch.
        a = new RigAnimator();
        a.tick(rig.plan(), g.spineLength(), new Move(0, 40, 0, true, 0, 1, false, false, false, 0));
        a.tick(rig.plan(), g.spineLength(), new Move(0, 0, 0, true, 0, 1, false, false, false, 0));
        check("a body put elsewhere doesn't lean", Math.abs(a.motion(1).going().surge()) < 0.01);
    }

    public static void main(String[] args) {
        ground();
        still();
        lean();
        if (failures > 0) {
            System.out.println(failures + " failed");
            System.exit(1);
        }
    }
}

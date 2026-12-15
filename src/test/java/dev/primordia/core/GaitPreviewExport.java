package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;

import java.util.List;
import java.util.Locale;

/**
 * Dumps posed rigs for a few test bodies as CSV so tools/preview_gaits.py can draw them.
 * Two step cycles; the last body climbs half-slab stairs (0.25 rise every 0.5 blocks).
 */
public final class GaitPreviewExport {
    static double stairs(double worldZ) {
        return worldZ <= 0 ? 0 : 0.25 * Math.floor(worldZ / 0.5 + 1);
    }

    public static void main(String[] args) {
        int framesPerCycle = Integer.parseInt(args.length > 0 ? args[0] : "48");
        Object[][] bodies = {
                {"Trot (4 legs)", CoreTests.gravelback(), false},
                {"Biped (2 legs)", CoreTests.genome(List.of(CoreTests.place("primordia:leg_fast", 0.5, 90, 1.2, true))), false},
                {"Wave (6 legs)", CoreTests.genome(List.of(
                        CoreTests.place("primordia:leg_stout", 0.1, 90, 0.8, true),
                        CoreTests.place("primordia:leg_stout", 0.5, 90, 0.8, true),
                        CoreTests.place("primordia:leg_stout", 0.9, 90, 0.8, true))), false},
                {"Trot up stairs", CoreTests.gravelback(), true},
        };
        System.out.println("body,frame,kind,idx,ax,ay,az,bx,by,bz,cx,cy,cz,planted,travel,cam");
        for (Object[] b : bodies) {
            String name = (String) b[0];
            boolean climb = (Boolean) b[2];
            CreatureRig rig = new CreatureRig((Genome) b[1], CoreTests.PARTS);
            // Distance the body travels per full cycle when feet don't slide: stepLength / duty.
            double travelPerCycle = rig.plan().stepLength() / rig.plan().duty();
            for (int f = 0; f < 2 * framesPerCycle; f++) {
                double phase = (double) f / framesPerCycle;
                double travel = phase * travelPerCycle;
                double start = -0.9; // world z of the body centre at frame 0
                CreatureRig.GroundHeight ground = climb ? (x, z) -> stairs(start + travel + z) : CreatureRig.FLAT;
                CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(phase, phase, 0, 1), ground);
                double cam = climb ? 0.5 * stairs(start + travel) : 0;
                List<Vec3> s = pose.spine();
                for (int i = 1; i < s.size(); i++) row(name, f, "spine", i, s.get(i - 1), s.get(i), s.get(i), false, travel, cam);
                for (int i = 0; i < pose.legs().size(); i++) {
                    var l = pose.legs().get(i);
                    row(name, f, "leg" + (l.leg().side() < 0 ? "L" : "R"), i, l.shoulder(), l.hip(), l.knee(), l.planted(), travel, cam);
                    row(name, f, "foot", i, l.foot(), l.foot(), l.foot(), l.planted(), travel, cam);
                }
                for (int i = 0; i <= 120; i++) {
                    double z = -1.2 + i * 0.02;
                    Vec3 g = new Vec3(0, ground.at(0, z), z);
                    row(name, f, "ground", i, g, g, g, false, travel, cam);
                }
            }
        }
    }

    private static void row(String body, int f, String kind, int idx, Vec3 a, Vec3 b, Vec3 c, boolean planted,
                            double travel, double cam) {
        System.out.printf(Locale.ROOT, "%s,%d,%s,%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%.4f,%.4f%n",
                body, f, kind, idx, a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), c.x(), c.y(), c.z(), planted ? 1 : 0, travel, cam);
    }
}

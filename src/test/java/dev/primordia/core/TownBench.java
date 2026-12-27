package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.HomeBodies;

import java.util.List;

/**
 * What it costs the client to pose and build one sculpted body (a home world's kit, as a town's citizens wear), in time and in
 * memory thrown away. A town draws the nearest {@link dev.primordia.core.anim.DetailBudget#FULL} this way every frame and the next
 * {@link dev.primordia.core.anim.DetailBudget#REDUCED} every tick, so at 60 frames a second that is about 1,600 builds a second.
 * A spark profile of a town at 35 frames a second (Dec 2026) had a quarter of the frame in here.
 *
 * <p>Usage: {@code ./gradlew townBench}
 */
public final class TownBench {
    static long sink;

    public static void main(String[] args) {
        var art = LookPreview.classpathArt(List.of(new java.io.File("src/main/resources/assets/primordia/parts").list()));
        var thread = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        double all = 0, allKb = 0;
        int kinds = 0;
        for (String kit : List.of("kit_home_walker", "kit_home_ape", "kit_home_beetle", "kit_home_newt", "kit_monkey")) {
            Genome g = HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), "primordia:" + kit, RealParts.PARTS);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, art);
            int boxes = 0;
            double best = Double.MAX_VALUE;
            long bytes = 0;
            for (int round = 0; round < 8; round++) {
                int n = 2000;
                long b0 = thread.getThreadAllocatedBytes(Thread.currentThread().threadId()), t0 = System.nanoTime();
                for (int i = 0; i < n; i++) {
                    double t = i / 60.0;
                    CreatureRig.Motion m = new CreatureRig.Motion(t * 1.4, t, 0, i % 3 == 0 ? 0 : 1);
                    List<OrientedBox> built = BodyMesher.build(g, RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, new FaceInput(0.2 * Math.sin(t), 0, 7, false, false));
                    boxes = built.size();
                    sink += boxes;
                }
                best = Math.min(best, (System.nanoTime() - t0) / 1e3 / n);
                bytes = (thread.getThreadAllocatedBytes(Thread.currentThread().threadId()) - b0) / n;
            }
            System.out.printf("%-16s %3d boxes: %6.1f us and %5.0f KB a build%n", kit, boxes, best, bytes / 1024.0);
            all += best;
            allKb += bytes / 1024.0;
            kinds++;
        }
        double builds = 60 * dev.primordia.core.anim.DetailBudget.FULL + 20 * (dev.primordia.core.anim.DetailBudget.REDUCED - dev.primordia.core.anim.DetailBudget.FULL);
        System.out.printf("A full town at 60 fps (%.0f builds a second): %.2f ms a frame, %.0f MB a second%n", builds, all / kinds * builds / 60 / 1000, allKb / kinds * builds / 1024);
    }
}

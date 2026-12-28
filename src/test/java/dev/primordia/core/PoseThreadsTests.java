package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The client builds the poses of a frame's bodies on several threads at once ({@code BodyQueue}), and many of them are of one design:
 * they share its rig and its look. So a pose must come out the same whoever builds it and whatever is built beside it. Here each
 * body's poses are built by six threads at once from a rig and look nobody has used yet (what a look finds out the first time it is
 * posed is found then), and then again one after another: every box, its skin and the count of the body's own boxes must agree.
 *
 * <p>Usage: {@code ./gradlew poseThreadsTests}
 */
public final class PoseThreadsTests {
    static final int THREADS = 6, POSES = 48, ROUNDS = 3;

    /** Whether any body's poses differed in their number of boxes: only then does one thread's count spoil another's. */
    static volatile boolean COUNTS_DIFFER;

    record Subject(String name, Genome genome, TroopBody troop) {}

    record Built(List<OrientedBox> boxes, int bodyBoxes) {}

    public static void main(String[] args) throws Exception {
        ArtLookup art = RealParts.art();
        PartLookup parts = TroopParts.with(RealParts.PARTS);
        List<Subject> subjects = new ArrayList<>();
        // The wreck sheds its shell in some poses, so its poses differ in how many boxes they have.
        for (String kit : List.of("kit_home_walker", "kit_home_ape", "kit_home_beetle", "kit_home_newt", "kit_monkey", "kit_apex_wreck"))
            subjects.add(new Subject(kit, HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), "primordia:" + kit, RealParts.PARTS), TroopBody.NONE));
        for (int row = 0; row < Math.min(6, WildSheet.BIOMES.length); row++) {
            Genome wild = RealParts.species(82, row, row % 4);
            subjects.add(new Subject("wild " + WildSheet.BIOMES[row][1], wild, TroopBody.NONE));
            int troops = 0;
            for (dev.primordia.core.civ.war.Troop troop : dev.primordia.core.civ.war.Troop.all()) {
                if (troop.tier() < 2 || troops >= 2) continue;
                var of = dev.primordia.core.look.TroopLook.of(wild, troop, RealParts.PARTS);
                subjects.add(new Subject("troop " + troop.id() + " of " + WildSheet.BIOMES[row][1], of.genome(), of.body().of(0x3C6FB5)));
                troops++;
            }
        }
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        int passed = 0, failed = 0;
        try {
            for (Subject s : subjects) {
                String wrong = null;
                for (int round = 0; round < ROUNDS && wrong == null; round++) wrong = round(s, parts, art, pool, round);
                if (wrong == null) passed++;
                else {
                    failed++;
                    System.out.println("FAIL " + s.name() + ": " + wrong);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        if (!COUNTS_DIFFER) {
            failed++;
            System.out.println("FAIL no body had poses of different box counts: the test no longer tries what it is for");
        }
        System.out.println("Pose thread tests: " + passed + " passed, " + failed + " failed (" + subjects.size() + " bodies, " + POSES + " poses on " + THREADS + " threads, " + ROUNDS + " times each)");
        if (failed > 0) System.exit(1);
    }

    private static String round(Subject s, PartLookup parts, ArtLookup art, ExecutorService pool, int round) throws Exception {
        CreatureRig rig = new CreatureRig(s.genome(), parts);
        CreatureLook look = CreatureLook.build(s.genome(), parts, rig, art, s.troop());
        List<Callable<Built>> jobs = new ArrayList<>();
        for (int i = 0; i < POSES; i++) {
            int n = i;
            jobs.add(() -> build(s.genome(), parts, rig, look, n, round));
        }
        List<Built> together = new ArrayList<>();
        try {
            for (Future<Built> f : pool.invokeAll(jobs)) together.add(f.get());
        } catch (java.util.concurrent.ExecutionException e) {
            return "built together, a pose threw " + e.getCause();
        }
        for (int i = 1; i < POSES; i++) if (together.get(i).boxes().size() != together.get(0).boxes().size()) COUNTS_DIFFER = true;
        for (int i = 0; i < POSES; i++) {
            Built alone = build(s.genome(), parts, rig, look, i, round), beside = together.get(i);
            if (alone.bodyBoxes() != beside.bodyBoxes()) return "pose " + i + " has " + beside.bodyBoxes() + " body boxes built together and " + alone.bodyBoxes() + " alone";
            if (alone.boxes().size() != beside.boxes().size()) return "pose " + i + " has " + beside.boxes().size() + " boxes built together and " + alone.boxes().size() + " alone";
            for (int k = 0; k < alone.boxes().size(); k++) if (!same(alone.boxes().get(k), beside.boxes().get(k))) return "pose " + i + ", box " + k + " differs";
        }
        return null;
    }

    private static Built build(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, int i, int round) {
        double t = 3.7 * round + i / 7.0;
        CreatureRig.Motion m = new CreatureRig.Motion(t * 1.4 + i * 0.13, t, 0.1 * Math.sin(t + i), i % 3 == 0 ? 0 : 1);
        if (i % 2 == 1) { // every other pose bares what a body can bare
            double[] fight = new double[dev.primordia.core.anim.FightPose.Ch.values().length];
            fight[dev.primordia.core.anim.FightPose.Ch.BARE.ordinal()] = 1;
            m = m.withLife(dev.primordia.core.anim.Life.NONE.fighting(new dev.primordia.core.anim.FightPose(fight, 0), null));
        }
        FaceInput face = new FaceInput(0.4 * Math.sin(t), 0.2 * Math.cos(t), i, false, i % 5 == 0);
        BodyMesher.Built b = BodyMesher.built(g, parts, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, i % 4 == 0 ? 0.5 : 0, look, face);
        return new Built(b.boxes(), b.mesh().bodyBoxes());
    }

    /** A box's skin is an array, which two boxes that are alike don't share. */
    private static boolean same(OrientedBox a, OrientedBox b) {
        return a.center().equals(b.center()) && a.ax().equals(b.ax()) && a.ay().equals(b.ay()) && a.az().equals(b.az())
                && a.hx() == b.hx() && a.hy() == b.hy() && a.hz() == b.hz() && a.paint() == b.paint()
                && (a.skin() == null ? b.skin() == null : b.skin() != null && a.skin().glow() == b.skin().glow() && Arrays.equals(a.skin().uv(), b.skin().uv()));
    }
}

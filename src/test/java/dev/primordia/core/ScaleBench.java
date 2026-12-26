package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures the client's per-frame CPU cost of drawing a herd of one species, before and after the
 * species-shared caches and distance LOD (see {@link MeshLod}). Software only: it times pose + mesh + the
 * corner maths of vertex emission, not the GPU, and uses flat ground (real foot raycasts only add to "before"
 * at mid range, where "after" no longer raycasts every frame).
 *
 * <p>Usage: {@code ./gradlew scaleBench} [-Pcreatures=24]
 */
public final class ScaleBench {
    static final int FPS = 60, TPS = 20;

    public static void main(String[] args) {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 24;
        ArtLookup art = LookPreview.classpathArt();
        Genome species = LookPreview.grazer(Paint.DEFAULT);
        System.out.printf("Herd of %d %s, %d fps, flat ground%n", n, species.name(), FPS);

        for (String spread : new String[]{"near", "spread"}) {
            double[] dist = new double[n];
            for (int i = 0; i < n; i++) dist[i] = spread.equals("near") ? 4 + 18.0 * i / n : 4 + 76.0 * i / n;
            double before = Double.MAX_VALUE, after = Double.MAX_VALUE;
            // Alternate the two so JIT warm-up and noise hit both; keep each one's best round.
            for (int round = 0; round < 6; round++) {
                before = Math.min(before, run("before", n, species, art, dist, 1200));
                after = Math.min(after, run("after", n, species, art, dist, 1200));
            }
            System.out.printf("%-7s (%s blocks): before %.3f ms/frame, after %.3f ms/frame, %.1fx%n", spread,
                    spread.equals("near") ? "4-22" : "4-80", before, after, before / after);
            if (n > dev.primordia.core.anim.DetailBudget.FULL) {
                double budget = Double.MAX_VALUE;
                for (int round = 0; round < 4; round++) budget = Math.min(budget, run("after budget", n, species, art, dist, 1200));
                System.out.printf("%-7s with the crowd's detail budget %.3f ms/frame%n", spread, budget);
            }
        }
    }

    static long sink;

    /** @return mean milliseconds per frame */
    static double run(String mode, int n, Genome species, ArtLookup art, double[] dist, int frames) {
        boolean after = mode.startsWith("after");
        dev.primordia.core.anim.DetailBudget budget = mode.endsWith("budget") ? new dev.primordia.core.anim.DetailBudget() : null;
        // Before: every entity decoded its own genome and built its own rig; looks were found by hashing it.
        Map<Genome, CreatureLook> looks = new HashMap<>();
        Genome[] genomes = new Genome[n];
        CreatureRig[] rigs = new CreatureRig[n];
        CreatureRig shared = new CreatureRig(species, LookPreview.PARTS);
        for (int i = 0; i < n; i++) {
            genomes[i] = after ? species : copy(species);
            rigs[i] = after ? shared : new CreatureRig(genomes[i], LookPreview.PARTS);
        }
        CreatureLook sharedLook = CreatureLook.build(species, LookPreview.PARTS, shared, art);
        looks.put(species, sharedLook);
        MeshLod.Keyframes keys = new MeshLod.Keyframes(m -> {
            CreatureRig.Pose p = shared.pose(m, CreatureRig.FLAT);
            return new MeshLod.Posed(p, BodyMesher.build(species, LookPreview.PARTS, shared, p, m, 0, sharedLook, FaceInput.NONE));
        });
        MeshLod.TickCache[] caches = new MeshLod.TickCache[n];
        for (int i = 0; i < n; i++) caches[i] = new MeshLod.TickCache();

        long t0 = System.nanoTime();
        for (int f = 0; f < frames; f++) {
            double t = (double) f / FPS;
            long tick = (long) Math.floor(t * TPS);
            if (budget != null) budget.frame();
            for (int i = 0; i < n; i++) {
                CreatureRig.Motion m = new CreatureRig.Motion(t * 1.4 + i * 0.13, t, 0.1 * Math.sin(t + i), i % 3 == 0 ? 0 : 1);
                FaceInput face = new FaceInput(0.2 * Math.sin(t), 0, i, false, false);
                List<OrientedBox> boxes;
                if (!after) {
                    CreatureLook look = looks.get(genomes[i]);
                    CreatureRig.Pose p = rigs[i].pose(m, CreatureRig.FLAT);
                    boxes = BodyMesher.build(genomes[i], LookPreview.PARTS, rigs[i], p, m, 0, look, face);
                    sink += emitOld(boxes);
                } else {
                    MeshLod.Tier tier = budget != null ? budget.tier(dist[i] * dist[i], 1) : MeshLod.tier(dist[i] * dist[i], 1);
                    MeshLod.Posed posed = tier == MeshLod.Tier.KEYFRAME ? keys.get(m)
                            : tier == MeshLod.Tier.REDUCED ? caches[i].get(tick) : null;
                    if (posed == null) {
                        CreatureRig.Pose p = rigs[i].pose(m, CreatureRig.FLAT);
                        posed = new MeshLod.Posed(p, BodyMesher.build(species, LookPreview.PARTS, shared, p, m, 0, sharedLook, face));
                        if (tier == MeshLod.Tier.REDUCED) caches[i].put(tick, posed);
                    }
                    sink += emitNew(posed.boxes());
                }
            }
        }
        return (System.nanoTime() - t0) / 1e6 / frames;
    }

    /** Vertex positions as the renderer used to compute them: each face's corners from scratch (24 per box). */
    static long emitOld(List<OrientedBox> boxes) {
        double acc = 0;
        for (OrientedBox b : boxes) {
            for (int f = 0; f < OrientedBox.FACES.size(); f++) {
                int[] idx = OrientedBox.FACES.get(f);
                Vec3 nrm = b.faceNormal(f);
                for (int k = 0; k < 4; k++) acc += b.corner(idx[k]).x() + nrm.y();
            }
        }
        return (long) acc;
    }

    /** As the renderer does now: 8 corners per box, reused by the faces. */
    static long emitNew(List<OrientedBox> boxes) {
        double acc = 0;
        Vec3[] c = new Vec3[8];
        for (OrientedBox b : boxes) {
            for (int i = 0; i < 8; i++) c[i] = b.corner(i);
            for (int f = 0; f < OrientedBox.FACES.size(); f++) {
                int[] idx = OrientedBox.FACES.get(f);
                Vec3 nrm = b.faceNormal(f);
                for (int k = 0; k < 4; k++) acc += c[idx[k]].x() + nrm.y();
            }
        }
        return (long) acc;
    }

    /** A deep copy, like each entity decoding the synced genome for itself. */
    static Genome copy(Genome g) {
        List<SpineSegment> segs = new ArrayList<>();
        for (SpineSegment s : g.segments()) segs.add(new SpineSegment(s.t(), s.radius(), s.pitchDeg()));
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) parts.add(new PartPlacement(new String(p.partId()), p.seg(), p.angleDeg(),
                new Vec3(p.offset().x(), p.offset().y(), p.offset().z()), p.scale(), p.mirror()));
        Paint pt = g.paint();
        return new Genome(g.format(), g.id(), new String(g.name()), g.author(), segs, g.spineLength(), parts,
                new Paint(pt.base(), pt.accent(), pt.detail(), new String(pt.pattern())), g.generation(), g.dnaSpent());
    }
}

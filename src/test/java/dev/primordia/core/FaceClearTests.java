package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.wild.Generations;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * No wild creature's extra parts cover its eyes or its mouth, or dwarf its head (Sky, 27 Dec 2026, of one whose jowls hid its
 * whole face: "why does he have those lumps sticking out of his head?").
 */
final class FaceClearTests {
    private FaceClearTests() {}

    static final ArtLookup ART = RealParts.art();
    /** Rays along each side of a view. */
    private static final int N = 30;
    private static final double PX = 1 / 16.0;

    /** What is seen of a face from the front and both sides, with its extra parts and without: eyes, mouth, and how much of the picture an extra takes. */
    static final class Face {
        int eyes, eyesBare, mouth, mouthBare, head;
        final Map<Integer, Integer> hides = new TreeMap<>(), takes = new TreeMap<>();

        double eyesSeen() { return eyesBare == 0 ? 1 : eyes / (double) eyesBare; }

        double mouthSeen() { return mouthBare == 0 ? 1 : mouth / (double) mouthBare; }
    }

    static Face look(Genome g) {
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, ART);
        var m = new CreatureRig.Motion(0, 0, 0, 0);
        BodyMesher.Built b = BodyMesher.built(g, RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, FaceInput.NONE);
        int from = b.mesh().headFrom(), to = b.mesh().headTo();
        List<OrientedBox> boxes = b.boxes();
        int[] kind = new int[boxes.size()]; // 0 body, 1 head, 2 eye, 3 mouth, 4 extra
        double[] lo = {99, 99, 99}, hi = {-99, -99, -99};
        for (int i = 0; i < kind.length; i++) {
            int of = i < b.owners().size() ? b.owners().get(i) : -1;
            PartDefinition d = of < 0 || of >= g.parts().size() ? null : RealParts.PARTS.get(g.parts().get(of).partId()).orElse(null);
            if (i < look.bodyBoxes() || d == null || d.id().contains(":kit_")) kind[i] = i >= from && i < to ? 1 : 0;
            else if (d.slot().is(PartSlot.EYES)) kind[i] = 2;
            else if (d.slot().is(PartSlot.MOUTH)) kind[i] = 3;
            else if (!d.slot().is(PartSlot.LEG)) kind[i] = 4;
            if (kind[i] == 0 || kind[i] == 4) continue;
            for (int k = 0; k < 8; k++) {
                Vec3 c = boxes.get(i).corner(k);
                double[] v = {c.x(), c.y(), c.z()};
                for (int a = 0; a < 3; a++) { lo[a] = Math.min(lo[a], v[a]); hi[a] = Math.max(hi[a], v[a]); }
            }
        }
        Vec3 mid = new Vec3((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2), ahead = b.mesh().head().z();
        double r = 0.5 * new Vec3(hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2]).length();
        Face f = new Face();
        Vec3 level = new Vec3(ahead.x(), 0, ahead.z()).normalize(), right = level.cross(Vec3.UP).normalize();
        for (double yaw : new double[]{0, 40, -40, 80, -80}) {
            Vec3 toward = level.scale(Math.cos(Math.toRadians(yaw))).add(right.scale(Math.sin(Math.toRadians(yaw)))), side = toward.cross(Vec3.UP).normalize();
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                Vec3 at = mid.add(side.scale((2 * (x + 0.5) / N - 1) * r)).add(Vec3.UP.scale((2 * (y + 0.5) / N - 1) * r)).add(toward.scale(6));
                double near = 1e9, bare = 1e9;
                int first = -1, under = -1;
                for (int i = 0; i < kind.length; i++) {
                    double t = hit(boxes.get(i), at, toward.scale(-1));
                    if (t < near) { near = t; first = i; }
                    if (kind[i] != 4 && t < bare) { bare = t; under = i; }
                }
                if (under >= 0 && kind[under] == 2) f.eyesBare++;
                if (under >= 0 && kind[under] == 3) f.mouthBare++;
                if (under >= 0 && kind[under] > 0) f.head++;
                if (first < 0) continue;
                if (kind[first] == 2) f.eyes++;
                if (kind[first] == 3) f.mouth++;
                if (kind[first] != 4) continue;
                f.takes.merge(b.owners().get(first), 1, Integer::sum);
                if (under >= 0 && kind[under] >= 2) f.hides.merge(b.owners().get(first), 1, Integer::sum);
            }
        }
        return f;
    }

    /** How far along a ray it meets a box, or a very long way. */
    private static double hit(OrientedBox b, Vec3 o, Vec3 d) {
        Vec3 rel = o.sub(b.center());
        double lo = 0, hi = 1e9;
        for (int k = 0; k < 3; k++) {
            Vec3 a = k == 0 ? b.ax() : k == 1 ? b.ay() : b.az();
            double h = k == 0 ? b.hx() : k == 1 ? b.hy() : b.hz(), p = rel.dot(a), v = d.dot(a);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.005) return 1e9; // hair and quills are pictures with holes
            if (Math.abs(v) < 1e-9) { if (Math.abs(p) > h) return 1e9; continue; }
            lo = Math.max(lo, Math.min((-h - p) / v, (h - p) / v));
            hi = Math.min(hi, Math.max((-h - p) / v, (h - p) / v));
        }
        return lo <= hi ? lo : 1e9;
    }

    /** The most of a head's picture, from the front and both sides, that one horn or other head piece may take beside it. */
    private static final double MOST = 0.8;

    static void run() {
        // Every body with every head piece and back piece there is, one at a time.
        List<Genome> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String kit : RealParts.ALL.keySet()) {
            if (!kit.contains(":kit_") || kit.contains(":kit_apex_")) continue;
            for (PartDefinition d : RealParts.ALL.values()) {
                if (!d.slot().is(PartSlot.DETAIL) || PartTiers.tierOf(d.id()) == 2 || PartTiers.tierOf(d.id()) == 4 || d.id().contains(":kit_") || d.id().contains(":ears_")) continue;
                all.add(wild(GenomeEdits.addPart(HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), kit, RealParts.PARTS), d)));
                names.add(kit.substring(10) + " with " + d.id().substring(10));
            }
        }
        // And whole species, small and young ones too.
        for (int i = 0; i < 390; i++) {
            Genome g = RealParts.species(5000 + i / 78, i % 13, i / 13 % 6);
            all.add(Generations.at(g, 1 + i % Generations.LAST, RealParts.PARTS));
            names.add("species " + i + " " + g.parts().stream().map(p -> p.partId().substring(10)).toList());
        }
        List<String> covered = new ArrayList<>(), dwarfed = new ArrayList<>();
        java.util.stream.IntStream.range(0, all.size()).parallel().forEach(i -> {
            Genome g = all.get(i);
            Face f = look(g);
            double part = f.takes.entrySet().stream().filter(e -> headPiece(g, e.getKey())).mapToInt(Map.Entry::getValue).max().orElse(0) / (double) Math.max(1, f.head);
            synchronized (covered) {
                if (f.eyesSeen() < 0.6 || f.mouthSeen() < 0.6) covered.add(String.format("%s: %.0f%% of its eyes and %.0f%% of its mouth show", names.get(i), 100 * f.eyesSeen(), 100 * f.mouthSeen()));
                if (part > MOST) dwarfed.add(String.format("%s: %.2f", names.get(i), part));
            }
        });
        CoreTests.check("The extras of " + all.size() + " wild creatures leave their faces clear: " + covered.size() + " " + covered.stream().sorted().limit(12).toList(), covered.isEmpty());
        CoreTests.check("No head piece dwarfs its head: " + dwarfed.size() + " " + dwarfed.stream().sorted().limit(12).toList(), dwarfed.isEmpty());
    }

    private static boolean headPiece(Genome g, int i) {
        return g.parts().get(i).seg() >= 0.84 && RealParts.PARTS.get(g.parts().get(i).partId()).filter(d -> d.slot().is(PartSlot.DETAIL)).isPresent();
    }

    private static Genome wild(Genome g) {
        return new Genome(g.format(), g.id(), g.name(), WildDesigns.WILD, g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    /** A survey: how many of the first species of some worlds have a covered face, and by which parts. */
    public static void main(String[] a) {
        if (a.length == 0) { run(); return; }
        int worlds = Integer.parseInt(a[0]), each = Integer.parseInt(a[1]);
        Map<String, double[]> by = new TreeMap<>();
        List<String> worst = new ArrayList<>();
        int[] n = new int[4];
        java.util.stream.IntStream.range(0, worlds * WildSheet.BIOMES.length * each).parallel().forEach(q -> {
            int i = q % each, row = q / each % WildSheet.BIOMES.length;
            long world = 1000 + q / each / WildSheet.BIOMES.length;
            Genome g = RealParts.species(world, row, i);
            Face f = look(g);
            synchronized (by) {
                n[0]++;
                if (f.eyesSeen() < 0.6) n[1]++;
                if (f.mouthSeen() < 0.6) n[2]++;
                boolean big = false;
                for (var e : f.takes.entrySet()) {
                    double[] v = by.computeIfAbsent(PartTiers.baseOf(g.parts().get(e.getKey()).partId()).substring(10), k -> new double[4]);
                    double take = e.getValue() / (double) f.head, hide = f.hides.getOrDefault(e.getKey(), 0) / (double) (f.eyesBare + f.mouthBare);
                    v[0]++; v[1] = Math.max(v[1], take); v[2] = Math.max(v[2], hide); if (hide > 0.25 || take > 0.6) v[3]++;
                    big |= take > 0.6;
                }
                if (big) n[3]++;
                if (f.eyesSeen() < 0.6 || f.mouthSeen() < 0.6) worst.add(String.format("%.2f %.2f %d %d %d %s", f.eyesSeen(), f.mouthSeen(), world, row, i, g.parts().stream().map(p -> p.partId().substring(10)).toList()));
            }
        });
        System.out.println(n[0] + " species: eyes covered " + n[1] + ", mouth covered " + n[2] + ", dwarfed " + n[3]);
        by.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue()[3], x.getValue()[3])).forEach(e -> System.out.printf("%-20s worn %4.0f  most taken %.2f  most hidden %.2f  bad %3.0f%n", e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]));
        worst.stream().sorted().limit(Integer.parseInt(a[2])).forEach(System.out::println);
    }
}

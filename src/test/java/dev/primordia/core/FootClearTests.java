package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Feet keep clear of one another. Every kind of leg on every home body, wild creatures, and bodies built at random with mixed legs of every
 * size and number are led through everything legs do on the ground: standing, setting off, walking, running, galloping, turning, backing up,
 * stopping, jumping and landing, on the flat, up and down steps and across a slope. In each tick the boxes of each foot are held against those of
 * every other foot and shin.
 *
 * <p>{@code ./gradlew footClearTests} takes a share of the bodies. With arguments it only counts: {@code every=10} takes a tenth of them, {@code from=3} another tenth, {@code random=600} is how
 * many are built at random, {@code list} names the worst, and {@code before} counts without {@link dev.primordia.core.anim.FootLanes}. {@code -Done="home_grazer on leg_raptor"} prints one body tick by tick.
 */
public final class FootClearTests {
    /** How deep in another a foot must be to count, in blocks: half a pixel. */
    static final double DEEP = 0.5 / 16;

    static final boolean ONE = System.getProperty("one") != null;

    record Body(String set, String name, Genome genome) {}

    /** What was seen of a body: ticks, those with a foot in another, and the worst: how deep, and doing what. */
    record Seen(Body body, int ticks, int bad, double worst, String when, Map<String, Integer> by, double slid) {}

    record Act(String name, int ticks, RigAnimator.Move move, java.util.function.DoubleFunction<CreatureRig.GroundHeight> ground) {}

    static RigAnimator.Move go(double speed, double turn) { return new RigAnimator.Move(0, speed, 0, true, turn, 1, false, false, false); }

    static CreatureRig.GroundHeight flat(double at) { return CreatureRig.FLAT; }

    static double stair(double z) { return 0.5 * Math.floor(z / 0.75); }

    static final List<Act> ACTS = List.of(
            new Act("stand", 12, go(0, 0), FootClearTests::flat),
            new Act("set off", 14, go(0.05, 0), FootClearTests::flat),
            new Act("walk", 34, go(0.1, 0), FootClearTests::flat),
            new Act("trot", 30, go(0.2, 0), FootClearTests::flat),
            new Act("run", 30, go(0.32, 0), FootClearTests::flat),
            new Act("gallop", 30, go(0.5, 0), FootClearTests::flat),
            new Act("stop", 16, go(0, 0), FootClearTests::flat),
            new Act("turn on the spot", 24, go(0, 9), FootClearTests::flat),
            new Act("turn walking", 34, go(0.1, -6), FootClearTests::flat),
            new Act("turn running", 30, go(0.3, 6), FootClearTests::flat),
            new Act("back up", 24, new RigAnimator.Move(0, -0.08, 0, true, 0, 1, false, false, false, -0.08, false), FootClearTests::flat),
            new Act("up steps", 34, go(0.1, 0), at -> (x, z) -> stair(z + at) - stair(at)),
            new Act("down steps", 34, go(0.12, 0), at -> (x, z) -> stair(-z - at) - stair(-at)),
            new Act("across a slope", 30, go(0.12, 0), at -> (x, z) -> 0.4 * x + 0.2 * z),
            new Act("jump", 8, new RigAnimator.Move(0, 0.2, 0.3, false, 0, 1, false, false, false), FootClearTests::flat),
            new Act("fall", 6, new RigAnimator.Move(0, 0.2, -0.4, false, 0, 1, false, false, false), FootClearTests::flat),
            new Act("land", 16, go(0.1, 0), FootClearTests::flat),
            new Act("stand again", 24, go(0, 0), FootClearTests::flat));

    /** Straight on over flat ground: a foot that is down stays where it is. */
    static final List<String> STRAIGHT = List.of("walk", "trot", "run", "gallop");

    static Seen watch(Body b, ArtLookup art, boolean before) {
        CreatureRig rig = new CreatureRig(b.genome(), RealParts.PARTS);
        CreatureLook look = CreatureLook.build(b.genome(), RealParts.PARTS, rig, art);
        if (before) rig.stand(null);
        if (ONE) for (CreatureLook.LegBoxes l : look.legBoxes(RealParts.PARTS, rig, rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT, look.lift()))) {
            double[] w = {9, -9};
            for (OrientedBox q : l.foot()) {
                double e = Math.abs(q.ax().x()) * q.hx() + Math.abs(q.ay().x()) * q.hy() + Math.abs(q.az().x()) * q.hz();
                w[0] = Math.min(w[0], q.center().x() - e);
                w[1] = Math.max(w[1], q.center().x() + e);
            }
            if (l.leg().leg().side() > 0) System.out.printf("leg %d at %.2f reach %.2f hip %s knee %s foot %s, wide %.2f to %.2f%n", l.leg().leg().index(), l.leg().leg().seg(), l.leg().leg().reach(), l.leg().hip(), l.leg().knee(), l.leg().foot(), w[0], w[1]);
        }
        RigAnimator body = new RigAnimator();
        int ticks = 0, bad = 0;
        double worst = 0, gone = 0, slid = 0;
        String when = "";
        Map<String, Integer> by = new TreeMap<>();
        Map<Integer, Vec3> stood = new HashMap<>();
        int steps = 0;
        for (Act act : ACTS) for (int t = 0; t < act.ticks(); t++) {
            body.tick(rig.plan(), b.genome().spineLength(), act.move());
            gone += act.move().ahead();
            CreatureRig.Pose pose = rig.pose(body.motion(1), act.ground().apply(gone), look.lift());
            List<CreatureLook.LegBoxes> legs = look.legBoxes(RealParts.PARTS, rig, pose);
            boolean straight = STRAIGHT.contains(act.name()) && t > 10;
            for (CreatureLook.LegBoxes l : legs) { // where a foot is on the ground it was put, tick to tick
                Vec3 on = l.leg().foot().add(new Vec3(0, 0, gone)), was = straight && l.leg().planted() ? stood.put(l.leg().leg().index(), on) : stood.remove(l.leg().leg().index());
                if (!straight || !l.leg().planted() || was == null) continue;
                slid += Math.hypot(on.x() - was.x(), on.z() - was.z());
                steps++;
            }
            double deep = 0;
            String pair = "", who = "";
            for (int i = 0; i < legs.size(); i++) for (int j = 0; j < legs.size(); j++) {
                if (i == j) continue;
                double d = j > i ? deep(legs.get(i).foot(), legs.get(j).foot()) : 0, s = deep(legs.get(i).foot(), legs.get(j).shin());
                if (Math.max(d, s) > deep) {
                    deep = Math.max(d, s);
                    var p = legs.get(i).leg().leg();
                    var q = legs.get(j).leg().leg();
                    pair = (d >= s ? "foot" : "shin") + (p.side() == q.side() ? " same side" : " across");
                    if (ONE) who = String.format("foot of %.2f (%.2f %.2f %.2f) and %.2f (knee %.2f %.2f %.2f, foot %.2f %.2f %.2f) side %d", p.seg(), legs.get(i).leg().foot().x(), legs.get(i).leg().foot().y(), legs.get(i).leg().foot().z(), q.seg(),
                            legs.get(j).leg().knee().x(), legs.get(j).leg().knee().y(), legs.get(j).leg().knee().z(), legs.get(j).leg().foot().x(), legs.get(j).leg().foot().y(), legs.get(j).leg().foot().z(), q.side());
                }
            }
            ticks++;
            if (deep > DEEP) {
                bad++;
                by.merge(act.name(), 1, Integer::sum);
                by.merge("~" + pair, 1, Integer::sum);
            }
            if (ONE && deep > DEEP) System.out.printf("%s %d %s %.1f px %s%n", act.name(), t, pair, deep * 16, who);
            if (deep > worst) {
                worst = deep;
                when = act.name() + ", " + pair;
            }
        }
        return new Seen(b, ticks, bad, worst, when, by, steps == 0 ? 0 : slid / steps);
    }

    static double deep(List<OrientedBox> a, List<OrientedBox> b) {
        double most = 0;
        for (OrientedBox p : a) {
            double r = Math.sqrt(p.hx() * p.hx() + p.hy() * p.hy() + p.hz() * p.hz());
            for (OrientedBox q : b) {
                double s = Math.sqrt(q.hx() * q.hx() + q.hy() * q.hy() + q.hz() * q.hz());
                if (p.center().sub(q.center()).length() < r + s) most = Math.max(most, deep(p, q));
            }
        }
        return most;
    }

    /** How far two boxes are into one another: the least that would part them, or 0. */
    static double deep(OrientedBox a, OrientedBox b) {
        Vec3 d = b.center().sub(a.center());
        Vec3[] p = {a.ax(), a.ay(), a.az()}, q = {b.ax(), b.ay(), b.az()};
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 15; i++) {
            Vec3 n = i < 3 ? p[i] : i < 6 ? q[i - 3] : p[(i - 6) / 3].cross(q[(i - 6) % 3]);
            double len = n.length();
            if (len < 1e-6) continue;
            n = n.scale(1 / len);
            double in = Math.abs(n.dot(p[0])) * a.hx() + Math.abs(n.dot(p[1])) * a.hy() + Math.abs(n.dot(p[2])) * a.hz()
                    + Math.abs(n.dot(q[0])) * b.hx() + Math.abs(n.dot(q[1])) * b.hy() + Math.abs(n.dot(q[2])) * b.hz() - Math.abs(n.dot(d));
            if (in <= 0) return 0;
            least = Math.min(least, in);
        }
        return least;
    }

    static List<PartDefinition> legs() {
        return RealParts.ALL.values().stream().filter(d -> d.slot().is(PartSlot.LEG) && !d.id().contains("apex")).sorted(Comparator.comparing(PartDefinition::id)).toList();
    }

    static Genome bare(String kit) {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        g = g.withParts(g.parts().stream().filter(p -> RealParts.PARTS.get(p.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isEmpty()).toList());
        return kit == null ? g : HomeBodies.wear(g, kit, RealParts.PARTS);
    }

    /** With {@code pairs} pairs of legs, evenly from hips to chest. */
    static Genome legged(Genome g, List<PartPlacement> pairs) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.addAll(pairs);
        return g.withParts(parts);
    }

    static PartPlacement pair(PartDefinition leg, int i, int n, double scale, PartShape shape) {
        double seg = n == 1 ? 0.35 : 0.27 + 0.4 * i / (n - 1);
        return new PartPlacement(leg.id(), seg, 125, Vec3.ZERO, scale, true, shape);
    }

    static List<Body> bodies(int random) {
        List<Body> all = new ArrayList<>();
        List<PartDefinition> legs = legs();
        List<String> kits = new ArrayList<>(HomeBodies.ALL);
        kits.add(null);
        for (String kit : kits) for (PartDefinition leg : legs) for (int n = 1; n <= 3; n++) {
            int pairs = n;
            all.add(new Body(2 * n + " legs, home bodies", (kit == null ? "plain" : kit.substring(kit.indexOf("kit_") + 4)) + " on " + leg.id().replace("primordia:", ""),
                    legged(bare(kit), IntStream.range(0, n).mapToObj(i -> pair(leg, i, pairs, 1, PartShape.DEFAULT)).toList())));
        }
        for (int world = 1; world <= 8; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 3; i++)
            all.add(new Body("wild", "wild " + WildSheet.BIOMES[row][1] + " " + world + "/" + i, RealParts.species(world, row, i)));
        for (var alien : dev.primordia.core.wild.AlienBody.ALL) for (int i = 0; i < 4; i++)
            all.add(new Body("other planets", alien + "/" + i, dev.primordia.core.wild.PlanetNatives.built(alien, false, 1, new Random(4 + i), new Random(28 + i), RealParts.PARTS)));
        Random r = new Random(20261231);
        for (int k = 0; k < random; k++) {
            Genome g = bare(r.nextInt(3) == 0 ? null : HomeBodies.ALL.get(r.nextInt(HomeBodies.ALL.size())));
            g = HomeBodies.refit(GenomeEdits.reshape(g, 0.8 + 1.6 * r.nextDouble(), 0.16 + 0.3 * r.nextDouble()));
            int n = 1 + r.nextInt(5);
            boolean mixed = r.nextBoolean(), even = r.nextInt(3) > 0;
            PartDefinition one = legs.get(r.nextInt(legs.size()));
            List<PartPlacement> pairs = new ArrayList<>();
            double size = 0.5 + r.nextDouble();
            for (int i = 0; i < n; i++) {
                PartShape shape = new PartShape(0.6 + r.nextDouble(), 0.7 + 0.9 * r.nextDouble(), r.nextDouble() - 0.5, 0, 0, 0);
                PartPlacement p = pair(mixed ? legs.get(r.nextInt(legs.size())) : one, i, n, mixed ? 0.5 + r.nextDouble() : size, mixed ? shape : PartShape.DEFAULT);
                pairs.add(even ? p : GenomeEdits.withSeg(p, 0.15 + 0.65 * r.nextDouble()));
            }
            all.add(new Body("random, " + (n > 2 ? "6 or more" : 2 * n) + " legs", "random " + k + ": " + pairs.stream().map(p -> String.format("%s x%.2f at %.2f", p.partId().replace("primordia:", ""), p.scale(), p.seg())).toList(), legged(g, pairs)));
        }
        return all;
    }

    public static void main(String[] args) {
        List<String> how = List.of(args);
        boolean before = how.contains("before");
        int random = how.stream().filter(a -> a.startsWith("random=")).mapToInt(a -> Integer.parseInt(a.substring(7))).findFirst().orElse(600), every = how.stream().filter(a -> a.startsWith("every=")).mapToInt(a -> Integer.parseInt(a.substring(6))).findFirst().orElse(1);
        ArtLookup art = RealParts.art();
        if (args.length == 0 && !ONE) {
            test(art);
            return;
        }
        int from = how.stream().filter(a -> a.startsWith("from=")).mapToInt(a -> Integer.parseInt(a.substring(5))).findFirst().orElse(0);
        List<Body> all = bodies(random);
        List<Seen> seen = IntStream.range(0, all.size()).filter(i -> ONE ? (all.get(i).name() + ":").startsWith(System.getProperty("one") + ":") : i % every == from).parallel().mapToObj(i -> watch(all.get(i), art, before)).toList();
        if (ONE) return;
        report(seen, how.contains("list") ? 60 : 12);
    }

    /** A share of every set, small enough for each build, and the same walk without lanes to be sure that the count still sees what it is for. */
    static void test(ArtLookup art) {
        List<Body> all = bodies(300);
        List<Seen> seen = IntStream.range(0, all.size()).filter(i -> all.get(i).set().startsWith("random") ? i % 3 == 0 : i % 17 == 0).parallel().mapToObj(i -> watch(all.get(i), art, false)).toList();
        List<Seen> without = IntStream.range(0, all.size()).filter(i -> i % 97 == 0).parallel().mapToObj(i -> watch(all.get(i), art, true)).toList();
        report(seen, 12);
        List<String> wrong = new ArrayList<>();
        most(wrong, "home bodies on one to three pairs of a kind", seen.stream().filter(s -> s.body().set().endsWith("home bodies")).toList(), 0.002, 0.12);
        most(wrong, "wild ones and those of other planets", seen.stream().filter(s -> s.body().set().equals("wild") || s.body().set().equals("other planets")).toList(), 0.005, 0.1);
        most(wrong, "random ones with up to four legs", seen.stream().filter(s -> s.body().set().matches("random, [24] legs")).toList(), 0.01, 0.3);
        most(wrong, "random ones with more legs, however crowded", seen.stream().filter(s -> s.body().set().startsWith("random, 6")).toList(), 0.08, 1);
        if (share(without) < 0.15) wrong.add("without lanes only " + share(without) + " of the time is a foot in another: does this still see them?");
        double slid = seen.stream().mapToDouble(Seen::slid).average().orElse(0), slidWithout = without.stream().mapToDouble(Seen::slid).average().orElse(0);
        if (slid > 0.025) wrong.add("feet on the ground move " + slid + " blocks a tick, " + slidWithout + " without lanes");
        for (String w : wrong) System.out.println("FAILED: " + w);
        System.out.println(seen.size() + " bodies walked, " + wrong.size() + " failed");
        if (!wrong.isEmpty()) System.exit(1);
    }

    static double share(List<Seen> seen) { return (double) seen.stream().mapToInt(Seen::bad).sum() / Math.max(1, seen.stream().mapToInt(Seen::ticks).sum()); }

    /** That feet are in one another no more than this much of the time over all of these bodies, and no more than that much for any one of them. */
    static void most(List<String> wrong, String what, List<Seen> seen, double all, double one) {
        if (seen.isEmpty() || share(seen) > all) wrong.add(what + ": a foot is in another " + share(seen) + " of the time over " + seen.size() + " bodies");
        for (Seen s : seen) if (s.bad() > one * s.ticks()) wrong.add(s.body().name() + ": a foot is in another for " + s.bad() + " of " + s.ticks() + " ticks (" + s.when() + ")");
    }

    static void report(List<Seen> seen, int worst) {
        Map<String, int[]> sets = new TreeMap<>();
        Map<String, Integer> by = new TreeMap<>();
        for (Seen s : seen) {
            for (String set : List.of(s.body().set(), "~ all")) {
                int[] c = sets.computeIfAbsent(set, k -> new int[5]);
                c[0]++;
                if (s.bad() > 0) c[1]++;
                if (s.bad() > 0.05 * s.ticks()) c[4]++;
                c[2] += s.ticks();
                c[3] += s.bad();
            }
            s.by().forEach((k, v) -> by.merge(k, v, Integer::sum));
        }
        sets.forEach((k, c) -> System.out.printf("%-28s %5d bodies, %5d with feet in one another (%d for over a twentieth of the time), %6.2f%% of %d ticks%n", k, c[0], c[1], c[4], 100.0 * c[3] / c[2], c[2]));
        System.out.println(by);
        System.out.printf("feet on the ground move %.4f blocks a tick on average, %.4f at most%n", seen.stream().mapToDouble(Seen::slid).average().orElse(0), seen.stream().mapToDouble(Seen::slid).max().orElse(0));
        Map<String, int[]> kinds = new TreeMap<>();
        for (Seen s : seen) if (s.body().set().endsWith("home bodies")) for (String k : List.of(s.body().set().charAt(0) + s.body().name().replaceAll(".* on ", " ").replaceAll("_\\d$", ""), s.body().set().charAt(0) + " " + s.body().name().replaceAll(" on .*", ""))) {
            int[] c = kinds.computeIfAbsent(k, q -> new int[2]);
            c[0] += s.bad();
            c[1] += s.ticks();
        }
        kinds.entrySet().stream().sorted(Comparator.comparingDouble(e -> -(double) e.getValue()[0] / e.getValue()[1])).limit(26).forEach(e -> System.out.printf("%s %.1f%%, ", e.getKey(), 100.0 * e.getValue()[0] / e.getValue()[1]));
        System.out.println();
        seen.stream().filter(s -> s.bad() > 0).sorted(Comparator.comparingInt(s -> -s.bad())).limit(worst)
                .forEach(s -> System.out.printf("  %4d ticks, %.1f px (%s) %s %s%n", s.bad(), s.worst() * 16, s.when(), s.body().set(), s.body().name()));
    }
}

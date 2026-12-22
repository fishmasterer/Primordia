package dev.primordia.core;

import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.PlanetScore;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.terrain.Region;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.terrain.ThingShapes;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dependency-free checks for rolled planets (docs/generated-planets.md). Run with {@code ./gradlew planetTests}. */
public final class PlanetRollTests {
    private static int passed, failed;

    public static void main(String[] args) {
        shapes();
        looks();
        regions();
        stars();
        forms();
        System.out.println("Planet roll tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** A thing is built by every chunk it reaches, and only the eight round its own are asked. */
    private static void shapes() {
        // The largest each shape is ever asked for.
        Map<Shape, Integer> largest = new EnumMap<>(Shape.class);
        for (int i = 0; i < PlanetRoller.looks(); i++)
            for (var t : things(PlanetRoller.ofLook(i, 5))) largest.merge(t.shape(), t.max(), Math::max);
        for (Shape shape : Shape.values()) {
            int[] far = {0}, blocks = {0}, low = {0};
            boolean same = true;
            int most = largest.getOrDefault(shape, 1);
            for (int size = 1; size <= most; size++) for (long seed = 0; seed < 40; seed++) {
                List<String> a = new ArrayList<>(), b = new ArrayList<>();
                ThingShapes.build(shape, size, seed, (x, y, z, tip) -> {
                    a.add(x + "," + y + "," + z + tip);
                    far[0] = Math.max(far[0], Math.max(Math.abs(x), Math.abs(z)));
                    low[0] = Math.min(low[0], y);
                    blocks[0]++;
                });
                ThingShapes.build(shape, size, seed, (x, y, z, tip) -> b.add(x + "," + y + "," + z + tip));
                same &= a.equals(b);
            }
            check(shape + " stays inside its reach: " + far[0], far[0] <= Dressing.Thing.REACH);
            check(shape + " is the same from the same number, and has blocks", same && blocks[0] > 0);
        }
    }

    private static void looks() {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, 1234);
            names.add(p.look());
            check(p.look() + " can be rolled without a fault: " + PlanetScore.of(p).faults(), PlanetScore.of(p).faults().isEmpty());
            check(p.look() + " makes a recipe with three pads", p.recipe(new PlanetId("test", i), p.look(), "cratered_moon").script().pads().size() == 3);
            if (!p.air()) {
                boolean dead = p.fluid().equals("minecraft:air") && p.script().layers().stream().allMatch(l -> l.fill() == null);
                for (var t : things(p)) dead &= t.shape().lifeless() || t.body().contains("amethyst");
                check(p.look() + " has no air, so no water and nothing alive", dead);
            }
            Ground ground = new Ground(p.script());
            DressingField dress = new DressingField(ground.field());
            int[] onPad = {0};
            boolean level = true, seen = true;
            for (int n = 0; n < p.script().pads().size(); n++) {
                var pad = p.script().pads().get(n);
                for (int cx = (pad.x() >> 4) - 2; cx <= (pad.x() >> 4) + 2; cx++) for (int cz = (pad.z() >> 4) - 2; cz <= (pad.z() >> 4) + 2; cz++)
                    dress.things(cx, cz, ground, (t, x, z, size, seed) -> {
                        if (t.shape() != Shape.COVER) ThingShapes.build(t.shape(), size, seed, (dx, dy, dz, tip) -> {
                            if (Math.hypot(x + dx - pad.x(), z + dz - pad.z()) < pad.radius() - 2) onPad[0]++;
                        });
                    });
                double y = ground.height(pad.x(), pad.z());
                for (int a = 0; a < 16; a++) level &= Math.abs(ground.height(pad.x() + (int) (14 * Math.cos(a)), pad.z() + (int) (14 * Math.sin(a))) - y) < 0.01;
                if (p.sea() > Dressing.NO_SEA) level &= y > p.sea();
                var mark = p.script().set().get(n);
                seen &= Math.hypot(mark.x() - pad.x(), mark.z() - pad.z()) < 170;
            }
            check(p.look() + " keeps its pads level, dry and clear: " + onPad[0] + " blocks on them", level && onPad[0] == 0);
            check(p.look() + " has a landmark near each pad", seen);
        }
        check("every look has its own name: " + names.size(), names.size() == PlanetRoller.looks() && names.size() >= 32);
    }

    /** Every rock and plant a planet has, on its own ground and in its regions. */
    private static List<Dressing.Thing> things(RolledPlanet p) {
        List<Dressing.Thing> out = new ArrayList<>(p.script().dressing().things());
        for (Region r : p.script().regions()) out.addAll(r.dressing().things());
        return out;
    }

    /** Regions change what the ground wears and nothing else, and leave the rest of the planet as it would be without them. */
    private static void regions() {
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, 1234);
            TerrainScript s = p.script(), plain = new TerrainScript(s.layers(), s.pads(), s.set(), s.land(), s.dressing());
            check(p.look() + " has regions of its own", s.regions().size() == Region.MOST
                    && s.regions().stream().allMatch(r -> !r.name().equals(p.look()) && !r.dressing().top().equals(s.dressing().top()) && !r.dressing().things().isEmpty()));
            Ground with = new Ground(s), without = new Ground(plain);
            DressingField a = new DressingField(with.field()), b = new DressingField(without.field());
            boolean same = true, steady = true;
            int[] found = new int[s.regions().size() + 1];
            for (int x = -900; x <= 900; x += 47) for (int z = -900; z <= 900; z += 47) {
                double y = with.height(x, z);
                same &= y == without.height(x, z);
                var here = a.surface(x, z, y, with.slope(x, z));
                found[here.region()]++;
                steady &= a.region(x, z, y) == a.region(x, z, y);
                if (here.region() == 0) same &= here.equals(b.surface(x, z, y, with.slope(x, z))) && a.band(0, x, (int) y, z).equals(b.band(0, x, (int) y, z));
            }
            check(p.look() + "'s own ground is as it would be without them", same && steady);
            boolean all = true;
            for (int n : found) all &= n > 0;
            check(p.look() + " has each of them inside its edge: " + java.util.Arrays.toString(found), all);
            Set<String> own = new HashSet<>(), bare = new HashSet<>();
            int[] stray = {0};
            for (int cx = -30; cx <= 30; cx += 6) for (int cz = -30; cz <= 30; cz += 6) {
                b.things(cx, cz, without, (t, x, z, size, seed) -> bare.add(t + " " + x + " " + z + " " + size + " " + seed));
                a.things(cx, cz, with, (t, x, z, size, seed) -> {
                    int region = a.region(x, z, with.height(x, z));
                    if (region == 0) own.add(t + " " + x + " " + z + " " + size + " " + seed);
                    if (!(region == 0 ? s.dressing() : s.regions().get(region - 1).dressing()).things().contains(t)) stray[0]++;
                });
            }
            check(p.look() + "'s rocks and plants keep to their regions: " + stray[0] + " strayed", stray[0] == 0 && bare.containsAll(own));
        }
    }

    private static void stars() {
        int weak = 0, twins = 0;
        Set<String> kinds = new HashSet<>();
        for (int star = 0; star < 12; star++) {
            List<RolledPlanet> a = star(star), b = star(star);
            check("star " + star + " has the same planets every time", a.equals(b));
            for (int i = 0; i < a.size(); i++) {
                if (!PlanetScore.of(a.get(i)).faults().isEmpty()) weak++;
                kinds.add(a.get(i).kind());
                for (int k = 0; k < i; k++) if (a.get(i).likeness(a.get(k)) >= RolledPlanet.TWIN) twins++;
            }
        }
        check("no weak planet in 60: " + weak, weak == 0);
        check("no twins round one star: " + twins, twins == 0);
        mixed();
        check("every kind turns up: " + kinds, kinds.stream().filter(k -> !k.equals("Anomaly")).count() == 8);
        int rare = 0, crowded = 0, many = 1200;
        for (int s = 0; s < many / 5; s++) {
            long odd = star(5000 + s).stream().filter(p -> p.kind().equals("Anomaly")).count();
            rare += (int) odd;
            if (odd > 1) crowded++;
        }
        check("an anomaly is rare, and alone round its star: " + rare + " in " + many, rare > many / PlanetRoller.RARE / 2 && rare < many * 2 / PlanetRoller.RARE && crowded == 0);
        RolledPlanet p = PlanetRoller.roll(7, Climate.MILD, List.of());
        check("a planet is its own twin, so rolling next to it gives another", p.likeness(p) >= RolledPlanet.TWIN && !PlanetRoller.roll(7, Climate.MILD, List.of(p)).equals(p));
    }

    /** Regions come from a pool the looks share, so planets of one look differ in what lies on them. */
    private static void mixed() {
        java.util.Map<String, Set<String>> looks = new java.util.HashMap<>(), pairs = new java.util.HashMap<>();
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, 3);
            looks.put(p.look(), new HashSet<>(p.script().regions().stream().map(Region::name).toList()));
        }
        int planets = 0, borrowed = 0;
        boolean right = true, apart = true, own = true;
        java.util.Map<String, Integer> times = new java.util.HashMap<>();
        for (int s = 0; s < 60; s++) for (RolledPlanet p : star(300 + s)) {
            planets++;
            times.merge(p.look(), 1, Integer::sum);
            var regions = p.script().regions();
            pairs.computeIfAbsent(p.look(), k -> new HashSet<>()).add(regions.stream().map(Region::name).toList().toString());
            boolean any = false;
            for (Region r : regions) {
                any |= !looks.get(p.look()).contains(r.name());
                right &= r.dressing().sea() == p.script().dressing().sea() && (p.air() || looks.get(p.look()).contains(r.name()) || r.dressing().things().stream().allMatch(t -> t.shape().lifeless()));
                right &= p.sea() != dev.primordia.core.terrain.Dressing.NO_SEA || r.dressing().things().stream().noneMatch(dev.primordia.core.terrain.Dressing.Thing::wet);
                apart &= !r.dressing().top().equals(p.script().dressing().top());
            }
            apart &= !regions.get(0).dressing().top().equals(regions.get(1).dressing().top());
            if (any) borrowed++;
            if (p.kind().equals("Anomaly")) own &= !any;
        }
        check("many planets have a region from another look: " + borrowed + " of " + planets, borrowed > planets * 0.45);
        check("a borrowed region suits the planet's air and sea", right);
        check("each region's ground shows beside the others", apart);
        check("an anomaly keeps its own", own);
        int same = 0, often = 0;
        for (var e : times.entrySet()) if (e.getValue() >= 6) {
            often++;
            if (pairs.get(e.getKey()).size() < 3) same++;
        }
        check("planets of one look differ in their regions: " + same + " of " + often + " looks hardly do", same * 5 <= often);
        System.out.println("Regions mixed: " + borrowed + " of " + planets + ", " + pairs.values().stream().mapToInt(Set::size).sum() + " sets");
    }

    /** Land forms (docs/generated-planets.md, "Land forms"): each in range, worth landing on, dealt round the stars. */
    private static void forms() {
        long start = System.nanoTime();
        for (LandForm.Kind kind : LandForm.Kind.values()) {
            int weak = 0, wrongForm = 0, bent = 0;
            boolean inRange = true, inWorld = true, level = true;
            List<String> faults = new ArrayList<>();
            for (long seed = 0; seed < 50; seed++) {
                RolledPlanet p = PlanetRoller.ofForm(kind, seed * 7919 + 13);
                Land land = p.script().land();
                if (land.form().kind() != kind) wrongForm++;
                var f = PlanetScore.of(p).faults();
                if (!f.isEmpty()) {
                    weak++;
                    faults.add(p.look() + " " + f);
                }
                Land plain = land.with(LandForm.PLAIN);
                double most = 0;
                for (int x = -1000; x <= 1000; x += 25) for (int z = -1000; z <= 1000; z += 25) {
                    double h = land.at(x, z);
                    inRange &= h >= land.min() - 0.01 && h <= land.max() + 0.01;
                    most = Math.max(most, Math.abs(h - plain.at(x, z)));
                }
                if (kind == LandForm.Kind.PLAIN ? most == 0 : most > 25) bent++;
                Ground ground = new Ground(p.script());
                // With its stamps, it stays out of the world's bottom layers and under its top.
                for (int x = -1000; x <= 1000; x += 40) for (int z = -1000; z <= 1000; z += 40) {
                    double h = ground.height(x, z);
                    inWorld &= h > -58 && h < 318;
                }
                for (var pad : p.script().pads()) {
                    double y = ground.height(pad.x(), pad.z());
                    for (int a = 0; a < 16; a++) level &= Math.abs(ground.height(pad.x() + (int) (14 * Math.cos(a)), pad.z() + (int) (14 * Math.sin(a))) - y) < 0.01;
                    if (p.sea() > Dressing.NO_SEA) level &= y > p.sea();
                }
            }
            check(kind + " is its own: " + wrongForm + " of 50 were another", wrongForm == 0);
            check(kind + " passes on 50 seeds with at most " + 12 + " tries: " + faults, weak == 0);
            check(kind + " stays inside its own lowest and highest, and inside the world", inRange && inWorld);
            check(kind + " bends the land: " + bent + " of 50", bent == 50);
            check(kind + " keeps its pads level and dry", level);
        }
        System.out.println("Land forms: 450 planets in " + (System.nanoTime() - start) / 1000000 + " ms");
        check("a land form goes with the looks the brief gives it: " + PlanetRoller.looksWith(LandForm.Kind.CONTINENTS),
                PlanetRoller.looksWith(LandForm.Kind.CONTINENTS).stream().allMatch(l -> PlanetRoller.ofLook(PlanetRoller.lookIndex(l), 1).sea() > Dressing.NO_SEA));

        // Plain ground is what every planet saved before there were forms has, to the block.
        RolledPlanet old = PlanetRoller.ofLook(3, 77);
        Land was = old.script().land();
        Land same = new Land(was.seed(), was.low(), was.mid(), was.high(), was.scale(), was.hills(), was.hillScale(), was.warp(), was.peaks(), was.range(), was.terrace());
        boolean plainSame = same.equals(was) && same.form() == LandForm.PLAIN;
        for (int x = -500; x <= 500; x += 37) plainSame &= same.at(x, x / 3.0) == was.at(x, x / 3.0);
        check("a look's own roll is plain, and plain land is as it was", plainSame);

        // A chunk dropped and made again is the same, whatever was made in between.
        for (LandForm.Kind kind : LandForm.Kind.values()) {
            RolledPlanet p = PlanetRoller.ofForm(kind, 5);
            int[] at = p.script().land().form().showcase(p.seed());
            double[] first = chunk(new Ground(p.script()), at[0] >> 4, at[1] >> 4);
            Ground other = new Ground(p.script());
            chunk(other, (at[0] >> 4) + 1, at[1] >> 4);
            chunk(other, at[0] >> 4, (at[1] >> 4) - 1);
            check(kind + ": a chunk made again is the same to the block", java.util.Arrays.equals(first, chunk(other, at[0] >> 4, at[1] >> 4)));
        }

        // Each new fault finds what it is for.
        RolledPlanet needles = PlanetRoller.ofForm(LandForm.Kind.NEEDLES, 21);
        Land land = needles.script().land();
        int[] top = null;
        for (int x = 200; x < 900 && top == null; x += 3) for (int z = -900; z < -200 && top == null; z += 3)
            if (land.at(x, z) > land.mid() + 0.8 * land.form().a()) top = new int[]{x, z};
        check("a needles planet has tall towers", top != null);
        if (top != null) {
            TerrainScript s = needles.script();
            List<TerrainScript.Pad> pads = new ArrayList<>(s.pads());
            TerrainScript.Pad first = pads.get(0);
            pads.set(0, new TerrainScript.Pad(top[0], top[1], first.radius(), first.ease(), first.minY()));
            RolledPlanet stuck = new RolledPlanet(needles.seed(), needles.kind(), needles.look(), needles.palette(), needles.climate(), needles.air(), needles.sky(), needles.fog(),
                    needles.rock(), needles.fluid(), needles.sea(), needles.rough(), new TerrainScript(s.layers(), pads, s.set(), s.land(), s.dressing(), s.regions()));
            check("a pad up a tower has no way off: " + PlanetScore.of(stuck).walk(), PlanetScore.of(stuck).faults().contains("no way off the pad"));
        }
        check("a pad on open ground has: " + PlanetScore.of(needles).walk(), PlanetScore.of(needles).walk() >= PlanetScore.WALK);
        RolledPlanet calm = PlanetRoller.ofLook(0, 9);
        TerrainScript c = calm.script();
        Land w = c.land();
        Land rough = new Land(w.seed(), w.low() - 30, w.mid(), w.high() + 40, 40, 30, 8, w.warp(), w.peaks(), w.range(), 0);
        RolledPlanet broken = new RolledPlanet(calm.seed(), calm.kind(), calm.look(), calm.palette(), calm.climate(), calm.air(), calm.sky(), calm.fog(),
                calm.rock(), calm.fluid(), calm.sea(), calm.rough(), new TerrainScript(c.layers(), c.pads(), c.set(), rough, c.dressing(), c.regions()));
        check("ground broken all over is nowhere to build: " + PlanetScore.of(broken).build(), PlanetScore.of(broken).faults().contains("nowhere to build"));
        check("ordinary ground is somewhere: " + PlanetScore.of(calm).build(), PlanetScore.of(calm).build() >= 0.2);

        // Two planets of one form are twins, whatever their look; plain ground is no likeness.
        RolledPlanet r1 = PlanetRoller.ofForm(LandForm.Kind.RIFT, 1), r2 = PlanetRoller.ofForm(LandForm.Kind.RIFT, 2);
        RolledPlanet p1 = PlanetRoller.ofForm(LandForm.Kind.PLAIN, 1), p2 = PlanetRoller.ofForm(LandForm.Kind.PLAIN, 2);
        check("two rifts are twins: " + r1.look() + ", " + r2.look(), r1.likeness(r2) >= RolledPlanet.TWIN);
        check("two plain planets are not by that alone", p1.look().equals(p2.look()) || p1.likeness(p2) < RolledPlanet.TWIN);

        // Dealt round the stars: walk 40 stars in order, and in every run of five planets no two share a land form and a look.
        List<RolledPlanet> all = new ArrayList<>();
        for (int s = 0; s < 40; s++) all.addAll(dealt(s));
        int clashes = 0, plains = 0;
        java.util.Map<LandForm.Kind, Integer> count = new java.util.EnumMap<>(LandForm.Kind.class);
        for (int i = 0; i < all.size(); i++) {
            count.merge(all.get(i).form(), 1, Integer::sum);
            if (all.get(i).form() == LandForm.Kind.PLAIN) plains++;
            for (int k = Math.max(0, i - 4); k < i; k++)
                if (all.get(k).form() == all.get(i).form() && all.get(k).look().equals(all.get(i).look())) clashes++;
        }
        check("no two of five planets in a row share a land form and a look: " + clashes, clashes == 0);
        check("about one planet in five keeps plain ground: " + plains + " of " + all.size(), plains > all.size() * 0.12 && plains < all.size() * 0.3);
        check("every form is dealt: " + count, count.size() == LandForm.Kind.values().length);
        long t = System.nanoTime();
        for (int s = 0; s < 20; s++) dealt(100 + s);
        double each = (System.nanoTime() - t) / 1e6 / 100;
        System.out.printf("Land forms: rolling takes %.0f ms a planet%n", each);
    }

    /** A star's planets as a galaxy deals them, its place in the order being its number. */
    private static List<RolledPlanet> dealt(int star) {
        List<RolledPlanet> out = new ArrayList<>();
        for (int i = 0; i < 5; i++) out.add(PlanetRoller.roll(star * 1000L + i, Climate.values()[Math.min(3, i)], out, star));
        return out;
    }

    /** A chunk's heights. */
    private static double[] chunk(Ground g, int cx, int cz) {
        double[] out = new double[256];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) out[x * 16 + z] = g.height(cx * 16 + x, cz * 16 + z);
        return out;
    }

    private static List<RolledPlanet> star(int star) {
        List<RolledPlanet> out = new ArrayList<>();
        for (int i = 0; i < 5; i++) out.add(PlanetRoller.roll(star * 1000L + i, Climate.values()[Math.min(3, i)], out));
        return out;
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}

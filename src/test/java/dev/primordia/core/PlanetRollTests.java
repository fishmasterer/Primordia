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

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
        stars();
        System.out.println("Planet roll tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** A thing is built by every chunk it reaches, and only the eight round its own are asked. */
    private static void shapes() {
        // The largest each shape is ever asked for.
        Map<Shape, Integer> largest = new EnumMap<>(Shape.class);
        for (int i = 0; i < PlanetRoller.looks(); i++)
            for (var t : PlanetRoller.ofLook(i, 5).script().dressing().things()) largest.merge(t.shape(), t.max(), Math::max);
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
                for (var t : p.script().dressing().things()) dead &= t.shape().lifeless() || t.body().contains("amethyst");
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
        check("every kind turns up: " + kinds, kinds.size() == 8);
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

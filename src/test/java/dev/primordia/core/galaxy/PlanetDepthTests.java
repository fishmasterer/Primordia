package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.Rise;
import dev.primordia.core.wild.GiantLoop;
import dev.primordia.core.wild.PlanetNatives;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Caves of a planet's own, and the land that hangs over its land (docs/planet-depth.md). */
public final class PlanetDepthTests {
    private static int passed, failed;

    public static void main(String[] args) {
        styles();
        shapes();
        planets();
        System.out.println("Planet depth tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }

    private static void styles() {
        Map<PlanetDepth.Style, Integer> n = new EnumMap<>(PlanetDepth.Style.class);
        for (long seed = 0; seed < 600; seed++) {
            PlanetDepth d = PlanetDepth.roll(seed);
            check("the same seed has the same caves", d.equals(PlanetDepth.roll(seed)));
            n.merge(d.caves().style(), 1, Integer::sum);
        }
        check("every style turns up about as often: " + n, n.size() == PlanetDepth.Style.values().length && n.values().stream().allMatch(c -> c > 60));
        PlanetDepth.Caves c = PlanetDepth.PLAIN.caves();
        check("plain caves are bent by nothing", c.halls() == 0 && c.tunnels() == 0 && c.mouths() == 0 && c.threads() == 0 && c.wide() == 1 && c.tall() == 1);
    }

    /** A piece keeps inside its own bounds, is there at all, and hangs over open air. */
    private static void shapes() {
        for (Rise.Kind kind : Rise.Kind.values()) for (int radius : new int[]{12, 20, 38}) for (long seed = 1; seed < 7; seed++) {
            Rise r = new Rise(kind, 40, -70, 60, kind == Rise.Kind.ISLE ? 130 : 66 + 14 + radius * 2 / 3, radius, seed * 0.5, seed * 7919);
            int solid = 0, out = 0, hung = 0, more = r.reach() + 8, lifted = 0;
            for (int x = r.x() - more; x <= r.x() + more; x++) for (int z = r.z() - more; z <= r.z() + more; z++) {
                boolean over = false, column = false;
                for (int y = r.roof() + 12; y >= r.foot() - 12; y--) {
                    boolean in = r.solid(x, y, z);
                    // The bounds are not only what solid() cuts off at: the shape itself must end before them.
                    if (in && (y == r.foot() && kind == Rise.Kind.ISLE || y == r.roof() || Math.hypot(x - r.x(), z - r.z()) > r.reach() - 0.5)) out++;
                    if (in) solid++;
                    if (!in && over && !column) column = true;
                    over |= in;
                }
                if (column) hung++;
                if (r.solid(x, r.base() + 6, z)) lifted++;
            }
            String what = kind + " " + radius + ", seed " + seed;
            check(what + " is there: " + solid, solid > radius * radius);
            check(what + " ends inside its bounds: " + out, out == 0);
            check(what + " has land over open air: " + hung, hung > radius * 3);
            check(what + " stands on the ground, or is an isle: " + lifted, kind == Rise.Kind.ISLE == (lifted == 0));
        }
    }

    private static void planets() {
        Map<Rise.Kind, Integer> kinds = new EnumMap<>(Rise.Kind.class);
        int planets = 0, risen = 0, seen = 0, few = 0;
        Galaxy g = Galaxy.generate(99, 100);
        for (int i = 0; i < 16; i++) {
            Star star = g.stars().get(i * 6 + 1);
            List<PlanetRecipe> rolled = StarPlanets.roll(star);
            for (int k = 0; k < rolled.size(); k++) {
                PlanetRecipe r = rolled.get(k);
                planets++;
                check(r.name() + " has a depth", r.deep().isPresent());
                List<Rise> rises = r.depth().rises();
                var kind = PlanetRises.kind(PlanetCharacters.turn(star, StarSystem.of(star).worlds().get(k).stub().index()));
                check(r.name() + " has what it is dealt", kind.isPresent() || rises.isEmpty());
                if (kind.isEmpty()) continue;
                risen++;
                kinds.merge(kind.get(), 1, Integer::sum);
                Set<Rise.Kind> has = EnumSet.noneOf(Rise.Kind.class);
                for (Rise x : rises) has.add(x.kind());
                check(r.name() + " has one kind", has.size() <= 1);
                if (rises.size() < 5) few++;
                var pad = r.script().pads().getFirst();
                if (rises.stream().anyMatch(x -> Math.hypot(x.x() - pad.x(), x.z() - pad.z()) < 260)) seen++;
                check(r.name() + " is laid the same every time", rises.equals(PlanetRises.lay(r, kind.get())));
                GiantLoop giant = r.character().giant() && PlanetNatives.giant(r).isPresent() ? GiantLoop.of(r) : null;
                for (Rise x : rises) {
                    check(x + " is clear of all there is", PlanetRises.clear(r, giant, rises.stream().filter(o -> o != x).toList(), x));
                    for (var p : r.script().pads()) for (int a = 0; a < 16; a++)
                        check("no rise is over a pad", !x.covers(p.x() + Math.cos(a) * p.radius(), p.z() + Math.sin(a) * p.radius()));
                }
            }
        }
        System.out.println("Rises: " + risen + " of " + planets + " planets, " + kinds + ", " + few + " with few, " + seen + " in sight of the first pad");
        check("some planets have each kind, and most have none", kinds.size() == 3 && risen * 2 < planets);
        check("nearly all that are dealt some have plenty: " + few + " of " + risen, few * 4 <= risen);
        check("and you see one from the pad: " + seen + " of " + risen, seen * 4 >= risen * 3);
    }
}

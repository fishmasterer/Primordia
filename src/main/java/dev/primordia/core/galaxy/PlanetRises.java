package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.Rise;
import dev.primordia.core.wild.GiantLoop;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Where a planet's {@link Rise}s stand (docs/planet-depth.md). Laid last of all while a planet is rolled, clear of its pads,
 * finds, lair, people and its giant's walk, so nothing that reads the ground's height ever has land over it.
 */
public final class PlanetRises {
    private PlanetRises() {}

    /** Out of so many planets in the order a pilot meets them, three have rises: one of each kind. */
    static final int ROUND = 8;
    /** How many groups they stand in, and how many are in one. */
    static final int GROUPS = 7, FEWEST = 3, MOST = 6;
    /** How far they keep from a pad's edge (a ship lands beside one that is taken), a find, the lair, a home, the giant's line and one another. */
    static final int FROM_PAD = 45, FROM_SITE = 14, FROM_LAIR = 40, FROM_PLACE = 24, FROM_GIANT = 14, APART = 8;
    /** How high an isle floats over the highest ground under it, to the lowest of its rock. */
    static final int LOW = 16, HIGH = 44;

    /** What kind a planet is dealt, by its place in the order pilots meet planets. */
    public static Optional<Rise.Kind> kind(long place) {
        return switch ((int) Math.floorMod(place, (long) ROUND)) {
            case 1 -> Optional.of(Rise.Kind.ISLE);
            case 4 -> Optional.of(Rise.Kind.ARCH);
            case 6 -> Optional.of(Rise.Kind.TABLE);
            default -> Optional.empty();
        };
    }

    /** The planet with a depth of its own: its caves, and any rises its place deals it. */
    static PlanetRecipe deepen(PlanetRecipe planet, long place) {
        PlanetDepth depth = PlanetDepth.roll(planet.seed());
        return planet.withDepth(kind(place).map(k -> depth.with(lay(planet, k))).orElse(depth));
    }

    /** A planet's rises of one kind: in groups, the first of them in sight of the first pad. */
    public static List<Rise> lay(PlanetRecipe planet, Rise.Kind kind) {
        SplittableRandom r = new SplittableRandom(planet.seed() ^ 0x7137449123EF65CDL);
        Ground ground = new Ground(planet.script());
        GiantLoop giant = planet.character().giant() && dev.primordia.core.wild.PlanetNatives.giant(planet).isPresent() ? GiantLoop.of(planet) : null;
        List<Rise> out = new ArrayList<>();
        var pad = planet.script().pads().getFirst();
        for (int g = 0; g < GROUPS; g++) {
            double a = r.nextDouble() * Math.PI * 2, far = g == 0 ? 130 + r.nextInt(50) : 0;
            int gx = g == 0 ? (int) (pad.x() + StrictMath.cos(a) * far) : r.nextInt(-720, 721), gz = g == 0 ? (int) (pad.z() + StrictMath.sin(a) * far) : r.nextInt(-720, 721);
            int want = FEWEST + r.nextInt(MOST - FEWEST + 1), spread = 60;
            for (int tries = 0, laid = 0; tries < 60 && laid < want; tries++) {
                int reach = spread + tries * 2, x = gx + r.nextInt(-reach, reach + 1), z = gz + r.nextInt(-reach, reach + 1);
                Rise one = one(planet, ground, kind, x, z, r);
                if (one == null || !clear(planet, giant, out, one)) continue;
                out.add(one);
                laid++;
            }
        }
        return out;
    }

    /** One about a spot, made to fit the ground there; null if it doesn't. */
    private static Rise one(PlanetRecipe planet, Ground ground, Rise.Kind kind, int x, int z, SplittableRandom r) {
        double size = r.nextDouble(), turn = r.nextDouble() * Math.PI;
        long seed = r.nextLong();
        int up = r.nextInt(100);
        int radius = switch (kind) {
            case ISLE -> 12 + (int) (size * size * 28);
            case ARCH -> 13 + (int) (size * 13);
            case TABLE -> 10 + (int) (size * 13);
        };
        double low = 1e9, high = -1e9;
        // An arch is looked at where its feet stand and along the way between; the others over all they cover.
        for (int i = -2; i <= 2; i++) for (int k = -2; k <= 2; k++) {
            int px, pz;
            if (kind == Rise.Kind.ARCH) {
                px = (int) (x + StrictMath.cos(turn) * radius * i / 2 - StrictMath.sin(turn) * k * 2);
                pz = (int) (z + StrictMath.sin(turn) * radius * i / 2 + StrictMath.cos(turn) * k * 2);
            } else {
                px = x + i * radius / 2;
                pz = z + k * radius / 2;
            }
            if (ground.field().fill(px, pz) != null) return null; // a lake is filled by the ground's height
            double h = ground.height(px, pz);
            low = Math.min(low, h);
            high = Math.max(high, h);
        }
        boolean wet = !planet.fluid().equals("minecraft:air");
        int base = (int) Math.floor(low), deck = (int) Math.ceil(wet ? Math.max(high, planet.seaLevel()) : high);
        if (high - low > 45) return null; // over a cliff, what is open ground beneath it can't be told from a cave
        if (kind != Rise.Kind.ISLE && (high - low > (kind == Rise.Kind.ARCH ? 14 : 10) || wet && low < planet.seaLevel() - 14)) return null;
        int top = switch (kind) {
            case ISLE -> deck + LOW + up * (HIGH - LOW) / 100 + 12 + radius * 3 / 5;
            case ARCH -> deck + 14 + radius * 2 / 3 + up / 12;
            case TABLE -> deck + 14 + radius / 2 + up / 10;
        };
        if (top > Rise.ROOF || base < -50) return null;
        return new Rise(kind, x, z, base, top, radius, turn, seed);
    }

    /** Whether one keeps off everything that wants open ground, and off the others. */
    static boolean clear(PlanetRecipe planet, GiantLoop giant, List<Rise> others, Rise r) {
        int reach = r.reach();
        if (Math.max(Math.abs(r.x()), Math.abs(r.z())) + reach > PlanetRecipe.EDGE - 20) return false;
        for (var p : planet.script().pads()) if (Math.hypot(p.x() - r.x(), p.z() - r.z()) < p.radius() + p.ease() + FROM_PAD + reach) return false;
        for (Site s : planet.sites()) if (s.covers(r.x(), r.z(), FROM_SITE + reach)) return false;
        if (planet.life().apex() && Math.hypot(planet.life().lairX() - r.x(), planet.life().lairZ() - r.z()) < FROM_LAIR + reach) return false;
        if (planet.character().people().isPresent())
            for (var p : planet.character().people().get().places()) if (Math.hypot(p.x() - r.x(), p.z() - r.z()) < p.size() + FROM_PLACE + reach) return false;
        for (Rise o : others) if (Math.hypot(o.x() - r.x(), o.z() - r.z()) < o.reach() + reach + APART) return false;
        return giant == null || giant.from(r.x(), r.z()) >= FROM_GIANT + reach;
    }
}

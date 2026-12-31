package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.voyage.headquarters.HqPlan.Box;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * Where a capital city stands on its empire's home world, and which way its landing field lies. It takes three times the
 * ground of any other city there, and the land is made level under it, so the land's own shape is asked first: from the
 * planet's recipe alone, as {@code PeoplePlaces} does for cities.
 */
public final class CapitalSites {
    private CapitalSites() {}

    /** @param turn quarter turns clockwise from the way a plan is drawn, with its field to the south */
    public record Spot(int x, int z, int turn) {}

    /** In blocks: how much of the land may differ from its middle height where a city already stands, for nine tenths of it. */
    public static final int UNEVEN = 16;
    /** As level as this and no better place is looked for. */
    private static final double LEVEL = 6;
    private static final int TRIES = 600, STEP = 16;
    /** In blocks: from the middle of the world at most, and from a landing pad, a site's edge and the lair at least. */
    private static final int FROM_MIDDLE = 700, FROM_PAD = 40, FROM_SITE = 32, FROM_LAIR = 100;
    /** The share of its ground that may be under water: that much is filled in. */
    private static final double WET = 0.15;

    /** The best place on a world nobody has come to yet: the most level of a few hundred. */
    public static Optional<Spot> best(PlanetRecipe planet, long seed) {
        Random r = new Random(new SplittableRandom(seed ^ 0x4341504954414CL).nextLong());
        Ground ground = new Ground(planet.script());
        Spot best = null;
        double least = UNEVEN;
        for (int i = 0; i < TRIES && least > LEVEL; i++) {
            Spot s = new Spot(r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, r.nextInt(4));
            double u = clear(planet, s) ? uneven(planet, ground, s) : Double.MAX_VALUE;
            if (u > least || u == least && best != null) continue;
            best = s;
            least = u;
        }
        return Optional.ofNullable(best);
    }

    /** The ways a capital may face where a city already stands, the most level first; empty when it has no room there. */
    public static List<Spot> at(PlanetRecipe planet, int x, int z) {
        Ground ground = new Ground(planet.script());
        double[] uneven = new double[4];
        return IntStream.range(0, 4).mapToObj(t -> new Spot(x, z, t)).filter(s -> clear(planet, s) && (uneven[s.turn()] = uneven(planet, ground, s)) <= UNEVEN)
                .sorted(Comparator.comparingDouble(s -> uneven[s.turn()])).toList();
    }

    /** The height its square is laid at: the middle of the land's heights there. */
    public static int height(PlanetRecipe planet, Spot s) {
        double[] h = heights(new Ground(planet.script()), s);
        return (int) Math.floor(h[h.length / 2]);
    }

    /** How far a spot is from its ground, 0 within it. */
    private static double far(Box b, double x, double z) {
        return Math.hypot(Math.max(0, Math.max(b.x0() - x, x - b.x1())), Math.max(0, Math.max(b.z0() - z, z - b.z1())));
    }

    private static boolean clear(PlanetRecipe planet, Spot s) {
        if (Math.hypot(s.x(), s.z()) > FROM_MIDDLE) return false;
        Box b = HqPlan.CITY.turned(s.turn()).moved(s.x(), 0, s.z());
        for (var pad : planet.script().pads()) if (far(b, pad.x(), pad.z()) < FROM_PAD) return false;
        for (Site at : planet.sites()) if (far(b, at.x(), at.z()) < FROM_SITE + at.kind().radius) return false;
        return !planet.life().apex() || far(b, planet.life().lairX(), planet.life().lairZ()) >= FROM_LAIR;
    }

    private static double[] heights(Ground ground, Spot s) {
        Box b = HqPlan.CITY.turned(s.turn()).moved(s.x(), 0, s.z());
        int across = (b.x1() - b.x0()) / STEP + 1, deep = (b.z1() - b.z0()) / STEP + 1;
        double[] h = new double[across * deep];
        for (int i = 0; i < h.length; i++) h[i] = ground.height(b.x0() + i / deep * STEP, b.z0() + i % deep * STEP);
        Arrays.sort(h);
        return h;
    }

    /** How far nine tenths of the land there are from its middle height at most; a very long way where it is too wet. */
    private static double uneven(PlanetRecipe planet, Ground ground, Spot s) {
        Box b = HqPlan.CITY.turned(s.turn()).moved(s.x(), 0, s.z());
        double[] h = heights(ground, s);
        boolean fluid = !planet.fluid().equals("minecraft:air");
        int wet = 0;
        for (double y : h) if (fluid && y <= planet.seaLevel() + 1) wet++;
        for (int x = b.x0(); x <= b.x1(); x += STEP) for (int z = b.z0(); z <= b.z1(); z += STEP) if (ground.field().fill(x, z) != null) wet++;
        double middle = h[h.length / 2];
        if (wet > h.length * WET || fluid && middle <= planet.seaLevel() + 1) return Double.MAX_VALUE;
        double[] off = Arrays.stream(h).map(y -> Math.abs(y - middle)).sorted().toArray();
        return off[off.length * 9 / 10];
    }
}

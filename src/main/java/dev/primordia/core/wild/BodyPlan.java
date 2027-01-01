package dev.primordia.core.wild;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.SplittableRandom;

/**
 * A hand-made body plan for wild life, like the creature set a designer would author: the spine's profile and
 * how many legs and extras it carries. Bodies are a little longer since the part redesign, so heads read smaller
 * against them. A biome's species each get a different plan and are then dressed in that
 * biome's parts and colours, so the few species living side by side read as different animals, not recolours.
 *
 * @param radii      body radius at evenly spaced points from tail (first) to head (last)
 * @param pitches    spine bend in degrees at the same points
 * @param minLength  shortest spine length
 * @param maxLength  longest spine length
 * @param minPairs   fewest leg pairs
 * @param maxPairs   most leg pairs
 * @param swimChance chance to go legless and finned when a fin is native to the biome
 * @param extraChance chance for each native wing, detail and arm to be carried
 * @param minScale   smallest part scale
 * @param maxScale   largest part scale
 */
public record BodyPlan(String name, double[] radii, double[] pitches, double minLength, double maxLength,
                       int minPairs, int maxPairs, double swimChance, double extraChance, double minScale, double maxScale) {

    public static final List<BodyPlan> ALL = List.of(
            // Long and low, three pairs of legs: a lizard or centipede.
            new BodyPlan("crawler", new double[]{0.08, 0.18, 0.26, 0.26, 0.22, 0.18}, new double[]{0, -3, 0, 0, 3, 6},
                    1.9, 2.6, 3, 3, 0.3, 0.5, 0.8, 1.0),
            // Short, tall and upright on one pair of legs: a bird or small theropod.
            new BodyPlan("runner", new double[]{0.1, 0.26, 0.34, 0.2}, new double[]{-10, -25, 40, 70},
                    1.0, 1.4, 1, 1, 0.1, 0.6, 1.0, 1.3),
            // Deep barrel body on two pairs of legs: a cow or deer.
            new BodyPlan("grazer", new double[]{0.2, 0.42, 0.5, 0.4, 0.24}, new double[]{0, -5, 0, 5, 15},
                    1.6, 2.1, 2, 2, 0.1, 0.5, 0.9, 1.15),
            // Slim and straight: an eel or otter, happiest in the water.
            new BodyPlan("swimmer", new double[]{0.08, 0.18, 0.24, 0.24, 0.18}, new double[]{0, 0, 0, 0, 0},
                    1.7, 2.4, 1, 2, 0.9, 0.6, 0.8, 1.1),
            // Round and short: a frog or bird chick.
            new BodyPlan("hopper", new double[]{0.3, 0.5, 0.42, 0.26}, new double[]{20, 30, 35, 40},
                    0.7, 1.0, 1, 2, 0.2, 0.4, 0.9, 1.2),
            // Broad and heavy, built for armour: a tortoise or ankylosaur.
            new BodyPlan("tank", new double[]{0.25, 0.55, 0.6, 0.48, 0.28}, new double[]{0, 0, -5, 0, 5},
                    1.6, 2.1, 2, 3, 0.1, 0.9, 0.9, 1.1),
            // Tiny and quick: a mouse or beetle.
            new BodyPlan("critter", new double[]{0.1, 0.18, 0.2, 0.15}, new double[]{0, 0, 5, 10},
                    0.6, 0.9, 2, 3, 0.2, 0.4, 0.6, 0.85),
            // Low-slung hunter with a long tail and a level head: a big cat or raptor on four legs.
            new BodyPlan("stalker", new double[]{0.05, 0.1, 0.2, 0.3, 0.3, 0.24}, new double[]{6, 3, 0, -3, 0, 4},
                    1.8, 2.3, 2, 2, 0.15, 0.6, 0.9, 1.15),
            // A deep body with a long neck raised high: a giraffe or sauropod.
            new BodyPlan("longneck", new double[]{0.1, 0.34, 0.46, 0.36, 0.16, 0.13}, new double[]{-4, 0, 0, 15, 45, 60},
                    1.9, 2.5, 2, 2, 0.05, 0.4, 0.95, 1.15),
            // Massive chest and shoulders over a small rump, head low and forward: a gorilla or bison.
            new BodyPlan("brute", new double[]{0.16, 0.34, 0.56, 0.6, 0.32}, new double[]{-5, 5, 15, 18, 5},
                    1.1, 1.5, 1, 2, 0.05, 0.8, 1.0, 1.25),
            // A big round abdomen behind a small body, on many legs: a spider or tick.
            new BodyPlan("skitter", new double[]{0.3, 0.38, 0.26, 0.2, 0.18}, new double[]{-12, 0, 0, 2, 6},
                    0.9, 1.3, 3, 3, 0.05, 0.5, 0.7, 0.95),
            // A light, tall body on long legs with a short tail and an alert head: a deer or emu.
            new BodyPlan("strider", new double[]{0.08, 0.22, 0.28, 0.24, 0.16}, new double[]{-10, -5, 5, 30, 45},
                    1.1, 1.5, 1, 2, 0.05, 0.6, 1.05, 1.3),
            // From here on: plans only the species of worlds begun in 0.50.0 or later take (WildPool.plans). They have no body
            // sculpted for them: each is a new shape for bodies there already were (WildDesigns.kitsOf).
            // Low and broad, with a long tail carried straight up behind it: a scorpion.
            new BodyPlan("stinger", new double[]{0.07, 0.11, 0.24, 0.32, 0.3, 0.22}, new double[]{-104, -112, -30, 0, 2, 6},
                    1.5, 1.85, 3, 3, 0.0, 0.5, 0.85, 1.05),
            // Hindquarters level and the front half reared up, head held high over them: a mantis or a frilled lizard.
            new BodyPlan("rearer", new double[]{0.08, 0.2, 0.28, 0.24, 0.16, 0.14}, new double[]{-6, 4, 40, 100, 100, 40},
                    1.2, 1.55, 2, 2, 0.05, 0.6, 0.8, 1.0),
            // A high arched back over long legs, the neck dipping and rising again: a camel.
            new BodyPlan("humpback", new double[]{0.1, 0.3, 0.52, 0.42, 0.2, 0.17}, new double[]{-40, -30, 10, 40, 70, 10},
                    1.7, 2.2, 2, 2, 0.05, 0.4, 1.0, 1.2),
            // A great head and a deep chest level over two legs, balanced by a heavy tail: a tyrant lizard.
            new BodyPlan("tyrant", new double[]{0.05, 0.12, 0.24, 0.4, 0.42, 0.34}, new double[]{8, 4, 0, 0, 14, -12},
                    1.8, 2.3, 1, 1, 0.0, 0.7, 1.05, 1.3));

    /** How many plans there were before 0.50.0: the first of {@link #ALL}, which the species of older worlds are drawn from. */
    public static final int FIRST = 12;

    /**
     * The plan (index into {@link #ALL}) of a biome's species number {@code index}: a per-world, per-biome shuffle,
     * so the species living side by side never share a plan.
     */
    public static int forSpecies(long worldSeed, String biomeId, int index) {
        List<Integer> plans = new ArrayList<>();
        for (int i = 0; i < FIRST; i++) plans.add(i);
        Collections.shuffle(plans, new Random(new SplittableRandom(worldSeed ^ biomeId.hashCode()).nextLong()));
        return plans.get(Math.floorMod(index, plans.size()));
    }

    /**
     * The plan of a biome's species number {@code index} in a world whose species are drawn from {@code era}: as the world was
     * begun, so an older one keeps the plans it had, and a newer one has those added since among them.
     */
    public static int forSpecies(long worldSeed, String biomeId, int index, Climate climate, Land land, WildPool era) {
        if (era.plans() == FIRST || climate.isNether()) return forSpecies(worldSeed, biomeId, index, climate, land);
        List<Integer> plans = new ArrayList<>(java.util.stream.IntStream.range(0, era.plans()).boxed().toList());
        if (land != null) return inLand(worldSeed ^ biomeId.hashCode(), plans, land, era).get(Math.floorMod(index, plans.size()));
        Collections.shuffle(plans, new Random(new SplittableRandom(worldSeed ^ biomeId.hashCode()).nextLong()));
        return plans.get(Math.floorMod(index, plans.size()));
    }

    /**
     * As {@link #forSpecies(long, String, int, Climate)}, in a {@link Land}: still a per-world, per-biome order in which no
     * two species share a plan, but drawn by how well each plan suits the land ({@link Land#likes(BodyPlan)}), so the
     * first few species of a snowfield are the plans that have a furred body. A plan the land has no use for comes last.
     */
    public static int forSpecies(long worldSeed, String biomeId, int index, Climate climate, Land land) {
        if (land == null || climate.isNether()) return forSpecies(worldSeed, biomeId, index, climate);
        return inLand(worldSeed ^ biomeId.hashCode(), java.util.stream.IntStream.range(0, FIRST).boxed().toList(), land)
                .get(Math.floorMod(index, FIRST));
    }

    /** {@code plans} (indexes into {@link #ALL}) in a seeded order weighted by how well each suits the land. */
    public static List<Integer> inLand(long seed, List<Integer> plans, Land land) {
        return inLand(seed, plans, land, WildPool.FIRST);
    }

    /** As {@link #inLand(long, List, Land)}, by the bodies each plan has in a world whose species are drawn from {@code era}. */
    public static List<Integer> inLand(long seed, List<Integer> plans, Land land, WildPool era) {
        SplittableRandom r = new SplittableRandom(seed);
        List<double[]> keyed = new ArrayList<>();
        for (int i : plans) {
            double w = land.likes(ALL.get(i), era), u = r.nextDouble();
            keyed.add(new double[]{i, w <= 0 ? u - 1 : Math.pow(u, 1 / w)}); // weighted sampling without replacement
        }
        keyed.sort((a, b) -> Double.compare(b[1], a[1]));
        List<Integer> out = new ArrayList<>();
        for (double[] k : keyed) out.add((int) k[0]);
        return out;
    }

    /**
     * As {@link #forSpecies(long, String, int)}, but a Nether climate keeps to its own few plans (crimson species
     * are heavy and low, warped ones tall and thin), shuffled per world so the order of species still varies.
     */
    public static int forSpecies(long worldSeed, String biomeId, int index, Climate climate) {
        if (!climate.isNether()) return forSpecies(worldSeed, biomeId, index);
        List<Integer> plans = new ArrayList<>();
        for (String name : climate.plans()) {
            for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).name().equals(name)) plans.add(i);
        }
        Collections.shuffle(plans, new Random(new SplittableRandom(worldSeed ^ biomeId.hashCode()).nextLong()));
        return plans.get(Math.floorMod(index, plans.size()));
    }
}

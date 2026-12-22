package dev.primordia.core.wild;

import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.look.CreatureLook;

import java.util.List;

/**
 * A body plan found only on other planets: upright walkers, apes and monkeys, centaurs, crabs and stranger things. Where
 * a {@link BodyPlan} is a spine that legs are added under, this places every limb, so arms hang from shoulders and an
 * upright body stands on its hips.
 *
 * @param spine  {t, radius, pitch} from tail to head; a pitch of 120 stands the spine straight up there, and 0 levels it
 * @param length of the spine, in blocks
 * @param legs   where along the spine each pair of legs joins
 * @param legLong how long its legs are, against the part as drawn
 * @param legWide how thick
 * @param arms   where each pair of arms joins; empty for none
 * @param armLong how long its arms are
 * @param tail   whether it has one
 * @param kin    which ways of life suit it, and at what gravity
 */
public record AlienBody(String name, double[][] spine, double length, BodyBuild build, double[] legs, double legLong, double legWide,
                        double[] arms, double armLong, boolean tail, Kin kin) {
    /** @param light whether it could stand up under light gravity, and heavy under heavy */
    public record Kin(boolean prey, boolean hunter, boolean light, boolean heavy) {}

    private static final double[] NONE = {};
    private static final double UP = 120;

    public static final List<AlienBody> ALL = List.of(
            // Upright on two legs, arms at its sides: a true biped.
            new AlienBody("walker", new double[][]{{0, 0.01, UP}, {0.1, 0.24, UP}, {0.35, 0.2, UP}, {0.62, 0.27, UP}, {0.8, 0.12, 110}, {0.9, 0.2, 20}, {1, 0.2, 0}},
                    1.25, new BodyBuild(0.72, 0.95, 1.1), new double[]{0.12}, 1.25, 0.9, new double[]{0.64}, 1.15, false, new Kin(true, true, true, false)),
            // Very tall and thin, small-headed, long in every limb.
            new AlienBody("gangler", new double[][]{{0, 0.01, UP}, {0.1, 0.15, UP}, {0.35, 0.13, UP}, {0.62, 0.18, 112}, {0.8, 0.08, UP}, {0.9, 0.15, 30}, {1, 0.12, 0}},
                    1.6, new BodyBuild(0.8, 0.9, 1.15), new double[]{0.1}, 1.7, 0.7, new double[]{0.66}, 1.7, false, new Kin(true, true, true, false)),
            // Leaning on its knuckles: a huge chest, long thick arms, short legs and no tail.
            new AlienBody("ape", new double[][]{{0, 0.01, 86}, {0.12, 0.3, 88}, {0.35, 0.34, 90}, {0.62, 0.46, 84}, {0.8, 0.26, 40}, {0.9, 0.26, 0}, {1, 0.24, -10}},
                    1.3, new BodyBuild(0.85, 0.9, 1.05), new double[]{0.14}, 0.75, 1.35, new double[]{0.66}, 1.2, false, new Kin(true, true, false, true)),
            // Light and long-tailed, sitting up on its haunches with its hands free.
            new AlienBody("monkey", new double[][]{{0, 0.07, 60}, {0.12, 0.15, 90}, {0.35, 0.16, 98}, {0.62, 0.18, 98}, {0.8, 0.09, 80}, {0.9, 0.2, 10}, {1, 0.18, 0}},
                    1.0, new BodyBuild(0.95, 1.2, 1.15), new double[]{0.16}, 0.95, 0.8, new double[]{0.64}, 1.1, true, new Kin(true, false, true, true)),
            // Four legs under a level body, and a second body standing up at the front of it.
            new AlienBody("centaur", new double[][]{{0, 0.1, 0}, {0.1, 0.26, 0}, {0.3, 0.28, 0}, {0.48, 0.28, 95}, {0.62, 0.24, UP}, {0.8, 0.12, 112}, {0.9, 0.18, 15}, {1, 0.18, 0}},
                    2.2, new BodyBuild(0.95, 0.95, 1.1), new double[]{0.12, 0.42}, 1.15, 0.9, new double[]{0.68}, 1.1, true, new Kin(true, true, true, true)),
            // Wide, flat and low, with legs all round and arms held out in front.
            new AlienBody("crab", new double[][]{{0, 0.01, 0}, {0.15, 0.42, 0}, {0.4, 0.56, 0}, {0.65, 0.5, 0}, {0.85, 0.2, 0}, {0.92, 0.2, 0}, {1, 0.18, 0}},
                    1.05, new BodyBuild(0.55, 1.1, 0.75), new double[]{0.18, 0.42, 0.66}, 1.0, 0.8, new double[]{0.8}, 1.2, false, new Kin(true, true, false, true)),
            // A small body slung high between long thin legs.
            new AlienBody("harvester", new double[][]{{0, 0.01, 0}, {0.15, 0.24, 10}, {0.45, 0.28, 0}, {0.7, 0.2, 0}, {0.85, 0.1, 40}, {0.92, 0.15, 0}, {1, 0.13, 0}},
                    0.9, new BodyBuild(1.0, 1.0, 1.0), new double[]{0.2, 0.45, 0.68}, 1.8, 0.55, NONE, 1, false, new Kin(true, false, true, false)),
            // Rearing up like a cobra from a heavy coil of a tail.
            new AlienBody("rearer", new double[][]{{0, 0.1, 0}, {0.2, 0.2, 0}, {0.36, 0.26, 70}, {0.6, 0.24, UP}, {0.8, 0.16, 105}, {0.9, 0.2, 0}, {1, 0.18, -10}},
                    2.2, new BodyBuild(0.8, 1.15, 0.9), new double[]{0.3}, 0.8, 1.0, new double[]{0.7}, 1.0, true, new Kin(false, true, true, true)));

    public static java.util.Optional<AlienBody> of(String name) {
        return ALL.stream().filter(b -> b.name().equals(name)).findFirst();
    }

    /** An ape or a monkey, which has hands, flat feet and a flat face whatever else its planet wears. */
    public boolean primate() { return name.equals("ape") || name.equals("monkey"); }

    /** Whether it stands up, so that its arms hang at its sides. */
    public boolean upright() { return !name.equals("crab") && !name.equals("harvester"); }

    public AlienBody {
        if (!tail != spine[0][1] < CreatureLook.NO_TAIL) throw new IllegalArgumentException(name + ": a body with no tail starts at nothing");
    }
}

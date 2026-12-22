package dev.primordia.core.wild;

import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.look.CreatureLook;

import java.util.List;

/**
 * A kind of creature found only on other planets: upright walkers, apes and monkeys, centaurs and stranger things.
 * Where a {@link BodyPlan} is a spine that parts are dealt onto, this is composed whole: every limb is placed, so arms
 * hang from shoulders and an upright body stands on its hips, and only parts that look right on it are in its
 * {@link Looks}. Adding one: look at it with every part it lists before it goes in.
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
                        double[] arms, double armLong, boolean tail, Kin kin, Looks looks) {
    /** @param light whether it could stand up under light gravity, and heavy under heavy */
    public record Kin(boolean prey, boolean hunter, boolean light, boolean heavy) {}

    /**
     * The parts that look right on it, one of each worn.
     *
     * @param plants   mouths for a plant eater, and meat for a hunter
     * @param standout its one showy piece; an empty name leaves it bare
     * @param mouth    the size of its mouth, and eye of its eyes, to fit its face
     */
    public record Looks(List<String> legs, List<String> arms, List<String> plants, List<String> meat, List<String> eyes, List<String> standout,
                        double mouth, double eye) {}

    private static final double[] NONE = {};
    private static final double UP = 120;

    public static final List<AlienBody> ALL = List.of(
            // Upright on two legs, arms at its sides: a true biped.
            new AlienBody("walker", new double[][]{{0, 0.01, UP}, {0.1, 0.2, UP}, {0.35, 0.18, UP}, {0.62, 0.23, UP}, {0.8, 0.11, 110}, {0.9, 0.19, 20}, {1, 0.19, 0}},
                    1.25, new BodyBuild(0.72, 0.9, 1.1), new double[]{0.12}, 1.25, 0.8, new double[]{0.66}, 1.1, false, new Kin(true, true, true, false),
                    new Looks(List.of("leg_flatfoot", "leg_hoof"), List.of("arm_hand"), List.of("mouth_small", "mouth_muzzle"), List.of("mouth_grin", "mouth_tendrils"),
                            List.of("eyes_dot", "eyes_almond"), List.of("detail_horns", "ears_side", ""), 0.85, 0.8)),
            // Very tall and thin, small-headed, long in every limb.
            new AlienBody("gangler", new double[][]{{0, 0.01, UP}, {0.1, 0.13, UP}, {0.35, 0.11, UP}, {0.62, 0.16, 114}, {0.8, 0.07, UP}, {0.9, 0.14, 25}, {1, 0.12, 0}},
                    1.5, new BodyBuild(0.8, 0.95, 1.2), new double[]{0.1}, 1.6, 0.6, new double[]{0.68}, 1.5, false, new Kin(true, true, true, false),
                    new Looks(List.of("leg_flatfoot", "leg_shard"), List.of("arm_hand", "arm_tentacle"), List.of("mouth_small"), List.of("mouth_ring", "mouth_petals"),
                            List.of("eyes_almond"), List.of("", "back_crystals"), 0.7, 0.9)),
            // Leaning on its knuckles: a huge chest, long thick arms, short legs and no tail.
            new AlienBody("ape", new double[][]{{0, 0.01, 80}, {0.12, 0.26, 80}, {0.35, 0.3, 84}, {0.62, 0.4, 78}, {0.8, 0.24, 40}, {0.9, 0.24, 0}, {1, 0.23, -8}},
                    1.3, new BodyBuild(0.85, 0.85, 1.05), new double[]{0.14}, 0.8, 1.2, new double[]{0.68}, 1.1, false, new Kin(true, true, false, true),
                    new Looks(List.of("leg_flatfoot"), List.of("arm_knuckle"), List.of("mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of("", "torso_hump", "back_crystals"), 0.9, 0.8)),
            // Light and long-tailed, sitting up on its haunches with its hands free.
            new AlienBody("monkey", new double[][]{{0, 0.06, 60}, {0.12, 0.13, 86}, {0.35, 0.14, 94}, {0.62, 0.17, 94}, {0.8, 0.09, 80}, {0.9, 0.19, 10}, {1, 0.18, 0}},
                    1.0, new BodyBuild(0.95, 1.1, 1.1), new double[]{0.16}, 0.95, 0.75, new double[]{0.66}, 1.05, true, new Kin(true, false, true, true),
                    new Looks(List.of("leg_flatfoot"), List.of("arm_hand"), List.of("mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of("ears_side"), 0.75, 0.9)),
            // Four legs under a level body, and a second body standing up at the front of it.
            new AlienBody("centaur", new double[][]{{0, 0.08, 0}, {0.1, 0.22, 0}, {0.3, 0.24, 0}, {0.48, 0.23, 95}, {0.62, 0.2, UP}, {0.8, 0.1, 112}, {0.9, 0.17, 15}, {1, 0.17, 0}},
                    2.1, new BodyBuild(0.95, 0.9, 1.1), new double[]{0.12, 0.42}, 1.15, 0.8, new double[]{0.7}, 1.0, true, new Kin(true, true, true, true),
                    new Looks(List.of("leg_hoof"), List.of("arm_hand"), List.of("mouth_small", "mouth_muzzle"), List.of("mouth_grin", "mouth_petals"),
                            List.of("eyes_dot", "eyes_almond"), List.of("detail_antlers", "detail_horns"), 0.8, 0.8)),
            // A small body slung high between long thin legs.
            new AlienBody("harvester", new double[][]{{0, 0.01, 0}, {0.15, 0.2, 10}, {0.45, 0.24, 0}, {0.7, 0.18, 0}, {0.85, 0.08, 40}, {0.92, 0.1, 0}, {1, 0.1, 0}},
                    0.9, new BodyBuild(0.8, 0.8, 0.8), new double[]{0.2, 0.45, 0.68}, 1.7, 0.45, NONE, 1, false, new Kin(true, false, true, false),
                    new Looks(List.of("leg_shard", "leg_insect"), List.of(), List.of("mouth_siphon", "mouth_small"), List.of("mouth_ring"),
                            List.of("eyes_beads", "eyes_almond"), List.of("back_sacs", "back_crystals"), 0.8, 0.8)),
            // Rearing up like a cobra from a heavy coil of a tail.
            new AlienBody("rearer", new double[][]{{0, 0.1, 0}, {0.2, 0.18, 0}, {0.36, 0.23, 70}, {0.6, 0.21, UP}, {0.8, 0.14, 105}, {0.9, 0.18, 0}, {1, 0.17, -10}},
                    2.2, new BodyBuild(0.8, 1.1, 0.9), new double[]{0.3}, 0.8, 0.9, new double[]{0.7}, 1.0, true, new Kin(false, true, true, true),
                    new Looks(List.of("leg_tentacle"), List.of("arm_tentacle", "arm_scythe"), List.of("mouth_small"), List.of("mouth_ring", "mouth_tendrils", "mouth_petals"),
                            List.of("eyes_almond", "eyes_beads"), List.of("", "back_fronds"), 0.85, 0.9)),
            // Two long legs under a level body, and a neck that stands straight up out of it.
            new AlienBody("wader", new double[][]{{0, 0.05, 20}, {0.12, 0.2, 5}, {0.3, 0.26, 0}, {0.42, 0.18, 60}, {0.5, 0.12, UP}, {0.84, 0.09, UP}, {0.92, 0.12, 0}, {1, 0.1, 0}},
                    2.0, new BodyBuild(1.05, 0.9, 0.95), new double[]{0.28}, 1.7, 0.6, NONE, 1, true, new Kin(true, false, true, false),
                    new Looks(List.of("leg_talon", "leg_tentacle", "leg_hoof"), List.of(), List.of("mouth_siphon", "mouth_small"), List.of("mouth_ring"),
                            List.of("eyes_almond", "eyes_dot"), List.of("back_fronds", "back_sacs", ""), 0.7, 0.8)),
            // Four thick legs, a high back and a trunk.
            new AlienBody("hauler", new double[][]{{0, 0.05, -20}, {0.12, 0.34, 0}, {0.35, 0.42, 8}, {0.6, 0.42, 0}, {0.8, 0.26, -8}, {0.9, 0.24, 0}, {1, 0.22, 0}},
                    1.7, new BodyBuild(1.15, 0.9, 1.1), new double[]{0.18, 0.66}, 1.05, 1.0, NONE, 1, true, new Kin(true, false, false, true),
                    new Looks(List.of("leg_flatfoot", "leg_stout"), List.of(), List.of("mouth_siphon", "mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of("back_crystals", "back_fronds", "back_sacs", "horn_single"), 1.0, 0.8)),
            // Long, lean and low-headed, made for running things down.
            new AlienBody("prowler", new double[][]{{0, 0.06, 10}, {0.12, 0.2, 0}, {0.35, 0.18, 6}, {0.6, 0.26, 4}, {0.8, 0.16, 10}, {0.9, 0.19, -6}, {1, 0.17, -8}},
                    1.8, new BodyBuild(1.15, 0.95, 0.85), new double[]{0.18, 0.66}, 1.3, 0.75, NONE, 1, true, new Kin(false, true, true, true),
                    new Looks(List.of("leg_padded", "leg_hoof", "leg_shard"), List.of(), List.of("mouth_small"), List.of("mouth_petals", "mouth_grin", "mouth_tendrils"),
                            List.of("eyes_almond", "eyes_slit"), List.of("head_mane", "back_crystals", ""), 0.85, 0.85)));

    public static java.util.Optional<AlienBody> of(String name) {
        return ALL.stream().filter(b -> b.name().equals(name)).findFirst();
    }

    /** Where along its spine a piece for its back goes: on the body, which on some is well behind the neck or the chest. */
    public double back() { return name.equals("wader") || name.equals("centaur") ? 0.24 : 0.5; }

    public AlienBody {
        if (!tail != spine[0][1] < CreatureLook.NO_TAIL) throw new IllegalArgumentException(name + ": a body with no tail starts at nothing");
    }
}

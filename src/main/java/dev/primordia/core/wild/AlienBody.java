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
    /** A body of the sea: it lives in no region of the land, whatever the planet's pull. */
    private static final Kin SEA = new Kin(false, false, true, true);
    private static final double UP = 120;

    public static final List<AlienBody> ALL = List.of(
            // A crested strider: tall and upright on two long legs whose knees point back, arms at its sides.
            new AlienBody("walker", new double[][]{{0, 0.01, UP}, {0.1, 0.2, UP}, {0.35, 0.17, UP}, {0.62, 0.25, UP}, {0.8, 0.1, 110}, {0.9, 0.2, 20}, {1, 0.2, 0}},
                    1.55, new BodyBuild(0.72, 0.9, 1.1), new double[]{0.12}, 1.36, 1, new double[]{0.66}, 1.8, false, new Kin(true, true, true, false),
                    new Looks(List.of("leg_walker"), List.of("arm_walker"), List.of("mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_lantern"), List.of(""), 0.85, 1)),
            // A great ape leaning on its knuckles: a huge chest, long thick arms, short legs and no tail.
            new AlienBody("ape", new double[][]{{0, 0.01, 80}, {0.12, 0.3, 80}, {0.35, 0.34, 84}, {0.62, 0.46, 78}, {0.8, 0.28, 40}, {0.9, 0.28, 0}, {1, 0.27, -8}},
                    1.7, new BodyBuild(0.85, 0.85, 1.05), new double[]{0.14}, 0.8, 1, new double[]{0.68}, 1.8, false, new Kin(true, true, false, true),
                    new Looks(List.of("leg_ape"), List.of("arm_ape"), List.of("mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of(""), 0.9, 1)),
            // A monkey: light and long-tailed, sitting up on its haunches with its hands free.
            new AlienBody("monkey", new double[][]{{0, 0.06, 60}, {0.12, 0.13, 86}, {0.35, 0.14, 94}, {0.62, 0.17, 94}, {0.8, 0.09, 80}, {0.9, 0.19, 10}, {1, 0.18, 0}},
                    1.15, new BodyBuild(0.95, 1.1, 1.1), new double[]{0.16}, 0.95, 1, new double[]{0.66}, 1.3, true, new Kin(true, false, true, true),
                    new Looks(List.of("leg_monkey"), List.of("arm_monkey"), List.of("mouth_muzzle", "mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_orb"), List.of(""), 0.75, 1)),
            // Four legs under a level body, and a second body standing up at the front of it.
            new AlienBody("centaur", new double[][]{{0, 0.08, 0}, {0.1, 0.22, 0}, {0.3, 0.24, 0}, {0.48, 0.23, 95}, {0.62, 0.2, UP}, {0.8, 0.1, 112}, {0.9, 0.17, 15}, {1, 0.17, 0}},
                    2.1, new BodyBuild(0.95, 0.9, 1.1), new double[]{0.12, 0.42}, 1.15, 1, new double[]{0.7}, 1.58, true, new Kin(true, true, true, true),
                    new Looks(List.of("leg_centaur"), List.of("arm_walker", "arm_centaur"), List.of("mouth_small", "mouth_muzzle"), List.of("mouth_petals", "mouth_grin"),
                            List.of("eyes_orb", "eyes_almond"), List.of(""), 0.8, 1)),
            // A lantern pod slung high between six thin legs.
            new AlienBody("harvester", new double[][]{{0, 0.01, 0}, {0.15, 0.2, 10}, {0.45, 0.24, 0}, {0.7, 0.18, 0}, {0.85, 0.08, 40}, {0.92, 0.1, 0}, {1, 0.1, 0}},
                    1.1, new BodyBuild(0.8, 0.8, 0.8), new double[]{0.2, 0.45, 0.68}, 1.56, 1, NONE, 1, false, new Kin(true, false, true, false),
                    new Looks(List.of("leg_stilt"), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_beads"), List.of(""), 0.8, 1)),
            // Rearing up like a cobra from a heavy coil of a tail, with a hood that opens.
            new AlienBody("rearer", new double[][]{{0, 0.1, 0}, {0.2, 0.18, 0}, {0.36, 0.23, 70}, {0.6, 0.21, UP}, {0.8, 0.14, 105}, {0.9, 0.18, 0}, {1, 0.17, -10}},
                    2.2, new BodyBuild(0.8, 1.1, 0.9), new double[]{0.3}, 0.8, 1, new double[]{0.7}, 1.33, true, new Kin(false, true, true, true),
                    new Looks(List.of("leg_tentacle"), List.of("arm_tentacle"), List.of("mouth_small"), List.of("mouth_ring", "mouth_tendrils", "mouth_petals"),
                            List.of("eyes_almond", "eyes_slit"), List.of(""), 0.85, 1)),
            // A shell hauler: four pillars of legs under a high plated dome of a back.
            new AlienBody("hauler", new double[][]{{0, 0.05, -20}, {0.12, 0.34, 0}, {0.35, 0.42, 8}, {0.6, 0.42, 0}, {0.8, 0.26, -8}, {0.9, 0.24, 0}, {1, 0.22, 0}},
                    2.1, new BodyBuild(1.15, 0.9, 1.1), new double[]{0.18, 0.66}, 1.0, 1, NONE, 1, true, new Kin(true, false, false, true),
                    new Looks(List.of("leg_pillar"), List.of(), List.of("mouth_siphon", "mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of(""), 1.0, 1)),
            // A sabre prowler: long, lean and low-headed, made for running things down.
            new AlienBody("prowler", new double[][]{{0, 0.06, 10}, {0.12, 0.2, 0}, {0.35, 0.18, 6}, {0.6, 0.26, 4}, {0.8, 0.16, 10}, {0.9, 0.19, -6}, {1, 0.17, -8}},
                    2.0, new BodyBuild(1.15, 0.95, 0.85), new double[]{0.18, 0.66}, 1.2, 1, NONE, 1, true, new Kin(false, true, true, true),
                    new Looks(List.of("leg_prowler"), List.of(), List.of("mouth_small"), List.of("mouth_petals", "mouth_grin", "mouth_tendrils"),
                            List.of("eyes_slit", "eyes_lantern"), List.of(""), 0.85, 1)),
            // A plume runner: a hunter on two legs, its body level, a long tail out behind and small arms folded in front.
            new AlienBody("raptor", new double[][]{{0, 0.05, 14}, {0.12, 0.13, 6}, {0.35, 0.2, 0}, {0.6, 0.24, 10}, {0.76, 0.15, 90}, {0.86, 0.15, 60}, {0.92, 0.18, 0}, {1, 0.17, -6}},
                    2.2, new BodyBuild(1.15, 0.9, 0.9), new double[]{0.3}, 1.25, 1, new double[]{0.66}, 0.7, true, new Kin(false, true, true, true),
                    new Looks(List.of("leg_raptor"), List.of("arm_raptor"), List.of("mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_slit"), List.of(""), 0.85, 1)),
            // A shardback: a low plated body on six jointed legs, with crystals growing from its back.
            new AlienBody("crawler", new double[][]{{0, 0.01, 0}, {0.12, 0.3, 0}, {0.35, 0.34, 4}, {0.6, 0.3, 0}, {0.8, 0.16, -6}, {0.9, 0.2, 0}, {1, 0.2, -6}},
                    1.7, new BodyBuild(0.75, 1.0, 0.8), new double[]{0.2, 0.44, 0.66}, 1.1, 1, NONE, 1, false, new Kin(true, true, false, true),
                    new Looks(List.of("leg_crawler"), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_beads"), List.of(""), 0.8, 1)),
            // A lantern neck: a tall browser on four slender legs, its long neck standing up from high shoulders.
            new AlienBody("browser", new double[][]{{0, 0.05, -15}, {0.12, 0.22, 0}, {0.35, 0.28, 10}, {0.52, 0.28, 40}, {0.66, 0.2, UP}, {0.84, 0.13, UP}, {0.9, 0.16, 20}, {1, 0.15, 0}},
                    2.8, new BodyBuild(1.1, 0.85, 0.9), new double[]{0.2, 0.52}, 1.41, 1, NONE, 1, true, new Kin(true, false, true, true),
                    new Looks(List.of("leg_browser"), List.of(), List.of("mouth_small"), List.of("mouth_small"),
                            List.of("eyes_dot"), List.of(""), 0.8, 1)),
            // A crownback: a tall grazer that carries a lit sail down its back, four eyes on a long face and a lantern fan for a tail.
            new AlienBody("crownback", new double[][]{{0, 0.05, -15}, {0.12, 0.22, 0}, {0.35, 0.28, 10}, {0.52, 0.28, 40}, {0.66, 0.2, UP}, {0.84, 0.13, UP}, {0.9, 0.16, 20}, {1, 0.15, 0}},
                    2.8, new BodyBuild(1.1, 0.85, 0.9), new double[]{0.2, 0.52}, 1.41, 1, NONE, 1, true, new Kin(true, false, true, true),
                    new Looks(List.of("leg_browser"), List.of(), List.of("mouth_small"), List.of("mouth_small"),
                            List.of("eyes_orb"), List.of(""), 0.8, 1)),
            // A dune hopper: a pear of a body on two great spring legs, small hands at its chest and a long tail.
            new AlienBody("hopper", new double[][]{{0, 0.06, -10}, {0.12, 0.12, 0}, {0.35, 0.24, 25}, {0.6, 0.2, 50}, {0.78, 0.13, 75}, {0.9, 0.19, 10}, {1, 0.18, 0}},
                    1.6, new BodyBuild(1.0, 1.0, 1.0), new double[]{0.3}, 1.3, 1, new double[]{0.62}, 0.9, true, new Kin(true, false, true, false),
                    new Looks(List.of("leg_hopper"), List.of("arm_monkey"), List.of("mouth_small"), List.of("mouth_small"),
                            List.of("eyes_orb"), List.of(""), 0.75, 1)),
            // A plume strutter: a round body high on two bare legs, a long thin neck and a head that is mostly beak.
            new AlienBody("strutter", new double[][]{{0, 0.05, 25}, {0.12, 0.2, 10}, {0.35, 0.3, 0}, {0.48, 0.24, 40}, {0.6, 0.13, UP}, {0.84, 0.11, UP}, {0.92, 0.15, 10}, {1, 0.14, -6}},
                    2.6, new BodyBuild(1.0, 0.8, 0.85), new double[]{0.32}, 1.45, 1, NONE, 1, true, new Kin(true, true, true, false),
                    new Looks(List.of("leg_raptor", "leg_walker"), List.of(), List.of("mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_dot"), List.of(""), 0.7, 1)),
            // A tusk brute: upright and as broad as it is tall, one eye, a jutting jaw and arms down to the ground.
            new AlienBody("brute", new double[][]{{0, 0.01, UP}, {0.1, 0.28, UP}, {0.35, 0.3, UP}, {0.62, 0.44, UP}, {0.8, 0.22, 100}, {0.9, 0.26, 20}, {1, 0.26, 0}},
                    1.45, new BodyBuild(0.8, 1.1, 1.0), new double[]{0.12}, 0.95, 1.2, new double[]{0.66}, 1.7, false, new Kin(true, true, false, true),
                    new Looks(List.of("leg_ape"), List.of("arm_ape"), List.of("mouth_muzzle"), List.of("mouth_grin"),
                            List.of("eyes_orb", "eyes_lantern"), List.of(""), 0.9, 1.3)),
            // A plate train: a long low body in arched plates on eight short legs, with pincers and two trailing prongs.
            new AlienBody("train", new double[][]{{0, 0.05, 0}, {0.12, 0.2, 0}, {0.35, 0.24, 0}, {0.6, 0.24, 0}, {0.8, 0.2, 12}, {0.9, 0.22, 0}, {1, 0.2, -6}},
                    2.7, new BodyBuild(0.7, 1.15, 0.8), new double[]{0.14, 0.3, 0.48, 0.66}, 1.0, 1, NONE, 1, true, new Kin(true, true, true, true),
                    new Looks(List.of("leg_peg"), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_beads"), List.of(""), 0.8, 1)),
            // The bodies of the sea. None has a leg: each swims with its whole body and steers with a pair of flippers.
            // A lamp maw: a globe that is mostly jaw, with a lit lure over its face.
            new AlienBody("lurer", new double[][]{{0, 0.05, 0}, {0.12, 0.16, 0}, {0.35, 0.34, 0}, {0.6, 0.42, 0}, {0.8, 0.38, 0}, {0.9, 0.38, 0}, {1, 0.34, 0}},
                    1.5, new BodyBuild(1.1, 1.2, 1.1), NONE, 1, 1, NONE, 1, true, SEA,
                    new Looks(List.of(), List.of(), List.of("mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_beads", "eyes_dot"), List.of(""), 0.9, 1)),
            // A sail serpent: a long body that swims in curves, with a frilled head and a sail down its back.
            new AlienBody("serpent", new double[][]{{0, 0.04, 0}, {0.12, 0.12, 0}, {0.35, 0.18, 0}, {0.6, 0.2, 0}, {0.8, 0.16, 8}, {0.9, 0.2, 0}, {1, 0.18, -5}},
                    3.0, new BodyBuild(1.15, 0.95, 0.9), NONE, 1, 1, NONE, 1, true, SEA,
                    new Looks(List.of(), List.of(), List.of("mouth_small"), List.of("mouth_grin"),
                            List.of("eyes_slit"), List.of(""), 0.85, 1)),
            // A veil bell: a dome that drifts upright, trailing lit arms and threads below it.
            new AlienBody("drifter", new double[][]{{0, 0.01, UP}, {0.1, 0.1, UP}, {0.35, 0.12, UP}, {0.62, 0.16, UP}, {0.8, 0.2, 100}, {0.9, 0.42, 20}, {1, 0.42, 0}},
                    1.5, new BodyBuild(1.0, 1.3, 0.8), NONE, 1, 1, NONE, 1, false, SEA,
                    new Looks(List.of(), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_beads", "eyes_lantern"), List.of(""), 0.8, 1)),
            // A mantle glider: flat and wide, with two wings of skin that beat slowly and two tail threads.
            new AlienBody("glider", new double[][]{{0, 0.03, 0}, {0.12, 0.1, 0}, {0.35, 0.22, 0}, {0.6, 0.3, 0}, {0.8, 0.26, 0}, {0.9, 0.26, 0}, {1, 0.22, 0}},
                    1.8, new BodyBuild(0.6, 1.2, 0.8), NONE, 1, 1, NONE, 1, true, SEA,
                    new Looks(List.of(), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_almond", "eyes_dot"), List.of(""), 0.8, 1)),
            // A spear jetter: a pointed mantle, great eyes, and a crown of arms round a beak.
            new AlienBody("jetter", new double[][]{{0, 0.05, 0}, {0.12, 0.2, 0}, {0.35, 0.28, 0}, {0.6, 0.28, 0}, {0.8, 0.18, 0}, {0.9, 0.24, 0}, {1, 0.22, 0}},
                    2.0, new BodyBuild(1.0, 1.0, 1.0), NONE, 1, 1, NONE, 1, true, SEA,
                    new Looks(List.of(), List.of(), List.of("mouth_siphon"), List.of("mouth_ring"),
                            List.of("eyes_orb"), List.of(""), 0.8, 1.3)));

    public static java.util.Optional<AlienBody> of(String name) {
        return ALL.stream().filter(b -> b.name().equals(name)).findFirst();
    }

    /** How its knees bend: below zero they point back, as a bird's do. */
    public double legBend() { return name.equals("walker") ? -0.05 : 0; }

    /** Where along its spine a piece for its back goes: on the body, which on some is well behind the neck or the chest. */
    public double back() { return name.equals("wader") || name.equals("centaur") ? 0.24 : 0.5; }

    /** Whether it lives in the sea: it has no legs, and swims. */
    public boolean sea() { return legs.length == 0; }

    public AlienBody {
        if (!tail != spine[0][1] < CreatureLook.NO_TAIL) throw new IllegalArgumentException(name + ": a body with no tail starts at nothing");
    }
}

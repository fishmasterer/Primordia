package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * Small procedural motion for surface details that have no clips of their own: horns, antlers, back spikes and
 * ridges, brow ridges, cheek spines, crests, shoulder spurs, chin barbels and whip antennae. The motions are
 * picked by the model's bone names, so a datapack part built the same way moves the same way:
 *
 * <ul>
 *   <li>Rigid weapons ({@code horn0}, {@code beam0}): the whole piece dips forward to aim when the body threatens
 *       or lowers its head to charge, and tosses up on a cheer.</li>
 *   <li>Rows of spines ({@code spike*_0}, {@code blade*_0}, {@code spine*_0}, {@code leaf*}, {@code spur0},
 *       {@code small0}, {@code nub*_0}): they bristle upright when threatened or hit, in a ripple down the row,
 *       rise and fall a degree or two with each breath, and lie back flat in flight.</li>
 *   <li>Soft trailing pieces ({@code barbel*}, {@code whip*}): a chain that sways with a lag at each joint,
 *       trails back when moving and streams out behind in flight.</li>
 * </ul>
 *
 * Angles are degrees about the model's axes, added to the part's rest pose: +X tips a bone's top toward the back
 * (-X stands a back-leaning spine upright and points a horn forward), Z swings it side to side.
 */
public final class DetailMotion {
    private DetailMotion() {}

    /**
     * What drives the motion this frame.
     *
     * @param t         seconds
     * @param moving    0 standing .. 1 walking
     * @param bristle   threat: attacking, winding up a move, or just hit (0..1)
     * @param charge    head-down tell (0..1): horns and antlers aim forward
     * @param cheer     celebrating (0..1)
     * @param fly       flying (0..1): spines lie flat, soft parts stream back
     * @param rest      lying down (0..1): everything settles
     * @param seed      per-creature and per-part offset, so two creatures don't move in step
     */
    public record Drive(double t, double moving, double bristle, double charge, double cheer, double fly, double rest, long seed) {}

    /** Adds this part's motion to {@code pose} for every bone it knows. Returns whether any bone moved. */
    public static boolean add(Map<String, Vec3> pose, Iterable<GeoModel.Bone> bones, Drive d) {
        boolean any = false;
        double off = (d.seed() & 0xFFFF) / 65536.0 * 2 * Math.PI;
        double breath = Math.sin(2 * Math.PI * 0.25 * d.t() + off) * (1 - d.fly());
        double calm = 1 - d.rest();
        for (GeoModel.Bone b : bones) {
            String n = b.name();
            Vec3 r = null;
            if (n.equals("horn0") || n.equals("beam0")) {
                // Rigid: turn the whole piece from its base.
                double toss = 10 * d.cheer() * Math.abs(Math.sin(2 * Math.PI * 0.9 * d.t()));
                r = new Vec3(-12 * Math.max(d.bristle(), d.charge()) - 6 * d.charge() - toss, 0, 0);
            } else if (isSpineBase(n)) {
                int k = index(n);
                // Each spine of the row stands a beat after the one before it.
                double ripple = Math.sin(Math.max(0, Math.min(1, d.bristle() * 1.6 - 0.12 * k)) * Math.PI / 2);
                double tremble = 1.5 * d.bristle() * Math.sin(2 * Math.PI * 9 * d.t() + k * 1.3);
                double up = -(n.startsWith("nub") ? 14 : 18) * ripple + tremble - 1.5 * breath * calm + 14 * d.fly() + 4 * d.rest();
                r = new Vec3(up, 0, 0);
            } else if (isSpineTip(n)) {
                r = new Vec3(-6 * d.bristle() + 6 * d.fly(), 0, 0);
            } else if (n.startsWith("barbel") || n.startsWith("whip")) {
                // A soft chain: every joint swings a little later and wider than the one before.
                int k = n.startsWith("whip") ? digit(n, 4) : digit(n, n.length() - 1);
                int strand = n.startsWith("barbel") ? digit(n, 6) : 0;
                double lag = 0.9 * k + 0.7 * strand;
                // A slow swing goes over into a quicker one. One swing whose pace changed would race through all the time that has passed at every start and stop.
                double sway = (4 + 3 * k) * calm * ((1 - d.moving()) * Math.sin(2 * Math.PI * 0.45 * d.t() + off - lag) + d.moving() * Math.sin(2 * Math.PI * 0.95 * d.t() + off - lag));
                double trail = (8 * d.moving() + 22 * d.fly()) * (k == 0 ? 1 : 0.5);
                double bob = (3 + 2 * k) * d.moving() * Math.sin(2 * Math.PI * 2 * d.t() + off - lag);
                r = new Vec3(trail + bob, 0, sway);
            }
            if (r != null) {
                pose.merge(n, r, Vec3::add);
                any = true;
            }
        }
        return any;
    }

    /** How far a sail leans on its own when it stands and when it goes, degrees, and against a turn, degrees for each radian the back is bent. */
    private static final double SAIL_STILL = 0.8, SAIL_GOING = 2.2, SAIL_TURN = 5;

    /** A sail follows the back it stands on, and leans a little to each side of it: slowly, a little more on the move and outward in a turn, and hardly at rest. */
    static void sail(Map<String, Vec3> pose, Iterable<GeoModel.Bone> bones, double t, double moving, double bend, double rest, long seed) {
        for (GeoModel.Bone b : bones) if (b.name().equals("sail")) {
            double swing = Math.sin(2 * Math.PI * 0.4 * t + (seed & 0xFFFF) / 65536.0 * 2 * Math.PI);
            pose.merge("sail", new Vec3(0, 0, (SAIL_STILL + (SAIL_GOING - SAIL_STILL) * moving) * swing * (1 - 0.7 * rest) + SAIL_TURN * bend), Vec3::add);
        }
    }

    /** Bones that are the base of a spine in a row (they bristle). */
    static boolean isSpineBase(String n) {
        return (n.startsWith("spike") || n.startsWith("blade") || n.startsWith("spine") || n.startsWith("nub")) && n.endsWith("_0")
                || n.startsWith("leaf") || n.equals("spur0") || n.equals("small0");
    }

    /** Second joints of the same spines: they follow a little. */
    static boolean isSpineTip(String n) {
        return (n.startsWith("spike") || n.startsWith("blade") || n.startsWith("spine") || n.startsWith("nub")) && n.endsWith("_1");
    }

    /** The row index in a bone name such as spike3_0 or leaf2 (0 when there is none). */
    static int index(String n) {
        for (int i = 0; i < n.length(); i++) if (Character.isDigit(n.charAt(i))) return Character.getNumericValue(n.charAt(i));
        return 0;
    }

    private static int digit(String n, int at) {
        return at >= 0 && at < n.length() && Character.isDigit(n.charAt(at)) ? Character.getNumericValue(n.charAt(at)) : 0;
    }
}

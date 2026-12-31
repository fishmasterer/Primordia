package dev.primordia.core.civ.vehicle;

import java.util.List;
import java.util.Map;

/**
 * What a town's own creature adds to the vehicle it drives, each a share from 0 up to a tenth: a fast body drives it faster, a tall one
 * rams harder, one with good eyes finds foes further off, and one close to its owner turns quicker. It changes how a vehicle drives and
 * fights, and neither what it counts for in an army nor what a load pays. Rival crews and players have none. All ours. Pure.
 *
 * @param speed of its top speed
 * @param ram   of what its ram does to a gate
 * @param sight of how far off it finds foes
 * @param turn  of how fast it turns
 */
public record DriverSkill(double speed, double ram, double sight, double turn) {
    public static final DriverSkill NONE = new DriverSkill(0, 0, 0, 0);

    /** The body and bond that begin to add something, and those that add all there is: attribute speed, blocks tall, blocks of sight, bond. */
    private static final double SLOW = 0.20, FAST = 0.32, SMALL = 1, TALL = 2.4, DIM = 8, KEEN = 18, NEW = 20, CLOSE = 100;

    /** The most each adds, from the {@code drivers} section of {@code data/primordia/civ_tuning.json}. */
    public record Tuning(double speed, double ram, double sight, double turn) {
        public static final Tuning USUAL = new Tuning(0.1, 0.1, 0.1, 0.1);
        private static volatile Tuning now = USUAL;

        /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
        public static Tuning read(Map<String, Double> section, List<String> problems) {
            for (String id : section.keySet()) if (!List.of("speed", "ram", "sight", "turn").contains(id)) problems.add("unknown drivers number " + id);
            return new Tuning(of(section, "speed", USUAL.speed), of(section, "ram", USUAL.ram), of(section, "sight", USUAL.sight), of(section, "turn", USUAL.turn));
        }

        private static double of(Map<String, Double> section, String id, double usual) {
            Double n = section.get(id);
            return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(1, n));
        }

        public static Tuning now() {
            return now;
        }

        public static void use(Tuning t) {
            now = t;
        }
    }

    /** What a body adds that goes this fast, stands this tall, sees this far and is this close to its owner (0 to {@code Bond.MAX}). */
    public static DriverSkill of(double speed, double tall, double sees, int bond) {
        Tuning most = Tuning.now();
        return new DriverSkill(most.speed * share(speed, SLOW, FAST), most.ram * share(tall, SMALL, TALL), most.sight * share(sees, DIM, KEEN), most.turn * share(bond, NEW, CLOSE));
    }

    private static double share(double is, double from, double to) {
        return Math.max(0, Math.min(1, (is - from) / (to - from)));
    }

    /** A share as whole percent, for the screen. */
    public static int percent(double share) {
        return (int) Math.round(100 * share);
    }

    /** The heading after a tick in which the crew turns from one to another, turned so much quicker. A small correction stays as it is, so it doesn't swing past. */
    public float turned(float from, float to) {
        float by = CrewOrders.wrap(to - from);
        return Math.abs(by) < 1 ? to : from + by * (float) (1 + turn);
    }
}

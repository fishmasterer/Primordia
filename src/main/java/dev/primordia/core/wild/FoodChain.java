package dev.primordia.core.wild;

/**
 * The wild food chain: which wild creature a hungry meat-eater goes for, how close it gets before it is seen, and
 * what the herd it picked does about it. Pure rules; the goals that act on them are in {@code neoforge/wild}.
 *
 * <p>A hunter eats about once a day, so a valley's herds thin slowly and the spawner keeps up. A hunt is a stalk
 * (slow, hard to see), then a chase that it gives up after a while: healthy adults in a herd that saw it coming
 * usually get away, and the young, the hurt and the straggler usually don't.
 */
public final class FoodChain {
    private FoodChain() {}

    /** How far a hungry hunter looks for prey, and how close it creeps before it charges. */
    public static final int SCAN_RANGE = 24, POUNCE_RANGE = 5;
    /** How far off a scavenger smells a kill, and how long it makes for it. */
    public static final int CARRION_RANGE = 48, CARRION_TICKS = 600;
    /** How far an alarm call carries through the herd. */
    public static final int ALARM_RANGE = 16;
    /** A kill feeds the hunter and the packmates beside it for a day. */
    public static final int SATED_TICKS = 24000;
    /** A new hunter's first hunt comes this long after it spawned, plus up to the spread (from its id). */
    public static final int FIRST_HUNGER = 6000, FIRST_HUNGER_SPREAD = 6000;
    /** A stalk that gets nowhere and a chase that catches nothing end after these, and it waits before the next try. */
    public static final int STALK_TICKS = 30 * 20, CHASE_TICKS = 15 * 20, RETRY_TICKS = 60 * 20;
    /** A startled herd runs this long after the last sign of the hunter, towards a point this far off. */
    public static final int PANIC_TICKS = 8 * 20, FLEE_DISTANCE = 20;
    /** Walking speeds (navigation multipliers): the creep up, and the herd's run. */
    public static final double STALK_SPEED = 0.6, FLEE_SPEED = 1.35;
    /** A hunter takes on prey with up to this many times its own health, for each hunter in the pack (three at most). */
    public static final double MAX_PREY_HEALTH = 1.5;
    public static final int MAX_PACK = 3;

    /** When a hunter spawned at {@code spawnedAt} is first hungry. */
    public static long firstHungryAt(long spawnedAt, long idBits) {
        long h = idBits * 0x9E3779B97F4A7C15L;
        return spawnedAt + FIRST_HUNGER + Math.floorMod(h ^ (h >>> 31), (long) FIRST_HUNGER_SPREAD + 1);
    }

    /** Whether a pack of {@code pack} hunters goes for prey of this size at all. */
    public static boolean takesOn(double hunterHealth, int pack, double preyHealth) {
        return preyHealth <= hunterHealth * MAX_PREY_HEALTH * Math.max(1, Math.min(pack, MAX_PACK));
    }

    /**
     * How tempting one animal is; the hunter goes for the highest. The young and the hurt come first, then whoever
     * has strayed from the herd, then whoever is nearest.
     *
     * @param healthShare its health as a share of its full health, 0 to 1
     * @param fromHerd    how far it stands from the middle of its herd (0 for a loner)
     * @param distance    how far it is from the hunter
     */
    public static double preyScore(boolean young, double healthShare, double fromHerd, double distance) {
        double hurt = 1 - Math.max(0, Math.min(1, healthShare));
        return (young ? 3 : 0) + hurt * 4 + Math.min(fromHerd, 12) / 4 - distance / 8;
    }

    /** How a herd member is keeping watch. */
    public enum Watch { AWAKE, SENTRY, ASLEEP }

    /** How far off that member can notice a hunter: a creeping one is much harder to see than a charging one. */
    public static double noticeRange(Watch watch, boolean stalking) {
        return switch (watch) {
            case SENTRY -> stalking ? 14 : 20;
            case AWAKE -> stalking ? 8 : 16;
            case ASLEEP -> stalking ? 3 : 6;
        };
    }

    /** The chance that member notices the hunter on one look (a look every half second): certain up close. */
    public static double noticeChance(double distance, double range) {
        if (distance >= range) return 0;
        return 0.15 + 0.85 * (1 - distance / range);
    }

    /** What a herd member does when the alarm goes up. */
    public enum Response { FLEE, STAND }

    /** The grown alpha turns to face the hunter and everyone else runs. */
    public static Response response(boolean alpha, boolean young) {
        return alpha && !young ? Response.STAND : Response.FLEE;
    }

    /**
     * Where the herd runs: straight away from the hunter, {@link #FLEE_DISTANCE} blocks beyond the herd's middle, so
     * its members run the same way instead of scattering.
     *
     * @return {x, z}
     */
    public static double[] fleePoint(double herdX, double herdZ, double hunterX, double hunterZ) {
        double dx = herdX - hunterX, dz = herdZ - hunterZ;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) { // the hunter is in the middle of the herd: any way out will do
            dx = 1;
            dz = 0;
            len = 1;
        }
        return new double[] {herdX + dx / len * FLEE_DISTANCE, herdZ + dz / len * FLEE_DISTANCE};
    }

    /** A herd turns from whoever stands within this many blocks of its way, looking this far ahead. */
    public static final double TURN_WIDTH = 4.5, TURN_AHEAD = 16;

    /**
     * As {@link #fleePoint(double, double, double, double)}, but it turns from anyone in the way ({@code {x, z}} each):
     * the least turn that finds open ground, or straight on if there is none.
     */
    public static double[] fleePoint(double herdX, double herdZ, double hunterX, double hunterZ, java.util.List<double[]> inTheWay) {
        double[] straight = fleePoint(herdX, herdZ, hunterX, hunterZ);
        double dx = (straight[0] - herdX) / FLEE_DISTANCE, dz = (straight[1] - herdZ) / FLEE_DISTANCE, lean = 0;
        for (double[] b : inTheWay) if (blocks(herdX, herdZ, dx, dz, b)) lean += (b[0] - herdX) * dz - (b[1] - herdZ) * dx;
        double first = lean >= 0 ? 1 : -1; // away from the side they are on
        for (int turn = 0; turn <= 120; turn += 20) {
            for (double side : new double[] {first, -first}) {
                double a = Math.toRadians(turn * side), x = dx * Math.cos(a) - dz * Math.sin(a), z = dx * Math.sin(a) + dz * Math.cos(a);
                if (inTheWay.stream().noneMatch(b -> blocks(herdX, herdZ, x, z, b))) return new double[] {herdX + x * FLEE_DISTANCE, herdZ + z * FLEE_DISTANCE};
            }
        }
        return straight;
    }

    /** Whether {@code b} stands on the way from {@code (x, z)} along {@code (dx, dz)}. */
    private static boolean blocks(double x, double z, double dx, double dz, double[] b) {
        double bx = b[0] - x, bz = b[1] - z, along = bx * dx + bz * dz;
        return along > 0.5 && along < TURN_AHEAD && Math.abs(bx * dz - bz * dx) < TURN_WIDTH;
    }
}

package dev.primordia.core.moment;

/**
 * The look a leader gets at a battlefield on arrival (docs/battlefields.md, "Going there and back"): from behind their own line, once across
 * the ground between to where the enemy stands, and back into their own eyes. Pure.
 *
 * @param from   where the view sets out from, x and z
 * @param to     where it stops, short of the enemy
 * @param enemy  where the enemy stands, x, y and z: the view is on them all the way, so that it doesn't nod with the ground
 * @param ground how high the ground, or what stands on it, is along the way, evenly spaced from one to the other
 */
public record FieldSweep(double[] from, double[] to, double[] enemy, double[] ground) {
    /** Seconds across, and in all: the end is only the black lifting. */
    public static final double ACROSS = 5.5, LENGTH = 6;
    /** Blocks the view hangs over the ground at first and at last. */
    private static final double HIGH = 7, LOW = 5;
    /** Blocks it swings to one side on the way, at most: from (dx, dz), the way it goes, towards (-dz, dx). */
    public static final double SWING = 7;
    private static final double FADE = 0.35;
    /** Blocks to either side over which the ground is evened out: the view rises and sinks with hills, not with each tree. */
    private static final double EVEN = 48;

    /**
     * The height the view goes by a share of the way across: an even line that is never under the ground close by. It is the mean, weighed
     * towards the middle, of the highest ground near each spot, so it has no steps and no corners.
     */
    double ground(double share) {
        double gap = Math.max(1, Math.hypot(to[0] - from[0], to[1] - from[1])) / (ground.length - 1), reach = Math.max(EVEN, 2 * gap) / gap, at = share * (ground.length - 1);
        int near = (int) Math.ceil(reach) + 1;
        double sum = 0, all = 0;
        for (int i = (int) Math.ceil(at - reach); i <= at + reach; i++) {
            double w = 1 + Math.cos(Math.PI * (i - at) / reach);
            sum += w * top(i, near);
            all += w;
        }
        return sum / all;
    }

    /** The highest ground this many steps to either side. Past the ends it goes on as it is there. */
    private double top(int i, int near) {
        double top = Double.NEGATIVE_INFINITY;
        for (int j = i - near; j <= i + near; j++) top = Math.max(top, ground[Math.clamp(j, 0, ground.length - 1)]);
        return top;
    }

    public View view(double seconds) {
        double dx = to[0] - from[0], dz = to[1] - from[1], far = Math.max(1, Math.hypot(dx, dz));
        double[] ahead = {dx / far, 0, dz / far};
        if (seconds >= ACROSS) // looking straight at the enemy, in the leader's own eyes
            return View.toward(new double[]{from[0], ground(0) + HIGH, from[1]}, ahead, 0).own(1).bars(0).faded(1 - (seconds - ACROSS) / (LENGTH - ACROSS), 0);
        double k = Ease.clamp(seconds / ACROSS), share = k * k * (3 - 2 * k), side = Math.sin(Math.PI * share) * SWING;
        double[] eye = {from[0] + dx * share - ahead[2] * side, ground(share) + HIGH + (LOW - HIGH) * share, from[1] + dz * share + ahead[0] * side};
        return View.at(eye, enemy, 0).faded(Math.max(1 - seconds / FADE, 1 - (ACROSS - seconds) / FADE), 0);
    }
}

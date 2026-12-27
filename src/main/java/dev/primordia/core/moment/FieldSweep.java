package dev.primordia.core.moment;

/**
 * The look a leader gets at a battlefield on arrival (docs/battlefields.md, "Going there and back"): from behind their own line, once across
 * the ground between to where the enemy stands, and back into their own eyes. Pure.
 *
 * @param from   where the view sets out from, x and z
 * @param to     where it stops, short of the enemy
 * @param ground how high the ground, or what stands on it, is along the way, evenly spaced from one to the other
 */
public record FieldSweep(double[] from, double[] to, double[] ground) {
    /** Seconds across, and in all: the end is only the black lifting. */
    public static final double ACROSS = 4, LENGTH = 4.5;
    /** Blocks the view hangs over the ground at first and at last, how far it swings to one side on the way, and how far ahead it looks. */
    private static final double HIGH = 7, LOW = 5, SWING = 7, AHEAD = 30;
    private static final double FADE = 0.35;

    /** The height of the ground a share of the way across, with no sudden steps, and never under a hill that is close by. */
    double ground(double share) {
        double at = Ease.clamp(share) * (ground.length - 1);
        int i = Math.min((int) at, ground.length - 2);
        double k = at - i;
        k = k * k * (3 - 2 * k);
        return top(i) + (top(i + 1) - top(i)) * k;
    }

    private double top(int i) {
        return Math.max(ground[i], Math.max(ground[Math.max(0, i - 1)], ground[Math.min(ground.length - 1, i + 1)]));
    }

    public View view(double seconds) {
        double dx = to[0] - from[0], dz = to[1] - from[1], far = Math.max(1, Math.hypot(dx, dz));
        double[] ahead = {dx / far, 0, dz / far};
        if (seconds >= ACROSS) // looking straight at the enemy, in the leader's own eyes
            return View.toward(new double[]{from[0], ground(0) + HIGH, from[1]}, ahead, 0).own(1).bars(0).faded(1 - (seconds - ACROSS) / (LENGTH - ACROSS), 0);
        double k = Ease.clamp(seconds / ACROSS), share = k * k * (3 - 2 * k), side = Math.sin(Math.PI * share) * SWING;
        double[] eye = {from[0] + dx * share - ahead[2] * side, ground(share) + HIGH + (LOW - HIGH) * share, from[1] + dz * share + ahead[0] * side};
        double[] at = {from[0] + dx * share + ahead[0] * AHEAD, ground(share + AHEAD / far) + 1, from[1] + dz * share + ahead[2] * AHEAD};
        return View.at(eye, at, 0).faded(Math.max(1 - seconds / FADE, 1 - (ACROSS - seconds) / FADE), 0);
    }
}

package dev.primordia.core.anim;

/**
 * How a body holds itself on spread wings, on top of the glide itself: the big wingbeat, the wings swept back in a dive and
 * bent up under a load, and the lean into a turn.
 *
 * @param arm   how high a wingbeat holds the inner wing, degrees
 * @param fore  how far the elbow, the wrist and the tip trail it, each behind the one before, degrees: they bend down on the way up, and up on
 *              the way down
 * @param hand  the wrist
 * @param tip   the tip
 * @param flex  how far the wings half close on the way up, 0 to 1
 * @param heave how hard the wings push down now, 0 to 1: the body rises and its nose lifts
 * @param tuck  how far the wings are swept back in a dive, 0 to 1
 * @param load  how hard the wings bear it, 0 to 1: in a tight turn and pulling out of a dive the tips bend up
 * @param bank  the lean into a turn, radians, positive dips the right side
 */
public record Soar(double arm, double fore, double hand, double tip, double flex, double heave, double tuck, double load, double bank) {
    public static final Soar NONE = new Soar(0, 0, 0, 0, 0, 0, 0, 0, 0);

    /** Part of the way ({@code k}, 0 to 1) from this to another. */
    public Soar to(Soar o, double k) {
        return this == o ? this : new Soar(mix(arm, o.arm, k), mix(fore, o.fore, k), mix(hand, o.hand, k), mix(tip, o.tip, k), mix(flex, o.flex, k),
                mix(heave, o.heave, k), mix(tuck, o.tuck, k), mix(load, o.load, k), mix(bank, o.bank, k));
    }

    /** The end of a spread wing among a body's boxes: the corner furthest out to that side (1 for +x). Webs count for nothing, being planes. */
    public static Vec3 tip(java.util.List<OrientedBox> boxes, int side) {
        Vec3 best = Vec3.ZERO;
        for (OrientedBox b : boxes) {
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.01) continue;
            Vec3 at = b.center().add(out(b.ax(), b.hx(), side)).add(out(b.ay(), b.hy(), side)).add(out(b.az(), b.hz(), side));
            if (at.x() * side > best.x() * side) best = at;
        }
        return best;
    }

    private static Vec3 out(Vec3 axis, double half, int side) { return axis.scale(axis.x() * side >= 0 ? half : -half); }

    private static double mix(double a, double b, double k) { return a + (b - a) * k; }

    /** The same from tick to tick: everything eases, and a wingbeat begun during another goes on from where the wings are. */
    static final class Moves {
        /** Ticks of a wingbeat going up, pressing down, and coming level again. */
        static final int UP = 2, DOWN = 4, LEVEL = 8;
        /** How high it takes the wings, and how low, degrees. */
        static final double TOP = 52, BOTTOM = -42;
        /** The lean for each radian a second of turning, and the most, radians. */
        static final double LEAN = 0.42, MOST = 0.95;

        private Soar now = NONE, was = NONE;
        private int beat = -1;
        private double from, elbow, wrist, end, bankSpeed, climbed;

        void flap() {
            beat = 0;
            from = now.arm;
        }

        boolean flapping() { return beat >= 0; }

        Soar at(float pt) { return was.to(now, pt); }

        /**
         * @param glide how far the body is in a glide, 0 to 1
         * @param path  the way it goes, radians, up positive
         * @param turn  radians a second
         * @param climb blocks up this tick
         */
        void tick(boolean air, double glide, double path, double turn, double climb) {
            was = now;
            if (beat >= 0 && (++beat > UP + DOWN + LEVEL || !air)) beat = -1;
            double arm = beat < 0 ? now.arm * 0.6
                    : beat <= UP ? from + (TOP - from) * smooth(beat / (double) UP)
                    : beat <= UP + DOWN ? TOP + (BOTTOM - TOP) * smooth((beat - UP) / (double) DOWN)
                    : BOTTOM * Math.pow(Math.max(0, 1 - (beat - UP - DOWN) / (double) LEVEL), 1.6);
            // The stroke runs out along the wing: each joint goes after the one before it.
            elbow += (arm - elbow) * 0.6;
            wrist += (elbow - wrist) * 0.55;
            end += (wrist - end) * 0.5;
            double up = beat >= 0 && (beat <= UP || beat > UP + DOWN + 1) ? Math.max(0, arm - now.arm) / 12 : 0;
            double push = beat > UP && beat <= UP + DOWN + 1 ? 1 : 0;
            double pull = beat >= 0 ? 0 : Math.max(0, climb - climbed) * 14;
            climbed = climb;
            double load = clamp(Math.abs(turn) * 0.3 + pull, 0, 1) * glide;
            // A spring that just doesn't swing past: the body rolls into a turn and out of it with some weight.
            double lean = clamp(turn * LEAN, -MOST, MOST) * glide;
            bankSpeed += (lean - now.bank) * 0.09 - bankSpeed * 0.55;
            now = new Soar(arm, clamp((elbow - arm) * 0.7, -26, 26), clamp((wrist - elbow) * 0.9, -28, 28), clamp((end - wrist) * 1.1, -28, 28),
                    now.flex + (Math.min(1, up) - now.flex) * 0.5, now.heave + (push - now.heave) * 0.45, now.tuck + (glide * smooth((-path - 0.3) / 0.5) - now.tuck) * 0.22,
                    now.load + (load - now.load) * 0.25, now.bank + bankSpeed);
        }

        private static double smooth(double x) {
            x = clamp(x, 0, 1);
            return x * x * (3 - 2 * x);
        }

        private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    }
}

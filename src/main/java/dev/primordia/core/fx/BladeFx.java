package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

/** The way a blade, a claw or a horn went, and eyes. Ages are in ticks. */
final class BladeFx {
    private BladeFx() {}

    static final int TICKS = 9;

    /**
     * The way a blade went, as a crescent of small solid pieces that are thickest behind its tip. 
     * It goes round a body: {@code r} blocks out, from one angle to another in degrees either side of its aim, {@code high} over the
     * ground, on a slant of {@code tilt} degrees (90 is straight up and over). {@code wide} is the blade.
     */
    static void slash(FxPen pen, boolean claws, double x, double y, double z, double yaw, double r, double from, double to, double tilt, double high, double wide, double age) {
        double head = ease(Math.min(1, (age + 0.6) / 3.2)), tail = Math.max(0, Math.min(1, (age - 1.6) / (TICKS - 2.2))), aim = BlockFx.turn(yaw);
        if (tail >= head) return;
        double c = Math.cos(Math.toRadians(tilt)), q = Math.sin(Math.toRadians(tilt)), fx = Math.sin(aim), fz = Math.cos(aim), sx = Math.cos(aim), sz = -Math.sin(aim);
        double step = 2 * PIXEL, length = Math.toRadians(Math.abs(to - from)) * r;
        int rows = Math.max(3, (int) Math.round(wide / step * 0.45)), n = (int) Math.ceil(length / (3 * PIXEL));
        for (int i = 0; i < n; i++) {
            double u = (i + 0.5) / n;
            if (u < tail || u > head) continue;
            // Whole at its tip, and torn into flakes the further behind it is.
            double w = (u - tail) / (head - tail), thick = Math.min(1, 4 * (1 - w)) * Math.pow(w, 0.7), a = Math.toRadians(from + (to - from) * u);
            for (int k = 0; k < rows; k++) {
                double in = (k + 0.5) / rows, own = BlockFx.hash(i, k);
                if (claws ? k % 3 == 2 : in > thick) continue;
                if (own > 0.25 + 1.5 * w - 0.3 * in) continue;
                double loose = (1 - w) * (own - 0.3) * 0.5, at = r - k * step * (claws ? 1.6 : 1.05) + loose, side = Math.sin(a) * at, on = Math.cos(a) * at;
                pen.box(pen.dye.tone(k == 0 ? 0 : in < 0.6 ? 1 : 2), x + fx * on + sx * side * c, y + high + side * q + loose * 0.6, z + fz * on + sz * side * c, 3 * PIXEL * (0.6 + 0.45 * w), PIXEL * (1 + 1.5 * thick), step, aim + a, loose * 4, i + k, 1, true);
            }
        }
    }

    /** It was there and is here: bars along the way it came, to (dx, dy, dz) from here, that shorten towards it. */
    static void dash(FxPen pen, double x, double y, double z, double dx, double dy, double dz, double age) {
        double far = Math.hypot(dx, dz), left = 1 - age / TICKS;
        if (far < 0.1) return;
        double sx = dz / far, sz = -dx / far;
        for (int i = 0; i < 9; i++) {
            double off = (i - 4) * 0.22, h = 0.4 + i * 0.7 % 1.9, a = 0.08 * (i % 3), b = Math.min(1, 0.35 + age / 3 + 0.1 * (i % 4)) * left, thick = (1 + i % 3) * PIXEL;
            if (b > a) BlockFx.rod(pen, pen.dye.tone(i % 3), x + dx * a + sx * off, y + h + dy * a, z + dz * a + sz * off, x + dx * b + sx * off, y + h + dy * b, z + dz * b + sz * off, thick, thick, i);
        }
    }

    /** Eyes in the dark, that blink now and then. Red ones are wide open. */
    static void eyes(FxPen pen, double x, double y, double z, boolean red, double age) {
        double open = red ? 0.4 : age % 27 > 24.5 || age < 2 ? 0.05 : 0.24 * Math.min(1, age / 4), yaw = Math.atan2(-pen.rz, pen.rx);
        for (int s = -1; s <= 1; s += 2) {
            pen.box(red ? Dye.BLOOD.tone(0) : pen.dye.tone(0), x + pen.rx * 0.32 * s, y, z + pen.rz * 0.32 * s, 0.34, open, 0.12, yaw, 0, 1, 1, true);
            if (open > 0.1) pen.box("block/black_concrete", x + pen.rx * 0.32 * s, y, z + pen.rz * 0.32 * s, 0.08, open * 1.02, 0.14, yaw, 0, 1, 1, false);
        }
    }

    /** Whoever stands here is watched: a ring round them, and another that closes on it. */
    static void watched(FxPen pen, double x, double y, double z, double age) {
        double beat = age % 10 / 10;
        BlockFx.halo(pen, x, y, z, 0.95, 2 * PIXEL, age * 0.04);
        BlockFx.halo(pen, x, y, z, 1.9 - 0.95 * beat, PIXEL * (1 + beat), -age * 0.04);
    }
}

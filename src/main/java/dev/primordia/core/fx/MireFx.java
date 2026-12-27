package dev.primordia.core.fx;

import static dev.primordia.core.fx.BlockFx.PIXEL;
import static dev.primordia.core.fx.BlockFx.ease;

import java.util.Random;

/** What the Miremother's moves look like: a wet tongue, and bubbles of gas. Ages are in ticks. */
public final class MireFx {
    private MireFx() {}

    /** How long each goes on after its moment, ticks. */
    public static final int POP_TICKS = 26, LETS_GO_TICKS = 5;
    private static final String SLIME = "block/slime_block", GAS = "block/lime_concrete_powder", FLESH = "block/pink_concrete_powder", PAD = "block/pink_wool";

    // ---- the tongue -----------------------------------------------------------------------------------------

    /** Drool runs out along the ground to where the tongue will go: from {@code near} to {@code far} blocks along (dx, dz). */
    static void tongueLine(FxPen pen, double x, double y, double z, double dx, double dz, double near, double far, double age, double lasts) {
        double end = near + (far - near) * ease(age / (lasts * 0.55)), way = Math.atan2(dx, dz);
        int i = 0;
        for (double s = near + 0.1; s < end; s += 0.24, i++) for (int k = -1; k <= 1; k++) {
            double own = BlockFx.hash(i, k + 5), off = (k * 0.24 + 0.1 * (own - 0.5)) * Math.min(1, 0.4 + (s - near) * 0.5), size = BlockFx.pixels(0.16 + 0.16 * own) * Math.min(1, (end - s) * 2);
            if (k != 0 && own < 0.3) continue;
            pen.box(SLIME, x + dx * s + dz * off, y + PIXEL * (k == 0 ? 0.9 : 0.5), z + dz * s - dx * off, size, PIXEL * (k == 0 ? 1.8 : 1), size * 1.3, way, 0, i + k, 0.9 + 0.1 * Math.sin(age * 0.6 + s), false);
        }
    }

    /**
     * The tongue itself, from its mouth to whom it holds. It whips out, quivers taut and hangs drool.
     * @param tight 1 while it pulls, 0 when it has let go and falls slack
     */
    static void tongue(FxPen pen, double x0, double y0, double z0, double x1, double y1, double z1, double age, double tight) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, far = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.hypot(dx, dz);
        if (flat < 0.05) return;
        double sx = dz / flat, sz = -dx / flat, shake = Math.exp(-age * 0.16); // to its side
        int n = Math.max(5, (int) Math.ceil(far * 3.2));
        double[] was = null;
        for (int i = 0; i <= n; i++) {
            double u = (double) i / n, mid = Math.sin(Math.PI * u), s = u * far;
            double up = mid * (0.10 * tight - 0.55 * (1 - tight)) * Math.min(1, far / 4) + mid * shake * 0.28 * Math.sin(s * 1.7 - age * 1.5) + mid * 0.03 * Math.sin(s * 3 + age * 1.9), side = mid * (shake * 0.22 + 0.03) * Math.sin(s * 1.3 - age * 1.1 + 1);
            double[] at = {x0 + dx * u + sx * side, y0 + dy * u + up, z0 + dz * u + sz * side};
            // Thick at its root and thin along the way.
            double w = 0.24 + 0.20 * Math.pow(1 - u, 3) + 0.03 * Math.sin(s * 2.4 - age * 0.9);
            if (was != null) BlockFx.rod(pen, i % 4 == 0 ? PAD : FLESH, was[0], was[1], was[2], at[0], at[1], at[2], w, w * 0.8, i);
            if (i > 1 && i < n - 1 && i % 3 == 0) {
                double h = 0.18 + 0.3 * ((age * 0.05 + i * 0.37) % 1);
                pen.box(SLIME, at[0], at[1] - w * 0.4 - h / 2, at[2], PIXEL, h, PIXEL, 0, 0, i, 1, false);
                pen.cube(SLIME, at[0], at[1] - w * 0.4 - h, at[2], 2 * PIXEL, 0, 0, i, false);
            }
            was = at;
        }
        BlockFx.ball(pen, PAD, was[0], was[1], was[2], 0.52, Math.atan2(dx, dz), 0, false); // the pad at the end of it
    }

    // ---- the bubbles ----------------------------------------------------------------------------------------

    private static void bubble(FxPen pen, double x, double y, double z, double size, double yaw) {
        BlockFx.ball(pen, SLIME, x, y, z, size, yaw, 0, false);
        if (size > 0.5) { // where the light catches it
            double up = 0.30 * size, off = 0.24 * size, t = PIXEL * 2;
            for (int k = 0; k < 4; k++) pen.cube("block/white_concrete", x + off * Math.sin(yaw + 0.785 + k * 1.571), y + up, z + off * Math.cos(yaw + 0.785 + k * 1.571), t, yaw, 0, 1, true);
        }
    }

    /** Gas froths up round its mouth before it blows them, {@code wide} blocks round. */
    static void froth(FxPen pen, double x, double y, double z, double wide, double age) {
        for (int i = 0; i < 12; i++) {
            double t = age * 0.055 + i * 0.37, u = t % 1, a = i * 2.4 + Math.floor(t) * 1.7, r = wide * (0.35 + 0.65 * ((i * 7 % 12) / 12.0)), size = (0.18 + 0.18 * (i % 3) / 2) * Math.min(1, u * 4) * Math.min(1, age / 6) * Math.min(1, (1 - u) * 8);
            pen.cube(i % 3 == 0 ? GAS : SLIME, x + Math.cos(a) * r + 0.08 * Math.sin(age * 0.3 + i), y + 0.9 * u, z + Math.sin(a) * r, size, i, 0.3 * i, i, false);
        }
    }

    /** One bubble, its middle here; {@code seed} keeps two from wobbling together. */
    static void bubble(FxPen pen, double x, double y, double z, double age, int seed) {
        double grown = age < 9 ? 0.25 + 0.75 * ease(age / 9) + 0.12 * Math.sin(age * 0.9) * (1 - age / 9) : 1, t = age + seed * 13;
        BlockFx.plates(pen, null, x, y - 0.9, z, 0.6 * grown, 0.5, 1);
        for (int i = 0; i < 5; i++) { // little ones rise round it and are gone
            double u = (t * 0.035 + i * 0.2) % 1, a = i * 2.3 + seed + t * 0.02, r = 0.62 + 0.12 * Math.sin(i * 5 + t * 0.1);
            pen.cube(i % 2 == 0 ? SLIME : GAS, x + Math.cos(a) * r, y - 0.6 + 1.5 * u, z + Math.sin(a) * r, 0.2 * Math.sin(Math.PI * u), t * 0.05 + i, 0, i, false);
        }
        bubble(pen, x, y + 0.07 * Math.sin(t * 0.16), z, 0.95 * grown * (1 + 0.04 * Math.sin(t * 0.31)), t * 0.03);
    }

    /** It bursts: its skin flies apart, and then the gas that was in it, a good deal more of it if it {@code harms}. */
    static void pop(FxPen pen, double x, double y, double z, double age, boolean harms, int seed) {
        Random r = new Random(seed * 31L + 7);
        for (int i = 0; i < (harms ? 22 : 12); i++) {
            double up = 2 * r.nextDouble() - 0.7, a = i * 2.39996, flat = Math.sqrt(Math.max(0, 1 - up * up * 0.6));
            BlockFx.thrown(pen, SLIME, x + Math.sin(a) * 0.35, y - 0.9 + 0.5 + 0.3 * up, z + Math.cos(a) * 0.35, Math.sin(a) * flat * 0.09, 0.12 + 0.10 * (up + 0.7), Math.cos(a) * flat * 0.09, 0.12 + 0.14 * r.nextDouble(), age, 2, i);
        }
        for (int i = 0; i < (harms ? 46 : 12); i++) {
            double a = i * 2.4 + r.nextDouble(), far = (harms ? 1.35 : 0.5) * Math.sqrt(r.nextDouble()), h = 1.1 * r.nextDouble() - 0.7;
            BlockFx.puff(pen, i % 4 == 0 ? "block/moss_block" : GAS, x, y + h * Math.min(1, age / 6), z, Math.cos(a) * far, 0.4, Math.sin(a) * far, 0.18 + 0.24 * r.nextDouble(), age - 1.5 * r.nextDouble(), POP_TICKS - 5 * r.nextDouble() - 2, i);
        }
    }
}

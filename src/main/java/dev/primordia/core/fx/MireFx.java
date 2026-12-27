package dev.primordia.core.fx;

import java.util.Random;

/** What the Miremother's moves look like: a wet tongue, bubbles of gas, mud that flies and ripples of a croak. Ages are in ticks. */
public final class MireFx {
    private MireFx() {}

    /** How long each goes on after its moment, ticks. */
    public static final int POP_TICKS = 26, LAND_TICKS = 70, WAVE_TICKS = 16, LETS_GO_TICKS = 5;
    /** Blocks over the ground that the lowest pieces lie, and between one layer and the next. */
    private static final double LOW = 0.02, LAYER = 0.006;

    private static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return 1 - (1 - u) * (1 - u);
    }

    // ---- the tongue -----------------------------------------------------------------------------------------

    /** A streak of drool runs out along the ground to where the tongue will go: from {@code near} to {@code far} blocks along (dx, dz). */
    public static void tongueLine(FxPen pen, double x, double y, double z, double dx, double dz, double near, double far, double age, double lasts) {
        double end = near + (far - near) * ease(age / (lasts * 0.55)), half = 0.42, glint = 0.8 + 0.2 * Math.sin(age * 0.6);
        for (double s = near; s < end - 0.02; s += 0.5) { // six to a sheet
            double e = Math.min(end, s + 0.5), v = (int) Math.round((s - near) * 2) % 6 / 6.0, a = half * taper(s, near, end), b = half * taper(e, near, end);
            float h = (float) (y + LOW + LAYER);
            pen.piece(FxSheet.SLIME, new float[]{(float) (x + dx * e - dz * b), h, (float) (z + dz * e + dx * b), (float) (x + dx * e + dz * b), h, (float) (z + dz * e - dx * b),
                    (float) (x + dx * s + dz * a), h, (float) (z + dz * s - dx * a), (float) (x + dx * s - dz * a), h, (float) (z + dz * s + dx * a)},
                    0, v, 1, v + (e - s) / 3, FxPen.tint(1, glint, glint, Math.min(1, age / 4) * 0.95), true);
        }
    }

    /** Narrow where it begins, and rounded off where it ends. */
    private static double taper(double s, double near, double end) { return Math.min(1, 0.45 + (s - near) * 0.5) * Math.sqrt(Math.max(0, Math.min(1, (end - s) / 0.7))); }

    /**
     * The tongue itself, from its mouth to whom it holds. It whips out, quivers taut and hangs drool.
     * @param tight 1 while it pulls, 0 when it has let go and falls slack
     */
    public static void tongue(FxPen pen, double x0, double y0, double z0, double x1, double y1, double z1, double age, double tight) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, far = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.hypot(dx, dz);
        if (flat < 0.05) return;
        double sx = dz / flat, sz = -dx / flat; // to its side
        int n = Math.max(6, (int) Math.ceil(far * 5));
        int sides = 8;
        double[][] ring = new double[n + 1][];
        double shake = Math.exp(-age * 0.16);
        for (int i = 0; i <= n; i++) {
            double u = (double) i / n, mid = Math.sin(Math.PI * u), s = u * far;
            double up = mid * (0.10 * tight - 0.55 * (1 - tight)) * Math.min(1, far / 4) + mid * shake * 0.28 * Math.sin(s * 1.7 - age * 1.5) + mid * 0.03 * Math.sin(s * 3 + age * 1.9);
            double side = mid * (shake * 0.22 + 0.03) * Math.sin(s * 1.3 - age * 1.1 + 1);
            // Thick at its root, thin along the way, and a pad at the end of it that closes round.
            double pad = Math.max(0, 1 - (far - s) / 0.5), r = 0.12 + 0.10 * Math.pow(1 - u, 3) + 0.02 * Math.sin(s * 2.4 - age * 0.9);
            r += 0.12 * Math.sin(Math.min(1, pad * 1.02) * Math.PI * 0.62);
            if (far - s < 0.16) r *= Math.sqrt(Math.max(0, (far - s) / 0.16)) * 0.8 + 0.05;
            ring[i] = new double[]{x0 + dx * u + sx * side, y0 + dy * u + up, z0 + dz * u + sz * side, r, s};
        }
        for (int i = 0; i < n; i++) for (int k = 0; k < sides; k++) {
            double u0 = (double) k / sides, u1 = (double) (k + 1) / sides, v0 = ring[i][4] * 1.4 % 1, v1 = v0 + (ring[i + 1][4] - ring[i][4]) * 1.4;
            if (v1 > 1) { // the sheet meets itself end to end, so begin it again
                v1 -= v0;
                v0 = 0;
            }
            double lit = 0.78 + 0.22 * Math.cos((u0 + u1 - 1) * Math.PI);
            pen.piece(FxSheet.TONGUE, corners(ring[i], ring[i + 1], u0, u1, sx, sz), u0, v0, u1, v1, FxPen.tint(lit, lit, lit, 1), false);
        }
        for (double s = 0.7; s < far - 0.5; s += 0.85) {
            double[] at = ring[(int) Math.round(s / far * n)];
            double h = 0.42 + 0.14 * Math.sin(s * 5), run = (age * 0.22 + s * 1.7) % 4;
            pen.facing(FxSheet.DROOL, run, at[0], at[1] - at[3] * 0.7 - h / 2, at[2], h * 0.36, h, 0.12 * Math.sin(age * 0.8 + s), FxPen.alpha(0.95));
        }
    }

    private static float[] corners(double[] a, double[] b, double u0, double u1, double sx, double sz) {
        float[] p = new float[12];
        corner(p, 0, a, u0, sx, sz);
        corner(p, 3, a, u1, sx, sz);
        corner(p, 6, b, u1, sx, sz);
        corner(p, 9, b, u0, sx, sz);
        return p;
    }

    /** Round the tube from underneath: halfway is its top. */
    private static void corner(float[] p, int at, double[] ring, double u, double sx, double sz) {
        double a = (u - 0.5) * 2 * Math.PI, out = Math.sin(a) * ring[3], up = Math.cos(a) * ring[3];
        p[at] = (float) (ring[0] + sx * out);
        p[at + 1] = (float) (ring[1] + up);
        p[at + 2] = (float) (ring[2] + sz * out);
    }

    // ---- the bubbles ----------------------------------------------------------------------------------------

    /** Gas froths up round its mouth before it blows them, {@code wide} blocks round. */
    public static void froth(FxPen pen, double x, double y, double z, double wide, double age) {
        for (int i = 0; i < 9; i++) {
            double t = age * 0.055 + i * 0.37, u = t % 1, a = i * 2.4 + Math.floor(t) * 1.7, r = wide * (0.35 + 0.65 * ((i * 7 % 9) / 9.0)), size = (0.22 + 0.2 * (i % 3) / 2) * Math.min(1, u * 4) * Math.min(1, age / 6);
            double px = x + Math.cos(a) * r + 0.08 * Math.sin(age * 0.3 + i), py = y + 0.9 * u, pz = z + Math.sin(a) * r;
            if (u < 0.86) pen.facing(FxSheet.BUBBLE, (age * 0.3 + i) % 8, px, py, pz, size, size, 0, FxPen.alpha(1));
            else pen.facing(FxSheet.BUBBLE_POP, (u - 0.86) / 0.14 * 7, px, py, pz, size * 1.7, size * 1.7, i, FxPen.alpha(1));
        }
    }

    /** One bubble, its middle here; {@code seed} keeps two from wobbling together. */
    public static void bubble(FxPen pen, double x, double y, double z, double age, int seed) {
        double grown = age < 9 ? 0.25 + 0.75 * ease(age / 9) + 0.12 * Math.sin(age * 0.9) * (1 - age / 9) : 1, t = age + seed * 13, bob = 0.07 * Math.sin(t * 0.16);
        double squash = 0.05 * Math.sin(t * 0.31);
        pen.lying(FxSheet.GAS, 3, x, y - 0.9 + LOW + LAYER, z, 1.25 * grown, 1.25 * grown, seed, FxPen.tint(0.05, 0.08, 0.02, 0.55));
        // Little ones rise round it and are gone.
        for (int i = 0; i < 4; i++) {
            double u = (t * 0.035 + i * 0.25) % 1, a = i * 2.3 + seed + t * 0.02, r = 0.5 + 0.12 * Math.sin(i * 5 + t * 0.1), small = 0.24 * Math.sin(Math.PI * u) * (i % 2 == 0 ? 1 : 0.7);
            pen.facing(FxSheet.BUBBLE, (t * 0.3 + i * 2) % 8, x + Math.cos(a) * r, y - 0.6 + 1.5 * u, z + Math.sin(a) * r, small, small, 0, FxPen.alpha(0.95));
        }
        pen.facing(FxSheet.BUBBLE, (t * 0.28) % 8, x, y + bob, z, 1.3 * grown * (1 + squash), 1.3 * grown * (1 - squash), 0.12 * Math.sin(t * 0.09), FxPen.alpha(1));
    }

    /** It bursts: a snap of its skin, and then the gas that was in it, a good deal more of it if it {@code harms}. */
    public static void pop(FxPen pen, double x, double y, double z, double age, boolean harms, int seed) {
        Random r = new Random(seed * 31L + 7);
        int puffs = harms ? 9 : 3;
        for (int i = 0; i < puffs; i++) {
            double a = i * 2.4 + r.nextDouble(), far = (harms ? 1.25 : 0.5) * (0.35 + 0.65 * r.nextDouble()) * ease(age / 14), up = 0.35 * r.nextDouble() + age * 0.022 * r.nextDouble();
            double size = (harms ? 1.5 : 0.9) * (0.75 + 0.5 * r.nextDouble()), late = 1.5 * r.nextDouble(), u = (age - late) / (POP_TICKS - 2);
            if (u < 0 || u >= 1) continue;
            pen.facing(FxSheet.GAS, u * 8, x + Math.cos(a) * far, y - 0.25 + up, z + Math.sin(a) * far, size, size, a + age * 0.02 * (i % 2 * 2 - 1), FxPen.alpha(0.9));
        }
        if (age < 9) pen.facing(FxSheet.BUBBLE_POP, age / 9 * 7, x, y, z, harms ? 2.5 : 1.8, harms ? 2.5 : 1.8, seed, FxPen.alpha(1));
    }

    // ---- the leap -------------------------------------------------------------------------------------------

    /** Its shadow on the spot it will land on, {@code r} blocks to the edge, {@code u} of the way there; its head is towards {@code yaw}. */
    public static void shadow(FxPen pen, double x, double y, double z, double r, double yaw, double u, double age) {
        double size = 2 * r * (0.62 + 0.38 * u);
        pen.lying(FxSheet.MIRE_SHADOW, 0, x, y + LOW, z, size, size, yaw, FxPen.alpha(0.45 + 0.55 * u));
        edge(pen, x, y, z, r, 0.7 + 0.3 * Math.sin(age * 0.8));
        // A ring draws in on it, the quicker the nearer it is.
        double in = age % 8 / 8;
        ripple(pen, x, y + LAYER, z, r * (1.55 - 0.5 * in), 0.7, 0.85 * Math.sin(Math.PI * in));
    }

    /** Where a blow will reach: a pale ripple that stays. */
    private static void edge(FxPen pen, double x, double y, double z, double r, double strong) {
        pen.band(FxSheet.MUD_RIPPLE, 0, x, z, r - 0.62, y + LOW + 2 * LAYER, r + 0.35, y + LOW + 2 * LAYER, times(r), 0, FxPen.tint(1, 0.95, 0.85, strong));
    }

    private static void ripple(FxPen pen, double x, double y, double z, double r, double wide, double strong) {
        if (r - wide * 0.65 > 0.05) pen.band(FxSheet.MUD_RIPPLE, 0, x, z, r - wide * 0.65, y + LOW + LAYER, r + wide * 0.35, y + LOW + LAYER, times(r), r, FxPen.alpha(strong));
    }

    /** So often round a ring that its pixels stay about square. */
    private static int times(double r) { return Math.max(1, (int) Math.round(2 * Math.PI * r / 4)); }

    /** Mud where it leapt from, or, {@code mud} blocks wide, where it came down. */
    public static void splash(FxPen pen, double x, double y, double z, double r, double mud, double age, int seed) {
        Random n = new Random(seed * 17L + 3);
        double big = Math.min(1, r / 2.4);
        double fade = Math.min(1, (LAND_TICKS - age) / 22);
        for (int i = 0; i < 9; i++) { // what it lands in is thrown flat all round
            double a = i * 0.7 + n.nextDouble() * 0.5, far = r * (0.25 + 0.75 * n.nextDouble()), size = (0.9 + 0.9 * n.nextDouble()) * big;
            pen.lying(FxSheet.MUD_SPLAT, i % 4, x + Math.sin(a * 1.6) * far, y + LOW + LAYER * (1 + i % 4), z + Math.cos(a * 1.6) * far, size, size, a * 3, FxPen.alpha(fade * Math.min(1, age / 2)));
        }
        for (int i = 0; i < 3; i++) {
            double u = (age - 1 - 5 * i) / 17;
            if (u > 0 && u < 1) ripple(pen, x, y + LAYER * i, z, r * 0.6 + (mud - r * 0.6) * ease(u), 1.1 - 0.4 * u, (1 - u) * 1.3);
        }
        for (int i = 0; i < (int) (12 * big); i++) {
            double a = i * 2 * Math.PI / 12 + n.nextDouble() * 0.4, u = (age - 1 - 2 * n.nextDouble()) / 20, far = r * 0.75 + (mud - r * 0.55) * ease(u) * (0.6 + 0.5 * n.nextDouble());
            double size = 1.3 + n.nextDouble();
            if (u > 0 && u < 1) pen.facing(FxSheet.MUD_MIST, u * 8, x + Math.sin(a) * far, y + 0.4 + 0.5 * u, z + Math.cos(a) * far, size, size, a, FxPen.tint(0.85, 0.75, 0.68, 0.7));
        }
        crown(pen, x, y, z, r * 0.72, 1.1 * big, 2.9 * big, age / 17, 0);
        crown(pen, x, y, z, r * 0.4, 0.7 * big, 1.9 * big, (age - 2) / 15, 1.3);
        int drops = (int) (46 * big);
        for (int i = 0; i < drops; i++) {
            double a = n.nextDouble() * 2 * Math.PI, out = (0.05 + 0.13 * n.nextDouble()) * (0.6 + 0.4 * mud / 5), up = 0.2 + 0.27 * n.nextDouble(), size = 0.2 + 0.26 * n.nextDouble();
            double lands = up / 0.028, t = Math.min(age, lands), far = r * 0.7 + out * t;
            double px = x + Math.sin(a) * far, pz = z + Math.cos(a) * far;
            if (age < lands) {
                double v = up - 0.056 * t, long_ = 1 + Math.min(0.8, Math.abs(v) * 2.2);
                pen.facing(FxSheet.MUD_BLOB, (i + age * 0.4) % 4, px, y + up * t - 0.028 * t * t + 0.05, pz, size, size * long_, 0, FxPen.alpha(1));
            } else {
                double since = age - lands, s = size * 2.3 * Math.min(1, 0.4 + since * 0.3);
                pen.lying(FxSheet.MUD_SPLAT, i % 4, px, y + LOW + LAYER * (2 + i % 5), pz, s, s, a * 5, FxPen.alpha(fade));
            }
        }
    }

    /** A sheet of mud thrown up in a ring and out, {@code u} of the way through. */
    private static void crown(FxPen pen, double x, double y, double z, double r, double out, double high, double u, double turn) {
        if (u < 0 || u >= 1) return;
        double low = r + out * 0.55 * ease(u);
        pen.band(FxSheet.MUD_CROWN, u * 9, x, z, low, y, low + out * (0.35 + 0.65 * u) * high / 2.2, y + high, Math.max(1, (int) Math.round(low * 0.95)), turn, FxPen.alpha(1));
    }

    // ---- the croak ------------------------------------------------------------------------------------------

    /** How far the next croak reaches, while it draws breath: the mud there shivers. */
    public static void croakEdge(FxPen pen, double x, double y, double z, double r, double age) {
        edge(pen, x, y, z, r + 0.05 * Math.sin(age * 2.6), 0.65 + 0.35 * Math.sin(age * 1.1));
        for (int i = 1; i <= 2; i++) ripple(pen, x, y, z, r * (i / 3.0) + 0.25 * Math.sin(age * 0.5 + i), 0.55, 0.35);
    }

    /** A croak goes out through the mud from {@code r0} to {@code r1}: one wave with a curling lip, and ripples running after it. */
    public static void croak(FxPen pen, double x, double y, double z, double r0, double r1, double age, int seed) {
        double u = age / WAVE_TICKS;
        if (u >= 1) return;
        double gone = ease(Math.min(1, u * 1.35)), r = r0 + (r1 - r0) * gone, high = (0.55 + 0.75 * Math.sin(Math.PI * Math.min(1, 0.15 + u * 0.85))) * (1 - 0.75 * u * u), fade = Math.min(1, (1 - u) * 3);
        for (int i = 1; i <= 4; i++) ripple(pen, x, y + LAYER * (i % 2), z, r - i * 0.85, 0.85, fade * (1 - i * 0.17));
        pen.band(FxSheet.MUD_WAVE, age * 0.9 % 6, x, z, r - 0.35, y, r - 0.1, y + high * 0.72, times(r), 0.5, FxPen.tint(0.8, 0.8, 0.8, fade));
        pen.band(FxSheet.MUD_WAVE, (age * 0.9 + 3) % 6, x, z, r, y, r + 0.28, y + high, times(r), 0, FxPen.alpha(fade));
        Random n = new Random(seed * 13L + 5);
        for (int i = 0; i < r1 * 5; i++) { // mud jumps as it passes, and falls back
            double a = n.nextDouble() * 2 * Math.PI, at = r0 + (r1 - r0) * n.nextDouble(), when = WAVE_TICKS / 1.35 * (1 - Math.sqrt(Math.max(0, 1 - (at - r0) / (r1 - r0)))), t = age - when, up = 0.14 + 0.13 * n.nextDouble();
            double h = up * t - 0.028 * t * t;
            if (t > 0 && h > 0) pen.facing(FxSheet.MUD_BLOB, (i + age * 0.5) % 4, x + Math.sin(a) * at, y + h + 0.1, z + Math.cos(a) * at, 0.24, 0.32, 0, FxPen.alpha(1));
        }
        // The sound itself, a pale ring through the air at the height of its throat.
        double s = Math.min(1, u * 1.8);
        if (s < 1) pen.band(FxSheet.MUD_RIPPLE, 0, x, z, 1 + r * 0.8 * s, y + 1.0 + 0.3 * s, 1.35 + r * 0.8 * s, y + 1.35 + 0.5 * s, times(1 + r * 0.8), 0, FxPen.tint(0.95, 1, 0.75, 0.55 * (1 - s)));
    }
}

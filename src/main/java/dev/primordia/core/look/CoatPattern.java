package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.List;

/**
 * The marking of a creature's coat, drawn on the whole animal as it stands at rest and not on the sheet of each part: a stripe or a patch
 * goes on over the seam between two boxes, from the chest into the neck and from the flank into the thigh. It says only which of the
 * creature's three colours a place takes, and how much darker; {@link CleanCoat} shades it. Both sides of a body are alike.
 *
 * <p>Sizes go by how thick the body is, but no mark is smaller than two pixels, so a small animal has fewer marks and not finer ones.
 */
final class CoatPattern {
    static final int BASE = 0, ACCENT = 1, DETAIL = 2;

    private final String kind;
    /** The spine from the tail on: x, y, z, the way to the next point, its length squared, and how far along the piece starts. */
    private final double[] line;
    private final double length, thick, unit, hip, eyeY, eyeZ;
    private final long seed;

    /** Set by {@link #at}: steps of shade on top (below 0 is darker), and whether the place gives light. */
    double shade;
    boolean lit;

    private double along, high, turn;

    private CoatPattern(String kind, List<Vec3> spine, double thick, double hip, List<Vec3> eyes, long seed) {
        this.kind = kind;
        this.thick = Math.max(0.05, thick);
        this.unit = Math.max(0.26, thick);
        this.hip = Math.max(0.05, hip);
        this.seed = seed;
        line = new double[(spine.size() - 1) * 8];
        double far = 0;
        for (int i = 0, k = 0; i + 1 < spine.size(); i++) {
            Vec3 a = spine.get(i), d = spine.get(i + 1).sub(a);
            for (double v : new double[]{a.x(), a.y(), a.z(), d.x(), d.y(), d.z(), Math.max(1e-12, d.dot(d)), far}) line[k++] = v;
            far += d.length();
        }
        length = far;
        double y = 0, z = 0;
        for (Vec3 e : eyes) { y += e.y() / eyes.size(); z += e.z() / eyes.size(); }
        eyeY = eyes.isEmpty() ? Double.NaN : y;
        eyeZ = z;
    }

    /** The pattern's own name: a calm one ({@link BodyPainter#calm}) is drawn like the one it is called after. */
    static String kind(String pattern) {
        if (pattern == null || pattern.equals("calm")) return "solid";
        return pattern.startsWith("calm_") ? pattern.substring(5) : pattern;
    }

    /** The marking of a pattern, or null for one that has none. */
    static CoatPattern of(String pattern, List<Vec3> spine, double thick, double hip, List<Vec3> eyes, long seed) {
        String kind = kind(pattern);
        return switch (kind) {
            case "gradient", "belly", "stripes", "bands", "lines", "spots", "dapple", "rosettes", "patches", "net", "scales", "mottled", "saddle", "belt",
                 "ridge", "banded_tail", "mask", "warning", "eyespots", "glow_spots" -> spine.size() < 2 ? null : new CoatPattern(kind, spine, thick, hip, eyes, seed);
            default -> null;
        };
    }

    /** Whether it goes right round the body, over the pale belly too. */
    boolean round() {
        return switch (kind) { case "bands", "warning", "patches", "belt", "mask", "banded_tail" -> true; default -> false; };
    }

    /** Whether its marks are many and small enough to be drawn pale on a dark shell or cape. One big dark mark just joins it. */
    boolean many() {
        return switch (kind) { case "stripes", "bands", "spots", "rosettes", "patches", "net", "scales", "glow_spots" -> true; default -> false; };
    }

    /** Whether the last place asked about is on the back or the upper flank, short of the head: pale marks drawn on a sheet there are no belly. */
    boolean upper() { return high > 0 && along < 0.86 * length; }

    /**
     * The colour of a place on the coat.
     *
     * @param limb whether it is on a leg
     */
    int at(Vec3 p, boolean limb) {
        shade = 0;
        lit = false;
        where(p);
        double x = Math.abs(p.x()), a = along, h = high, u = unit, up = p.y() / hip;
        boolean low = limb && up < 0.62; // the part of a leg that hangs clear of the body
        boolean head = !Double.isNaN(eyeY) && p.z() > eyeZ - 0.12;
        switch (kind) {
            case "gradient" -> {
                if (limb) return BASE;
                double e = h + 0.24 * (soft(p, 5 / u) - 0.5);
                if (e > 0.55) return DETAIL;
                shade = e > 0.3 ? -1.7 : e > 0.08 ? -0.8 : 0;
            }
            case "belly" -> {
                double e = h + 0.16 * (soft(p, 4 / u) - 0.5);
                if (limb ? up < 0.5 : e < -0.02) return ACCENT;
                shade = limb ? 0 : e > 0.5 ? -1.6 : e > 0.28 ? -0.8 : 0;
            }
            case "stripes" -> {
                double wide = Math.max(0.33, 0.62 * u);
                if (low) return ring(p.y() + 0.25 * x, Math.max(0.25, wide * 0.7), 0.4) ? DETAIL : BASE;
                double s = a + 0.3 * u * h + 0.3 * wide * (soft(p, 2.2 / u) - 0.5);
                int i = (int) Math.floor(s / wide);
                double reach = -0.75 + 0.75 * hash(41, i, 0), in = Math.abs(s / wide - i - 0.5) * 2;
                double full = Math.min(1, Math.max(0, (h - reach) / 0.9)); // widest on the back, a point at its end
                if (h > reach && in < 0.24 + 0.34 * full) return DETAIL;
            }
            case "bands" -> {
                if (low) return up < 0.24 || up > 0.38 && up < 0.52 ? DETAIL : BASE;
                double wide = Math.max(0.5, 1.05 * u), s = (a + 0.1 * u * (soft(p, 3 / u) - 0.5)) / wide;
                if (s - Math.floor(s) < 0.48) return DETAIL;
            }
            case "warning" -> { // two broad rings with a thin pale one between
                double wide = Math.max(1.0, 1.7 * u), s = low ? p.y() / Math.max(0.6, wide * 0.7) + 0.02 : a / wide;
                s = s - Math.floor(s);
                if (s < 0.38) return DETAIL;
                if (s < 0.5 || s > 0.88) return ACCENT;
            }
            case "lines" -> {
                if (low) return BASE;
                double e = turn + 0.03 * (soft(p, 3 / u) - 0.5);
                if (x < 0.07 && h > 0 || e > 0.27 && e < 0.38) return DETAIL;
                if (e > 0.19 && e <= 0.27 || e >= 0.38 && e < 0.45) return ACCENT;
            }
            case "spots" -> {
                if (h < -0.45 && !limb) return BASE;
                if (cell(limb ? p : spread(), Math.max(0.27, 0.46 * u), 0.62, !limb) && near < 0.27 + 0.13 * id) return DETAIL;
            }
            case "dapple" -> {
                if (limb ? up < 0.7 : h < -0.15) return BASE;
                if (cell(p, Math.max(0.24, 0.36 * u), 0.7, false) && near < 0.3 + 0.08 * id) return ACCENT;
                if (h > 0.5) shade = -0.8;
            }
            case "rosettes" -> {
                if (h < -0.5 && !limb) return BASE;
                if (low || head) return cell(p, Math.max(0.24, 0.36 * u), 0.6, false) && near < 0.3 ? DETAIL : BASE;
                if (!cell(limb ? p : spread(), Math.max(0.42, 0.62 * u), 0.8, !limb)) return BASE;
                if (near < 0.2) shade = -1.6;
                else if (near < 0.45 && soft(p, 9 / u) > 0.3) return DETAIL;
            }
            case "patches" -> {
                double n = 0.8 * soft(new Vec3(x + 5 * hash(3, 1, 1), p.y() + 7, p.z()), 1.7 / u) + 0.2 * soft(p, 5 / u);
                if (n > 0.52) return DETAIL;
            }
            case "net" -> {
                if (low && up < 0.3 || h < -0.55 && !limb) return BASE;
                cell(limb ? p : spread(), Math.max(0.46, 0.72 * u), 0.8, !limb);
                return next - near > 0.17 ? DETAIL : ACCENT; // big dark panes with a pale net between
            }
            case "scales" -> {
                if (limb && low) return ring(p.y(), 0.19, 0.34) ? DETAIL : BASE;
                double w = Math.max(0.25, 0.3 * u), r = turn * Math.PI * thick * 1.1 / (w * 0.75);
                int row = (int) Math.floor(r);
                double c = a / w + (row & 1) * 0.5, dc = c - Math.floor(c) - 0.5, dr = r - row;
                if (h > -0.4 && dr > 0.95 - 0.55 * (4 * dc * dc)) return h > 0.15 ? DETAIL : BASE;
                shade = dr < 0.35 ? 0.6 : 0;
                if (h > -0.4 && h <= 0.15 && dr > 0.6) shade = -0.9;
            }
            case "mottled" -> {
                double n = 0.8 * soft(p, 2.6 / u) + 0.2 * soft(new Vec3(x, p.y(), p.z() + 9), 6 / u);
                if (n > 0.64) return ACCENT;
                if (n < 0.33) return DETAIL;
                if (n < 0.44) shade = -1.7;
            }
            case "saddle" -> {
                if (low) return BASE;
                double e = Math.abs(a - 0.5 * length) / (0.24 * length), down = 0.52 - 0.12 * e * e + 0.1 * (soft(p, 5 / u) - 0.5);
                if (e < 1 + 0.2 * (soft(p, 4 / u) - 0.5)) {
                    if (turn < down) return DETAIL;
                    if (turn < down + 0.08) return ACCENT;
                }
            }
            case "belt" -> {
                double e = Math.abs(a - 0.5 * length + 0.12 * u * h);
                if (e < Math.max(0.16, 0.42 * u)) return ACCENT;
                if (!limb && e < Math.max(0.16, 0.42 * u) + 0.13) return DETAIL;
                if (low && up < 0.3) return ACCENT;
            }
            case "ridge" -> {
                if (limb) return BASE;
                double w = Math.max(0.36, 0.5 * u), s = a / w - Math.floor(a / w), tooth = 1 - Math.abs(2 * s - 1);
                if (h > 0 && turn < 0.13 + 0.2 * tooth) return DETAIL;
            }
            case "banded_tail" -> {
                if (low) return up < 0.16 || up > 0.28 && up < 0.42 ? DETAIL : BASE;
                double end = 0.3 * length;
                if (!limb && a < end && ring(a, Math.max(0.27, 0.42 * u), 0.5)) return DETAIL;
                if (!limb && a < end) return ACCENT;
                if (head && Math.abs(p.y() - eyeY) < 0.06 && p.z() < eyeZ + 0.1) return DETAIL;
            }
            case "mask" -> {
                if (limb) return up < 0.42 + 0.1 * (soft(p, 6 / u) - 0.5) ? DETAIL : BASE;
                if (head && p.y() < eyeY + 0.11 && p.y() > eyeY - 0.13) return DETAIL;
                if (head && p.y() >= eyeY + 0.11 && p.y() < eyeY + 0.19) return ACCENT;
                if (a < 0.16 * length) return DETAIL;
            }
            case "eyespots" -> {
                if (limb) return BASE;
                // One big one on the flank, clear of the legs, and one on the rump.
                double r = Math.max(0.24, 0.52 * u), dh = (h - 0.12) * thick;
                double best = Math.min(Math.hypot(a - length * 0.45, dh) / r, Math.hypot(a - length * 0.45 + 1.75 * r, dh) / (0.7 * r));
                if (x < 0.4 * thick) return BASE;
                if (best < 0.52) return DETAIL;
                if (best < 1) return ACCENT;
                if (best < 1.35) shade = -1.6;
            }
            case "glow_spots" -> {
                if (low || head) return BASE;
                double w = Math.max(0.34, 0.5 * u), s = a / w - Math.floor(a / w) - 0.5, r = Math.max(0.065, 0.13 * u);
                double d = Math.min(Math.hypot(s * w, (h - 0.35) * thick), Math.hypot((Math.abs(s) - 0.5) * w, (h + 0.05) * thick) * 1.35);
                if (x > 0.3 * thick && d < r) { lit = true; shade = 1.4; return DETAIL; }
                if (d < r * 1.8) shade = -1.2;
            }
            default -> { }
        }
        return BASE;
    }

    private boolean ring(double at, double period, double share) {
        double s = at / period + 0.35;
        return s - Math.floor(s) < share;
    }

    /** Finds how far along the body a place is from the tail's end, how high over the spine (1 is a back's height), and how far round from the top (0 to 1). */
    private void where(Vec3 p) {
        double least = Double.MAX_VALUE, y0 = 0;
        for (int k = 0; k < line.length; k += 8) {
            double x = p.x() - line[k], y = p.y() - line[k + 1], z = p.z() - line[k + 2];
            double t = (x * line[k + 3] + y * line[k + 4] + z * line[k + 5]) / line[k + 6];
            // Heads and tails reach past the spine's ends, and their marks go on there.
            if (t < 0 && k > 0) t = 0;
            if (t > 1 && k + 8 < line.length) t = 1;
            x -= t * line[k + 3];
            y -= t * line[k + 4];
            z -= t * line[k + 5];
            double d = x * x + y * y + z * z;
            if (d < least) {
                least = d;
                y0 = y;
                along = line[k + 7] + t * Math.sqrt(line[k + 6]);
            }
        }
        high = y0 / thick;
        turn = Math.atan2(Math.abs(p.x()), y0) / Math.PI;
    }

    // ---- cells and noise -----------------------------------------------------------------------------------------

    /** Set by {@link #cell}: how far the nearest and the next middle are, in cells, and the nearest one's own number from 0 to 1. */
    private double near, next, id;

    /** The place on the hide rolled out flat: round from the top, and along. Marks laid on it are whole, where those of space are cut by it. */
    private Vec3 spread() { return new Vec3(turn * Math.PI * thick, 0, along); }

    /** Finds the marks round a place, one to a cell of space; false where the nearest cell is one left bare. */
    private boolean cell(Vec3 p, double size, double kept, boolean flat) {
        double x = Math.abs(p.x()) / size, y = p.y() / size, z = p.z() / size;
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y), cz = (int) Math.floor(z);
        near = next = 9;
        boolean on = false;
        for (int i = -1; i < 2; i++) for (int j = -1; j < 2; j++) for (int k = -1; k < 2; k++) {
            int n = (cx + i) * 73 + (cy + j) * 179 + (cz + k) * 283;
            double dx = cx + i + 0.15 + 0.7 * hash(11, n, 1) - x, dy = flat ? j : cy + j + 0.15 + 0.7 * hash(11, n, 2) - y, dz = cz + k + 0.15 + 0.7 * hash(11, n, 3) - z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < near) {
                next = near;
                near = d;
                id = hash(11, n, 4);
                on = hash(11, n, 5) < kept + 0.2;
            } else if (d < next) next = d;
        }
        return on;
    }

    private double hash(long a, long b, long c) { return Quirks.hash(seed, 900 + a, b, c); }

    private double soft(Vec3 p, double fine) { return CleanCoat.noise(Math.abs(p.x()) * fine + (seed & 63), p.y() * fine, p.z() * fine); }
}

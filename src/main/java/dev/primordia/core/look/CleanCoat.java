package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The look every creature is painted in: clean, bright colours in a few soft steps, with crisp edges between them and hardly any speckle.
 * It goes over a finished sheet. What is drawn there stays: which of the three colours a texel has, its lines and markings, and what is
 * fixed (teeth, claws, noses). What changes is the colour itself and its shading, which is worked out from where the texel is on the body
 * as it stands at rest, so it runs on from one box to the next.
 */
final class CleanCoat {
    /** The steps of shading a colour has to each side of itself, in halves, and how much one is lighter or darker. */
    private static final int HALVES = 6;
    private static final double LIGHTER = 0.30, DARKER = 0.68;
    /** What light and dark steps lean toward, and by how much a step. */
    private static final double[] WARM = linear(0xFFE9A8), COOL = linear(0x4A5C9A);
    /** How bright a full colour may be, so that a neon green doesn't glare; pale ones may be brighter, and yellows, which would turn brown. */
    private static final double MOST = 0.30, YELLOW = 0.22;

    /** What a box is, for its shading. */
    private enum Is { BODY, LIMB, EYES, SHEET }

    private final Img img;
    /** By texel: the colour it is painted in (0 base, 1 accent, 2 detail), 3 for fixed, -1 for clear, and its tone from 0 light to 4 deep. */
    private final byte[] channel;
    private final float[] tone;
    private final int[][] steps;
    private final Map<Integer, Integer> fixed = new HashMap<>();
    private final boolean[] done;
    /** The marking of the coat, or null; and the glow layer its lights go on, their colour, and whether there were any. */
    private CoatPattern marks;
    private Img glow;
    private int lights;
    private boolean lit;

    private CleanCoat(Img img, int[][] ramps, int[] paint) {
        this.img = img;
        int n = img.argb().length;
        channel = new byte[n];
        tone = new float[n];
        done = new boolean[n];
        Map<Integer, float[]> known = new HashMap<>();
        for (int c = 2; c >= 0; c--) for (int t = 0; t <= 2 * Ramp.DEEP; t++) known.put(Ramp.tone(ramps[c], t / 2.0), new float[]{c, t / 2f});
        int last = 0;
        float[] is = null;
        for (int i = 0; i < n; i++) {
            int c = img.argb()[i];
            if (Img.alpha(c) < 128) {
                channel[i] = -1;
                continue;
            }
            if (c != last) is = known.get(c & 0xFFFFFF); // neighbours are often alike
            last = c;
            channel[i] = is == null ? 3 : (byte) is[0];
            tone[i] = is == null ? 2 : is[1];
        }
        steps = new int[][]{
                steps(strong(paint[0], 1.7, 1.5, 0.62)),
                steps(strong(paint[1], 1.3, 1.06, 0.85)),
                steps(strong(paint[2], 1.5, 1.5, 0.62))};
    }

    /** Paints a creature's sheet anew. {@code rest} is its body as it stands at rest on that sheet. */
    static boolean paint(Img img, Img glow, int[][] ramps, Genome g, PartLookup parts, CreatureLook.Mesh rest, List<Vec3> spine, java.util.function.DoubleUnaryOperator girth, long seed) {
        CleanCoat c = new CleanCoat(img, ramps, new int[]{g.paint().base(), g.paint().accent(), g.paint().detail()});
        c.glow = glow;
        c.lights = Ramp.glow(g.paint().detail());
        c.body(g, parts, rest, spine, girth, seed);
        c.others();
        return c.lit;
    }

    // ---- colours -------------------------------------------------------------------------------------------------

    private static double[] linear(int rgb) {
        return new double[]{Math.pow((rgb >> 16 & 255) / 255.0, 2.2), Math.pow((rgb >> 8 & 255) / 255.0, 2.2), Math.pow((rgb & 255) / 255.0, 2.2)};
    }

    private static int packed(double[] c) {
        int out = 0;
        for (double v : c) out = out << 8 | (int) Math.round(255 * Math.pow(Math.max(0, Math.min(1, v)), 1 / 2.2));
        return out;
    }

    private static double grey(double[] c) { return 0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]; }

    /** A colour made fuller and lighter, as far as {@code top}, and never quite without any of the three lights. */
    private static double[] strong(int rgb, double full, double light, double top) {
        double[] c = linear(rgb);
        double g = grey(c), max = 1e-6, min = Math.min(c[0], Math.min(c[1], c[2]));
        full = Math.min(full, Math.max(1, g / Math.max(1e-6, g - min))); // no fuller than there is room for: past it an orange turns red
        min = 9;
        for (int i = 0; i < 3; i++) max = Math.max(max, c[i] = Math.max(0, g + (c[i] - g) * full) * light);
        double k = Math.min(1, top / max);
        max *= k;
        for (int i = 0; i < 3; i++) min = Math.min(min, c[i] *= k);
        if (min < 0.12 * max) {
            double t = 0.9 * (0.12 * max - min) / (max - min);
            for (int i = 0; i < 3; i++) c[i] += (max - c[i]) * t;
        }
        return c;
    }

    /** A colour's own steps, darkest first. */
    private static int[] steps(double[] c) {
        double most = MOST + YELLOW * Math.max(0, Math.min(1, (c[0] / Math.max(1e-6, c[1]) - 0.8) / 0.4));
        double lum = 0.21 * c[0] + 0.72 * c[1] + 0.07 * c[2], max = Math.max(1e-6, Math.max(c[0], Math.max(c[1], c[2]))), min = Math.min(c[0], Math.min(c[1], c[2]));
        double cap = 1 + (most - 1) * (1 - min / max), k = lum > cap ? cap / lum : 1;
        double[] own = {c[0] * k, c[1] * k, c[2] * k};
        int[] out = new int[2 * HALVES + 1];
        for (int i = 0; i < out.length; i++) out[i] = packed(toned(own, (i - HALVES) / 2.0));
        return out;
    }

    private static double[] toned(double[] c, double t) {
        double[] to = t > 0 ? WARM : COOL;
        double lean = t > 0 ? 0.10 * t : -0.055 * t, by = t > 0 ? 1 + LIGHTER * t : Math.pow(DARKER, -t), g = grey(c) / grey(to);
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = (c[i] + (to[i] * g - c[i]) * lean) * by;
        return out;
    }

    /** What is fixed, a little fuller; {@code t} shades bone and tooth. */
    private int fixed(int rgb, double t) {
        int half = (int) Math.round(Math.max(-2, Math.min(2, t)) * 2) + 4;
        return fixed.computeIfAbsent(rgb << 4 | half, k -> {
            double[] c = linear(rgb);
            double g = grey(c);
            for (int i = 0; i < 3; i++) c[i] = Math.max(0, g + (c[i] - g) * 1.3) * 1.1;
            return packed(c[0] + c[1] + c[2] > 0.6 ? toned(c, (half - 4) / 2.0) : c);
        });
    }

    private int shade(int ch, double t) {
        return steps[ch][Math.max(0, Math.min(2 * HALVES, HALVES + (int) Math.floor(t * 2 + 0.5)))];
    }

    // ---- the body ------------------------------------------------------------------------------------------------

    private void body(Genome g, PartLookup parts, CreatureLook.Mesh rest, List<Vec3> spine, java.util.function.DoubleUnaryOperator girth, long seed) {
        int n = rest.boxes().size();
        Is[] is = new Is[n];
        boolean[] kit = new boolean[n], hide = new boolean[n];
        line(spine);
        double hip = 0, thick = 0;
        for (double s = 0; s <= 1; s += 0.125) thick = Math.max(thick, girth.applyAsDouble(s));
        List<OrientedBox> eyes = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            OrientedBox b = rest.boxes().get(i);
            int own = i < rest.owners().size() ? rest.owners().get(i) : -1;
            PartDefinition def = own < 0 || own >= g.parts().size() ? null : parts.get(g.parts().get(own).partId()).orElse(null);
            boolean flat = Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.022 && Math.max(b.hx(), Math.max(b.hy(), b.hz())) > 0.05;
            is[i] = def != null && def.slot().is(PartSlot.EYES) ? Is.EYES : def != null && def.slot().is(PartSlot.LEG) ? Is.LIMB : flat ? Is.SHEET : Is.BODY;
            kit[i] = def == null || BodyKit.is(def.id());
            hide[i] = is[i] == Is.LIMB || is[i] == Is.BODY && (def == null || !def.slot().is(PartSlot.MOUTH));
            if (is[i] == Is.LIMB) hip = Math.max(hip, b.center().y() + b.hy());
            if (is[i] == Is.EYES && Math.max(b.hx(), b.hy()) > 0.03) eyes.add(b);
        }
        marks = CoatPattern.of(g.paint().pattern(), spine, thick, hip, eyes.stream().map(OrientedBox::center).toList(), seed);
        for (int i = 0; i < n; i++) {
            OrientedBox b = rest.boxes().get(i);
            if (b.skin() == null || is[i] == Is.EYES) continue; // every picture of a blinking eye is shaded alike, in others()
            double near = Double.MAX_VALUE, far = 0;
            if (is[i] == Is.SHEET) for (int k = 0; k < 8; k++) {
                Vec3 p = b.center().add(b.ax().scale(b.hx() * ((k & 1) * 2 - 1))).add(b.ay().scale(b.hy() * ((k & 2) - 1))).add(b.az().scale(b.hz() * ((k & 4) / 2 - 1)));
                off(p);
                near = Math.min(near, offBy);
                far = Math.max(far, offBy);
            }
            for (int f = 0; f < 6; f++) face(b, f, is[i], thick, hip, eyes, near, far, hide[i], kit[i]);
        }
    }

    /** The spine as numbers, with each piece's length squared, and what {@link #off} found: how far a point is from it, and its height there. */
    private double[] line;
    private double offBy, offY;

    private void line(List<Vec3> spine) {
        line = new double[(spine.size() - 1) * 7];
        for (int i = 0, k = 0; i + 1 < spine.size(); i++) {
            Vec3 a = spine.get(i), d = spine.get(i + 1).sub(a);
            for (double v : new double[]{a.x(), a.y(), a.z(), d.x(), d.y(), d.z(), Math.max(1e-12, d.dot(d))}) line[k++] = v;
        }
    }

    /** Finds the spine's nearest point: asked for nearly every texel, so it makes nothing new. */
    private void off(Vec3 p) {
        double least = Double.MAX_VALUE;
        for (int k = 0; k < line.length; k += 7) {
            double x = p.x() - line[k], y = p.y() - line[k + 1], z = p.z() - line[k + 2];
            double t = (x * line[k + 3] + y * line[k + 4] + z * line[k + 5]) / line[k + 6];
            t = t < 0 ? 0 : t > 1 ? 1 : t;
            x -= t * line[k + 3];
            y -= t * line[k + 4];
            z -= t * line[k + 5];
            double d = x * x + y * y + z * z;
            if (d < least) {
                least = d;
                offY = line[k + 1] + t * line[k + 4];
            }
        }
        offBy = Math.sqrt(least);
    }

    private void face(OrientedBox b, int f, Is is, double thick, double hip, List<OrientedBox> eyes, double near, double far, boolean hide, boolean kit) {
        float[] uv = b.skin().uv();
        double u0 = uv[f * 4], v0 = uv[f * 4 + 1], u1 = uv[f * 4 + 2], v1 = uv[f * 4 + 3];
        int x0 = (int) Math.floor(Math.min(u0, u1) + 0.01), y0 = (int) Math.floor(Math.min(v0, v1) + 0.01);
        int x1 = (int) Math.ceil(Math.max(u0, u1) - 0.01), y1 = (int) Math.ceil(Math.max(v0, v1) - 0.01);
        if (x1 <= x0 || y1 <= y0 || x0 < 0 || y0 < 0 || x1 > img.w() || y1 > img.h()) return;
        // Finely drawn sheets are painted in dabs the size of a plain pixel.
        double wide = 2 * (f < 2 ? b.hz() : b.hx()), high = 2 * (f == 2 || f == 3 ? b.hz() : b.hy());
        int gx = Math.max(1, (int) Math.round((x1 - x0) / Math.max(1e-6, wide * 16))), gy = Math.max(1, (int) Math.round((y1 - y0) / Math.max(1e-6, high * 16)));
        boolean marked = marks != null && hide, bare = marked && kit && own(x0, y0, x1, y1, 2) < 0.6, pale = bare && own(x0, y0, x1, y1, 1) < 0.6, broad = kit && Math.min(b.hx(), Math.min(b.hy(), b.hz())) > 0.08;
        boolean up = b.faceNormal(f).y() > 0.6, down = f == 2, top = f != 2 && f != 3 && (y1 - y0) / gy > 5;
        for (int y = y0; y < y1; y += gy) for (int x = x0; x < x1; x += gx) {
            int ex = Math.min(x1, x + gx), ey = Math.min(y1, y + gy);
            boolean all = true;
            for (int j = y; j < ey; j++) for (int i = x; i < ex; i++) all &= done[j * img.w() + i];
            if (all) continue;
            double a = 1 - 2 * ((x + ex) / 2.0 - u0) / (u1 - u0), d = 1 - 2 * ((y + ey) / 2.0 - v0) / (v1 - v0), px, py, pz;
            switch (f) { // Skin.at the other way round
                case 5 -> { px = a; py = d; pz = 1; }
                case 4 -> { px = -a; py = d; pz = -1; }
                case 1 -> { px = 1; py = d; pz = -a; }
                case 0 -> { px = -1; py = d; pz = a; }
                case 3 -> { px = a; py = 1; pz = -d; }
                default -> { px = a; py = -1; pz = d; }
            }
            Vec3 p = b.center().add(b.ax().scale(px * b.hx())).add(b.ay().scale(py * b.hy())).add(b.az().scale(pz * b.hz()));
            double side = Math.abs(p.x());
            double q = 1.5 * (noise(side * 3.4 + 3, p.y() * 3.4, p.z() * 3.4) - 0.5) + 0.7 * (noise(side * 13, p.y() * 13, p.z() * 13) - 0.5) + (up ? 0.1 : 0);
            double back = 0;
            if (is == Is.LIMB) q -= 0.9 * Math.max(0, 0.45 - p.y() / Math.max(0.01, hip));
            else {
                off(p);
                back = (p.y() - offY) / Math.max(0.01, thick);
                q += 0.2 * Math.max(-1, Math.min(1, back));
            }
            boolean rim = is == Is.SHEET && (x == x0 || y == y0 || ex == x1 || ey == y1);
            if (is == Is.SHEET) q += 0.9 * ((offBy - near) / Math.max(0.02, far - near) - 0.5) - (rim ? 0.9 : 0);
            if (top && y == y0) q += 0.35;
            boolean socket = is == Is.BODY && socket(eyes, p);
            for (int j = y; j < ey; j++) for (int i = x; i < ex; i++) {
                int at = j * img.w() + i;
                if (done[at] || channel[at] < 0) continue;
                done[at] = true;
                if (channel[at] == 3) {
                    img.argb()[at] = 0xFF000000 | fixed(img.argb()[at] & 0xFFFFFF, 0.6 * (noise(side * 9, p.y() * 9, p.z() * 9) - 0.5));
                    continue;
                }
                int ch = channel(i, j, x0, y0, x1, y1);
                double darker = 0;
                if (marked) {
                    int mark = marks.at(p, is == Is.LIMB);
                    if (bare && (ch == 2 || ch == 1 && marks.upper() && pale)) ch = 0; // the marks drawn on the sheet give way to the coat's own
                    if (ch == 0 || ch == 1 && marks.round() && mark != 0) {
                        ch = mark;
                        darker = marks.shade;
                    } else if (ch == 2 && broad && mark == 2 && marks.many()) ch = 1; // on a dark shell or cape the marks are pale
                    if (marks.lit) {
                        glow.set(i, j, 0xFF000000 | lights);
                        lit = true;
                    }
                }
                // The veins of a leaf and the rays of a fin are drawn in light and dark alone.
                double t = is == Is.SHEET ? q * 0.6 + (2 - tone[at]) * 0.75 : q + (2 - soft(i, j, x0, y0, x1, y1)) * 0.24;
                t += darker;
                if (ch == 0 && is == Is.BODY && (back > 0.7 || down)) t -= 0.4;
                if (ch == 0 && socket) t -= 0.9;
                img.argb()[at] = 0xFF000000 | shade(ch, t * 1.1);
            }
        }
    }

    /** The share of a face's hide that is painted in a colour other than the base one: all of it on a mane or a shell, some of it where marks are drawn on. */
    private double own(int x0, int y0, int x1, int y1, int in) {
        int all = 0, dark = 0;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            int c = channel[y * img.w() + x];
            if (c == 0 || c == in) all++;
            if (c == in) dark++;
        }
        return all == 0 ? 0 : (double) dark / all;
    }

    /** Whether a point lies close round an eye. */
    private static boolean socket(List<OrientedBox> eyes, Vec3 p) {
        for (OrientedBox e : eyes) {
            Vec3 d = p.sub(e.center());
            if (Math.abs(d.y()) < e.hy() + 0.04 && Math.abs(d.x()) < Math.max(e.hx(), e.hz()) + 0.04 && Math.abs(d.z()) < Math.max(e.hx(), e.hz()) + 0.04) return true;
        }
        return false;
    }

    /**
     * The colour a texel is painted in: its own, if it is part of a line or a mark, or else the one most of those round it have. So
     * stripes, veins and spots stay, and stray specks go.
     */
    private int channel(int x, int y, int x0, int y0, int x1, int y1) {
        int own = channel[y * img.w() + x], same = 0;
        for (int j = Math.max(y0, y - 1); j <= Math.min(y1 - 1, y + 1); j++) for (int i = Math.max(x0, x - 1); i <= Math.min(x1 - 1, x + 1); i++)
            if (channel[j * img.w() + i] == own) same++;
        if (same >= 3) return own;
        int[] many = new int[3];
        for (int j = Math.max(y0, y - 2); j <= Math.min(y1 - 1, y + 2); j++) for (int i = Math.max(x0, x - 2); i <= Math.min(x1 - 1, x + 2); i++) {
            int c = channel[j * img.w() + i];
            if (c >= 0 && c < 3) many[c]++;
        }
        return many[1] > many[0] ? many[2] > many[1] ? 2 : 1 : many[2] > many[0] ? 2 : 0;
    }

    /** How light or dark the sheet is drawn round a texel. */
    private double soft(int x, int y, int x0, int y0, int x1, int y1) {
        double sum = 0;
        int n = 0;
        for (int j = Math.max(y0, y - 1); j <= Math.min(y1 - 1, y + 1); j++) for (int i = Math.max(x0, x - 1); i <= Math.min(x1 - 1, x + 1); i++) {
            int at = j * img.w() + i;
            if (channel[at] < 0 || channel[at] == 3) continue;
            sum += tone[at];
            n++;
        }
        return n == 0 ? 2 : sum / n;
    }

    /** What no box shows as the body stands at rest, such as shut eyes, and the eyes themselves: only shaded as it is drawn. */
    private void others() {
        for (int i = 0; i < done.length; i++) if (!done[i] && channel[i] >= 0 && channel[i] < 3) img.argb()[i] = 0xFF000000 | shade(channel[i], (2 - tone[i]) * 0.6);
    }

    // ---- noise ---------------------------------------------------------------------------------------------------

    private static double hash(int x, int y, int z) {
        int n = x * 374761393 + y * 668265263 + z * 1441305727;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    static double noise(double px, double py, double pz) {
        int x = (int) Math.floor(px), y = (int) Math.floor(py), z = (int) Math.floor(pz);
        double a = ease(px - x), b = ease(py - y), c = ease(pz - z), out = 0;
        for (int i = 0; i < 8; i++)
            out += hash(x + (i & 1), y + (i >> 1 & 1), z + (i >> 2)) * ((i & 1) == 1 ? a : 1 - a) * ((i >> 1 & 1) == 1 ? b : 1 - b) * (i >> 2 == 1 ? c : 1 - c);
        return out;
    }

    private static double ease(double t) { return t * t * (3 - 2 * t); }
}

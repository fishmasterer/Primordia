package dev.primordia.core.anim;

import dev.primordia.core.look.Skin;

import java.util.ArrayList;
import java.util.List;

/**
 * The cloak of a lord or a ruler: thin cloth that lies on the back from the shoulders and hangs down over the flanks and the rump, in
 * narrow strips hinged twice on the way down. It is measured on the body that wears it as it stands ({@link #cut}), then laid on that
 * body however it moves ({@link #cloth}).
 */
public final class Cloak {
    /** Strips down the back, and across it. */
    private static final int ROWS = 6, ACROSS = 8;
    /** Strips that hang: on each flank, round each corner of the rump, and behind. */
    private static final int FLANK = 6, CORNER = 2, BEHIND = 4;
    private static final int HINGES = 3, HANGS = 2 * (FLANK + CORNER) + BEHIND;
    /** Along the spine: where the cloak starts, at the shoulders, and where it goes over the rump. */
    private static final double SHOULDERS = 0.7, RUMP = 0.17;
    /** The side of the cloth's texture, in pixels, and how many of them go to a block of a body drawn at its true size. */
    public static final int TEXTURE = 64;
    private static final double PIXELS = 16;

    /**
     * A piece of the cloth: a sheet with no thickness between four corners, given round it from the outside, each with its place on the
     * texture in pixels. Pieces side by side share their corners, so nothing shows between them however the cloth is pulled.
     *
     * @param out the way its outside faces
     */
    public record Sheet(Vec3[] corners, float[] uv, Vec3 out) {
        /** How dark the inside of the cloth is beside its outside. */
        public static final double INSIDE = 0.62;
        /** The order of its corners seen from inside. */
        public static final int[] BACK = {0, 3, 2, 1};

        /** The same sheet with each corner moved, as something that turns and grows but never bends. */
        public Sheet moved(java.util.function.UnaryOperator<Vec3> to) {
            Vec3[] at = new Vec3[4];
            for (int k = 0; k < 4; k++) at[k] = to.apply(corners[k]);
            return of(at[0], at[1], at[3], at[2], uv);
        }

        private static Sheet of(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] uv) {
            return new Sheet(new Vec3[]{a, b, d, c}, uv, d.sub(a).cross(c.sub(b)).normalize());
        }
    }

    /** One row over the back: how far along the spine, the cloth's height over it and half its width there. */
    private record Row(double s, double up, double half) {}

    private final Row[] rows;
    /** How much higher the cloth lies at each place on the back, over plates and studs that stand up a little. */
    private final double[][] lift = new double[ROWS + 1][ACROSS + 1];
    /** How far each hinge of a hanging strip's edge stands out from the edge of the back, so that it clears the legs. */
    private final double[][] out;
    private final double[] drop;
    private final double thick;
    /** How far ahead of the shoulders the chest ends. */
    private final double front;

    private Cloak(Row[] rows, double[][] out, double[] drop, double thick, double front) {
        this.rows = rows;
        this.out = out;
        this.drop = drop;
        this.thick = thick;
        this.front = front;
    }

    /**
     * Cuts a cloak for a body as it stands.
     *
     * @param body  the boxes of its trunk, head and neck
     * @param all   every box of it
     * @param scale how much bigger than its rig it is drawn
     */
    public static Cloak cut(CreatureRig.Pose pose, List<OrientedBox> body, List<OrientedBox> all, double scale) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        double thick = 0.5 / PIXELS / scale;
        double third = pose.spine().get(0).distanceTo(pose.spine().get(pose.spine().size() - 1)) * 0.12;
        double[] up = new double[ROWS + 1], half = new double[ROWS + 1];
        List<OrientedBox> trunk = body.stream().filter(b -> {
            double s = BodyMesher.spineParam(pose.spine(), b.center());
            return s > 0.08 && s < 0.74;
        }).toList();
        // A fin or a crest along the back isn't what the cloth lies on: it stands out of it.
        Vec3 across = new Frame(spine, 0.5).right;
        double widest = trunk.stream().mapToDouble(b -> wide(b, across)).max().orElse(0);
        List<OrientedBox> back = trunk.stream().filter(b -> wide(b, across) > widest * 0.4).toList();
        for (int k = 0; k <= ROWS; k++) {
            Vec3 at = spine.pointAt(s(k));
            Frame f = new Frame(spine, s(k));
            up[k] = half[k] = 0;
            for (OrientedBox b : back) for (double h : new double[]{-0.5, 0, 0.5}) up[k] = Math.max(up[k], reach(b, at.add(f.right.scale(h * third)), Vec3.UP));
            for (OrientedBox b : back) for (double h : new double[]{0.35, 0.65}) for (int d = -1; d <= 1; d += 2) half[k] = Math.max(half[k], reach(b, at.add(Vec3.UP.scale(h * up[k])), f.right.scale(d)));
        }
        Row[] rows = new Row[ROWS + 1];
        for (int k = 0; k <= ROWS; k++) {
            int a = Math.max(0, k - 1), b = Math.min(ROWS, k + 1);
            // Cloth pulled over a back doesn't follow each dip in it.
            rows[k] = new Row(s(k), Math.max(up[k], (up[a] + up[b]) / 2) + thick * 1.6, Math.max(half[k], (half[a] + half[b]) / 2) + thick * 1.6);
        }
        rows[0] = new Row(rows[0].s, up[0] + thick * 1.6, rows[0].half * 0.86);
        Vec3 chest = spine.pointAt(SHOULDERS).add(Vec3.UP.scale(-0.3 * rows[0].up));
        double front = body.stream().mapToDouble(b -> reach(b, chest, new Frame(spine, SHOULDERS).ahead)).filter(d -> d < 3 * rows[0].half).max().orElse(rows[0].half);
        double hip = spine.pointAt(s(ROWS)).y() + rows[ROWS].up;
        double[] drop = new double[HANGS + 1];
        double[][] out = new double[HANGS + 1][HINGES + 1];
        Cloak c = new Cloak(rows, out, drop, thick, front);
        c.over(pose, spine, all);
        for (int i = 0; i <= HANGS; i++) {
            double t = behind(i);
            drop[i] = hip * (0.24 + 0.44 * t);
            Rim rim = c.rim(spine, i);
            for (int h = 1; h <= HINGES; h++) {
                double y = rim.at.y() - drop[i] * h / HINGES;
                for (OrientedBox b : all) {
                    double[] tall = span(b, new Vec3(0, y, 0), Vec3.UP), wide = span(b, rim.at, rim.along), far = span(b, rim.at, rim.out);
                    if (tall[1] < -0.02 || tall[0] > drop[i] / HINGES || wide[1] < -0.06 || wide[0] > 0.06 || far[1] > drop[i] * 0.55) continue;
                    out[i][h] = Math.max(out[i][h], far[1] + thick * 4);
                }
                double least = drop[i] * h / HINGES * (0.08 + 0.09 * t);
                out[i][h] = Math.max(Math.max(out[i][h], least), out[i][h - 1]);
            }
        }
        // A strip lies beside its neighbours, not in and out with each leg.
        for (int n = 0; n < 2; n++) for (int h = 1; h <= HINGES; h++) {
            double[] was = new double[HANGS + 1];
            for (int i = 0; i <= HANGS; i++) was[i] = out[i][h];
            for (int i = 0; i <= HANGS; i++) out[i][h] = (was[Math.max(0, i - 1)] + 2 * was[i] + was[Math.min(HANGS, i + 1)]) / 4;
        }
        return c;
    }

    /**
     * The cloth on a body as it moves now, skinned from a texture {@link #TEXTURE} pixels square.
     *
     * @param far whether it is seen from far away: a few wide pieces that hang still
     */
    public List<Sheet> cloth(CreatureRig.Pose pose, CreatureRig.Motion m, double scale, boolean far) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        List<Sheet> cloth = new ArrayList<>();
        Vec3[][] back = new Vec3[ROWS + 1][ACROSS + 1];
        for (int k = 0; k <= ROWS; k++) {
            Frame f = new Frame(spine, rows[k].s);
            Vec3 at = spine.pointAt(rows[k].s);
            for (int i = 0; i <= ACROSS; i++) {
                double u = 2.0 * i / ACROSS - 1;
                back[k][i] = at.add(f.right.scale(u * rows[k].half)).add(f.ahead.scale(k < ROWS ? 0 : -round(rows[k], u))).add(Vec3.UP.scale(rows[k].up + lift[k][i] - (Math.abs(u) > 0.9 ? thick * 2 : 0)));
            }
        }
        Vec3[][] hang = new Vec3[HANGS + 1][HINGES + 1];
        double going = far ? 0 : Math.max(0, Math.min(1, m.moving()));
        for (int i = 0; i <= HANGS; i++) {
            Rim rim = rim(spine, i);
            double t = behind(i);
            boolean right = i > HANGS / 2;
            int d = right ? HANGS - i : i;
            hang[i][0] = d <= FLANK ? back[d][right ? ACROSS : 0] : back[ROWS][right ? ACROSS - (d - FLANK) : d - FLANK]; // the edge of the back itself
            for (int h = 1; h <= HINGES; h++) {
                double down = (double) h / HINGES, wave = i * 0.75 + h * 0.9;
                double sway = going * Math.sin(4 * Math.PI * m.cyclePhase() - wave) * (0.05 + 0.05 * t) + (far ? 0 : 0.018 * Math.sin(m.timeSeconds() * 1.7 - wave));
                double pleat = (i % 2 == 0 ? 0.035 : 0) * down;
                double off = out[i][h] + drop[i] * down * (sway + pleat + going * 0.22 * t * down);
                double y = drop[i] * down * (1 - going * 0.07 * t * down);
                hang[i][h] = rim.at.add(rim.out.scale(off)).add(Vec3.UP.scale(-y)).add(rim.ahead.scale(-going * 0.12 * drop[i] * down * down));
            }
        }
        int each = far ? 2 : 1;
        for (int k = 0; k < ROWS; k += each) for (int i = 0; i < ACROSS; i += each)
            cloth.add(piece(back[k][i], back[k][i + each], back[k + each][i], back[k + each][i + each], i * 4 + 16, k * 3, scale, false));
        if (far) {
            for (int i = 0; i < HANGS; i += 2) cloth.add(piece(hang[i][0], hang[i + 2][0], hang[i][HINGES], hang[i + 2][HINGES], i % 8 * 8, 28, scale, false));
            return cloth;
        }
        for (int i = 0; i < HANGS; i++) for (int h = 0; h < HINGES; h++) {
            // The hem is worn: every strip ends a little higher or lower than the next.
            double cut = 0.86 + 0.14 * ((i * 7 % 5) / 4.0);
            Vec3 a = hang[i][h], b = hang[i + 1][h], c = hang[i][h + 1], d = hang[i + 1][h + 1];
            if (h == HINGES - 1) {
                c = a.add(c.sub(a).scale(cut));
                d = b.add(d.sub(b).scale(cut));
            }
            cloth.add(piece(a, b, c, d, i % 8 * 8, 20 + h * 8, scale, h == HINGES - 1));
        }
        return cloth;
    }

    /** Raises the cloth over what would come through it. A fin or a tall spike does stand out of it, and its collar lies as it did. */
    private void over(CreatureRig.Pose pose, BodyMesher.Spine spine, List<OrientedBox> all) {
        for (OrientedBox b : all) {
            double[][] at = new double[8][];
            double most = 0, wide = 0;
            for (int n = 0; n < 8; n++) {
                Vec3 p = b.corner(n);
                double s = BodyMesher.spineParam(pose.spine(), p), k = (SHOULDERS - s) / (SHOULDERS - RUMP) * ROWS;
                if (k < 0 || k > ROWS) continue;
                Row a = rows[(int) k], z = rows[Math.min(ROWS, (int) k + 1)];
                Vec3 from = p.sub(spine.pointAt(s));
                double u = from.dot(new Frame(spine, s).right) / mix(a.half, z.half, k - (int) k), e = from.y() - mix(a.up, z.up, k - (int) k);
                wide = Math.max(wide, a.half);
                if (Math.abs(u) > 1 || e < -thick) continue;
                at[n] = new double[]{k, (u + 1) / 2 * ACROSS, e};
                most = Math.max(most, e);
            }
            if (most > wide * 0.3) continue;
            for (double[] p : at) if (p != null) for (int k = Math.max(1, (int) p[0]); k <= Math.min(ROWS, (int) p[0] + 1); k++) for (int i = (int) p[1]; i <= Math.min(ACROSS, (int) p[1] + 1); i++)
                lift[k][i] = Math.max(lift[k][i], p[2] + thick * 1.5);
        }
    }

    /** The collar, the strap that holds the cloak round the chest and its clasp: {@code DETAIL} cloth, {@code ACCENT} the clasp. */
    public List<OrientedBox> clasp(CreatureRig.Pose pose, double scale) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        Frame f = new Frame(spine, SHOULDERS);
        Vec3 at = spine.pointAt(SHOULDERS);
        Row r = rows[0];
        double p = 1 / PIXELS / scale;
        List<OrientedBox> out = new ArrayList<>();
        Vec3 top = at.add(Vec3.UP.scale(r.up)), clasp = at.add(f.ahead.scale(front)).add(Vec3.UP.scale(-0.3 * r.up));
        out.add(new OrientedBox(top.add(Vec3.UP.scale(-0.05 * p)), f.right, f.up, f.ahead, r.half + 0.3 * p, 0.5 * p, 0.8 * p, OrientedBox.Paint.DETAIL));
        for (int d = -1; d <= 1; d += 2) {
            Vec3 a = top.add(f.right.scale(d * r.half)), b = at.add(f.right.scale(d * r.half * 0.8)).add(f.ahead.scale(front * 0.75)).add(Vec3.UP.scale(0.15 * r.up));
            out.add(OrientedBox.between(a, b, 0.4 * p, 0.9 * p, Vec3.UP, OrientedBox.Paint.DETAIL));
            out.add(OrientedBox.between(b, clasp, 0.4 * p, 0.9 * p, Vec3.UP, OrientedBox.Paint.DETAIL));
        }
        out.add(new OrientedBox(clasp, f.right, f.up, f.ahead, 1.4 * p, 1.4 * p, 0.8 * p, OrientedBox.Paint.ACCENT));
        return out;
    }

    /** The colour of the cloth for a side that flies this one, 0xRRGGBB: quieter than its flag. */
    public static int colour(int side) { return mix(side, 0x6A5F55, 0.3); }

    /** What the cloth's grey texture is drawn in to come out in the {@link #colour} of a side. */
    public static int tint(int side) {
        int c = colour(side), out = 0xFF000000;
        for (int k = 0; k <= 16; k += 8) out |= Math.min(255, (c >> k & 255) * 255 / 214) << k;
        return out;
    }

    /** The colour of a box of the {@link #clasp}. */
    public static int colour(int side, OrientedBox.Paint paint) {
        return 0xFF000000 | (paint == OrientedBox.Paint.ACCENT ? 0xC79A45 : mix(colour(side), 0, 0.35));
    }

    private static int mix(int a, int b, double t) {
        int out = 0;
        for (int k = 0; k <= 16; k += 8) out |= (int) Math.round((a >> k & 255) * (1 - t) + (b >> k & 255) * t) << k;
        return out;
    }

    // ---- the cut ----------------------------------------------------------------------------------------------------

    private static double s(int row) { return SHOULDERS + (RUMP - SHOULDERS) * row / ROWS; }

    /** How far round to the back of the animal the edge of a hanging strip is: 0 by the shoulder, 1 behind. */
    private static double behind(int i) {
        int n = FLANK + CORNER, d = Math.min(i, HANGS - i);
        return Math.min(1, (double) d / n);
    }

    private record Frame(Vec3 ahead, Vec3 right, Vec3 up) {
        Frame(BodyMesher.Spine spine, double s) { this(spine.tangentAt(s).flatDir()); }

        Frame(Vec3 ahead) { this(ahead, Vec3.UP.cross(ahead).normalize(), Vec3.UP); }
    }

    /** A point on the edge of the back where cloth starts to hang: the way it falls outward, and along the edge. */
    private record Rim(Vec3 at, Vec3 out, Vec3 along, Vec3 ahead) {}

    private Rim rim(BodyMesher.Spine spine, int i) {
        boolean far = i > HANGS / 2;
        int d = far ? HANGS - i : i, side = far ? 1 : -1;
        if (d <= FLANK) { // down a flank
            double k = (double) d / FLANK * ROWS;
            int a = Math.min(ROWS - 1, (int) k);
            double t = k - a, s = rows[a].s + (rows[a + 1].s - rows[a].s) * t;
            Frame f = new Frame(spine, s);
            double half = mix(rows[a].half, rows[a + 1].half, t), up = mix(rows[a].up, rows[a + 1].up, t);
            Vec3 out = f.right.scale(side);
            if (d == FLANK) out = out.scale(0.92).add(f.ahead.scale(-0.38)).normalize();
            return new Rim(spine.pointAt(s).add(f.right.scale(side * half)).add(Vec3.UP.scale(up - thick * 2)), out, f.ahead, f.ahead);
        }
        Row r = rows[ROWS];
        Frame f = new Frame(spine, r.s);
        double u = 1 - (double) (d - FLANK) / (HANGS / 2.0 - FLANK); // 1 at the corner, 0 in the middle
        double turn = Math.min(1, (d - FLANK) / (double) (CORNER + 0.5)) * 0.75 + 0.25;
        Vec3 out = f.right.scale(side * Math.cos(turn * Math.PI / 2)).add(f.ahead.scale(-Math.sin(turn * Math.PI / 2))).normalize();
        return new Rim(spine.pointAt(r.s).add(f.right.scale(side * u * r.half)).add(f.ahead.scale(-round(r, u))).add(Vec3.UP.scale(r.up - thick * 0.2)).add(out.scale(-thick * 1.5)), out, f.right, f.ahead);
    }

    /** How far the cloth goes past the last row of the back before it falls, which rounds its edge off. */
    private static double round(Row last, double u) { return last.half * 0.28 * Math.sqrt(Math.max(0, 1 - u * u)); }

    /** A piece between four points, two above and two below. */
    private static Sheet piece(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int u, int v, double scale, boolean hem) {
        double l = c.add(d).sub(a).sub(b).length() / 2, w = Math.max(b.distanceTo(a), d.distanceTo(c));
        float pw = (float) Math.min(8, Math.max(1, Math.round(w * scale * PIXELS))), ph = (float) Math.max(1, Math.min(8, Math.round(l * scale * PIXELS)));
        float v0 = hem ? v + 8 - ph : v;
        return Sheet.of(a, b, c, d, new float[]{u, v0, u + pw, v0, u + pw, v0 + ph, u, v0 + ph});
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    /** How wide a box is across the body. */
    private static double wide(OrientedBox b, Vec3 across) {
        double[] on = span(b, b.center(), across);
        return on[1] - on[0];
    }

    /** How far along a line from a point a box ends, or 0 if the line misses it. */
    static double reach(OrientedBox b, Vec3 from, Vec3 way) {
        double in = -1e9, end = 1e9;
        Vec3 to = b.center().sub(from);
        Vec3[] axes = {b.ax(), b.ay(), b.az()};
        double[] half = {b.hx(), b.hy(), b.hz()};
        for (int i = 0; i < 3; i++) {
            double e = axes[i].dot(to), v = axes[i].dot(way);
            if (Math.abs(v) < 1e-6) {
                if (Math.abs(e) > half[i]) return 0;
                continue;
            }
            double p = (e - half[i]) / v, q = (e + half[i]) / v;
            in = Math.max(in, Math.min(p, q));
            end = Math.min(end, Math.max(p, q));
        }
        return end < Math.max(0, in) ? 0 : end;
    }

    /** How far a box reaches from a point along a direction: the least and the most. */
    private static double[] span(OrientedBox b, Vec3 from, Vec3 way) {
        double mid = b.center().sub(from).dot(way), r = Math.abs(b.ax().dot(way)) * b.hx() + Math.abs(b.ay().dot(way)) * b.hy() + Math.abs(b.az().dot(way)) * b.hz();
        return new double[]{mid - r, mid + r};
    }
}

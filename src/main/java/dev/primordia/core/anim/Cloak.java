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
    private static final int ROWS = 6, ACROSS = 4;
    /** Strips that hang: on each flank, round each corner of the rump, and behind. */
    private static final int FLANK = 6, CORNER = 2, BEHIND = 4;
    private static final int HINGES = 3, HANGS = 2 * (FLANK + CORNER) + BEHIND;
    /** Along the spine: where the cloak starts, at the shoulders, and where it goes over the rump. */
    private static final double SHOULDERS = 0.7, RUMP = 0.17;
    /** The side of the cloth's texture, in pixels, and how many of them go to a block of a body drawn at its true size. */
    public static final int TEXTURE = 64;
    private static final double PIXELS = 16;

    /** One row over the back: how far along the spine, the cloth's height over it and half its width there. */
    private record Row(double s, double up, double half) {}

    private final Row[] rows;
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
    public List<OrientedBox> cloth(CreatureRig.Pose pose, CreatureRig.Motion m, double scale, boolean far) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        List<OrientedBox> boxes = new ArrayList<>();
        Vec3[][] back = new Vec3[ROWS + 1][ACROSS + 1];
        for (int k = 0; k <= ROWS; k++) {
            Frame f = new Frame(spine, rows[k].s);
            Vec3 at = spine.pointAt(rows[k].s);
            for (int i = 0; i <= ACROSS; i++) {
                double u = 2.0 * i / ACROSS - 1;
                back[k][i] = at.add(f.right.scale(u * rows[k].half)).add(f.ahead.scale(k < ROWS ? 0 : -round(rows[k], u))).add(Vec3.UP.scale(rows[k].up - (Math.abs(u) > 0.9 ? thick * 2 : 0)));
            }
        }
        int each = far ? 2 : 1;
        for (int k = 0; k < ROWS; k += each) for (int i = 0; i < ACROSS; i += each)
            boxes.add(piece(back[k][i], back[k][i + each], back[k + each][i], back[k + each][i + each], i * 8 + 16, k * 3, scale, false));
        Vec3[][] hang = new Vec3[HANGS + 1][HINGES + 1];
        double going = far ? 0 : Math.max(0, Math.min(1, m.moving()));
        for (int i = 0; i <= HANGS; i++) {
            Rim rim = rim(spine, i);
            double t = behind(i);
            hang[i][0] = rim.at;
            for (int h = 1; h <= HINGES; h++) {
                double down = (double) h / HINGES, wave = i * 0.75 + h * 0.9;
                double sway = going * Math.sin(4 * Math.PI * m.cyclePhase() - wave) * (0.05 + 0.05 * t) + (far ? 0 : 0.018 * Math.sin(m.timeSeconds() * 1.7 - wave));
                double pleat = (i % 2 == 0 ? 0.035 : 0) * down;
                double off = out[i][h] + drop[i] * down * (sway + pleat + going * 0.22 * t * down);
                double y = drop[i] * down * (1 - going * 0.07 * t * down);
                hang[i][h] = rim.at.add(rim.out.scale(off)).add(Vec3.UP.scale(-y)).add(rim.ahead.scale(-going * 0.12 * drop[i] * down * down));
            }
        }
        if (far) {
            for (int i = 0; i < HANGS; i += 2) boxes.add(piece(hang[i][0], hang[i + 2][0], hang[i][HINGES], hang[i + 2][HINGES], i % 8 * 8, 28, scale, false));
            return boxes;
        }
        for (int i = 0; i < HANGS; i++) for (int h = 0; h < HINGES; h++) {
            // The hem is worn: every strip ends a little higher or lower than the next.
            double cut = h < HINGES - 1 ? 1 : 0.86 + 0.14 * ((i * 7 % 5) / 4.0);
            Vec3 a = hang[i][h], b = hang[i + 1][h], c = a.add(hang[i][h + 1].sub(a).scale(cut)), d = b.add(hang[i + 1][h + 1].sub(b).scale(cut));
            boxes.add(piece(a, b, c, d, i % 8 * 8, 20 + h * 8, scale, h == HINGES - 1));
        }
        return boxes;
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

    /** A flat piece between four points, two above and two below. */
    private OrientedBox piece(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int u, int v, double scale, boolean hem) {
        Vec3 mid = a.add(b).add(c).add(d).scale(0.25), down = c.add(d).sub(a).sub(b), wide = b.add(d).sub(a).sub(c);
        double l = down.length() / 2, w = Math.max(b.distanceTo(a), d.distanceTo(c));
        Vec3 y = down.normalize().scale(-1), x = wide.sub(y.scale(wide.dot(y))).normalize(), z = x.cross(y).normalize();
        float pw = (float) Math.min(8, Math.max(1, Math.round(w * scale * PIXELS))), ph = (float) Math.max(1, Math.min(8, Math.round(l * scale * PIXELS)));
        float v0 = hem ? v + 8 - ph : v;
        float[] uv = new float[24];
        for (int f = 0; f < 6; f++) {
            uv[f * 4] = u; uv[f * 4 + 1] = v0;
            uv[f * 4 + 2] = f < 2 ? u + 1 : u + pw; uv[f * 4 + 3] = f == 2 || f == 3 ? v0 + 1 : v0 + ph;
        }
        return new OrientedBox(mid, x, y, z, w / 2 + thick * 0.35, l / 2 + thick * 0.35, thick / 2, OrientedBox.Paint.BASE, new Skin(uv, false));
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    /** How wide a box is across the body. */
    private static double wide(OrientedBox b, Vec3 across) {
        double[] on = span(b, b.center(), across);
        return on[1] - on[0];
    }

    /** How far along a line from a point a box ends, or 0 if the line misses it. */
    private static double reach(OrientedBox b, Vec3 from, Vec3 way) {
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

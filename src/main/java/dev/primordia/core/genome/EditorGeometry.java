package dev.primordia.core.genome;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.Img;
import dev.primordia.core.part.PartSlot;

import java.util.List;

/**
 * Geometry for the editor's direct manipulation: ray-picking against the posed boxes, turning a point on the
 * body back into a spine position and angle, and symmetry snapping. Pure maths, so it is unit tested.
 */
public final class EditorGeometry {
    private EditorGeometry() {}

    /** A part dropped this close (degrees) to the top or bottom centre line snaps onto it and stays single. */
    public static final double CENTRE_SNAP_DEG = 15;

    /** The nearest hit of a ray: which box, how far along the ray, and the point hit. */
    public record Hit(int box, double t, Vec3 point) {}

    /** Nearest box the ray {@code origin + t * dir} (t >= 0) passes through, or null. */
    public static Hit raycast(Vec3 origin, Vec3 dir, List<OrientedBox> boxes) {
        Hit best = null;
        for (int i = 0; i < boxes.size(); i++) {
            double t = intersect(origin, dir, boxes.get(i));
            if (t >= 0 && (best == null || t < best.t())) best = new Hit(i, t, origin.add(dir.scale(t)));
        }
        return best;
    }

    /** The renderer leaves out texels fainter than this (0..255), so a click passes through them too. */
    static final int SEEN_ALPHA = 26;

    /**
     * As {@link #raycast}, but only where a box shows: a ray goes through the clear texels of a skinned box, so the empty
     * corners of a painted wing, fin or frill don't hide what is behind them.
     */
    public static Hit raycastSeen(Vec3 origin, Vec3 dir, List<OrientedBox> boxes, Img atlas) {
        Hit best = null;
        for (int i = 0; i < boxes.size(); i++) {
            double t = seen(origin, dir, boxes.get(i), atlas);
            if (t >= 0 && (best == null || t < best.t())) best = new Hit(i, t, origin.add(dir.scale(t)));
        }
        return best;
    }

    /** The distance to the first painted texel of the box on the ray, on its near face or through that on the inside of its far one, or -1. */
    private static double seen(Vec3 origin, Vec3 dir, OrientedBox b, Img atlas) {
        if (b.skin() == null || atlas == null) return intersect(origin, dir, b);
        Vec3 d = origin.sub(b.center());
        Vec3[] axes = {b.ax(), b.ay(), b.az()};
        double[] half = {b.hx(), b.hy(), b.hz()};
        double tMin = Double.NEGATIVE_INFINITY, tMax = Double.POSITIVE_INFINITY;
        int in = -1, out = -1; // faces in OrientedBox.FACES order: -x, +x, -y, +y, -z, +z
        for (int k = 0; k < 3; k++) {
            double o = d.dot(axes[k]), v = dir.dot(axes[k]);
            if (Math.abs(v) < 1e-12) {
                if (Math.abs(o) > half[k]) return -1;
                continue;
            }
            double near = ((v > 0 ? -half[k] : half[k]) - o) / v, far = ((v > 0 ? half[k] : -half[k]) - o) / v;
            if (near > tMin) { tMin = near; in = 2 * k + (v > 0 ? 0 : 1); }
            if (far < tMax) { tMax = far; out = 2 * k + (v > 0 ? 1 : 0); }
        }
        if (tMin > tMax) return -1;
        if (tMin >= 0 && painted(b, in, d.add(dir.scale(tMin)), atlas)) return tMin;
        return tMax >= 0 && painted(b, out, d.add(dir.scale(tMax)), atlas) ? tMax : -1;
    }

    /** Whether the texel of a face at {@code p}, a point on it from the box's middle, is one that is drawn. */
    private static boolean painted(OrientedBox b, int face, Vec3 p, Img atlas) {
        if (face < 0) return false;
        float[] uv = b.skin().uv();
        float u0 = Math.min(uv[face * 4], uv[face * 4 + 2]), u1 = Math.max(uv[face * 4], uv[face * 4 + 2]);
        float v0 = Math.min(uv[face * 4 + 1], uv[face * 4 + 3]), v1 = Math.max(uv[face * 4 + 1], uv[face * 4 + 3]);
        if (u1 - u0 < 1e-3 || v1 - v0 < 1e-3) return false; // the edge of a flat plane
        float[] at = b.skin().at(face, part(p.dot(b.ax()), b.hx()), part(p.dot(b.ay()), b.hy()), part(p.dot(b.az()), b.hz()));
        int x = (int) Math.floor(clamp(at[0], u0, u1 - 1e-3)), y = (int) Math.floor(clamp(at[1], v0, v1 - 1e-3));
        return x >= 0 && y >= 0 && x < atlas.w() && y < atlas.h() && Img.alpha(atlas.get(x, y)) >= SEEN_ALPHA;
    }

    private static double part(double at, double half) { return half < 1e-9 ? 0 : clamp(at / half, -1, 1); }

    /** Hide test in the box's own axes; the entry distance, or -1 if the ray misses. */
    static double intersect(Vec3 origin, Vec3 dir, OrientedBox b) {
        Vec3 d = origin.sub(b.center());
        Vec3[] axes = {b.ax(), b.ay(), b.az()};
        double[] half = {b.hx(), b.hy(), b.hz()};
        double tMin = Double.NEGATIVE_INFINITY, tMax = Double.POSITIVE_INFINITY;
        for (int k = 0; k < 3; k++) {
            double o = d.dot(axes[k]), v = dir.dot(axes[k]);
            if (Math.abs(v) < 1e-12) {
                if (Math.abs(o) > half[k]) return -1;
                continue;
            }
            double t1 = (-half[k] - o) / v, t2 = (half[k] - o) / v;
            tMin = Math.max(tMin, Math.min(t1, t2));
            tMax = Math.min(tMax, Math.max(t1, t2));
            if (tMin > tMax) return -1;
        }
        if (tMax < 0) return -1;
        return Math.max(0, tMin);
    }

    /** Spine position (0 tail .. 1 head) and angle (0 top, 90 right, 180 bottom, 270 left) of a point near the body. */
    public record Surface(double seg, double angleDeg) {}

    /** Projects {@code point} onto the posed spine polyline (tail to head) and measures its angle around it. */
    public static Surface surfaceAt(Vec3 point, List<Vec3> spine) {
        int n = spine.size() - 1;
        double bestDist = Double.MAX_VALUE, bestS = 0;
        Vec3 bestOn = spine.get(0), bestFwd = new Vec3(0, 0, 1);
        for (int i = 0; i < n; i++) {
            Vec3 a = spine.get(i), b = spine.get(i + 1), ab = b.sub(a);
            double len2 = ab.dot(ab);
            double t = len2 < 1e-12 ? 0 : Math.max(0, Math.min(1, point.sub(a).dot(ab) / len2));
            Vec3 on = a.add(ab.scale(t));
            double dist = point.distanceTo(on);
            if (dist < bestDist) {
                bestDist = dist;
                bestS = (i + t) / n;
                bestOn = on;
                bestFwd = ab.normalize();
            }
        }
        Vec3 up = bestFwd.upAcross();
        Vec3 right = up.cross(bestFwd).normalize();
        Vec3 r = point.sub(bestOn);
        double angle = Math.toDegrees(Math.atan2(r.dot(right), r.dot(up)));
        return new Surface(bestS, ((angle % 360) + 360) % 360);
    }

    /**
     * Moves a part to a point on the body, with symmetry: near the top or bottom centre line it snaps there and
     * stays single; elsewhere it is mirrored unless {@code asymmetric} (a held key) says otherwise. Mouths always
     * sit at the head and tail fins at the tail end, so only their position along the spine follows the drag
     * where that makes sense.
     */
    public static PartPlacement moveTo(PartPlacement p, PartSlot slot, Surface s, boolean asymmetric) {
        double seg = Math.max(0, Math.min(1, s.seg()));
        double angle = s.angleDeg();
        boolean mirror;
        if (slot.is(PartSlot.MOUTH)) return p;
        if (slot.is(PartSlot.LEG)) {
            // Legs hang below the sides; only the spine position and side follow the drag.
            angle = angle > 180 ? 270 : 90;
            mirror = !asymmetric;
        } else if (Math.min(Math.abs(angle), 360 - angle) <= CENTRE_SNAP_DEG) {
            angle = 0;
            mirror = false;
        } else if (Math.abs(angle - 180) <= CENTRE_SNAP_DEG) {
            angle = 180;
            mirror = false;
        } else {
            mirror = !asymmetric;
        }
        // Keep the primary copy on the right so the mirrored one is on the left; it reads the same either way.
        if (mirror && angle > 180) angle = 360 - angle;
        return new PartPlacement(p.partId(), seg, angle, p.offset(), p.scale(), mirror, p.shape());
    }

    /**
     * Where a point on the head box puts a part that rides the head. Eyes sit in the face: height on the head picks
     * the placement angle the look reads as eye height (0.25 - angle/180 * 0.9 of the half height, as
     * {@code CreatureLook.eyeCentre}), and the side picks right (angle under 180) or left. Horns, frills and other
     * details go on the head's surface: front to back picks seg 0.84 to 1, the way around picks the angle.
     */
    public static Surface onHead(Vec3 point, OrientedBox head, PartSlot slot) {
        Vec3 d = point.sub(head.center());
        double x = clamp(d.dot(head.ax()) / Math.max(1e-6, head.hx()), -1, 1);
        double y = clamp(d.dot(head.ay()) / Math.max(1e-6, head.hy()), -1, 1);
        double z = clamp(d.dot(head.az()) / Math.max(1e-6, head.hz()), -1, 1);
        if (slot.is(PartSlot.EYES)) {
            double a = clamp((0.25 - y) / 0.9 * 180, 15, 165);
            return new Surface(0.95, x >= 0 ? a : 360 - a);
        }
        double a = Math.toDegrees(Math.atan2(x * head.hx(), y * head.hy()));
        return new Surface(0.84 + 0.16 * (z + 1) / 2, ((a % 360) + 360) % 360);
    }

    /** The point on the ray {@code origin + t * dir} closest to the spine polyline: where a drag off the body aims. */
    public static Vec3 nearestOnRay(Vec3 origin, Vec3 dir, List<Vec3> spine) {
        double best = Double.MAX_VALUE;
        Vec3 out = origin;
        for (int i = 0; i + 1 < spine.size(); i++) {
            for (int k = 0; k <= 8; k++) {
                Vec3 q = spine.get(i).scale(1 - k / 8.0).add(spine.get(i + 1).scale(k / 8.0));
                double t = Math.max(0, q.sub(origin).dot(dir));
                Vec3 on = origin.add(dir.scale(t));
                double dd = on.distanceTo(q);
                if (dd < best) { best = dd; out = on; }
            }
        }
        return out;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}

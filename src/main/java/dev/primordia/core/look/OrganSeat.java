package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;

import java.util.List;
import java.util.function.IntPredicate;

/**
 * Where an organ grows: on any spot of the hide, of the trunk, the head, the tail or a limb, standing straight out of the skin there and going with it.
 *
 * <p>A placement's {@code offset} says how far the spot is from the spine: {@code y} outward at the placement's own angle and {@code z} toward the head, in
 * {@link #REACH}es of a block (a leg is longer than an offset may be). Without one an organ is where every other part of the back would be.
 */
public final class OrganSeat {
    private OrganSeat() {}

    /** Blocks to one of a placement's offset. */
    public static final double REACH = 3;

    private static final double PX = 1 / 16.0;

    /** Fixed to the {@code nth} box of part {@code owner} (-1 the body), at a point by its half sizes, and two of the organ's axes by the box's own.
     * {@code lift} is how far out of it the organ stands, where it is a dip in the hide; {@code across} and {@code along} are how much hide there is for it. */
    record Hold(int owner, int nth, Vec3 at, Vec3 up, Vec3 ahead, double lift, double across, double along) {}

    /** A creature's body and limbs as they stand at rest, on which its organs were seated. */
    public record Rest(List<OrientedBox> boxes, List<Integer> owners, List<Vec3> spine) {
        /** Where {@code p}, a point on the {@code k}th of the boxes as they are drawn now, is at rest. */
        public Vec3 at(List<OrientedBox> now, List<Integer> nowOwners, int k, Vec3 p) {
            int owner = nowOwners.get(k), nth = 0;
            for (int i = 0; i < k; i++) if (nowOwners.get(i) == owner) nth++;
            for (int i = 0; i < owners.size(); i++) {
                if (owners.get(i) != owner || nth-- > 0) continue;
                OrientedBox a = now.get(k), b = boxes.get(i);
                Vec3 d = p.sub(a.center());
                return b.center().add(b.ax().scale(part(d.dot(a.ax()), a.hx()) * b.hx())).add(b.ay().scale(part(d.dot(a.ay()), a.hy()) * b.hy())).add(b.az().scale(part(d.dot(a.az()), a.hz()) * b.hz()));
            }
            return p;
        }

        private static double part(double at, double half) { return half < 1e-9 ? 0 : at / half; }
    }

    /** The offset that puts an organ on {@code point}, seen from the spine at {@code on} with {@code out} and {@code ahead} as its directions there. */
    public static Vec3 offset(Vec3 point, Vec3 on, Vec3 out, Vec3 ahead) {
        Vec3 d = point.sub(on);
        return new Vec3(0, d.dot(out) / REACH, d.dot(ahead) / REACH);
    }

    /** The point a placement with an offset asks for. */
    static Vec3 spot(BodyMesher.Spine spine, PartPlacement p, double angleDeg) {
        Vec3 ahead = spine.tangentAt(p.seg()), out = BodyMesher.radialDir(ahead, angleDeg);
        return spine.pointAt(p.seg()).add(out.scale(p.offset().y() * REACH)).add(ahead.scale(p.offset().z() * REACH));
    }

    /** Whether something can grow on a box: not on a painted plane, nor on a claw or a quill. */
    static boolean firm(OrientedBox b) {
        double[] h = {b.hx(), b.hy(), b.hz()};
        java.util.Arrays.sort(h);
        return h[0] > 0.3 * PX && h[1] > 0.7 * PX;
    }

    /** A point moved outward until it is out of every box that {@code in} takes. */
    static Vec3 clear(List<OrientedBox> boxes, IntPredicate in, Vec3 p, Vec3 out) {
        for (int step = 0; step < 40; step++) {
            double most = 0;
            for (int i = 0; i < boxes.size(); i++) if (in.test(i)) most = Math.max(most, deep(boxes.get(i), p));
            if (most < 0.1 * PX) return p;
            p = p.add(out.scale(0.5 * PX));
        }
        return p;
    }

    /** How far inside a box a point is; 0 outside. */
    private static double deep(OrientedBox b, Vec3 p) {
        Vec3 d = p.sub(b.center());
        return Math.max(0, Math.min(b.hx() - Math.abs(d.dot(b.ax())), Math.min(b.hy() - Math.abs(d.dot(b.ay())), b.hz() - Math.abs(d.dot(b.az())))));
    }

    /** The hide nearest a point. {@code out} is the way the body faces there, which decides between two faces that meet; null if there is none. */
    static Hold on(List<OrientedBox> boxes, List<Integer> owners, IntPredicate in, Vec3 p, Vec3 out, Vec3 ahead) {
        int best = -1, face = 0;
        double least = 1e9;
        for (int i = 0; i < boxes.size(); i++) {
            if (!in.test(i) || !firm(boxes.get(i))) continue;
            OrientedBox b = boxes.get(i);
            Vec3 d = p.sub(b.center());
            Vec3[] ax = {b.ax(), b.ay(), b.az()};
            double[] h = {b.hx(), b.hy(), b.hz()};
            for (int f = 0; f < 6; f++) {
                int k = f / 2;
                double s = f % 2 == 0 ? 1 : -1, far = 0;
                for (int j = 0; j < 3; j++) {
                    double v = d.dot(ax[j]), at = j == k ? s * h[j] : Math.max(-h[j], Math.min(h[j], v));
                    far += (v - at) * (v - at);
                }
                far = Math.sqrt(far) + 0.6 * PX * (1 - s * ax[k].dot(out));
                if (far < least) { least = far; best = i; face = f; }
            }
        }
        if (best < 0) return null;
        OrientedBox b = boxes.get(best);
        Vec3[] ax = {b.ax(), b.ay(), b.az()};
        double[] h = {b.hx(), b.hy(), b.hz()}, at = new double[3];
        Vec3 d = p.sub(b.center()), n = ax[face / 2].scale(face % 2 == 0 ? 1 : -1), foot = b.center();
        for (int j = 0; j < 3; j++) {
            at[j] = j == face / 2 ? (face % 2 == 0 ? 1 : -1) : Math.max(-1, Math.min(1, d.dot(ax[j]) / h[j]));
            foot = foot.add(ax[j].scale(at[j] * h[j]));
        }
        // The body is round and its boxes aren't: the organ leans a little to the way the body faces there.
        Vec3 up = n.add(out.scale(0.45)).normalize();
        Vec3 z = ahead.sub(up.scale(ahead.dot(up)));
        if (z.length() < 0.35) z = Vec3.UP.sub(up.scale(Vec3.UP.dot(up))); // on the breast or the brow, its front is up
        z = z.normalize();
        Vec3 across = up.cross(z);
        double lift = 0;
        while (lift < 2 * PX) {
            int buried = 0;
            for (int k = 0; k < 8; k++) {
                double turn = k * Math.PI / 4;
                Vec3 q = foot.add(up.scale(lift + 0.8 * PX)).add(across.scale(2.4 * PX * Math.cos(turn))).add(z.scale(2.4 * PX * Math.sin(turn)));
                if (inside(boxes, in, q)) buried++;
            }
            if (buried < 3) break;
            lift += 0.5 * PX;
        }
        Vec3 under = foot.add(up.scale(lift - 1.2 * PX));
        int owner = owners.get(best), nth = 0;
        for (int i = 0; i < best; i++) if (owners.get(i) == owner) nth++;
        return new Hold(owner, nth, new Vec3(at[0], at[1], at[2]), new Vec3(up.dot(ax[0]), up.dot(ax[1]), up.dot(ax[2])), new Vec3(z.dot(ax[0]), z.dot(ax[1]), z.dot(ax[2])), lift, wide(boxes, in, under, across), wide(boxes, in, under, z));
    }

    private static boolean inside(List<OrientedBox> boxes, IntPredicate in, Vec3 p) {
        for (int i = 0; i < boxes.size(); i++) if (in.test(i) && deep(boxes.get(i), p) > 0.05 * PX) return true;
        return false;
    }

    /** How far the hide goes on both ways from a point, up to half a block each. */
    private static double wide(List<OrientedBox> boxes, IntPredicate in, Vec3 p, Vec3 way) {
        double w = 0;
        for (int side = -1; side <= 1; side += 2) for (int k = 1; k <= 8 && inside(boxes, in, p.add(way.scale(side * k * PX))); k++) w += PX;
        return w + PX;
    }

    /** The frame an organ stands in now, or null if what it grew on isn't drawn. */
    static CreatureLook.Frame now(Hold hold, List<OrientedBox> boxes, List<Integer> owners) {
        int nth = 0;
        for (int i = 0; i < owners.size(); i++) {
            if (owners.get(i) != hold.owner() || nth++ < hold.nth()) continue;
            OrientedBox b = boxes.get(i);
            Vec3 o = b.center().add(b.ax().scale(hold.at().x() * b.hx())).add(b.ay().scale(hold.at().y() * b.hy())).add(b.az().scale(hold.at().z() * b.hz()));
            Vec3 y = along(b, hold.up()).normalize(), z = along(b, hold.ahead());
            z = z.sub(y.scale(z.dot(y))).normalize();
            o = o.add(y.scale(hold.lift()));
            return new CreatureLook.Frame(o, y.cross(z).normalize(), y, z);
        }
        return null;
    }

    private static Vec3 along(OrientedBox b, Vec3 v) { return b.ax().scale(v.x()).add(b.ay().scale(v.y())).add(b.az().scale(v.z())); }
}

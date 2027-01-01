package dev.primordia.core.remains;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ApexLook;
import dev.primordia.core.part.PartLookup;

import java.util.List;

/**
 * A dead body where it is seen: toppled from its feet onto its flank, so all of it lies to one side of where it stood. What is
 * aimed at it meets these boxes and not the one it walked about in. Points are in blocks from where its feet were, in the
 * world's directions.
 */
public final class LyingBody {
    /** How near a look may pass and still touch it, in blocks: a leg or a wing's edge is thin. */
    private static final double NEAR = 0.03;

    private final List<Vec3> spine;
    private final List<OrientedBox> boxes;
    private final double scale, lift, keelSin, keelCos, yawSin, yawCos;

    /** @param motion {@link #motion}, which {@code pose} and {@code boxes} were made with */
    public LyingBody(CreatureRig rig, CreatureRig.Motion motion, CreatureRig.Pose pose, List<OrientedBox> boxes, double scale, float yawDeg) {
        this.spine = pose.spine();
        this.boxes = boxes;
        this.scale = scale;
        boolean over = CreatureRig.keel(motion) != 0;
        double keel = Math.toRadians(CreatureRig.keel(motion)), yaw = Math.toRadians(yawDeg + CreatureRig.spin(motion));
        lift = over ? scale * rig.flank(motion) : 0;
        keelSin = Math.sin(keel);
        keelCos = Math.cos(keel);
        yawSin = Math.sin(yaw);
        yawCos = Math.cos(yaw);
    }

    /** With plain boxes for its parts, which need none of a client's art. */
    public static LyingBody plain(Genome g, PartLookup parts, CreatureRig rig, boolean apex, double scale, float yawDeg) {
        CreatureRig.Motion m = motion(g, apex);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        return new LyingBody(rig, m, pose, BodyMesher.build(g, parts, rig, pose, m, 0), scale, yawDeg);
    }

    /** As the fall of this body left it. */
    public static CreatureRig.Motion motion(Genome g, boolean apex) {
        FightPose pose = DeathMotion.lying(apex ? ApexLook.of(g) : null, apex);
        return new CreatureRig.Motion(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Life.NONE.fighting(pose, null));
    }

    /** From the body's own space to the world's, as CreatureRenderer places it. */
    Vec3 out(Vec3 p) {
        double x = -p.x() * scale, y = p.y() * scale, z = p.z() * scale;
        double side = x * keelCos - y * keelSin, up = x * keelSin + y * keelCos + lift;
        return new Vec3(side * yawCos - z * yawSin, up, side * yawSin + z * yawCos);
    }

    /** And back. */
    private Vec3 in(Vec3 w) {
        double side = w.x() * yawCos + w.z() * yawSin, z = w.z() * yawCos - w.x() * yawSin, up = w.y() - lift;
        return new Vec3(-(side * keelCos + up * keelSin) / scale, (up * keelCos - side * keelSin) / scale, z / scale);
    }

    /** The middle of it. */
    public Vec3 middle() {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 p : spine) sum = sum.add(p);
        return out(sum.scale(1.0 / spine.size()));
    }

    /** The lowest and the highest corner of all there is of it. */
    public Vec3[] bounds() {
        double big = Double.MAX_VALUE;
        Vec3 lo = new Vec3(big, big, big), hi = new Vec3(-big, -big, -big);
        for (OrientedBox b : boxes) for (int i = 0; i < 8; i++) {
            Vec3 c = out(b.corner(i));
            lo = new Vec3(Math.min(lo.x(), c.x()), Math.min(lo.y(), c.y()), Math.min(lo.z(), c.z()));
            hi = new Vec3(Math.max(hi.x(), c.x()), Math.max(hi.y(), c.y()), Math.max(hi.z(), c.z()));
        }
        return boxes.isEmpty() ? new Vec3[]{Vec3.ZERO, Vec3.ZERO} : new Vec3[]{lo, hi};
    }

    /** Where a look from one point to another first meets it, or null if it goes by. */
    public Vec3 meets(Vec3 from, Vec3 to) {
        Vec3 a = in(from), way = in(to).sub(a);
        double first = Double.MAX_VALUE;
        for (OrientedBox b : boxes) first = Math.min(first, meets(b, a, way, NEAR / scale));
        return first > 1 ? null : from.add(to.sub(from).scale(first));
    }

    private static double meets(OrientedBox b, Vec3 a, Vec3 way, double near) {
        Vec3 o = a.sub(b.center());
        Vec3[] axes = b.measures();
        double[] half = {b.hx() + near, b.hy() + near, b.hz() + near};
        double enter = 0, leave = 1;
        for (int i = 0; i < 3; i++) {
            double at = o.dot(axes[i]), d = way.dot(axes[i]);
            if (Math.abs(d) < 1e-9) {
                if (Math.abs(at) > half[i]) return Double.MAX_VALUE;
                continue;
            }
            double s = (-half[i] - at) / d, t = (half[i] - at) / d;
            enter = Math.max(enter, Math.min(s, t));
            leave = Math.min(leave, Math.max(s, t));
        }
        return enter <= leave ? enter : Double.MAX_VALUE;
    }

    /** How far along the spine is nearest to a point: 0 at the tail, 1 at the head, as parts are placed. */
    public double seg(Vec3 world) {
        Vec3 p = in(world);
        int n = spine.size() - 1;
        double best = Double.MAX_VALUE, seg = 0.5;
        for (int i = 0; i < n; i++) {
            Vec3 a = spine.get(i), d = spine.get(i + 1).sub(a);
            double t = Math.max(0, Math.min(1, p.sub(a).dot(d) / Math.max(1e-9, d.dot(d)))), far = p.distanceTo(a.add(d.scale(t)));
            if (far < best) {
                best = far;
                seg = (i + t) / n;
            }
        }
        return seg;
    }
}

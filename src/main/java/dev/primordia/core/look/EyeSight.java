package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * How well a body's eyes can be seen from a spot, past its own snout, horns, collar and shoulders and the tool it has. For the view of a talk
 * ({@link dev.primordia.core.civ.rival.TalkShots}). The body stands at rest. No game classes.
 */
public final class EyeSight {
    /** @param front the way it faces, or null for one that sees all round */
    private record Eye(Vec3 at, double size, Vec3 front) {}

    /** A box in the way, by the three directions that measure it. */
    private record Block(Vec3 at, Vec3 x, Vec3 y, Vec3 z, double hx, double hy, double hz, double reach) {
        static Block of(OrientedBox b) {
            Vec3[] m = b.measures();
            return new Block(b.center(), m[0], m[1], m[2], b.hx(), b.hy(), b.hz(), Math.sqrt(b.hx() * b.hx() + b.hy() * b.hy() + b.hz() * b.hz()));
        }

        /** Whether the way from {@code a}, as long as {@code to}, goes through it. */
        boolean before(Vec3 a, Vec3 to, double long2) {
            Vec3 d = a.sub(at);
            double k = Math.clamp(-d.dot(to) / long2, 0, 1);
            Vec3 near = d.add(to.scale(k));
            if (near.dot(near) > reach * reach) return false;
            double in = 0, out = 1;
            Vec3[] axes = {x, y, z};
            double[] half = {hx, hy, hz};
            for (int i = 0; i < 3; i++) {
                double from = d.dot(axes[i]), by = to.dot(axes[i]);
                if (Math.abs(by) < 1e-9) {
                    if (Math.abs(from) > half[i]) return false;
                    continue;
                }
                double one = (-half[i] - from) / by, two = (half[i] - from) / by;
                in = Math.max(in, Math.min(one, two));
                out = Math.min(out, Math.max(one, two));
                if (in >= out) return false;
            }
            return true;
        }
    }

    /** Pieces of an eye that are nearer to each other than this are of the same one, against the body's thickness. */
    private static final double SAME = 0.35;
    /** The spots of an eye that are looked at, across and up. */
    private static final double[][] SPOTS = {{0, 0}, {0.6, 0}, {-0.6, 0}, {0, 0.6}, {0, -0.6}};

    private final List<Eye> eyes = new ArrayList<>();
    private final List<Block> blocks = new ArrayList<>();

    private EyeSight() {}

    /** @param tool what it has in its hand, its jaws or at its shoulder, or an empty name */
    public static EyeSight of(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, String tool) {
        CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
        CreatureRig.Pose pose = rig.pose(still, CreatureRig.FLAT);
        EyeSight out = new EyeSight();
        List<List<OrientedBox>> found = new ArrayList<>();
        for (OrientedBox b : BodyMesher.build(g, parts, rig, pose, still, 0, look, FaceInput.NONE)) {
            if (b.skin() == null || b.paint() != OrientedBox.Paint.WHITE) {
                out.blocks.add(Block.of(b));
                continue;
            }
            found.stream().filter(e -> e.getFirst().center().sub(b.center()).length() < SAME * g.maxRadius()).findFirst().orElseGet(() -> {
                List<OrientedBox> e = new ArrayList<>();
                found.add(e);
                return e;
            }).add(b);
        }
        // Where eyes have an iris, what has none is no eye: the stem of a stalk, a brow.
        if (found.stream().anyMatch(e -> e.stream().anyMatch(EyeSight::iris))) for (List<OrientedBox> e : List.copyOf(found)) if (e.stream().noneMatch(EyeSight::iris)) {
            found.remove(e);
            for (OrientedBox b : e) out.blocks.add(Block.of(b));
        }
        for (List<OrientedBox> e : found) {
            Vec3 at = Vec3.ZERO;
            for (OrientedBox b : e) at = at.add(b.center().scale(1.0 / e.size()));
            double size = 0;
            for (OrientedBox b : e) for (int i = 0; i < 8; i++) size = Math.max(size, b.corner(i).sub(at).length());
            out.eyes.add(new Eye(at, size, e.stream().filter(EyeSight::iris).findFirst().map(OrientedBox::az).orElse(null)));
        }
        if (KinWear.SCULPTED.contains(tool)) {
            ToolHold.Held held = ToolHold.of(g, parts, rig, look, tool).now(BodyMesher.holdPoint(g, parts, rig, pose, still, 0), pose, still);
            for (OrientedBox b : ToolHold.boxes(held, tool, KinWear.toolSize(g.maxRadius()))) out.blocks.add(Block.of(b));
        }
        return out;
    }

    /** Whether a piece is an iris or a pupil: they lie flat on the white of an eye (see LivingEye), and nothing else of one is that thin. */
    public static boolean iris(OrientedBox b) { return b.skin() != null && b.paint() == OrientedBox.Paint.WHITE && b.hz() < 0.15 * Math.max(b.hx(), b.hy()); }

    /** How many eyes were found. */
    public int count() { return eyes.size(); }

    /**
     * How well the eyes are seen from a spot in the rig's space, 0 to 1: one eye that is all there is 0.7 of it, as many have theirs at the
     * sides of the head, and a second the rest.
     */
    public double seen(Vec3 from) {
        if (eyes.isEmpty()) return 1;
        double best = 0, second = 0;
        for (Eye e : eyes) {
            Vec3 way = e.at.sub(from);
            double far = way.length();
            if (far <= e.size || e.front != null && way.dot(e.front) >= 0) continue;
            Vec3 ahead = way.scale(1 / far), across = Vec3.UP.cross(ahead);
            across = across.length() < 1e-3 ? new Vec3(1, 0, 0) : across.normalize();
            Vec3 up = ahead.cross(across);
            int open = 0;
            for (double[] s : SPOTS) {
                Vec3 to = way.add(across.scale(s[0] * e.size)).add(up.scale(s[1] * e.size)).scale(1 - e.size / far); // up to the eye, not into its socket
                double long2 = to.dot(to);
                boolean free = true;
                for (Block b : blocks) if (b.before(from, to, long2)) {
                    free = false;
                    break;
                }
                if (free) open++;
            }
            double part = (double) open / SPOTS.length;
            if (part > best) {
                second = best;
                best = part;
            } else second = Math.max(second, part);
        }
        return eyes.size() == 1 ? best : 0.7 * best + 0.3 * second;
    }
}

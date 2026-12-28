package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * The flag of an army on the march (docs/squads.md): one troop carries it for all of them, on a leather belt pulled tight round its
 * body, and the number on the cloth is how many there are. The belt is measured on the body that wears it as it stands ({@link #cut}),
 * its plates and shell included, then laid on that body however it moves. The pole stands on the back, whichever way the back faces;
 * the cloth hangs from a crossbar that turns to whoever looks, so the number is read from every side.
 */
public final class ArmyFlag {
    /** Sides of the belt: flat pieces, each lying against the body. */
    private static final int SIDES = 12;
    /** Where along the spine a belt can go. */
    private static final double REAR = 0.3, FRONT = 0.62;
    /** Lines of sight out from the middle of the body to its outline, and how many beside each decide whether it is a spike. */
    private static final int RAYS = 72, BESIDE = 3;
    /** Hair, quills and fins are pictures: a belt goes under them. */
    private static final double THIN = 0.005;

    /** Where it goes along the spine, how far each side of it is from the spine, half its width, and how far the pole stands off the back. */
    private final double s, half, off;
    private final double[] reach;

    private ArmyFlag(double s, double half, double[] reach, double off) {
        this.s = s;
        this.half = half;
        this.reach = reach;
        this.off = off;
    }

    /**
     * Fits a belt to a body as it stands.
     *
     * @param boxes      every box of it, those of its trunk, head and neck first
     * @param bodyBoxes  how many those are
     * @param scale      how much bigger than its rig it is drawn
     */
    public static ArmyFlag cut(CreatureRig.Pose pose, List<OrientedBox> boxes, int bodyBoxes, double scale) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        double u = 1 / scale;
        ArmyFlag best = null;
        double least = Double.MAX_VALUE;
        for (int k = 0; k <= 8; k++) {
            double s = REAR + (FRONT - REAR) * k / 8;
            Frame f = new Frame(spine, s);
            List<OrientedBox> trunk = new ArrayList<>(), rest = new ArrayList<>();
            double widest = 0;
            for (int i = 0; i < boxes.size(); i++) {
                double at = BodyMesher.spineParam(pose.spine(), boxes.get(i).center());
                if (i < bodyBoxes && at > 0.08 && at < 0.78) {
                    trunk.add(boxes.get(i));
                    if (f.meets(boxes.get(i), 0)) widest = Math.max(widest, along(boxes.get(i), f.right));
                } else rest.add(boxes.get(i));
            }
            if (widest == 0) continue;
            double half = Math.max(0.07 * u, Math.min(0.13 * u, widest * 0.3));
            double[] reach = new double[SIDES];
            for (double[] p : f.outline(trunk, half)) for (int i = 0; i < SIDES; i++) reach[i] = Math.max(reach[i], p[0] * Math.sin(turn(i)) + p[1] * Math.cos(turn(i)));
            ArmyFlag flag = new ArmyFlag(s, half, reach, 0);
            // The best place is the one where the fewest legs, arms and crests are in the way, near the middle.
            double cost = Math.abs(s - 0.48) * widest;
            for (List<OrientedBox> in : List.of(rest, trunk)) for (OrientedBox b : in) for (double[] p : f.section(b, half)) cost += Math.max(0, flag.over(p)) * 0.25;
            if (cost >= least) continue;
            least = cost;
            best = new ArmyFlag(s, half, reach, off(f, flag, boxes, 0.06 * u));
        }
        if (best != null) return best;
        double[] round = new double[SIDES];
        java.util.Arrays.fill(round, 0.2 * u);
        return new ArmyFlag(0.5, 0.09 * u, round, 0);
    }

    /** How far behind the back the pole has to stand, on a body held upright, to go up past its shoulders and head. */
    private static double off(Frame f, ArmyFlag flag, List<OrientedBox> boxes, double thick) {
        if (f.back.y() > 0.75) return 0;
        Vec3 away = f.ahead.flatDir().scale(-1), foot = f.at.add(f.back.scale(flag.reach[0]));
        double off = 0, most = Math.max(3 * thick, flag.reach[0] * 0.7); // a horn that leans further back than this may pass it
        for (OrientedBox b : boxes) {
            if (b.center().y() < foot.y() || Math.abs(b.center().sub(foot).dot(f.right)) > along(b, f.right) + thick) continue;
            double far = b.center().sub(foot).dot(away) + along(b, away) + thick;
            if (far < most) off = Math.max(off, far);
        }
        return off;
    }

    /** The pole above the back, and the cloth, in blocks whatever the size of the bearer. */
    public static final double POLE = 3.4, WIDE = 2.2, TALL = 1.5;
    /** Half the thickness of the leather, in blocks. */
    private static final double THICK = 0.035;
    private static final int FOLDS = 8;
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);
    /** Each digit in rows of three, from the top left. */
    private static final int[] DIGITS = {0b111101101101111, 0b010110010010111, 0b111001111100111, 0b111001111001111, 0b101101111001001,
            0b111100111001111, 0b111100111101111, 0b111001001001001, 0b111101111101111, 0b111101111001111};

    /** Where the pole ends, in rig space, on a body drawn {@code scale} times its rig. */
    public Vec3 top(CreatureRig.Pose pose, double scale) {
        return foot(new Frame(new BodyMesher.Spine(pose.spine()), s), scale).add(Vec3.UP.scale(POLE / scale));
    }

    /** Where the pole stands: on the belt over the back, or a little behind it. */
    private Vec3 foot(Frame f, double scale) {
        return f.at.add(f.back.scale(reach[0] + 2 * THICK / scale)).add(f.ahead.flatDir().scale(-off));
    }

    /**
     * The belt and the pole, in rig space: {@code DETAIL} leather, {@code BASE} wood, {@code ACCENT} gold.
     *
     * @param cloaked whether a cloak lies over the belt: then only the pole shows
     */
    public List<OrientedBox> pole(CreatureRig.Pose pose, double scale, boolean cloaked) {
        List<OrientedBox> out = new ArrayList<>();
        Frame f = new Frame(new BodyMesher.Spine(pose.spine()), s);
        double u = 1 / scale, thick = THICK * u;
        if (!cloaked) for (int i = 0; i < SIDES; i++) {
            double[] a = corner(i - 1, thick), b = corner(i, thick);
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (length < 1e-3) continue;
            Vec3 way = f.right.scale(Math.sin(turn(i))).add(f.back.scale(Math.cos(turn(i)))), mid = f.at(a).add(f.at(b)).scale(0.5);
            Vec3 on = way.cross(f.ahead).normalize();
            // Over the back it is a broad pad for the pole to stand on.
            boolean pad = i == 0 || i == 1 || i == SIDES - 1;
            out.add(new OrientedBox(mid, on, way, f.ahead, length / 2 + thick * 0.27, thick * (pad ? 1.25 : 1), half * (pad ? 1.7 : 1), OrientedBox.Paint.DETAIL));
            if (i == SIDES / 4 || i == SIDES * 3 / 4) { // a buckle on each flank
                double w = Math.min(half * 0.9, length * 0.4);
                out.add(new OrientedBox(mid.add(way.scale(thick * 0.5)), on, way, f.ahead, w, thick, half * 1.2, OrientedBox.Paint.ACCENT));
            }
        }
        Vec3 foot = foot(f, scale);
        double x = foot.x(), y = foot.y(), z = foot.z(), low = f.back.y() > 0.75 ? 0.05 * u : 0.3 * u;
        if (off > 0) out.add(OrientedBox.between(f.at.add(f.back.scale(reach[0])), foot, 0.09 * u, 0.09 * u, Vec3.UP, OrientedBox.Paint.BASE)); // the bracket that holds it off the back
        out.add(box(x, y + (0.1 * u - low) / 2, z, 0.095 * u, (0.1 * u + low) / 2, 0.095 * u, OrientedBox.Paint.BASE));
        out.add(box(x, y + POLE * u / 2, z, 0.055 * u, POLE * u / 2, 0.055 * u, OrientedBox.Paint.BASE));
        out.add(box(x, y + (POLE + 0.1) * u, z, 0.1 * u, 0.1 * u, 0.1 * u, OrientedBox.Paint.ACCENT));
        return out;
    }

    /** How far a point across the body is outside the belt; below zero inside it. */
    private double over(double[] p) {
        double most = -Double.MAX_VALUE;
        for (int i = 0; i < SIDES; i++) most = Math.max(most, p[0] * Math.sin(turn(i)) + p[1] * Math.cos(turn(i)) - reach[i]);
        return most;
    }

    /** Where one side of the belt meets the next, half its thickness off the body. */
    private double[] corner(int i, double thick) {
        int a = Math.floorMod(i, SIDES), b = (a + 1) % SIDES;
        double p = turn(a), q = turn(b), m = reach[a] + thick, n = reach[b] + thick, d = Math.sin(q - p);
        return new double[]{(n * Math.cos(p) - m * Math.cos(q)) / d, (m * Math.sin(q) - n * Math.sin(p)) / d};
    }

    /** The way a side of the belt faces, round from the back to the right. */
    private static double turn(int i) { return 2 * Math.PI * i / SIDES; }

    /** Half of a box's size along a direction. */
    private static double along(OrientedBox b, Vec3 way) {
        return Math.abs(b.ax().dot(way)) * b.hx() + Math.abs(b.ay().dot(way)) * b.hy() + Math.abs(b.az().dot(way)) * b.hz();
    }

    /** A place on the spine: ahead along it, to the right, and out of the back, which is up on a level body and behind on an upright one. */
    private record Frame(Vec3 at, Vec3 ahead, Vec3 right, Vec3 back) {
        Frame(BodyMesher.Spine spine, double s) { this(spine.pointAt(s), way(spine, s)); }

        Frame(Vec3 at, Vec3 ahead) { this(at, ahead, Vec3.UP.cross(ahead.flatDir()).normalize()); }

        Frame(Vec3 at, Vec3 ahead, Vec3 right) { this(at, ahead, right, ahead.cross(right).normalize()); }

        /** The way the body runs here, over any small bend. */
        private static Vec3 way(BodyMesher.Spine spine, double s) { return spine.pointAt(s + 0.1).sub(spine.pointAt(s - 0.1)).normalize(); }

        Vec3 at(double[] p) { return at.add(right.scale(p[0])).add(back.scale(p[1])); }

        boolean meets(OrientedBox b, double half) { return Math.abs(b.center().sub(at).dot(ahead)) <= along(b, ahead) + half; }

        /** The outline of a body here, without what stands out of it: a spike or a crest is narrow and goes through the belt. */
        List<double[]> outline(List<OrientedBox> trunk, double half) {
            List<OrientedBox> here = trunk.stream().filter(b -> Math.min(b.hx(), Math.min(b.hy(), b.hz())) >= THIN && meets(b, half)).toList();
            double most = 0;
            double[] mid = {0, 0};
            for (OrientedBox b : here) { // the middle of the biggest box
                double size = along(b, right) * along(b, back);
                if (size <= most) continue;
                most = size;
                mid = new double[]{b.center().sub(at).dot(right), b.center().sub(at).dot(back)};
            }
            double[] far = new double[RAYS];
            for (double slice : new double[]{-half, 0, half}) for (int i = 0; i < RAYS; i++) {
                Vec3 way = right.scale(Math.sin(2 * Math.PI * i / RAYS)).add(back.scale(Math.cos(2 * Math.PI * i / RAYS))), from = at(mid).add(ahead.scale(slice));
                for (OrientedBox b : here) far[i] = Math.max(far[i], Cloak.reach(b, from, way));
            }
            List<double[]> out = new ArrayList<>();
            for (int i = 0; i < RAYS; i++) {
                double[] by = new double[2 * BESIDE + 1];
                for (int k = -BESIDE; k <= BESIDE; k++) by[k + BESIDE] = far[Math.floorMod(i + k, RAYS)];
                java.util.Arrays.sort(by);
                double d = Math.min(far[i], by[BESIDE] * 1.05);
                out.add(new double[]{mid[0] + d * Math.sin(2 * Math.PI * i / RAYS), mid[1] + d * Math.cos(2 * Math.PI * i / RAYS)});
            }
            return out;
        }

        /** The corners of the part of a box within {@code half} of this place, as to the right and out of the back. */
        List<double[]> section(OrientedBox b, double half) {
            List<double[]> out = new ArrayList<>();
            if (!meets(b, half)) return out;
            for (int i = 0; i < 8; i++) for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) != 0) continue;
                Vec3 p = b.corner(i).sub(at), q = b.corner(i | bit).sub(at);
                double m = p.dot(ahead), n = q.dot(ahead), lo = 0, hi = 1;
                if (Math.abs(n - m) < 1e-9) {
                    if (Math.abs(m) > half) continue;
                } else {
                    double c = (-half - m) / (n - m), d = (half - m) / (n - m);
                    lo = Math.max(0, Math.min(c, d));
                    hi = Math.min(1, Math.max(c, d));
                    if (lo > hi) continue;
                }
                for (double t : new double[]{lo, hi}) {
                    Vec3 v = p.scale(1 - t).add(q.scale(t));
                    out.add(new double[]{v.dot(right), v.dot(back)});
                }
            }
            return out;
        }
    }

    /**
     * The cloth with its number, in blocks round the pole's end, its front to +z: {@code BASE} the cloth, {@code WHITE} the number,
     * {@code DETAIL} the crossbar and {@code ACCENT} the hem.
     *
     * @param time in seconds, for the wind in it
     */
    public static List<OrientedBox> cloth(int number, double time) {
        List<OrientedBox> out = new ArrayList<>();
        double front = 0.13, top = -0.12, fold = WIDE / FOLDS;
        out.add(box(0, top + 0.03, 0.06, WIDE / 2 + 0.12, 0.05, 0.05, OrientedBox.Paint.DETAIL));
        for (int i = 0; i < FOLDS; i++) {
            double x = -WIDE / 2 + (i + 0.5) * fold, z = front + 0.02 * Math.sin(i * 0.9 + time * 3), tall = TALL - (i % 2 == 0 ? 0 : 0.1);
            out.add(box(x, top - tall / 2, z, fold / 2 + 0.003, tall / 2, 0.02, OrientedBox.Paint.BASE));
            out.add(box(x, top - 0.09, z, fold / 2 + 0.004, 0.05, 0.027, OrientedBox.Paint.ACCENT));
        }
        String s = Integer.toString(Math.max(0, Math.min(999, number)));
        double u = TALL * 0.66 / 5, w = (s.length() * 4 - 1) * u;
        for (int c = 0; c < s.length(); c++)
            for (int b = 0; b < 15; b++)
                if ((DIGITS[s.charAt(c) - '0'] >> 14 - b & 1) != 0)
                    out.add(box(-w / 2 + (c * 4 + b % 3 + 0.5) * u, top - TALL * 0.16 - (b / 3 + 0.5) * u, front + 0.055, u / 2 + 0.002, u / 2 + 0.002, 0.01, OrientedBox.Paint.WHITE));
        return out;
    }

    /** The colour a box of the {@link #cloth} is drawn in, on a flag of this colour: a dark number on a light one. */
    public static int cloth(int rgb, OrientedBox.Paint paint) {
        double light = (0.3 * (rgb >> 16 & 255) + 0.59 * (rgb >> 8 & 255) + 0.11 * (rgb & 255)) / 255;
        return 0xFF000000 | switch (paint) {
            case BASE -> rgb;
            case WHITE -> light > 0.55 ? 0x2A2320 : 0xF4EDDC;
            default -> pole(paint);
        };
    }

    /** The colour a box of the {@link #pole} is drawn in. */
    public static int pole(OrientedBox.Paint paint) {
        return 0xFF000000 | switch (paint) {
            case BASE -> 0x7A5733;
            case ACCENT -> 0xE2B33C;
            default -> 0x5A3A24;
        };
    }

    private static OrientedBox box(double x, double y, double z, double hx, double hy, double hz, OrientedBox.Paint paint) {
        return new OrientedBox(new Vec3(x, y, z), X, Y, Z, hx, hy, hz, paint);
    }
}

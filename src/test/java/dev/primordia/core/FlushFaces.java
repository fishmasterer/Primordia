package dev.primordia.core;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Faces of two boxes that lie in one place, face the same way and can both be seen there. The game can't tell which of them is
 * in front, so they flicker through each other as the camera or the body moves: where two joints of a tail overlap, or a
 * plate ends flush with the back under it. {@link ApexFlush} draws one of each two a hair bigger.
 */
final class FlushFaces {
    private FlushFaces() {}

    /** Nearer than this many blocks, two faces flicker at the distances an apex is seen from. */
    static final double NEAR = 0.0015;
    /** Under this height a face that looks down is a foot's, and nobody sees it. */
    private static final double SOLE = 0.4;
    /** How alike the directions of two faces must be: about a degree apart they cross in a line, which stays where it is. */
    private static final double ALIKE = 0.9998;
    /** Points tried along each side of a face, and how many of them must be shared before it counts. */
    private static final int STEPS = 24, ENOUGH = 3;

    /** Two boxes and a face of each that share a place, and how many of the first one's points they share. */
    record Shared(int a, int faceA, int b, int faceB, int points) {}

    /** The faces of these boxes that share a place, nearer than {@code near} to each other. */
    static List<Shared> in(List<OrientedBox> boxes, double near) {
        List<Shared> out = new ArrayList<>();
        for (int a = 0; a < boxes.size(); a++) for (int b = a + 1; b < boxes.size(); b++) {
            OrientedBox one = boxes.get(a), two = boxes.get(b);
            if (one.center().sub(two.center()).length() > radius(one) + radius(two)) continue;
            for (int f = 0; f < 6; f++) for (int g = 0; g < 6; g++) {
                // Counted on the smaller of the two, or a small face on a big one falls between the points.
                int points = Math.max(points(boxes, a, f, b, g, near), points(boxes, b, g, a, f, near));
                if (points >= ENOUGH) out.add(new Shared(a, f, b, g, points));
            }
        }
        return out;
    }

    /**
     * The faces that share a place in at least {@code often} of these poses of one body: fewer is over before it can flicker.
     *
     * @param legs which leg each box is of, or -1: in every second pose it walks, and two legs that swing past each other are left out
     */
    static List<Shared> lasting(List<List<OrientedBox>> poses, int[] legs, double near, int often) {
        Map<List<Integer>, Integer> seen = new HashMap<>();
        List<Shared> out = new ArrayList<>();
        for (int i = 0; i < poses.size(); i++) for (Shared s : in(poses.get(i), near))
            if ((i % 2 == 0 || legs[s.a] < 0 || legs[s.b] < 0 || legs[s.a] == legs[s.b]) && seen.merge(List.of(s.a, s.faceA, s.b, s.faceB), 1, Integer::sum) == often) out.add(s);
        return out;
    }

    private static int points(List<OrientedBox> boxes, int a, int f, int b, int g, double near) {
        OrientedBox one = boxes.get(a), two = boxes.get(b);
        if (!drawn(one, f) || !drawn(two, g)) return 0;
        Vec3 n = one.faceNormal(f), m = two.faceNormal(g);
        if (n.dot(m) < ALIKE || n.y() < -0.9 && one.center().y() < SOLE) return 0; // the sole of a foot
        int[] idx = OrientedBox.FACES.get(f);
        Vec3 o = one.corner(idx[0]), u = one.corner(idx[1]).sub(o), v = one.corner(idx[3]).sub(o), on = two.corner(OrientedBox.FACES.get(g)[0]);
        double[] off = {o.sub(on).dot(m), o.add(u).sub(on).dot(m), o.add(v).sub(on).dot(m), o.add(u).add(v).sub(on).dot(m)};
        Arrays.sort(off);
        if (off[0] > near || off[3] < -near) return 0; // all of it on one side
        int points = 0;
        for (int i = 0; i < STEPS; i++) for (int j = 0; j < STEPS; j++) {
            Vec3 p = o.add(u.scale((i + 0.5) / STEPS)).add(v.scale((j + 0.5) / STEPS));
            if (Math.abs(p.sub(on).dot(m)) <= near && inside(two, p, near) && !hidden(boxes, a, b, p.add(n.scale(near * 2)))) points++;
        }
        return points;
    }

    private static boolean drawn(OrientedBox b, int face) { return b.skin() == null || !b.skin().bare(face); }

    /** Whether some other box covers the point. */
    private static boolean hidden(List<OrientedBox> boxes, int a, int b, Vec3 p) {
        for (int i = 0; i < boxes.size(); i++) if (i != a && i != b && inside(boxes.get(i), p, 0)) return true;
        return false;
    }

    private static boolean inside(OrientedBox b, Vec3 p, double slack) {
        Vec3 d = p.sub(b.center());
        if (d.dot(d) > 1.1 * (b.hx() * b.hx() + b.hy() * b.hy() + b.hz() * b.hz()) + 0.01) return false;
        Vec3[] m = b.measures();
        return Math.abs(d.dot(m[0])) <= b.hx() + slack && Math.abs(d.dot(m[1])) <= b.hy() + slack && Math.abs(d.dot(m[2])) <= b.hz() + slack;
    }

    private static double radius(OrientedBox b) { return Math.sqrt(b.hx() * b.hx() + b.hy() * b.hy() + b.hz() * b.hz()); }
}

package dev.primordia.core.genome;

import java.util.ArrayList;
import java.util.List;

/**
 * Whole-spine sculpting tools for the editor, on top of the per-vertebra edits in {@link GenomeEdits}: smooth
 * the body's outline, straighten its bends, space the vertebrae evenly and taper it toward either end. Each
 * returns a new genome, or the same one when there is nothing to change, and stays inside the limits the
 * validator checks.
 */
public final class SpineEdits {
    private SpineEdits() {}

    /**
     * Evens out bumps: every vertebra's thickness and bend move halfway toward the average of its neighbours.
     * The two ends keep their bend and move a quarter of the way toward their one neighbour's thickness.
     */
    public static Genome smooth(Genome g) {
        List<SpineSegment> s = g.segments();
        int n = s.size();
        if (n < 3) return g;
        List<SpineSegment> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            SpineSegment v = s.get(i);
            if (i == 0 || i == n - 1) {
                SpineSegment o = s.get(i == 0 ? 1 : n - 2);
                out.add(v.withRadius(radius(v.radius() + (o.radius() - v.radius()) * 0.25)).withDepth(v.depth() + (o.depth() - v.depth()) * 0.25));
            } else {
                SpineSegment a = s.get(i - 1), b = s.get(i + 1);
                out.add(new SpineSegment(v.t(), radius((v.radius() + (a.radius() + b.radius()) / 2) / 2),
                        (v.pitchDeg() + (a.pitchDeg() + b.pitchDeg()) / 2) / 2, (v.depth() + (a.depth() + b.depth()) / 2) / 2));
            }
        }
        // Smoothing closes in on a flat outline without ever arriving: stop once no one could see the difference.
        return changed(g, out, 1e-3);
    }

    /** Takes every bend out: a straight back. */
    public static Genome straighten(Genome g) {
        List<SpineSegment> out = new ArrayList<>();
        for (SpineSegment v : g.segments()) out.add(v.withPitch(0));
        return changed(g, out, 1e-9);
    }

    /**
     * Spaces the vertebrae evenly from tail to head. Each takes the thickness and bend the body had at its new
     * place, so the outline stays close to what it was.
     */
    public static Genome spaceEvenly(Genome g) {
        List<SpineSegment> s = g.segments();
        int n = s.size();
        if (n < 3) return g;
        List<SpineSegment> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double t = i == n - 1 ? 1 : (double) i / (n - 1);
            out.add(new SpineSegment(t, GenomeEdits.interpolate(s, t, true), GenomeEdits.interpolate(s, t, false), GenomeEdits.depthAt(s, t)));
        }
        return changed(g, out, 1e-9);
    }

    /**
     * Thins the body toward one end: the far end keeps its thickness, the near end goes to {@code factor} times
     * its own (below 1 thins, above 1 thickens), and the vertebrae between follow in proportion.
     *
     * @param towardHead true to taper the head end, false the tail end
     */
    public static Genome taper(Genome g, boolean towardHead, double factor) {
        if (!Double.isFinite(factor) || factor <= 0) return g;
        List<SpineSegment> out = new ArrayList<>();
        for (SpineSegment v : g.segments()) {
            double along = towardHead ? v.t() : 1 - v.t();
            out.add(v.withRadius(radius(v.radius() * (1 + (factor - 1) * Math.max(0, Math.min(1, along))))));
        }
        return changed(g, out, 1e-9);
    }

    /**
     * Ready-made outlines for the back, after the creature models that read best in game (Alex's Caves and
     * the like): one heavy mass and ends that run thin, rather than a body as thick all along. Each is a
     * thickness from tail (0) to head (1) against the body's thickest point, so the Thickness slider still
     * sizes the whole body.
     */
    public enum Shape {
        EVEN(0, 0.8, 0.15, 1, 0.85, 1, 1, 0.85),
        CHEST(0, 0.3, 0.35, 0.6, 0.7, 1, 0.9, 0.75, 1, 0.55),
        HIPS(0, 0.45, 0.3, 1, 0.6, 0.75, 1, 0.5),
        BARREL(0, 0.4, 0.5, 1, 1, 0.45);

        /** Pairs of (along, thickness), along rising from 0 to 1. */
        private final double[] knots;

        Shape(double... knots) { this.knots = knots; }

        /** The thickness at {@code t} against the thickest point, eased between the knots. */
        public double at(double t) {
            t = Math.max(0, Math.min(1, t));
            for (int i = 2; i < knots.length; i += 2) {
                if (t <= knots[i] || i == knots.length - 2) {
                    double t0 = knots[i - 2], t1 = knots[i], f = t1 > t0 ? (t - t0) / (t1 - t0) : 0;
                    f = f * f * (3 - 2 * f);
                    return knots[i - 1] + (knots[i + 1] - knots[i - 1]) * f;
                }
            }
            return knots[knots.length - 1];
        }
    }

    /** Gives the back one of the ready-made outlines; the vertebrae keep their places, bends and depths. */
    public static Genome shape(Genome g, Shape shape) {
        // Against the thickest vertebra the outline gives, so the body keeps its girth and a second press changes nothing.
        double top = g.maxRadius(), peak = 0;
        for (SpineSegment v : g.segments()) peak = Math.max(peak, shape.at(v.t()));
        if (peak <= 0) return g;
        List<SpineSegment> out = new ArrayList<>();
        for (SpineSegment v : g.segments()) out.add(v.withRadius(radius(top * shape.at(v.t()) / peak)));
        return changed(g, out, 1e-6);
    }

    /** The ready-made outline the back has now, or null when it is the player's own. */
    public static Shape shapeOf(Genome g) {
        for (Shape s : Shape.values()) if (shape(g, s) == g) return s;
        return null;
    }

    /** The outline after the one the back has now (the first when it is the player's own). */
    public static Shape nextShape(Genome g) {
        Shape now = shapeOf(g);
        return Shape.values()[now == null ? 0 : (now.ordinal() + 1) % Shape.values().length];
    }

    private static double radius(double r) {
        return Math.max(GenomeEdits.MIN_RADIUS, Math.min(GenomeEdits.MAX_RADIUS, r));
    }

    private static Genome changed(Genome g, List<SpineSegment> out, double eps) {
        for (int i = 0; i < out.size(); i++) {
            SpineSegment a = g.segments().get(i), b = out.get(i);
            if (Math.abs(a.t() - b.t()) > eps || Math.abs(a.radius() - b.radius()) > eps || Math.abs(a.depth() - b.depth()) > eps || Math.abs(a.pitchDeg() - b.pitchDeg()) > eps * 100)
                return g.withSegments(out);
        }
        return g;
    }
}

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

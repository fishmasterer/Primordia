package dev.primordia.core.genome;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.part.PartDefinition;

import java.util.ArrayList;
import java.util.List;

/** Pure edit operations the creature editor applies to its draft genome. Each returns a new genome. */
public final class GenomeEdits {
    private GenomeEdits() {}

    public static final double MIN_LENGTH = 0.6, MAX_LENGTH = 2.6;
    public static final double MIN_RADIUS = 0.15, MAX_RADIUS = 0.6;

    /** Where a freshly added part goes, by slot: legs mirrored at the sides, mouth at the head, and so on. */
    public static PartPlacement defaultPlacement(PartDefinition def, Genome g) {
        String id = def.id();
        return switch (def.slot().kind()) {
            case LEG -> new PartPlacement(id, freeLegSpot(g), 90, Vec3.ZERO, 1.0, true);
            case MOUTH -> new PartPlacement(id, 1.0, 0, Vec3.ZERO, 1.0, false);
            case EYES -> new PartPlacement(id, 0.92, 40, Vec3.ZERO, 1.0, true);
            case WING -> new PartPlacement(id, 0.6, 75, Vec3.ZERO, 0.8, true);
            case FIN -> new PartPlacement(id, 0.0, 0, Vec3.ZERO, 1.0, false);
            case ARM -> new PartPlacement(id, 0.75, 100, Vec3.ZERO, 1.0, true);
            // Horns, antlers, frills, crests and antennae belong on the head (the look mounts details at 0.84 and up on it).
            case DETAIL -> id.endsWith("_horns") || id.endsWith("_antlers") ? new PartPlacement(id, 0.9, 35, Vec3.ZERO, 1.0, true)
                    : id.contains(":ears_") ? new PartPlacement(id, 0.88, 45, Vec3.ZERO, 1.0, true)
                    : id.endsWith("_frill") ? new PartPlacement(id, 0.86, 0, Vec3.ZERO, 1.0, false)
                    : id.endsWith("_crest") ? new PartPlacement(id, 0.9, 0, Vec3.ZERO, 1.0, false)
                    : id.endsWith("_antennae") ? new PartPlacement(id, 0.93, 0, Vec3.ZERO, 1.0, false)
                    : new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1.0, false);
            case BODY -> new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1.0, false);
        };
    }

    /** Picks a spine position for a new pair of legs that doesn't sit on top of existing ones. */
    static double freeLegSpot(Genome g) {
        double[] candidates = {0.75, 0.25, 0.5, 0.9, 0.1};
        for (double c : candidates) {
            boolean taken = g.parts().stream().anyMatch(p -> p.partId().contains("leg") && Math.abs(p.seg() - c) < 0.12);
            if (!taken) return c;
        }
        return 0.5;
    }

    public static Genome addPart(Genome g, PartDefinition def) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(defaultPlacement(def, g));
        return g.withParts(parts);
    }

    public static Genome setPart(Genome g, int index, PartPlacement p) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.set(index, p);
        return g.withParts(parts);
    }

    public static Genome removePart(Genome g, int index) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.remove(index);
        return g.withParts(parts);
    }

    public static PartPlacement withSeg(PartPlacement p, double seg) {
        return new PartPlacement(p.partId(), clamp(seg, 0, 1), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape());
    }

    public static PartPlacement withAngle(PartPlacement p, double angleDeg) {
        return new PartPlacement(p.partId(), p.seg(), ((angleDeg % 360) + 360) % 360, p.offset(), p.scale(), p.mirror(), p.shape());
    }

    public static PartPlacement withScale(PartPlacement p, double scale) {
        return new PartPlacement(p.partId(), p.seg(), p.angleDeg(), p.offset(), clamp(scale, 0.5, 1.5), p.mirror(), p.shape());
    }

    public static PartPlacement withMirror(PartPlacement p, boolean mirror) {
        // A mirrored part on the centre line would overlap itself; nudge it to the side.
        double angle = p.angleDeg();
        if (mirror && (Math.abs(angle) < 1e-6 || Math.abs(angle - 180) < 1e-6)) angle = 90;
        return new PartPlacement(p.partId(), p.seg(), angle, p.offset(), p.scale(), mirror, p.shape());
    }

    /** Sets spine length and the thickest body radius; the body's taper is kept. */
    public static Genome reshape(Genome g, double length, double maxRadius) {
        double len = clamp(length, MIN_LENGTH, MAX_LENGTH);
        double r = clamp(maxRadius, MIN_RADIUS, MAX_RADIUS);
        double current = g.maxRadius();
        double k = current <= 0 ? 1 : r / current;
        List<SpineSegment> segs = g.segments().stream()
                .map(s -> new SpineSegment(s.t(), s.radius() * k, s.pitchDeg())).toList();
        return new Genome(g.format(), g.id(), g.name(), g.author(), segs, len, g.parts(), g.paint(), g.generation(), g.dnaSpent());
    }

    /** Spine length after dragging an end: {@code factor} times the current length, within limits. */
    public static Genome stretch(Genome g, double factor) {
        return reshape(g, g.spineLength() * factor, g.maxRadius());
    }

    /**
     * Fattens or thins the body around spine position {@code t} (0 tail, 1 head): the nearest control point
     * changes most, its neighbours a little, so the body stays smooth.
     */
    public static Genome scaleRadiusAt(Genome g, double t, double factor) {
        List<SpineSegment> segs = new ArrayList<>();
        int nearest = 0;
        for (int i = 1; i < g.segments().size(); i++)
            if (Math.abs(g.segments().get(i).t() - t) < Math.abs(g.segments().get(nearest).t() - t)) nearest = i;
        for (int i = 0; i < g.segments().size(); i++) {
            SpineSegment s = g.segments().get(i);
            double k = i == nearest ? factor : Math.abs(i - nearest) == 1 ? 1 + (factor - 1) * 0.35 : 1;
            segs.add(new SpineSegment(s.t(), clamp(s.radius() * k, MIN_RADIUS, MAX_RADIUS), s.pitchDeg()));
        }
        return new Genome(g.format(), g.id(), g.name(), g.author(), segs, g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent());
    }

    // ---- vertebrae: the spine's control points ----------------------------------------------------------

    /** Most a vertebra can bend the spine, in degrees: a quarter turn per degree up to 120, then on to straight up (see CreatureRig.heading). */
    public static final double MAX_PITCH = 200;
    /** Closest two vertebrae may sit, as a fraction of the spine. */
    public static final double MIN_GAP = 0.06;
    public static final int MAX_VERTEBRAE = 8;

    /** Adds a vertebra at {@code t} with the body's current thickness and bend there; unchanged if full or crowded. */
    public static Genome addVertebra(Genome g, double t) {
        List<SpineSegment> segs = g.segments();
        if (segs.size() >= MAX_VERTEBRAE) return g;
        double at = clamp(t, MIN_GAP, 1 - MIN_GAP);
        for (SpineSegment s : segs) if (Math.abs(s.t() - at) < MIN_GAP) return g;
        List<SpineSegment> out = new ArrayList<>(segs);
        int i = 0;
        while (i < out.size() && out.get(i).t() < at) i++;
        out.add(i, new SpineSegment(at, interpolate(segs, at, true), interpolate(segs, at, false)));
        return g.withSegments(out);
    }

    /** Removes an inner vertebra; the two ends always stay. */
    public static Genome removeVertebra(Genome g, int index) {
        List<SpineSegment> segs = g.segments();
        if (index <= 0 || index >= segs.size() - 1) return g;
        List<SpineSegment> out = new ArrayList<>(segs);
        out.remove(index);
        return g.withSegments(out);
    }

    /** Slides an inner vertebra along the spine, keeping it between its neighbours. Ends don't move. */
    public static Genome moveVertebra(Genome g, int index, double t) {
        List<SpineSegment> segs = g.segments();
        if (index <= 0 || index >= segs.size() - 1) return g;
        double lo = segs.get(index - 1).t() + MIN_GAP, hi = segs.get(index + 1).t() - MIN_GAP;
        if (lo > hi) return g;
        SpineSegment s = segs.get(index);
        return setVertebra(g, index, new SpineSegment(clamp(t, lo, hi), s.radius(), s.pitchDeg()));
    }

    /** Sets how much the spine bends at a vertebra: positive turns the body upward toward the head. */
    public static Genome bendVertebra(Genome g, int index, double pitchDeg) {
        if (index < 0 || index >= g.segments().size()) return g;
        SpineSegment s = g.segments().get(index);
        return setVertebra(g, index, new SpineSegment(s.t(), s.radius(), clamp(pitchDeg, -MAX_PITCH, MAX_PITCH)));
    }

    /** Sets the body's thickness at a vertebra. */
    public static Genome sizeVertebra(Genome g, int index, double radius) {
        if (index < 0 || index >= g.segments().size()) return g;
        SpineSegment s = g.segments().get(index);
        return setVertebra(g, index, new SpineSegment(s.t(), clamp(radius, MIN_RADIUS, MAX_RADIUS), s.pitchDeg()));
    }

    private static Genome setVertebra(Genome g, int index, SpineSegment s) {
        List<SpineSegment> out = new ArrayList<>(g.segments());
        out.set(index, s);
        return g.withSegments(out);
    }

    /** Radius (or pitch) of the spine at {@code t}, linearly between vertebrae as the rig does it. */
    static double interpolate(List<SpineSegment> segs, double t, boolean radius) {
        SpineSegment first = segs.get(0), last = segs.get(segs.size() - 1);
        if (t <= first.t()) return radius ? first.radius() : first.pitchDeg();
        for (int i = 1; i < segs.size(); i++) {
            SpineSegment a = segs.get(i - 1), b = segs.get(i);
            if (t <= b.t()) {
                double f = (t - a.t()) / Math.max(1e-9, b.t() - a.t());
                return radius ? a.radius() + f * (b.radius() - a.radius()) : a.pitchDeg() + f * (b.pitchDeg() - a.pitchDeg());
            }
        }
        return radius ? last.radius() : last.pitchDeg();
    }

    /** Puts every sculpt value of a part back to its default. */
    public static PartPlacement resetShape(PartPlacement p) {
        return p.withShape(PartShape.DEFAULT);
    }

    public static Genome withPaint(Genome g, Paint paint) {
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), paint, g.generation(), g.dnaSpent());
    }

    public static Genome withName(Genome g, String name) {
        String n = name == null ? "" : name.strip();
        if (n.isEmpty()) n = g.name();
        if (n.length() > 24) n = n.substring(0, 24);
        return new Genome(g.format(), g.id(), n, g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent());
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}

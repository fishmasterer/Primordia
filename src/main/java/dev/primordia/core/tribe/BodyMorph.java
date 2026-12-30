package dev.primordia.core.tribe;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * One body on its way to being another: the shape goes over evenly, and the parts change one after the other, a new one
 * taking the place of an old one of its kind, so nobody is ever without legs or a mouth. The same two bodies always give the
 * same steps, so kin who change together share their looks (and what it costs to paint them).
 */
public final class BodyMorph {
    private BodyMorph() {}

    /** A day, in ticks, and in how many steps a body changes over it: few enough that repainting it costs little. */
    public static final int DAY = 24_000, STEPS = 8;

    /** How many steps are done after {@code ticks}. */
    public static int step(long ticks) { return (int) Math.max(0, Math.min(STEPS, ticks * STEPS / DAY)); }

    /** The body after {@code step} of {@link #STEPS}. */
    public static Genome at(Genome from, Genome to, int step, PartLookup parts) {
        if (step >= STEPS) return to;
        if (step <= 0) return from;
        double k = step / (double) STEPS;
        BodyBuild a = from.build(), b = to.build();
        return new Genome(to.format(), to.id(), to.name(), to.author(), spine(from.segments(), to.segments(), k), mix(from.spineLength(), to.spineLength(), k),
                parts(from.parts(), to.parts(), k, parts), paint(from.paint(), to.paint(), k), to.generation(), to.dnaSpent(),
                new BodyBuild(mix(a.depth(), b.depth(), k), mix(a.headWide(), b.headWide(), k), mix(a.headTall(), b.headTall(), k)));
    }

    /** The new body's own vertebrae, each as thick as the old one was there and on its way. */
    private static List<SpineSegment> spine(List<SpineSegment> from, List<SpineSegment> to, double k) {
        boolean same = from.size() == to.size();
        List<SpineSegment> out = new ArrayList<>();
        for (int i = 0; i < to.size(); i++) {
            SpineSegment n = to.get(i), o = same ? from.get(i) : null;
            double t = n.t();
            out.add(new SpineSegment(same ? mix(o.t(), t, k) : t, mix(same ? o.radius() : read(from, t, SpineSegment::radius), n.radius(), k),
                    mix(same ? o.pitchDeg() : read(from, t, SpineSegment::pitchDeg), n.pitchDeg(), k), mix(same ? o.depth() : read(from, t, SpineSegment::depth), n.depth(), k)));
        }
        return out;
    }

    private static double read(List<SpineSegment> spine, double t, Function<SpineSegment, Double> what) {
        SpineSegment before = null;
        for (SpineSegment s : spine) {
            if (s.t() >= t) return before == null || s.t() - before.t() < 1e-6 ? what.apply(s) : mix(what.apply(before), what.apply(s), (t - before.t()) / (s.t() - before.t()));
            before = s;
        }
        return before == null ? 0 : what.apply(before);
    }

    private static List<PartPlacement> parts(List<PartPlacement> from, List<PartPlacement> to, double k, PartLookup defs) {
        List<PartPlacement> old = new ArrayList<>(from);
        PartPlacement[] was = new PartPlacement[to.size()];
        boolean[] kept = new boolean[to.size()];
        for (int i = 0; i < was.length; i++) {
            was[i] = take(old, to.get(i).partId(), PartPlacement::partId);
            kept[i] = was[i] != null;
        }
        for (int i = 0; i < was.length; i++) if (!kept[i]) was[i] = take(old, kind(to.get(i), defs), p -> kind(p, defs));
        int changes = old.size();
        for (boolean same : kept) if (!same) changes++;
        // The new body's parts first and in its own order, as the first ranged part is the one that shoots.
        List<PartPlacement> out = new ArrayList<>();
        int turn = 0;
        for (int i = 0; i < was.length; i++) {
            if (kept[i]) out.add(moved(was[i], to.get(i), k));
            else if (changed(turn++, changes, k)) out.add(to.get(i));
            else if (was[i] != null) out.add(was[i]);
        }
        for (PartPlacement p : old) if (!changed(turn++, changes, k)) out.add(p);
        return out;
    }

    /** Whether the {@code i}th of {@code n} changes has been made. */
    private static boolean changed(int i, int n, double k) { return k * (n + 1) >= i + 1; }

    private static String kind(PartPlacement p, PartLookup defs) {
        return defs.get(p.partId()).map(PartDefinition::slot).map(s -> s.kind().name()).orElse(p.partId());
    }

    private static PartPlacement take(List<PartPlacement> from, String key, Function<PartPlacement, String> of) {
        for (int i = 0; i < from.size(); i++) if (of.apply(from.get(i)).equals(key)) return from.remove(i);
        return null;
    }

    private static PartPlacement moved(PartPlacement a, PartPlacement b, double k) {
        if (a.equals(b)) return b;
        double turn = ((b.angleDeg() - a.angleDeg()) % 360 + 540) % 360 - 180;
        Vec3 o = a.offset().add(b.offset().sub(a.offset()).scale(k));
        return new PartPlacement(b.partId(), mix(a.seg(), b.seg(), k), a.angleDeg() + turn * k, o, mix(a.scale(), b.scale(), k), b.mirror(), k < 0.5 ? a.shape() : b.shape());
    }

    private static Paint paint(Paint a, Paint b, double k) {
        if (a == null || b == null || a.equals(b)) return b;
        return new Paint(colour(a.base(), b.base(), k), colour(a.accent(), b.accent(), k), colour(a.detail(), b.detail(), k), k < 0.5 ? a.pattern() : b.pattern());
    }

    private static int colour(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.round(mix(a >> s & 255, b >> s & 255, k)) << s;
        return out;
    }

    private static double mix(double a, double b, double k) { return a + (b - a) * k; }
}

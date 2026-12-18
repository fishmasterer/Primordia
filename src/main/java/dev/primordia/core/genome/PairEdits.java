package dev.primordia.core.genome;

import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * The editor's symmetry and line-up edits: split a mirrored pair into two parts that can be shaped apart, join
 * two matching parts back into a pair, move a single part to the other side, space a row of parts evenly and
 * give every part of a kind the same size and shape. Each returns a new genome, or the same one when there is
 * nothing to do. None of them changes how many part instances are on the body, so none costs DNA.
 */
public final class PairEdits {
    private PairEdits() {}

    /** Two single parts this close along the spine (0..1) count as standing level. */
    public static final double LEVEL = 0.05;
    /** ... and this close to opposite angles, in degrees, count as facing each other. */
    public static final double OPPOSITE_DEG = 20;

    private static boolean onCentre(PartPlacement p) {
        return p.angleDeg() == 0 || p.angleDeg() == 180;
    }

    private static PartPlacement at(PartPlacement p, double seg, double angle, boolean mirror, PartShape shape) {
        return new PartPlacement(p.partId(), seg, angle, p.offset(), p.scale(), mirror, shape);
    }

    /**
     * A mirrored pair becomes two single parts that look the same: the right one stays at {@code index}, the left
     * one follows it.
     */
    public static Genome splitPair(Genome g, int index) {
        PartPlacement p = g.parts().get(index);
        if (!p.mirror()) return g;
        double right = p.angleDeg() > 180 ? 360 - p.angleDeg() : p.angleDeg();
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.set(index, at(p, p.seg(), right, false, p.shape()));
        parts.add(index + 1, at(p, p.seg(), 360 - right, false, p.shape().mirrored()));
        return g.withParts(parts);
    }

    /**
     * The single part that faces part {@code index} across the body: the same part id, level with it and at about
     * the opposite angle. -1 if there is none.
     */
    public static int partnerOf(Genome g, int index) {
        PartPlacement p = g.parts().get(index);
        if (p.mirror() || onCentre(p)) return -1;
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < g.parts().size(); i++) {
            PartPlacement o = g.parts().get(i);
            if (i == index || o.mirror() || !o.partId().equals(p.partId())) continue;
            double ds = Math.abs(o.seg() - p.seg()), da = Math.abs(o.angleDeg() - (360 - p.angleDeg()));
            if (ds > LEVEL || da > OPPOSITE_DEG) continue;
            double dist = ds / LEVEL + da / OPPOSITE_DEG;
            if (dist < bestDist) { bestDist = dist; best = i; }
        }
        return best;
    }

    /**
     * Part {@code index} and its {@link #partnerOf partner} become one mirrored pair that takes its place, size
     * and shape from part {@code index}. Unchanged when it has no partner.
     */
    public static Genome joinPair(Genome g, int index) {
        int partner = partnerOf(g, index);
        if (partner < 0) return g;
        PartPlacement p = g.parts().get(index);
        boolean left = p.angleDeg() > 180;
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.set(index, at(p, p.seg(), left ? 360 - p.angleDeg() : p.angleDeg(), true, left ? p.shape().mirrored() : p.shape()));
        parts.remove(partner);
        return g.withParts(parts);
    }

    /** Where part {@code index} is after {@link #joinPair}, since removing its partner can shift it down one. */
    public static int indexAfterJoin(Genome g, int index) {
        int partner = partnerOf(g, index);
        return partner >= 0 && partner < index ? index - 1 : index;
    }

    /** A single part off the centre line moves to the same spot on the other side. Pairs don't change. */
    public static Genome flipSide(Genome g, int index) {
        PartPlacement p = g.parts().get(index);
        if (p.mirror() || onCentre(p)) return g;
        return GenomeEdits.setPart(g, index, at(p, p.seg(), 360 - p.angleDeg(), false, p.shape().mirrored()));
    }

    /** Indices of the parts of the same kind as part {@code index}, itself included. */
    public static List<Integer> sameKind(Genome g, int index, PartLookup parts) {
        PartSlot slot = parts.get(g.parts().get(index).partId()).map(d -> d.slot()).orElse(null);
        List<Integer> out = new ArrayList<>();
        if (slot == null) return out;
        for (int i = 0; i < g.parts().size(); i++) {
            PartSlot os = parts.get(g.parts().get(i).partId()).map(d -> d.slot()).orElse(null);
            if (os != null && os.is(slot)) out.add(i);
        }
        return out;
    }

    /**
     * Spreads the parts of part {@code index}'s kind evenly along the spine, between the rearmost and the
     * foremost, keeping their order. Parts standing level (a split pair) stay level and move as one. Needs at
     * least three places to do anything.
     */
    public static Genome spaceEvenly(Genome g, int index, PartLookup parts) {
        List<Integer> row = new ArrayList<>(sameKind(g, index, parts));
        row.sort((a, b) -> Double.compare(g.parts().get(a).seg(), g.parts().get(b).seg()));
        // Group the parts that stand level with each other into one place.
        List<List<Integer>> places = new ArrayList<>();
        double placeSeg = Double.NaN;
        for (int i : row) {
            double seg = g.parts().get(i).seg();
            if (places.isEmpty() || seg - placeSeg > LEVEL) {
                places.add(new ArrayList<>());
                placeSeg = seg;
            }
            places.get(places.size() - 1).add(i);
        }
        if (places.size() < 3) return g;
        double first = g.parts().get(row.get(0)).seg(), last = g.parts().get(row.get(row.size() - 1)).seg();
        List<PartPlacement> out = new ArrayList<>(g.parts());
        boolean changed = false;
        for (int k = 0; k < places.size(); k++) {
            double seg = k == places.size() - 1 ? last : first + (last - first) * k / (places.size() - 1);
            for (int i : places.get(k)) {
                PartPlacement p = out.get(i);
                if (Math.abs(p.seg() - seg) > 1e-9) changed = true;
                out.set(i, at(p, seg, p.angleDeg(), p.mirror(), p.shape()));
            }
        }
        return changed ? g.withParts(out) : g;
    }

    /**
     * Gives every other part of part {@code index}'s kind its size and shape, so a row of legs stands at one
     * height. A single part on the left gets the shape mirrored, as the left half of a pair would.
     */
    public static Genome matchKind(Genome g, int index, PartLookup parts) {
        PartPlacement p = g.parts().get(index);
        // The shape as it reads on the right side of the body.
        PartShape right = !p.mirror() && p.angleDeg() > 180 ? p.shape().mirrored() : p.shape();
        List<PartPlacement> out = new ArrayList<>(g.parts());
        boolean changed = false;
        for (int i : sameKind(g, index, parts)) {
            if (i == index) continue;
            PartPlacement o = out.get(i);
            PartShape shape = !o.mirror() && o.angleDeg() > 180 ? right.mirrored() : right;
            PartPlacement n = new PartPlacement(o.partId(), o.seg(), o.angleDeg(), o.offset(), p.scale(), o.mirror(), shape);
            if (!n.equals(o)) changed = true;
            out.set(i, n);
        }
        return changed ? g.withParts(out) : g;
    }
}

package dev.primordia.core.breeding;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * How two parents make one offspring. The child takes each body slot (legs, mouth, eyes...) whole from one
 * parent, so a pair of legs never comes half from each; its spine and colours are a blend of both; then a few
 * small mutations nudge part sizes, body thickness and colours. Now and then one bigger mutation happens.
 *
 * <p>The result always passes the same checks as a wild design. If a mix fails them, extra parts are dropped,
 * and if it still fails, the child is a lightly mutated copy of one parent.
 */
public final class Inheritance {
    private Inheritance() {}

    /** Every part's size drifts by up to this share either way. */
    public static final double SCALE_DRIFT = 0.06;
    /** Every spine point's thickness drifts by up to this share either way. */
    public static final double RADIUS_DRIFT = 0.05;
    /** Chance of one bigger, named mutation. */
    public static final double SPORT_CHANCE = 0.12;
    /** Two different species can still breed when this share of their part types is shared and they eat the same. */
    public static final double KIN_SHARE = 0.5;

    /** The child and what was special about it, in words for the owner (empty when nothing stood out). */
    public record Offspring(Genome genome, List<String> notes, boolean hybrid) {
        public Offspring {
            notes = List.copyOf(notes);
        }
    }

    /**
     * Whether two bodies can breed: the same species (same genome id), or close kin: the same diet and at least
     * half their kinds of part in common.
     */
    public static boolean compatible(Genome a, Genome b, PartLookup parts) {
        if (a.id().equals(b.id())) return true;
        if (Diet.of(a, parts) != Diet.of(b, parts)) return false;
        Set<String> pa = partIds(a), pb = partIds(b);
        if (pa.isEmpty() || pb.isEmpty()) return false;
        Set<String> shared = new HashSet<>(pa);
        shared.retainAll(pb);
        Set<String> all = new HashSet<>(pa);
        all.addAll(pb);
        return (double) shared.size() / all.size() >= KIN_SHARE;
    }

    /** Mixes two parents into a child. Same seed, same child. */
    public static Offspring breed(Genome a, Genome b, PartLookup parts, RandomGenerator rng) {
        boolean hybrid = !a.id().equals(b.id());
        List<String> notes = new ArrayList<>();

        // Body slots: each whole slot comes from one parent. A slot only one parent has is kept half the time.
        Map<String, List<PartPlacement>> sa = bySlot(a, parts), sb = bySlot(b, parts);
        Set<String> slots = new java.util.LinkedHashSet<>(sa.keySet());
        slots.addAll(sb.keySet());
        List<PartPlacement> childParts = new ArrayList<>();
        for (String slot : slots) {
            List<PartPlacement> fromA = sa.get(slot), fromB = sb.get(slot);
            List<PartPlacement> pick;
            if (fromA != null && fromB != null) pick = rng.nextBoolean() ? fromA : fromB;
            else pick = rng.nextBoolean() ? (fromA != null ? fromA : fromB) : List.of();
            for (PartPlacement p : pick) childParts.add(drift(p, rng));
        }

        // Spine: blended point by point when the shapes match, otherwise one parent's spine.
        List<SpineSegment> segs = new ArrayList<>();
        double w = 0.3 + rng.nextDouble() * 0.4;
        if (a.segments().size() == b.segments().size()) {
            for (int i = 0; i < a.segments().size(); i++) {
                SpineSegment x = a.segments().get(i), y = b.segments().get(i);
                segs.add(new SpineSegment(lerp(x.t(), y.t(), w), lerp(x.radius(), y.radius(), w), lerp(x.pitchDeg(), y.pitchDeg(), w)));
            }
        } else {
            segs.addAll((rng.nextBoolean() ? a : b).segments());
        }
        for (int i = 0; i < segs.size(); i++) {
            SpineSegment s = segs.get(i);
            segs.set(i, new SpineSegment(s.t(), Math.max(0.05, s.radius() * (1 + spread(rng, RADIUS_DRIFT))), s.pitchDeg()));
        }
        double length = lerp(a.spineLength(), b.spineLength(), w);

        Paint paint = mixPaint(a.paint(), b.paint(), rng);

        // One bigger mutation now and then.
        if (rng.nextDouble() < SPORT_CHANCE) {
            switch (rng.nextInt(4)) {
                case 0 -> {
                    paint = new Paint(paint.accent(), paint.base(), paint.detail(), paint.pattern());
                    notes.add("unusual colouring");
                }
                case 1 -> {
                    if (!childParts.isEmpty()) {
                        int i = rng.nextInt(childParts.size());
                        PartPlacement p = childParts.get(i);
                        childParts.set(i, GenomeEdits.withScale(p, p.scale() * 1.25));
                        notes.add("an oversized " + shortName(p.partId()));
                    }
                }
                case 2 -> {
                    length = length * 1.12;
                    notes.add("a longer body");
                }
                default -> {
                    String[] patterns = {"solid", "belly", "spots", "gradient"};
                    String next = patterns[rng.nextInt(patterns.length)];
                    if (!next.equals(paint.pattern())) {
                        paint = new Paint(paint.base(), paint.accent(), paint.detail(), next);
                        notes.add(next + " markings");
                    }
                }
            }
        }

        Genome body = rng.nextBoolean() ? a : b;
        UUID id = hybrid ? hybridId(a.id(), b.id()) : a.id();
        String name = hybrid ? hybridName(a.name(), b.name()) : a.name();
        Genome child = new Genome(Genome.CURRENT_FORMAT, id, name, body.author(), segs, length, childParts, paint,
                Math.max(a.generation(), b.generation()) + 1, 0);

        // Keep it a body that can live: drop extras until valid, else fall back to a lightly changed parent.
        Genome valid = child;
        while (!WildDesigns.valid(valid, parts) && valid.parts().size() > 1) {
            valid = valid.withParts(valid.parts().subList(0, valid.parts().size() - 1));
        }
        if (!WildDesigns.valid(valid, parts)) {
            valid = new Genome(Genome.CURRENT_FORMAT, id, name, body.author(), body.segments(), body.spineLength(),
                    body.parts(), paint, child.generation(), 0);
            if (!WildDesigns.valid(valid, parts)) valid = new Genome(Genome.CURRENT_FORMAT, id, name, body.author(),
                    body.segments(), body.spineLength(), body.parts(), body.paint(), child.generation(), 0);
            notes.clear();
        } else if (valid.parts().size() < child.parts().size()) {
            notes.removeIf(n -> n.startsWith("an oversized"));
        }
        if (hybrid) notes.add(0, "a new hybrid line");
        return new Offspring(valid, notes, hybrid);
    }

    /** A hybrid's species id: the same pair of parents always gives the same id, whichever is first. */
    public static UUID hybridId(UUID a, UUID b) {
        long hi = a.getMostSignificantBits() ^ b.getMostSignificantBits();
        long lo = a.getLeastSignificantBits() ^ b.getLeastSignificantBits();
        return new UUID(hi ^ 0x5DEECE66DL, lo ^ 0x9E3779B97F4A7C15L);
    }

    /** Start of one name and end of the other: "Murkin" and "Velra" make "Murra". */
    public static String hybridName(String a, String b) {
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        String head = a.substring(0, Math.max(1, (a.length() + 1) / 2));
        String tail = b.substring(b.length() / 2);
        String n = head + tail;
        return n.length() > 24 ? n.substring(0, 24) : n;
    }

    static Paint mixPaint(Paint a, Paint b, RandomGenerator rng) {
        return new Paint(mixColour(a.base(), b.base(), rng), mixColour(a.accent(), b.accent(), rng),
                mixColour(a.detail(), b.detail(), rng), rng.nextBoolean() ? a.pattern() : b.pattern());
    }

    /** A blend somewhere between the two colours, each channel nudged a little. */
    static int mixColour(int x, int y, RandomGenerator rng) {
        double w = rng.nextDouble();
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int cx = (x >> shift) & 0xFF, cy = (y >> shift) & 0xFF;
            int c = (int) Math.round(lerp(cx, cy, w) + spread(rng, 1) * 10);
            out |= Math.max(0, Math.min(255, c)) << shift;
        }
        return out;
    }

    private static PartPlacement drift(PartPlacement p, RandomGenerator rng) {
        return GenomeEdits.withScale(p, p.scale() * (1 + spread(rng, SCALE_DRIFT)));
    }

    private static Map<String, List<PartPlacement>> bySlot(Genome g, PartLookup parts) {
        Map<String, List<PartPlacement>> out = new LinkedHashMap<>();
        for (PartPlacement p : g.parts()) {
            String slot = parts.get(p.partId()).map(d -> d.slot().id()).orElse("?" + p.partId());
            out.computeIfAbsent(slot, k -> new ArrayList<>()).add(p);
        }
        return out;
    }

    private static Set<String> partIds(Genome g) {
        Set<String> s = new HashSet<>();
        for (PartPlacement p : g.parts()) s.add(p.partId());
        return s;
    }

    private static String shortName(String partId) {
        String s = partId.substring(partId.indexOf(':') + 1);
        int u = s.indexOf('_');
        return u > 0 ? s.substring(0, u) : s;
    }

    private static double spread(RandomGenerator rng, double amount) {
        return (rng.nextDouble() * 2 - 1) * amount;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}

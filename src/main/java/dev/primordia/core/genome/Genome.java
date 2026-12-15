package dev.primordia.core.genome;

import java.util.List;
import java.util.UUID;

/**
 * The complete, shareable description of a creature. Stats, models and animation are always derived from
 * this; they are never stored, so an edited file cannot fake stats.
 */
public record Genome(
        int format,
        UUID id,
        String name,
        UUID author,
        List<SpineSegment> segments,
        double spineLength,
        List<PartPlacement> parts,
        Paint paint,
        int generation,
        int dnaSpent) {

    public static final int CURRENT_FORMAT = 1;

    public Genome {
        segments = List.copyOf(segments);
        parts = List.copyOf(parts);
    }

    /** Total part instances on the body, counting mirrored copies. */
    public int placedCount() {
        return parts.stream().mapToInt(PartPlacement::instances).sum();
    }

    public double maxRadius() {
        return segments.stream().mapToDouble(SpineSegment::radius).max().orElse(0);
    }

    public Genome withParts(List<PartPlacement> newParts) {
        return new Genome(format, id, name, author, segments, spineLength, newParts, paint, generation, dnaSpent);
    }

    public Genome withSegments(List<SpineSegment> newSegments) {
        return new Genome(format, id, name, author, newSegments, spineLength, parts, paint, generation, dnaSpent);
    }

    /** The genome after a successful evolution: next generation, DNA spent recorded. */
    public Genome evolved(List<PartPlacement> newParts, int dnaCost) {
        return new Genome(format, id, name, author, segments, spineLength, newParts, paint, generation + 1, dnaSpent + dnaCost);
    }
}

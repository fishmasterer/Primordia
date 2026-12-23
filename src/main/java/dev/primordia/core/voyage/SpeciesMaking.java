package dev.primordia.core.voyage;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartLookup;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Spore's Creature Tweaker and Creature Creator: a new species made aboard a ship, out of one its pilot has met or out
 * of nothing, some of which go to the hold. It costs no DNA, as in Spore, and is bound by the same body rules as every
 * creature a player makes.
 */
public final class SpeciesMaking {
    private SpeciesMaking() {}

    /** How many of a new species go to the hold (Spore's five), or as many as there is room for. */
    public static final int MADE = 5;

    /** What a maker may do: the parts they have found and those the species already has, any price, their own complexity cap. */
    public static GenomeValidator.PlayerContext context(Set<String> found, Genome from, int complexityCap) {
        Set<String> parts = new HashSet<>(found);
        for (PartPlacement p : from.parts()) parts.add(p.partId());
        return new GenomeValidator.PlayerContext(parts, Integer.MAX_VALUE, complexityCap);
    }

    /**
     * Why this can't be made out of that, or empty if it can. Wild species grow larger and stranger than what a player
     * may make, so a body past those limits may stay as far past them as the one it is made from, and no further.
     */
    public static List<GenomeValidator.Violation> problems(Genome from, Genome to, PartLookup parts, GenomeValidator.PlayerContext maker) {
        List<GenomeValidator.Violation> out = GenomeValidator.validate(from, to, parts, maker);
        if (out.isEmpty()) return out;
        List<GenomeValidator.Violation> had = GenomeValidator.validate(from, from, parts, maker);
        return out.stream().filter(v -> !(v.code().equals(GenomeValidator.TOO_BIG) ? noLarger(from, to, parts)
                : (v.code().equals(GenomeValidator.TOO_MANY) || v.code().equals(GenomeValidator.SLOT_FULL)) && had.stream().anyMatch(h -> h.message().equals(v.message())))).toList();
    }

    private static boolean noLarger(Genome from, Genome to, PartLookup parts) {
        double[] was = GenomeValidator.size(from, parts), is = GenomeValidator.size(to, parts);
        double[] most = {GenomeValidator.MAX_WIDTH, GenomeValidator.MAX_HEIGHT, GenomeValidator.MAX_LENGTH};
        for (int i = 0; i < 3; i++) if (is[i] > Math.max(most[i], was[i]) + 1e-9) return false;
        return true;
    }

    /** The new species: the body, paint and name asked for, and an identity of its own. */
    public static Genome made(Genome from, Genome to, UUID id, UUID maker) {
        return new Genome(from.format(), id, GenomeEdits.cleanName(to.name(), from.name()), maker,
                to.segments(), to.spineLength(), to.parts(), to.paint(), 1, 0, to.build());
    }

    /** How many of a species taking this many bay slots each fit into the room there is, up to {@link #MADE}. */
    public static int fit(int slots, java.util.function.IntPredicate room) {
        int n = MADE;
        while (n > 0 && !room.test(n * slots)) n--;
        return n;
    }
}

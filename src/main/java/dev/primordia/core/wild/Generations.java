package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.DnaRewards;

import java.util.ArrayList;
import java.util.List;

/**
 * Wild species grow with the player, as Spore's herds move up a generation while you progress. A species' design
 * (see {@link WildDesigns}) is its last generation, the whole animal. Earlier generations are the same animal with
 * less on it: the same body, legs, mouth, eyes and whatever it flies, swims or fights with, fewer of its other
 * extras (horns, crests, plates, plain arms), lower tiers of its parts and a smaller frame, so the first
 * creatures a new player meets are plain and the world fills out as they level.
 *
 * <p>A generation is the nearest player's evolution level (1 to {@link DnaRewards#MAX_LEVEL}). The species keeps
 * its id and name at every generation: it is one line of animals, not several.
 */
public final class Generations {
    private Generations() {}

    /** The last generation: a species as it was designed. */
    public static final int LAST = DnaRewards.MAX_LEVEL;

    /** How many extras (wings, arms, horns, crests and other details) a generation wears: none at first, then one more each time. */
    public static int extras(int generation) {
        return generation >= LAST ? Integer.MAX_VALUE : Math.max(0, generation - 1);
    }

    /** How big a generation stands beside the whole design: three quarters at first, growing evenly to full size. */
    public static double size(int generation) {
        return generation >= LAST ? 1 : 0.75 + 0.25 * (Math.max(1, generation) - 1) / (LAST - 1);
    }

    /** The highest part tier a generation carries: tier I for the first two, then one more each time. */
    public static int tierCap(int generation) {
        return generation >= LAST ? PartTiers.MAX : Math.max(1, generation - 1);
    }

    /** A species as generation {@code generation} of itself (clamped to 1 .. {@link #LAST}); the last is the design unchanged. */
    public static Genome at(Genome design, int generation, PartLookup lookup) {
        int gen = Math.max(1, Math.min(LAST, generation));
        if (gen == LAST) return design;
        int keep = extras(gen), cap = tierCap(gen), kept = 0;
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : design.parts()) {
            PartDefinition d = lookup.get(p.partId()).orElse(null);
            if (d == null) continue;
            boolean core = d.slot().isLocomotion() || d.slot().is(PartSlot.MOUTH) || d.slot().is(PartSlot.EYES)
                    || d.slot().is(PartSlot.BODY) || d.id().contains(":ears_") || !d.abilities().isEmpty();
            if (!core && kept++ >= keep) continue;
            String id = p.partId();
            if (PartTiers.tierOf(id) > cap) {
                String lower = PartTiers.id(PartTiers.baseOf(id), cap);
                if (lookup.get(lower).isPresent()) id = lower;
            }
            parts.add(id.equals(p.partId()) ? p
                    : new PartPlacement(id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
        }
        Genome earlier = design.withParts(parts);
        if (!WildDesigns.valid(earlier, lookup)) return design;
        // And it is a smaller animal: where a species has few extras to gain, each generation still shows.
        Genome smaller = WildDesigns.sized(earlier, size(gen), size(gen), 1);
        return WildDesigns.valid(smaller, lookup) ? smaller : earlier;
    }
}

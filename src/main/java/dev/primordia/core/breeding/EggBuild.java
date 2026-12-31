package dev.primordia.core.breeding;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.BodyTraits;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.wild.WildDesigns;

import java.util.Optional;

/**
 * The hatchery, part two ({@code docs/hatchery.md}): what warmth makes of an egg's build in the second third of its time.
 * It moves the torso one step, from bulky through middling to slender or back, so it earns or loses the small trades that
 * {@link BodyTraits} already gives a build. Heat hatches it sooner and cold later.
 */
public enum EggBuild {
    /** From fire, lava, magma or a lit campfire: quicker and frailer. */
    SLIMMER("slimmer"),
    /** From snow and ice: tougher and slower. */
    BULKIER("bulkier");

    /** The torso between the two, in blocks. */
    public static final double MIDDLE_RADIUS = (BodyTraits.SLENDER_RADIUS + BodyTraits.BULKY_RADIUS) / 2;
    /** In the cold the middle third takes this many times as long. */
    public static final int COLD_SLOWS = 2;

    public final String id;

    EggBuild(String id) { this.id = id; }

    public static Optional<EggBuild> byId(String id) {
        for (EggBuild b : values()) if (b.id.equals(id)) return Optional.of(b);
        return Optional.empty();
    }

    /** What this spot makes of it: heat and cold together cancel out, and a Nest or moss only warms. */
    public static Optional<EggBuild> of(LandGift.Spot s) {
        if (s.fire() == s.isCold()) return Optional.empty();
        return Optional.of(s.fire() ? SLIMMER : BULKIER);
    }

    /** Whether an egg this far along is in its second third. */
    public static boolean during(int progress) { return LandGift.over(progress) && !over(progress); }

    public static boolean over(int progress) { return progress >= BreedingRules.INCUBATION_TICKS / 3 * 2; }

    /** What it saw in more than half of the looks. */
    public static Optional<EggBuild> most(int looks, int[] seen) {
        for (EggBuild b : values()) if (seen[b.ordinal()] * 2 > looks) return Optional.of(b);
        return Optional.empty();
    }

    /** The body one step on; the same body if it is that far already, or would be more than a young creature can be. */
    public Genome shape(Genome body, PartLookup parts) {
        double r = body.maxRadius(), to;
        if (this == SLIMMER) {
            if (r <= BodyTraits.SLENDER_RADIUS) return body;
            to = r >= BodyTraits.BULKY_RADIUS ? MIDDLE_RADIUS : BodyTraits.SLENDER_RADIUS;
        } else {
            if (r >= BodyTraits.BULKY_RADIUS) return body;
            to = r <= BodyTraits.SLENDER_RADIUS ? MIDDLE_RADIUS : BodyTraits.BULKY_RADIUS;
        }
        // A hair past the line, so that rounding can't leave it short of the trait.
        if (to == BodyTraits.SLENDER_RADIUS) to -= 1e-4;
        if (to == BodyTraits.BULKY_RADIUS) to += 1e-4;
        Genome out = GenomeEdits.reshape(body, body.spineLength(), to);
        return WildDesigns.valid(out, parts) ? out : body;
    }

    /** How many ticks an egg has left, if it stays as warm and as cold as it is now. */
    public static int ticksLeft(int progress, boolean warm, boolean cold) {
        int third = BreedingRules.INCUBATION_TICKS / 3, left = Math.max(0, BreedingRules.INCUBATION_TICKS - progress);
        int middle = Math.max(0, Math.min(third, 2 * third - progress));
        if (cold) left += middle * (COLD_SLOWS - 1);
        return left / BreedingRules.incubationStep(warm);
    }
}

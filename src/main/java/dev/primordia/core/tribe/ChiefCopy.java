package dev.primordia.core.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;

import java.util.Set;

/**
 * The tribe's own copy of its chief: the body kin hatch with, the diet that decides gathering or hunting, the
 * chief's ability tags and play style. The world species is shared by every player of the species, so the tribe keeps
 * this copy and refreshes it only when its own chief saves a body at a Nest. A teammate's body edit never changes
 * your kin.
 */
public record ChiefCopy(Genome body, Diet diet, Set<String> abilityTags, Style style) {
    public ChiefCopy {
        abilityTags = Set.copyOf(abilityTags);
        if (style == null) style = Style.NONE;
    }

    /** The style the tribe uses: no style (an old save) counts as Adaptive. */
    public Style effectiveStyle() {
        return style == Style.NONE ? Style.ADAPTIVE : style;
    }

    public ChiefCopy withBody(Genome b, Diet d, Set<String> tags) {
        return new ChiefCopy(b, d, tags, style);
    }
}

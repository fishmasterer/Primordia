package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A new generation: a creature-stage player lays their body as an egg in the pool by their own Nest and hatches as a
 * Spawnling of the same species. They grow up through the Tide Pool again and, at full size, crawl ashore back into
 * their parent's body. What the new generation ate sets the mouth, as on the first crawl-out.
 *
 * <p>What carries over: species, founder body, level, goals, unlocks, DNA and the pack (sent to wait at the Nest).
 * What the run adds: the usual Tide Pool DNA (about the same as the same time on land, so it is not a farm), swim
 * part unlocks, and a chance to change diet. Its point is to play the sea again, or to join a friend who is a
 * Spawnling, since Spawnlings and land players can't otherwise play together.
 */
public final class NewGeneration {
    private NewGeneration() {}

    /** Why a new generation isn't possible, as a lang key under {@code primordia.ui.}; "" if it is. Checked in this order. */
    public static final String OK = "", SOON = "hatch.sea.soon", STAGE = "nest.sea.stage", NOT_OWNER = "nest.sea.owner",
            OFF = "nest.sea.off", NO_WATER = "hatch.sea.no_water", NOT_KINDLER = "starseed.not_kindler", STARSEED_BODY = "starseed.body";

    /**
     * @param tidePoolPlayable whether the Tide Pool stage has shipped
     * @param allowed          the server config allows new generations
     * @param stage            the player's current stage
     * @param ownsNest         the player owns this Nest (a teammate's Nest won't do: the pool becomes your home)
     * @param hasPool          there is a pool by the Nest ({@link TidePoolRules#SEA_START_MIN_WATER})
     */
    public static String blocked(boolean tidePoolPlayable, boolean allowed, String stage, boolean ownsNest, boolean hasPool) {
        if (!tidePoolPlayable) return SOON;
        if (!allowed) return OFF;
        // Only from the creature stage: a tribe or later has a settlement to run, and their rules don't exist yet.
        if (!Stage.CREATURE.equals(stage)) return STAGE;
        if (!ownsNest) return NOT_OWNER;
        if (!hasPool) return NO_WATER;
        return OK;
    }

    /**
     * Why a Starseed (Voyage's reward) can't start a new generation here; "" if it can. It needs no Nest and no
     * particular stage, only a land body and enough water, so it works on a planet's sea as well as at home.
     *
     * @param kindler  the player rekindled the Kiln themselves (the Kindler mark): a borrowed Starseed does nothing
     * @param landBody the player is hatched and isn't a Spawnling already
     */
    public static String starseedBlocked(boolean tidePoolPlayable, boolean allowed, boolean kindler, boolean landBody, boolean hasPool) {
        if (!tidePoolPlayable) return SOON;
        if (!allowed) return OFF;
        if (!kindler) return NOT_KINDLER;
        if (!landBody) return STARSEED_BODY;
        if (!hasPool) return NO_WATER;
        return OK;
    }

    /**
     * The hatchling of a new generation: the Tide Pool starter shape, but of the parent's species (same genome id),
     * name, author and colours, one generation on.
     */
    public static Genome hatchling(Genome parent) {
        Genome s = SwimParts.starter(parent.author(), parent.name());
        return new Genome(s.format(), parent.id(), parent.name(), parent.author(), s.segments(), s.spineLength(), s.parts(),
                parent.paint(), parent.generation() + 1, 0, parent.build());
    }

    /**
     * Crawling ashore as a new generation: the parent's body, one generation on, with its first mouth swapped for the
     * plain mouth of the new diet if what the Spawnling ate points to a different diet. A body without a mouth keeps
     * none (its diet doesn't come from a mouth, so there is nothing to change). Every other part is the parent's.
     */
    public static Genome grownUp(Genome parent, Genome swim, FoodLog food, PartLookup parts) {
        Diet diet = food.diet();
        List<PartPlacement> out = new ArrayList<>();
        boolean mouthDone = false;
        for (PartPlacement p : parent.parts()) {
            Optional<PartDefinition> def = parts.get(p.partId());
            boolean mouth = def.map(d -> d.slot().is(PartSlot.MOUTH)).orElse(false);
            if (mouth && !mouthDone) {
                mouthDone = true;
                if (def.get().diet() != diet) {
                    out.add(new PartPlacement(SwimToLand.mouthFor(diet), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror()));
                    continue;
                }
            }
            out.add(p);
        }
        return new Genome(parent.format(), parent.id(), parent.name(), parent.author(), parent.segments(), parent.spineLength(),
                out, parent.paint(), Math.max(parent.generation() + 1, swim.generation()), parent.dnaSpent(), parent.build());
    }
}

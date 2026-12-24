package dev.primordia.core.remains;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Moulting (Palworld audit, idea 3): a tame creature sheds one vanilla item a day from the same table its Remains use, by
 * a brush in the owner's hand (as vanilla brushes an armadillo) or, for residents of a Thriving Nest, into the store at
 * dawn. This is the one table for every place a living creature gives an item from its body, so the Pen (idea 10) and
 * anything after it read it here.
 *
 * <p>Balance: one item a creature a day, never DNA, never a Genetic Sample and never a body piece. A kill gives more
 * items and DNA, so hunting stays ahead.
 */
public final class Moulting {
    private Moulting() {}

    /** Items one creature sheds in a day. */
    public static final int ITEMS_PER_DAY = 1;
    /** Vanilla's brush loses this much durability on an armadillo; brushing a creature costs the same. */
    public static final int BRUSH_WEAR = 16;
    /** No moult yet. */
    public static final long NEVER = Long.MIN_VALUE;

    /** Whether a creature that last shed on {@code lastDay} may shed on {@code today}. */
    public static boolean ready(long today, long lastDay) {
        return lastDay == NEVER || today != lastDay;
    }

    /**
     * The one item this body sheds: a part picked at random among its known parts, then one item of what a take of that
     * part gives (unburned). Empty for a body with no known parts.
     */
    public static Optional<RemainsRules.Drop> shed(Genome body, PartLookup parts, RandomGenerator rng) {
        List<PartDefinition> known = new ArrayList<>();
        for (PartPlacement p : body.parts()) parts.get(p.partId()).ifPresent(known::add);
        if (known.isEmpty()) return Optional.empty();
        // A few tries, as a take can come up empty (a family's luck roll); a family always gives something on one of them.
        for (int i = 0; i < 4; i++) {
            List<RemainsRules.Drop> drops = RemainsRules.drops(known.get(rng.nextInt(known.size())), false, rng);
            if (!drops.isEmpty()) return Optional.of(new RemainsRules.Drop(drops.get(rng.nextInt(drops.size())).item(), ITEMS_PER_DAY));
        }
        return Optional.empty();
    }
}

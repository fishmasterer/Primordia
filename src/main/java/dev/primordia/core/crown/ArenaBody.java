package dev.primordia.core.crown;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.Stats;
import dev.primordia.core.weapon.CarvingRules;

/** What a body is worth inside an arena: no more than the Creature stage makes of it, whoever handed over the rest (docs/crowns.md). */
public final class ArenaBody {
    private ArenaBody() {}

    /** The highest tier a creature finds for itself. Tier IV comes from a city that is won. */
    public static final int PART_TIER = PartTiers.FOUND_MAX;
    /** The highest tier of made weapon that does anything there. Iron and better need a tribe. */
    public static final int WEAPON_TIER = CarvingRules.CREATURE_TIER;

    /** The most armour that helps there, unless a body has more of its own: an iron suit's. */
    public static final double ARMOUR = 15;

    /** The body as the arena counts it. It looks as it always does. */
    public static Genome of(Genome g) {
        if (g.parts().stream().noneMatch(p -> PartTiers.tierOf(p.partId()) > PART_TIER)) return g;
        return g.withParts(g.parts().stream().map(p -> PartTiers.tierOf(p.partId()) <= PART_TIER ? p
                : new PartPlacement(PartTiers.id(PartTiers.baseOf(p.partId()), PART_TIER), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape())).toList());
    }

    /** A body more complex than its creature's own DNA allows is as strong as one that isn't: its health, attack and defence are cut by as much. */
    public static Stats of(Stats s, int complexity, int cap) {
        double share = complexity <= cap ? 1 : (double) cap / complexity;
        return new Stats(s.health() * share, s.speed(), s.attack() * share, s.defence() * share, s.perception(), s.jump());
    }
}

package dev.primordia.core.look;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

/**
 * The faces of small swimmers (Spawnlings and the micro-swimmers round them). Their mouths are the same parts as on land,
 * but the land ones are drawn as a mammal's or a reptile's snout, so a swimmer wears each in a drawing of its own: the part
 * art {@code <part>_sea}, if there is one. Its eyes have no lids, like those of the other bodies of the sea.
 */
public final class SeaFace {
    private SeaFace() {}

    /** Whether this is a swimmer's body: the plain body, with nothing to walk, grasp or fly with. */
    public static boolean of(Genome g, PartLookup parts) {
        return HomeBodies.body(g) == null && g.parts().stream().noneMatch(p -> parts.get(p.partId())
                .filter(d -> d.slot().is(PartSlot.LEG) || d.slot().is(PartSlot.ARM) || d.slot().is(PartSlot.WING)).isPresent());
    }

    /** The same art, with a part's drawing for the sea in place of its own where it has one. */
    static ArtLookup art(ArtLookup art) {
        return id -> {
            var sea = art.get(PartTiers.baseOf(id) + "_sea");
            return sea.isPresent() ? sea : art.get(id);
        };
    }
}

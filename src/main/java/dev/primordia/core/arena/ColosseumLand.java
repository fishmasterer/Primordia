package dev.primordia.core.arena;

import java.util.Locale;
import java.util.function.BiConsumer;

/** The colosseums there are, one for each kind of land a city stands in (docs/championships.md). */
public enum ColosseumLand {
    /** The Court of Sails: two tiers of sandstone under striped sails, with stone beasts over the gates. */ DESERT(SailCourt::lay),
    /** The Rib Hall: timber stands and longhouses in a bowl of ice, under the ribs of a dead giant. */ SNOW(RibHall::lay),
    /** The Root Ring: an old stone ring that eight great trees have grown round, with galleries between them. */ JUNGLE(RootRing::lay);

    final BiConsumer<ArenaCanvas, ColosseumBowl> lay;

    ColosseumLand(BiConsumer<ArenaCanvas, ColosseumBowl> lay) {
        this.lay = lay;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}

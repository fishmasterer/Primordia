package dev.primordia.core.tribe;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The checks for founding a tribe. A teammate may found one of their own beside the team's (teams and alliances,
 * option C): the team is the co-op party, and where each member settles is their choice.
 *
 * <p> The Totem goes down uncarved after {@link #placeRefusal}; founding happens on its
 * screen after {@link #foundRefusal}, which adds the DNA cost. Each refusal is one chat line naming the rule.
 */
public final class Founding {
    private Founding() {}

    /** Why a Totem can't be placed or a tribe founded, in the order they are checked. */
    public enum Refusal {
        /** The creature stage isn't finished (level 5 and the apex). */
        GATE,
        /** A Totem can't stand in the Nether (first version of the Nether design). */
        NETHER,
        /** A Totem stands only on the home planet. */
        OTHER_WORLD,
        /** The player already leads a tribe. */
        HAS_TRIBE,
        /** No Nest the player may use within {@link TribeRules#NEST_RANGE} blocks in this dimension. */
        NO_NEST,
        /** The Nest under it is on the seabed and the founder's body can't breathe there. */
        SEABED,
        /** An early village is nearer than {@link EarlyPeoplesRules#TOTEM_FROM_CITY}: a town here would have it at its gates and off its Atlas. */
        NEAR_CITY,
        /** The full-size claim would overlap land a non-teammate holds. */
        CLAIM_TAKEN,
        /** The full-size claim would cover a non-teammate's Nest or tide pool. */
        COVERS_HOME,
        /** Not enough DNA (founding only). */
        NO_DNA
    }

    /**
     * What the world looks like around the Totem.
     *
     * @param creatureDone whether the player finished the creature stage
     * @param leadsTribe   whether they lead a tribe already
     * @param nestInRange  whether a Nest they may use (own or a teammate's) is within range, same dimension
     * @param seabed       whether the Nest in range stands on the seabed, where the founder's body can't live
     * @param nearCity     whether an early village is too close
     * @param owners       who holds a chunk, if anyone
     * @param friendly     whether a holder is the player or a teammate, and not a settlement: a teammate's Nest land
     *                     may lie inside the tribe's, but two tribes' land never overlaps, teammates' or not
     * @param strangerHome whether a chunk holds a non-teammate's Nest or tide pool
     */
    public record Site(boolean creatureDone, boolean leadsTribe, boolean nestInRange, boolean seabed, boolean nearCity,
                       Function<ChunkRef, Optional<Claimant>> owners, Predicate<Claimant> friendly,
                       Predicate<ChunkRef> strangerHome) {
        public Site(boolean creatureDone, boolean leadsTribe, boolean nestInRange, boolean nearCity,
                    Function<ChunkRef, Optional<Claimant>> owners, Predicate<Claimant> friendly, Predicate<ChunkRef> strangerHome) {
            this(creatureDone, leadsTribe, nestInRange, false, nearCity, owners, friendly, strangerHome);
        }
    }

    /** The home planet's dimension: the only place for Totems and Town Halls until Space brings colonies. */
    public static final String HOME_PLANET = "minecraft:overworld";

    /** Whether a dimension id is the home planet. */
    public static boolean homePlanet(String dim) {
        return HOME_PLANET.equals(dim);
    }

    /** Checks for placing the uncarved Totem. Overlap is checked at the grown claim size, so growth never collides. */
    public static Optional<Refusal> placeRefusal(Site s, String dim, int x, int z) {
        if (!s.creatureDone()) return Optional.of(Refusal.GATE);
        if (NetherCampRules.NETHER.equals(dim)) return Optional.of(Refusal.NETHER);
        if (!homePlanet(dim)) return Optional.of(Refusal.OTHER_WORLD);
        if (s.leadsTribe()) return Optional.of(Refusal.HAS_TRIBE);
        if (!s.nestInRange()) return Optional.of(Refusal.NO_NEST);
        if (s.seabed()) return Optional.of(Refusal.SEABED);
        if (s.nearCity()) return Optional.of(Refusal.NEAR_CITY);
        for (ChunkRef c : TribeRules.claimChunks(dim, x, z, TribeRules.CLAIM_RADIUS_GROWN)) {
            Optional<Claimant> o = s.owners().apply(c);
            if (o.isPresent() && !s.friendly().test(o.get())) return Optional.of(Refusal.CLAIM_TAKEN);
        }
        for (ChunkRef c : TribeRules.claimChunks(dim, x, z, TribeRules.CLAIM_RADIUS_GROWN))
            if (s.strangerHome().test(c)) return Optional.of(Refusal.COVERS_HOME);
        return Optional.empty();
    }

    /** Checks for founding from the Totem screen: everything again (the world may have changed), then the DNA. */
    public static Optional<Refusal> foundRefusal(Site s, String dim, int x, int z, int dna) {
        Optional<Refusal> r = placeRefusal(s, dim, x, z);
        if (r.isPresent()) return r;
        return dna < TribeRules.FOUNDING_DNA ? Optional.of(Refusal.NO_DNA) : Optional.empty();
    }
}

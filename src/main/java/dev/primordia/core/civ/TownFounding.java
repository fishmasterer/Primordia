package dev.primordia.core.civ;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The checks for founding a town, and what the tribe brings with it. The Town Hall goes down unfounded after
 * {@link #placeRefusal}; the town is founded from its screen after {@link #foundRefusal}, which checks everything
 * again. Each refusal is one chat line naming the rule. A chief whose teammate already leads a town may still found
 * their own: teammates' towns are allied from the start ({@code neoforge/civ/TeamTowns}).
 *
 * <p>Spore moved you into Civilization the moment the last tribe fell. Here, as with the Totem, the gate only unlocks
 * the act (a Stage.Entry.ACT stage): you choose when and where to raise the Hall, and nothing moves you before.
 */
public final class TownFounding {
    private TownFounding() {}

    /** Why a Town Hall can't be placed or a town founded, in the order they are checked. */
    public enum Refusal {
        /** The tribe stage isn't finished (all rivals won and 14 members reached). */
        GATE,
        /** The player doesn't lead a tribe: a town grows from one. */
        NO_TRIBE,
        /** The player's tribe is a town already. */
        HAS_TOWN,
        /** A Hall stands only on the home planet. */
        OTHER_WORLD,
        /** The Hall isn't on the tribe's own land. */
        OUTSIDE_LAND,
        /** The tribe lives on the sea floor, where no town can stand yet. */
        IN_THE_SEA,
        /** A new Hall doesn't stand beside the tribe's Totem (placing only: the town grows from the camp). */
        NOT_BY_TOTEM
    }

    /**
     * What the world looks like around the Hall.
     *
     * @param ready     whether the player finished the tribe stage and may enter Civilization
     * @param tribe     the settlement of the tribe they lead, if any
     * @param hasTown   whether that tribe is a town already
     * @param owners    who holds a chunk, if anyone
     * @param friendly  whether a holder is the player, their tribe or a teammate (their land may be shared)
     * @param strangerHome whether a chunk holds a non-teammate's Nest, tide pool or Totem
     */
    public record Site(boolean ready, Optional<Claimant> tribe, boolean hasTown,
                       Function<ChunkRef, Optional<Claimant>> owners, Predicate<Claimant> friendly,
                       Predicate<ChunkRef> strangerHome) {}

    /** Checks for placing the Hall. */
    public static Optional<Refusal> placeRefusal(Site s, ChunkRef at) {
        if (!s.ready()) return Optional.of(Refusal.GATE);
        if (s.tribe().isEmpty()) return Optional.of(Refusal.NO_TRIBE);
        if (s.hasTown()) return Optional.of(Refusal.HAS_TOWN);
        if (!dev.primordia.core.tribe.Founding.homePlanet(at.dim())) return Optional.of(Refusal.OTHER_WORLD);
        if (!s.owners().apply(at).equals(s.tribe())) return Optional.of(Refusal.OUTSIDE_LAND);
        return Optional.empty();
    }

    /** Checks for founding from the Hall's screen: the same rules again, as the world may have changed. */
    public static Optional<Refusal> foundRefusal(Site s, ChunkRef at) {
        return placeRefusal(s, at);
    }

    /**
     * The chunks the town adds: the 7x7 around the Totem that nobody holds and that cover no stranger's home. Land a
     * neighbour holds is skipped rather than refused, so a neighbour within 3 chunks never blocks a town after two
     * hours of tribe play; the town just grows around them. Chunks the tribe or a teammate holds already are left as
     * they are.
     */
    public static List<ChunkRef> growth(Site s, String dim, int totemX, int totemZ) {
        return free(s, claimChunks(dim, totemX, totemZ, TownRules.CLAIM_RADIUS));
    }

    /** The chunks a town adds as it becomes a Great City or a Capital: those round its Hall ({@link TownRules#claimRadius}), by the same rules. */
    public static List<ChunkRef> greatGrowth(Site s, String dim, int hallX, int hallZ, CitySize to) {
        return free(s, claimChunks(dim, hallX, hallZ, TownRules.claimRadius(to)));
    }

    private static List<ChunkRef> free(Site s, List<ChunkRef> chunks) {
        List<ChunkRef> out = new ArrayList<>();
        for (ChunkRef c : chunks) {
            if (s.owners().apply(c).isPresent() || s.strangerHome().test(c)) continue;
            out.add(c);
        }
        return out;
    }

    static List<ChunkRef> claimChunks(String dim, int x, int z, int radius) {
        return dev.primordia.core.tribe.TribeRules.claimChunks(dim, x, z, radius);
    }

    /**
     * What comes with you, as the founding screen lists it. Members become citizens and keep their roles; huts and the
     * Totem stay standing and keep working, because a stage adds a layer and never replaces one.
     *
     * @param citizens  tribe members who become citizens
     * @param huts      finished huts that stay
     * @param style     the town's starting style
     * @param claimFrom chunks per side of the tribe's land now
     * @param claimTo   chunks per side of the town's land
     */
    public record Carryover(int citizens, int huts, TownStyle style, int claimFrom, int claimTo) {}

    public static Carryover carryover(int members, int finishedHuts, int tribeClaimRadius, TownStyle style) {
        return new Carryover(members, finishedHuts, style, TownRules.side(tribeClaimRadius), TownRules.side(TownRules.CLAIM_RADIUS));
    }
}

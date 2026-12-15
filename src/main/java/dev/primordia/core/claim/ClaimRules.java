package dev.primordia.core.claim;

import java.util.Optional;
import java.util.UUID;

/** The one "may this player do this here" check. */
public final class ClaimRules {
    private ClaimRules() {}

    /** Answers how a player stands with a claim's owner. The mod combines several (players, teams, factions). */
    @FunctionalInterface
    public interface Relations {
        Relation relation(UUID player, Claimant owner);
    }

    /** The answer, with the owner and relation so callers can explain a refusal. Wild land has no owner. */
    public record Decision(boolean allowed, Optional<Claimant> owner, Relation relation) {
        public static final Decision WILD = new Decision(true, Optional.empty(), Relation.OUTSIDER);
    }

    public static Decision check(ClaimMap map, ChunkRef where, UUID player, ClaimAction action, Relations relations) {
        Optional<Claimant> owner = map.ownerAt(where);
        if (owner.isEmpty()) return Decision.WILD;
        Relation r = ownRelation(player, owner.get());
        if (r != Relation.MEMBER) {
            Relation other = relations.relation(player, owner.get());
            if (other != null) r = other;
        }
        return new Decision(map.policy(owner.get()).allows(r, action), owner, r);
    }

    /** A player is always a member of land they own themselves. */
    static Relation ownRelation(UUID player, Claimant owner) {
        return Claimant.PLAYER.equals(owner.kind()) && owner.id().equals(player) ? Relation.MEMBER : Relation.OUTSIDER;
    }
}

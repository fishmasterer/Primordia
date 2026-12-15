package dev.primordia.core.species;

import dev.primordia.core.genome.Genome;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One species in a world: a player's own line or a wild one. Kept in world data, so it can be read while its
 * players are offline (raids, wild tribes, later stages).
 *
 * @param id          the species id: the founder body's genome id. Players' {@code PlayerForm.speciesId}, and the
 *                    string form is what reputation and the journal key on.
 * @param name        display name
 * @param founder     the player who founded it; empty for wild species
 * @param founderBody the body it began with
 * @param body        its current body (players' evolving bodies; wild species keep their design)
 * @param revision    goes up by one each time {@code body} changes, so caches can key on (id, revision)
 * @param owners      players who control the species (the founder, and anyone it's shared with)
 * @param stage       the stage the species is in ({@link dev.primordia.core.stage.Stage} id)
 */
public record Species(UUID id, String name, Optional<UUID> founder, Genome founderBody, Genome body, int revision,
                      Set<UUID> owners, String stage) {
    public Species {
        owners = Set.copyOf(owners);
    }

    public boolean wild() {
        return founder.isEmpty();
    }

    public boolean ownedBy(UUID player) {
        return owners.contains(player);
    }

    /** A wild species, from the body it was first seen with. */
    public static Species wild(Genome body, String name) {
        return new Species(body.id(), name, Optional.empty(), body, body, 0, Set.of(), dev.primordia.core.stage.Stage.CREATURE);
    }

    /** A player's species, founded with {@code body}. */
    public static Species founded(UUID player, Genome body, String name, String stage) {
        return new Species(body.id(), name, Optional.of(player), body, body, 0, Set.of(player), stage);
    }

    /** The same species with a new body; the revision only moves if the body really changed. */
    public Species withBody(Genome newBody) {
        if (newBody.equals(body)) return this;
        return new Species(id, name, founder, founderBody, newBody, revision + 1, owners, stage);
    }

    public Species withName(String newName) {
        return new Species(id, newName, founder, founderBody, body, revision, owners, stage);
    }

    /**
     * The species' origin replaced: used once, when a Spawnling crawls onto land, because the swimmer was a larva and
     * its first land body is what later stages (tribe members, the species card) should start from.
     */
    public Species withFounderBody(Genome newFounder) {
        return new Species(id, name, founder, newFounder, body, revision, owners, stage);
    }

    public Species withStage(String newStage) {
        return new Species(id, name, founder, founderBody, body, revision, owners, newStage);
    }

    public Species withOwner(UUID player) {
        Set<UUID> o = new HashSet<>(owners);
        o.add(player);
        return new Species(id, name, founder, founderBody, body, revision, o, stage);
    }

    public Species withoutOwner(UUID player) {
        Set<UUID> o = new HashSet<>(owners);
        o.remove(player);
        return new Species(id, name, founder, founderBody, body, revision, o, stage);
    }
}

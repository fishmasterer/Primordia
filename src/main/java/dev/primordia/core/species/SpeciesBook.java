package dev.primordia.core.species;

import dev.primordia.core.genome.Genome;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * All species in a world, by id. The rules for adding and changing them; the mod's {@code SpeciesRegistry} saves
 * it. Each change method returns whether anything changed, so the caller knows when to mark the save dirty.
 */
public final class SpeciesBook {
    private final Map<UUID, Species> species = new LinkedHashMap<>();

    public Optional<Species> find(UUID id) {
        return Optional.ofNullable(species.get(id));
    }

    public Collection<Species> all() {
        return Collections.unmodifiableCollection(species.values());
    }

    public int size() {
        return species.size();
    }

    /** Puts a loaded species back. */
    public void restore(Species s) {
        species.put(s.id(), s);
    }

    /** Records a wild species the first time it's seen. Later sightings change nothing. */
    public boolean ensureWild(Genome body, String name) {
        if (species.containsKey(body.id())) return false;
        species.put(body.id(), Species.wild(body, name));
        return true;
    }

    /**
     * Records a player's species: founds it the first time, otherwise updates its body (and the founder becomes
     * an owner again if they'd left it). {@code speciesId} is the player's species; their body's own id may differ.
     */
    public boolean player(UUID player, UUID speciesId, Genome founderBody, Genome body, String name, String stage) {
        Species before = species.get(speciesId);
        Species after;
        if (before == null) {
            Species founded = Species.founded(player, founderBody, name, stage);
            after = new Species(speciesId, name, founded.founder(), founderBody, founderBody, 0, founded.owners(), stage).withBody(body);
        } else if (dev.primordia.core.stage.Stage.order(stage) < dev.primordia.core.stage.Stage.order(before.stage())) {
            // A late joiner in an earlier stage (a Spawnling in a tribe's species) neither drags the species back
            // nor replaces its body with their larva; they only join it as an owner.
            after = before.withOwner(player);
        } else {
            after = before.withBody(body).withStage(dev.primordia.core.stage.StageRules.later(before.stage(), stage)).withOwner(player);
        }
        if (after.equals(before)) return false;
        species.put(speciesId, after);
        return true;
    }

    /**
     * A Spawnling crawled onto land: its land body becomes the species' founder body and current body, and the species
     * moves on to the creature stage (never backwards, if another owner is already further on).
     */
    public boolean crawledOut(UUID speciesId, Genome landBody) {
        return update(speciesId, s -> s.withFounderBody(landBody).withBody(landBody)
                .withStage(dev.primordia.core.stage.StageRules.later(s.stage(), dev.primordia.core.stage.Stage.CREATURE)));
    }

    /** Changes a species; returns false if it doesn't exist or the change does nothing. */
    public boolean update(UUID id, java.util.function.UnaryOperator<Species> change) {
        Species before = species.get(id);
        if (before == null) return false;
        Species after = change.apply(before);
        if (after.equals(before)) return false;
        species.put(id, after);
        return true;
    }

    /** A copy to change apart from this one (species are records, so only the map is copied). */
    public SpeciesBook copy() {
        SpeciesBook out = new SpeciesBook();
        out.species.putAll(species);
        return out;
    }
}

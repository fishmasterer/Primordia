package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.species.Species;
import dev.primordia.core.stage.Stage;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Players' designs living wild, the Spore way: once a player's species reaches land, some natural herds anywhere
 * on the server are its wild cousins, wearing that species' current body.
 *
 * <p>The rules, so every server reads them the same:
 * <ul>
 *   <li>Only species at the creature stage or later. A Tide Pool species is still a swimmer, and an unhatched
 *       player has no design, so neither turns up on land.</li>
 *   <li>Never next to its own players: a herd is never a design owned by a player near where it spawns, so you
 *       meet other players' creatures, not copies of yourself.</li>
 *   <li>Wild cousins carry only parts wild life carries anyway (starter and fossil parts). Loot-only and
 *       command-only parts are left off, because befriending a wild creature teaches every part it has. A design
 *       that can't stand without them doesn't spawn.</li>
 *   <li>A wild cousin is its own wild species, with an id made from the player species' id. Killing or befriending
 *       one changes your standing with the wild line, never with the player or their species.</li>
 * </ul>
 */
public final class PlayerDesigns {
    private PlayerDesigns() {}

    /** Default share of natural herds that are players' designs, when any are eligible. */
    public static final double DEFAULT_CHANCE = 0.25;

    /** The wild line's species id for a player species: stable, so reputation with it survives the player's edits. */
    public static UUID wildId(UUID playerSpecies) {
        return UUID.nameUUIDFromBytes(("primordia:wild_cousin:" + playerSpecies).getBytes(StandardCharsets.UTF_8));
    }

    /** True for stages whose designs may live wild: the creature stage and every stage after it. */
    public static boolean stageAllows(String stage) {
        return Stage.order(stage) >= Stage.order(Stage.CREATURE);
    }

    /** True for parts a wild creature may carry: starter parts and fossil parts. */
    public static boolean wildPart(PartDefinition def) {
        UnlockRule.Type t = def.unlock().type();
        return t == UnlockRule.Type.STARTER || t == UnlockRule.Type.FOSSIL;
    }

    /**
     * The body a species' wild cousins wear, or empty if the species can't live wild: a wild species, the wrong
     * stage, or a body that isn't a valid, moving creature once non-wild parts are left off.
     */
    public static Optional<Genome> wildBody(Species s, PartLookup lookup) {
        if (s.wild() || !stageAllows(s.stage())) return Optional.empty();
        Genome body = s.body();
        List<PartPlacement> kept = new ArrayList<>();
        for (PartPlacement p : body.parts()) {
            if (lookup.get(p.partId()).filter(PlayerDesigns::wildPart).isPresent()) kept.add(p);
        }
        if (kept.isEmpty()) return Optional.empty();
        Genome g = new Genome(body.format(), wildId(s.id()), s.name().isBlank() ? body.name() : s.name(),
                s.founder().orElse(WildDesigns.WILD), body.segments(), body.spineLength(), kept, body.paint(),
                body.generation(), 0);
        return WildDesigns.valid(g, lookup) ? Optional.of(g) : Optional.empty();
    }

    /**
     * Whether a herd is a player's design, and whose. Same herd seed, same answer, so every member of a herd
     * agrees.
     *
     * @param herdSeed     the spawn group's seed
     * @param chance       share of herds that are players' designs (0 turns this off)
     * @param all          every species in the world
     * @param playersNear  players near the spawn; their own species are skipped
     */
    public static Optional<Genome> pick(long herdSeed, double chance, Collection<Species> all, Set<UUID> playersNear,
                                        PartLookup lookup) {
        if (chance <= 0) return Optional.empty();
        Random rng = new Random(herdSeed ^ 0x5DEECE66DL * 0x9E3779B97F4A7C15L);
        if (rng.nextDouble() >= chance) return Optional.empty();
        List<Genome> candidates = new ArrayList<>();
        all.stream().sorted(Comparator.comparing(Species::id)).forEach(s -> {
            if (s.owners().stream().anyMatch(playersNear::contains)) return;
            if (s.founder().filter(playersNear::contains).isPresent()) return;
            wildBody(s, lookup).ifPresent(candidates::add);
        });
        if (candidates.isEmpty()) return Optional.empty();
        return Optional.of(candidates.get(rng.nextInt(candidates.size())));
    }
}

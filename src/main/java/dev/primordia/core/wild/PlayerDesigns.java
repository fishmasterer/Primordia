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
import java.util.UUID;

/**
 * Players' designs living wild: once a player's species reaches land, some natural herds anywhere on the server
 * are its wild cousins, wearing that species' current body. This follows how the original game filled each
 * player's world with player-made creatures, with Primordia's own limits:
 * <ul>
 *   <li>Only species at the creature stage or later. In the original, player-made creations never appear in the
 *       cell stage; here a Tide Pool species is still a swimmer, and an unhatched player has no design.</li>
 *   <li>Never the species of a player close by: meeting copies of your own current body read as a bug in play, so
 *       wild cousins only show you other players' creatures (in single player, none).</li>
 *   <li>The built-in wild species never go away (the original's hand-made creatures can't be turned off either), so
 *       the share of player herds is capped at {@link #MAX_CHANCE}.</li>
 *   <li>Wild cousins carry only parts wild life carries anyway (starter and fossil parts). Loot-only and
 *       command-only parts and those of Minecraft's mobs are left off, because befriending a wild creature teaches every part it has. A design
 *       that can't stand without them doesn't spawn.</li>
 *   <li>A wild cousin is its own wild species, with an id made from the player species' id. Killing or befriending
 *       one changes your standing with the wild line, never with the player or their species.</li>
 * </ul>
 */
public final class PlayerDesigns {
    private PlayerDesigns() {}

    /**
     * Default share of natural herds that are players' designs, when any are eligible: an occasional meeting. At a
     * quarter, two friends on one server each met the other's one species in about every fifth herd, in every biome.
     */
    public static final double DEFAULT_CHANCE = 0.05;
    /** Highest share allowed, so built-in wild species always remain. */
    public static final double MAX_CHANCE = 0.75;

    /** The wild line's species id for a player species: stable, so reputation with it survives the player's edits. */
    public static UUID wildId(UUID playerSpecies) {
        return UUID.nameUUIDFromBytes(("primordia:wild_cousin:" + playerSpecies).getBytes(StandardCharsets.UTF_8));
    }

    /** True for stages whose designs may live wild: the creature stage and every stage after it. */
    public static boolean stageAllows(String stage) {
        return Stage.order(stage) >= Stage.order(Stage.CREATURE);
    }

    /** True for parts a wild creature may carry: starter parts, fossil parts and their tiers, but no Minecraft mob's own ({@link dev.primordia.core.progress.MobParts#isMobs}). */
    public static boolean wildPart(PartDefinition def, PartLookup lookup) {
        if (dev.primordia.core.progress.MobParts.isMobs(def.id(), lookup)) return false;
        UnlockRule.Type t = def.unlock().type();
        return t == UnlockRule.Type.STARTER || t == UnlockRule.Type.FOSSIL
                || t == UnlockRule.Type.REFINE; // a player's cousins keep the better tiers they wear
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
            if (lookup.get(p.partId()).filter(d -> wildPart(d, lookup)).isPresent()) kept.add(p);
        }
        if (kept.isEmpty()) return Optional.empty();
        Genome g = new Genome(body.format(), wildId(s.id()), s.name().isBlank() ? body.name() : s.name(),
                s.founder().orElse(WildDesigns.WILD), body.segments(), body.spineLength(), kept, body.paint(),
                body.generation(), 0, body.build());
        return WildDesigns.valid(g, lookup) ? Optional.of(g) : Optional.empty();
    }

    /**
     * Whether a herd is a player's design, and whose. Same herd seed, same answer, so every member of a herd
     * agrees.
     *
     * @param herdSeed     the spawn group's seed
     * @param chance       share of herds that are players' designs (0 turns this off)
     * @param all          every species in the world
     */
    public static Optional<Genome> pick(long herdSeed, double chance, Collection<Species> all, PartLookup lookup) {
        return pick(herdSeed, chance, all, java.util.Set.of(), lookup);
    }

    /** As above, leaving out species owned by any of {@code nearby} (the players close to the herd). */
    public static Optional<Genome> pick(long herdSeed, double chance, Collection<Species> all, java.util.Set<UUID> nearby, PartLookup lookup) {
        chance = Math.min(chance, MAX_CHANCE);
        if (chance <= 0) return Optional.empty();
        Random rng = new Random(herdSeed ^ 0x5DEECE66DL * 0x9E3779B97F4A7C15L);
        if (rng.nextDouble() >= chance) return Optional.empty();
        List<Genome> candidates = new ArrayList<>();
        all.stream().filter(s -> s.owners().stream().noneMatch(nearby::contains)).sorted(Comparator.comparing(Species::id))
                .forEach(s -> wildBody(s, lookup).ifPresent(candidates::add));
        if (candidates.isEmpty()) return Optional.empty();
        return Optional.of(candidates.get(rng.nextInt(candidates.size())));
    }
}

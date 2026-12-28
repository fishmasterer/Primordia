package dev.primordia.neoforge.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.progress.DnaBalance;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.stage.CreatureProgress;
import dev.primordia.neoforge.stage.StageProgress;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-player progression, stored as a NeoForge data attachment on the player. Immutable: replace to change.
 * Creature-only progress (play-style acts, the stage goal) lives in {@link StageProgress} since 0.12.0;
 * the accessors below read it from there so callers don't need to care where it is kept. Standing with wild
 * species lives in the world's relations ledger ({@code dev.primordia.neoforge.faction.Relations}).
 *
 * @param visitedBiomes biome ids the player has discovered (each pays DNA once)
 * @param lifetimeDna   every DNA ever earned; sets the evolution level and is never lowered by spending
 * @param stages        finished stages and each stage's own progress
 * @param legacyReputation species reputation from a save older than the relations ledger, waiting to be moved
 *                      into it ({@code Relations.adoptLegacy}); empty otherwise
 * @param growth        the Tribe and Civilization wins that grew the body, as {@link dev.primordia.core.progress.BodyGrowth}
 *                      keys (each counts once)
 */
public record EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes, int lifetimeDna, StageProgress stages,
                            Map<String, Integer> legacyReputation, Set<String> growth) {
    private static final Set<String> FALLBACK_STARTER_PARTS =
            Set.of("primordia:leg_stout", "primordia:mouth_basic", "primordia:eyes_basic");
    public static final int STARTER_DNA = 100;

    public static final EvolutionData STARTER = new EvolutionData(STARTER_DNA, FALLBACK_STARTER_PARTS, Set.of());

    private static final Codec<Set<String>> STRING_SET =
            Codec.STRING.listOf().xmap(l -> (Set<String>) Set.copyOf(l), s -> List.copyOf(s));

    /** The fields as saved now (v2). Old saves are upgraded by {@link SaveFormats#EVOLUTION} first. */
    static final Codec<EvolutionData> CURRENT_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("dna", 0).forGetter(EvolutionData::dna),
            STRING_SET.optionalFieldOf("unlocked", Set.of()).forGetter(EvolutionData::unlockedParts),
            STRING_SET.optionalFieldOf("biomes", Set.of()).forGetter(EvolutionData::visitedBiomes),
            Codec.INT.optionalFieldOf("lifetime_dna", 0).forGetter(EvolutionData::lifetimeDna),
            StageProgress.CODEC.optionalFieldOf("stages", StageProgress.NEW).forGetter(EvolutionData::stages),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("legacy_reputation", Map.of()).forGetter(EvolutionData::legacyReputation),
            STRING_SET.optionalFieldOf("growth", Set.of()).forGetter(EvolutionData::growth)
    ).apply(i, EvolutionData::new));

    public static final Codec<EvolutionData> CODEC = Versioned.codec(CURRENT_CODEC, SaveFormats.EVOLUTION);

    public EvolutionData {
        unlockedParts = Set.copyOf(unlockedParts);
        visitedBiomes = Set.copyOf(visitedBiomes);
        legacyReputation = Map.copyOf(legacyReputation);
        growth = growth == null ? Set.of() : Set.copyOf(growth);
    }

    public EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes, int lifetimeDna, StageProgress stages,
                         Map<String, Integer> legacyReputation) {
        this(dna, unlockedParts, visitedBiomes, lifetimeDna, stages, legacyReputation, Set.of());
    }

    public EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes, int lifetimeDna, StageProgress stages) {
        this(dna, unlockedParts, visitedBiomes, lifetimeDna, stages, Map.of());
    }

    public EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes) {
        this(dna, unlockedParts, visitedBiomes, 0, StageProgress.NEW);
    }

    public EvolutionData(int dna, Set<String> unlockedParts) {
        this(dna, unlockedParts, Set.of());
    }

    /** The complexity cap: the Creature stage's levels and growth steps, raised by the Tribe, Civilization and Space wins. */
    public int complexityCap() {
        return dev.primordia.core.progress.CreatureGoals.complexityCapFor(lifetimeDna, growth);
    }

    /** The room a Creature has for parts, from its own DNA alone: nothing from tribes, towns or planets (the arenas count this). */
    public int creatureCap() {
        return dev.primordia.core.progress.CreatureGoals.complexityCapFor(lifetimeDna);
    }

    /** The evolution level to show, 1 to 8. {@link #level} is the Creature stage's own, which the rules go by. */
    public int shownLevel() {
        return dev.primordia.core.progress.BodyGrowth.Ladder.of(growth).level(lifetimeDna);
    }

    /** With one more growth key; the same data if it was already there. */
    public EvolutionData grow(String key) {
        if (growth.contains(key)) return this;
        Set<String> g = new HashSet<>(growth);
        g.add(key);
        return new EvolutionData(dna, unlockedParts, visitedBiomes, lifetimeDna, stages, legacyReputation, g);
    }

    public int level() {
        return dev.primordia.core.progress.DnaRewards.level(lifetimeDna);
    }

    // ---- creature-stage progress (stored in stages.creature) -----------------------------------------------

    public CreatureProgress creature() { return stages.creature(); }

    public int socialActs() { return stages.creature().socialActs(); }

    public int predatorActs() { return stages.creature().predatorActs(); }

    public CreatureProgress.Goals goals() { return stages.creature().goals(); }

    public EvolutionData addActs(int social, int predator) {
        return withStages(stages.updateCreature(c -> c.addActs(social, predator)));
    }

    public EvolutionData withGoals(CreatureProgress.Goals g) {
        return withStages(stages.updateCreature(c -> c.withGoals(g)));
    }

    public EvolutionData withStages(StageProgress s) {
        return new EvolutionData(dna, unlockedParts, visitedBiomes, lifetimeDna, s, legacyReputation, growth);
    }

    public EvolutionData withoutLegacyReputation() {
        return new EvolutionData(dna, unlockedParts, visitedBiomes, lifetimeDna, stages, Map.of(), growth);
    }

    /** A new player's data: starter DNA and every part whose unlock type is "starter". */
    public static EvolutionData forNewPlayer() {
        Set<String> starters = new HashSet<>();
        PartDataLoader.INSTANCE.all().forEach((id, def) -> {
            if (def.unlock().type() == UnlockRule.Type.STARTER) starters.add(id);
        });
        return new EvolutionData(STARTER_DNA, starters.isEmpty() ? FALLBACK_STARTER_PARTS : starters, Set.of());
    }

    public EvolutionData withDna(int newDna) {
        return new EvolutionData(Math.max(0, newDna), unlockedParts, visitedBiomes, lifetimeDna, stages, legacyReputation, growth);
    }

    /** Earning DNA also raises lifetime DNA; spending (a negative amount) doesn't lower it. */
    public EvolutionData addDna(int amount) {
        return new EvolutionData(DnaBalance.add(dna, amount), unlockedParts, visitedBiomes, DnaBalance.lifetimeAfter(lifetimeDna, amount), stages, legacyReputation, growth);
    }

    /**
     * Pays {@code cost} DNA, or returns empty without changing anything if the player can't afford it. Every DNA
     * purchase goes through here so a missed check upstream can't hand out something for free.
     */
    public java.util.Optional<EvolutionData> spend(int cost) {
        var left = DnaBalance.spend(dna, cost);
        return left.isPresent() ? java.util.Optional.of(withDna(left.getAsInt())) : java.util.Optional.empty();
    }

    public EvolutionData unlock(String partId) {
        Set<String> s = new HashSet<>(unlockedParts);
        s.add(partId);
        return new EvolutionData(dna, s, visitedBiomes, lifetimeDna, stages, legacyReputation, growth);
    }

    public EvolutionData visit(String biomeId) {
        Set<String> s = new HashSet<>(visitedBiomes);
        s.add(biomeId);
        return new EvolutionData(dna, unlockedParts, s, lifetimeDna, stages, legacyReputation, growth);
    }
}

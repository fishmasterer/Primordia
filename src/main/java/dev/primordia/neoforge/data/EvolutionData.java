package dev.primordia.neoforge.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.progress.UnlockRule;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-player progression, stored as a NeoForge data attachment on the player. Immutable: replace to change.
 *
 * @param visitedBiomes biome ids the player has discovered (each pays DNA once)
 * @param lifetimeDna   every DNA ever earned; sets the evolution level and is never lowered by spending
 * @param reputation    standing with each wild species (by species id), -100 to +100
 * @param socialActs    befriends, gifts and peaceful wins, for the end-of-stage play style
 * @param predatorActs  wild creatures and alphas defeated, for the end-of-stage play style
 */
public record EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes, int lifetimeDna,
                            Map<String, Integer> reputation, int socialActs, int predatorActs) {
    private static final Set<String> FALLBACK_STARTER_PARTS =
            Set.of("primordia:leg_stout", "primordia:mouth_basic", "primordia:eyes_basic");
    public static final int STARTER_DNA = 100;

    public static final EvolutionData STARTER = new EvolutionData(STARTER_DNA, FALLBACK_STARTER_PARTS, Set.of());

    private static final Codec<Set<String>> STRING_SET =
            Codec.STRING.listOf().xmap(l -> (Set<String>) Set.copyOf(l), s -> List.copyOf(s));

    public static final Codec<EvolutionData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("dna", 0).forGetter(EvolutionData::dna),
            STRING_SET.optionalFieldOf("unlocked", Set.of()).forGetter(EvolutionData::unlockedParts),
            STRING_SET.optionalFieldOf("biomes", Set.of()).forGetter(EvolutionData::visitedBiomes),
            Codec.INT.optionalFieldOf("lifetime_dna", 0).forGetter(EvolutionData::lifetimeDna),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("reputation", Map.of()).forGetter(EvolutionData::reputation),
            Codec.INT.optionalFieldOf("social_acts", 0).forGetter(EvolutionData::socialActs),
            Codec.INT.optionalFieldOf("predator_acts", 0).forGetter(EvolutionData::predatorActs)
    ).apply(i, EvolutionData::new));

    public EvolutionData {
        unlockedParts = Set.copyOf(unlockedParts);
        visitedBiomes = Set.copyOf(visitedBiomes);
        reputation = Map.copyOf(reputation);
    }

    public EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes) {
        this(dna, unlockedParts, visitedBiomes, 0, Map.of(), 0, 0);
    }

    public EvolutionData(int dna, Set<String> unlockedParts) {
        this(dna, unlockedParts, Set.of());
    }

    public int level() {
        return dev.primordia.core.progress.DnaRewards.level(lifetimeDna);
    }

    public int reputationWith(String species) {
        return reputation.getOrDefault(species, 0);
    }

    public boolean hasMet(String species) {
        return reputation.containsKey(species);
    }

    public EvolutionData changeReputation(String species, int delta) {
        Map<String, Integer> m = new java.util.HashMap<>(reputation);
        m.put(species, dev.primordia.core.social.Reputation.clamp(m.getOrDefault(species, 0) + delta));
        return new EvolutionData(dna, unlockedParts, visitedBiomes, lifetimeDna, m, socialActs, predatorActs);
    }

    public EvolutionData addActs(int social, int predator) {
        return new EvolutionData(dna, unlockedParts, visitedBiomes, lifetimeDna, reputation, socialActs + social, predatorActs + predator);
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
        return new EvolutionData(Math.max(0, newDna), unlockedParts, visitedBiomes, lifetimeDna, reputation, socialActs, predatorActs);
    }

    /** Earning DNA also raises lifetime DNA; spending (a negative amount) doesn't lower it. */
    public EvolutionData addDna(int amount) {
        return new EvolutionData(Math.max(0, dna + amount), unlockedParts, visitedBiomes,
                lifetimeDna + Math.max(0, amount), reputation, socialActs, predatorActs);
    }

    public EvolutionData unlock(String partId) {
        Set<String> s = new HashSet<>(unlockedParts);
        s.add(partId);
        return new EvolutionData(dna, s, visitedBiomes, lifetimeDna, reputation, socialActs, predatorActs);
    }

    public EvolutionData visit(String biomeId) {
        Set<String> s = new HashSet<>(visitedBiomes);
        s.add(biomeId);
        return new EvolutionData(dna, unlockedParts, s, lifetimeDna, reputation, socialActs, predatorActs);
    }
}

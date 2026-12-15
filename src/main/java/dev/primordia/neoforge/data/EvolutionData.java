package dev.primordia.neoforge.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.progress.UnlockRule;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Per-player progression, stored as a NeoForge data attachment on the player. Immutable: replace to change.
 *
 * @param visitedBiomes biome ids the player has discovered (each pays DNA once)
 */
public record EvolutionData(int dna, Set<String> unlockedParts, Set<String> visitedBiomes) {
    private static final Set<String> FALLBACK_STARTER_PARTS =
            Set.of("primordia:leg_stout", "primordia:mouth_basic", "primordia:eyes_basic");
    public static final int STARTER_DNA = 100;

    public static final EvolutionData STARTER = new EvolutionData(STARTER_DNA, FALLBACK_STARTER_PARTS, Set.of());

    private static final Codec<Set<String>> STRING_SET =
            Codec.STRING.listOf().xmap(l -> (Set<String>) Set.copyOf(l), s -> List.copyOf(s));

    public static final Codec<EvolutionData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("dna", 0).forGetter(EvolutionData::dna),
            STRING_SET.optionalFieldOf("unlocked", Set.of()).forGetter(EvolutionData::unlockedParts),
            STRING_SET.optionalFieldOf("biomes", Set.of()).forGetter(EvolutionData::visitedBiomes)
    ).apply(i, EvolutionData::new));

    public EvolutionData {
        unlockedParts = Set.copyOf(unlockedParts);
        visitedBiomes = Set.copyOf(visitedBiomes);
    }

    public EvolutionData(int dna, Set<String> unlockedParts) {
        this(dna, unlockedParts, Set.of());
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
        return new EvolutionData(Math.max(0, newDna), unlockedParts, visitedBiomes);
    }

    public EvolutionData addDna(int amount) {
        return withDna(dna + amount);
    }

    public EvolutionData unlock(String partId) {
        Set<String> s = new HashSet<>(unlockedParts);
        s.add(partId);
        return new EvolutionData(dna, s, visitedBiomes);
    }

    public EvolutionData visit(String biomeId) {
        Set<String> s = new HashSet<>(visitedBiomes);
        s.add(biomeId);
        return new EvolutionData(dna, unlockedParts, s);
    }
}

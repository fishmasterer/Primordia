package dev.primordia.neoforge.client;

import dev.primordia.core.part.GenomeValidator;

import java.util.Set;

/** What the client knows about its own player's progression, kept current by SyncEvolutionPayload. */
public final class ClientState {
    private ClientState() {}

    private static volatile int dna;
    private static volatile Set<String> unlocked = Set.of();

    public static void set(int newDna, Set<String> newUnlocked) {
        dna = newDna;
        unlocked = Set.copyOf(newUnlocked);
    }

    public static int dna() { return dna; }

    public static Set<String> unlocked() { return unlocked; }

    public static GenomeValidator.PlayerContext context() {
        return new GenomeValidator.PlayerContext(unlocked, dna);
    }
}

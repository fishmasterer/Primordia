package dev.primordia.neoforge.client;

import dev.primordia.core.contest.Contest;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.network.ContestPayload;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** This player's own championship, as the server last told. */
final class ClientContest {
    private ClientContest() {}

    private static final ContestPayload NONE = new ContestPayload(Optional.empty(), -1, Map.of());
    private static ContestPayload now = NONE;

    static void set(ContestPayload msg) { now = msg; }

    static void clear() { now = NONE; }

    /** The one that is open; null for none. */
    static Contest open() { return now.contest().orElse(null); }

    /** The round they are fighting, or -1. */
    static int round() { return now.round(); }

    static Genome body(UUID species) { return now.bodies().get(species); }
}

package dev.primordia.neoforge.data;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.SyncEvolutionPayload;
import net.minecraft.server.level.ServerPlayer;

/** Read and change a player's DNA and unlocked parts. Every change is sent to that player's client. */
public final class Evolution {
    private Evolution() {}

    public static EvolutionData get(ServerPlayer player) {
        return player.getData(Primordia.EVOLUTION);
    }

    public static void set(ServerPlayer player, EvolutionData data) {
        player.setData(Primordia.EVOLUTION, data);
        sync(player);
    }

    public static void sync(ServerPlayer player) {
        dev.primordia.neoforge.network.Net.send(player, SyncEvolutionPayload.of(get(player)));
    }
}

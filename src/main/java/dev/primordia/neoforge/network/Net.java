package dev.primordia.neoforge.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

/** Sends only to players whose client has the mod's channels (not vanilla clients or test mock players). */
public final class Net {
    private Net() {}

    public static boolean send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection == null || !player.connection.hasChannel(payload)) return false;
        PacketDistributor.sendToPlayer(player, payload);
        return true;
    }

    /** Sends to a player and to everyone who can see them. */
    public static void near(ServerPlayer player, CustomPacketPayload payload) {
        for (ServerPlayer o : player.serverLevel().players()) if (o == player || o.distanceToSqr(player) < SEEN * SEEN) send(o, payload);
    }

    /** Sends to everyone but the entity itself who has the ground it is on in view. NeoForge's own way crashes the server if one of them lacks the channel. */
    public static void watching(Entity entity, CustomPacketPayload payload) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        for (ServerPlayer o : level.getChunkSource().chunkMap.getPlayers(entity.chunkPosition(), false)) if (o != entity) send(o, payload);
    }

    private static final double SEEN = 64;
}

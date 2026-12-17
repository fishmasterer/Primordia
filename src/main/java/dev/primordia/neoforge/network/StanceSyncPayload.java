package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the player's social stance as the server has it. Sent on every change, so a greeting by
 * right-click (which turns stance on) and a refused stance (a Spawnling) both show on the HUD medallion.
 */
public record StanceSyncPayload(boolean on) implements CustomPacketPayload {
    public static final Type<StanceSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "stance_sync"));
    public static final StreamCodec<ByteBuf, StanceSyncPayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(StanceSyncPayload::new, StanceSyncPayload::on);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

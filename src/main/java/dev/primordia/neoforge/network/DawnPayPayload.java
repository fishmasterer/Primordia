package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Server → client: what the town was paid at dawn, to show once over its Hall. */
public record DawnPayPayload(BlockPos hall, int paid) implements CustomPacketPayload {
    public static final Type<DawnPayPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "dawn_pay"));
    public static final StreamCodec<FriendlyByteBuf, DawnPayPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBlockPos(m.hall());
        b.writeVarInt(m.paid());
    }, b -> new DawnPayPayload(b.readBlockPos(), b.readVarInt()));

    public static void send(ServerPlayer p, BlockPos hall, int paid) { Net.send(p, new DawnPayPayload(hall, paid)); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

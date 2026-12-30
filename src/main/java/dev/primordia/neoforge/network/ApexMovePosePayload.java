package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: a player's body makes an apex's own move for so many ticks, or stops with 0. */
public record ApexMovePosePayload(int player, int move, int ticks) implements CustomPacketPayload {
    public static final Type<ApexMovePosePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_move_pose"));
    public static final StreamCodec<ByteBuf, ApexMovePosePayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ApexMovePosePayload::player,
            ByteBufCodecs.VAR_INT, ApexMovePosePayload::move, ByteBufCodecs.VAR_INT, ApexMovePosePayload::ticks, ApexMovePosePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

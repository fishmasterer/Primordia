package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the arena this player is in has been won ({@code VictoryMusic}).
 *
 * @param settles ticks until the apex has fallen or bowed, when its scene begins if there is one
 * @param left    ticks until everyone is taken home
 */
public record ArenaWonPayload(int settles, int left) implements CustomPacketPayload {
    public static final Type<ArenaWonPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "arena_won"));
    public static final StreamCodec<ByteBuf, ArenaWonPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ArenaWonPayload::settles,
            ByteBufCodecs.VAR_INT, ArenaWonPayload::left, ArenaWonPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

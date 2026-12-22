package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player with entity id {@code player} lies curled up for {@code ticks} (0: gets up now). */
public record CurlUpPayload(int player, int ticks) implements CustomPacketPayload {
    public static final Type<CurlUpPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "curl_up"));
    public static final StreamCodec<ByteBuf, CurlUpPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CurlUpPayload::player,
            ByteBufCodecs.VAR_INT, CurlUpPayload::ticks,
            CurlUpPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

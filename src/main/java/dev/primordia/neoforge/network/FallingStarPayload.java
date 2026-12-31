package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: in {@code in} ticks a town's star comes over the sky ({@link dev.primordia.neoforge.civ.Skyfall}), from behind its Spire or Hall down to where it will land. */
public record FallingStarPayload(BlockPos over, BlockPos lands, int in) implements CustomPacketPayload {
    public static final Type<FallingStarPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "falling_star"));
    public static final StreamCodec<io.netty.buffer.ByteBuf, FallingStarPayload> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, FallingStarPayload::over, BlockPos.STREAM_CODEC, FallingStarPayload::lands, net.minecraft.network.codec.ByteBufCodecs.VAR_INT, FallingStarPayload::in, FallingStarPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

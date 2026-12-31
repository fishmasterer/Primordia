package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the Spire on this stone belongs to a town whose Civilization stage is over, and keeps a light in the colour of how it ended. Told again and again while a player is near. */
public record SpireLightPayload(BlockPos stone, int rgb) implements CustomPacketPayload {
    public static final Type<SpireLightPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "spire_light"));
    public static final StreamCodec<io.netty.buffer.ByteBuf, SpireLightPayload> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, SpireLightPayload::stone, ByteBufCodecs.INT, SpireLightPayload::rgb, SpireLightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

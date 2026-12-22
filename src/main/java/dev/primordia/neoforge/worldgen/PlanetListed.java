package dev.primordia.neoforge.worldgen;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: a planet's dimension opened ({@code there}) or closed, for the client's list of dimensions. */
public record PlanetListed(ResourceLocation dimension, boolean there) implements CustomPacketPayload {
    public static final Type<PlanetListed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_listed"));
    public static final StreamCodec<ByteBuf, PlanetListed> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, PlanetListed::dimension, ByteBufCodecs.BOOL, PlanetListed::there, PlanetListed::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

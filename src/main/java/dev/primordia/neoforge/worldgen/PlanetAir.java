package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: you are on a generated planet, and these are the colours of its air and water. */
public record PlanetAir(ResourceLocation dimension, ResourceLocation biome, PlanetSky sky) implements CustomPacketPayload {
    public static final Type<PlanetAir> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_air"));
    private static final StreamCodec<ByteBuf, PlanetSky> SKY = StreamCodec.composite(ByteBufCodecs.INT, PlanetSky::sky, ByteBufCodecs.INT, PlanetSky::fog,
            ByteBufCodecs.INT, PlanetSky::water, ByteBufCodecs.INT, PlanetSky::waterFog, PlanetSky::new);
    public static final StreamCodec<ByteBuf, PlanetAir> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, PlanetAir::dimension,
            ResourceLocation.STREAM_CODEC, PlanetAir::biome, SKY, PlanetAir::sky, PlanetAir::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

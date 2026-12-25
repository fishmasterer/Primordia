package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetPlants;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Server → client: you are on a generated planet, and these are the colours of its air, water and plants, biome by biome. */
public record PlanetAir(ResourceLocation dimension, List<Region> regions) implements CustomPacketPayload {
    /** The colours of one of the planet's biomes. No plants: they are as green as home's. */
    public record Region(ResourceLocation biome, PlanetSky sky, Optional<PlanetPlants> plants) {}

    public static final Type<PlanetAir> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_air"));
    private static final StreamCodec<ByteBuf, PlanetSky> SKY = StreamCodec.composite(ByteBufCodecs.INT, PlanetSky::sky, ByteBufCodecs.INT, PlanetSky::fog,
            ByteBufCodecs.INT, PlanetSky::water, ByteBufCodecs.INT, PlanetSky::waterFog, PlanetSky::new);
    private static final StreamCodec<ByteBuf, PlanetPlants> PLANTS = StreamCodec.composite(ByteBufCodecs.INT, PlanetPlants::grass, ByteBufCodecs.INT, PlanetPlants::leaves, PlanetPlants::new);
    private static final StreamCodec<ByteBuf, Region> REGION = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Region::biome, SKY, Region::sky,
            ByteBufCodecs.optional(PLANTS), Region::plants, Region::new);
    public static final StreamCodec<ByteBuf, PlanetAir> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, PlanetAir::dimension,
            REGION.apply(ByteBufCodecs.list(16)), PlanetAir::regions, PlanetAir::new);

    /** What a client on this planet is told. */
    public static PlanetAir of(RegistryAccess access, PlanetRecipe r) {
        List<ResourceLocation> biomes = PlanetGround.biomeIds(access, r);
        List<PlanetSky> skies = PlanetSky.all(r);
        Optional<List<PlanetPlants>> plants = PlanetPlants.all(r);
        List<Region> out = new ArrayList<>();
        for (int i = 0; i < biomes.size(); i++) {
            int region = i;
            out.add(new Region(biomes.get(i), skies.get(i), plants.map(all -> all.get(region))));
        }
        return new PlanetAir(ResourceLocation.parse(r.id().dimension()), out);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

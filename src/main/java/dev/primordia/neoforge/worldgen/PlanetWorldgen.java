package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.MapCodec;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The world generation pieces the planets' data files name (docs/planet-terrain-plan.md). */
public final class PlanetWorldgen {
    private PlanetWorldgen() {}

    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Primordia.MODID);

    private static final DeferredRegister<net.minecraft.world.level.levelgen.feature.Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, Primordia.MODID);

    private static final DeferredRegister<MapCodec<? extends net.minecraft.world.level.biome.BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, Primordia.MODID);

    static {
        BIOME_SOURCES.register("regions", () -> RegionBiomes.CODEC);
        FEATURES.register("stamp_paint", () -> new StampPaintFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("small_finds", () -> new SmallFindsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("planet_ores", () -> new PlanetOresFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("mineral_seams", () -> new MineralSeamsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("cave_life", () -> new CaveLifeFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("cave_gardens", () -> new CaveGardensFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        FEATURES.register("reefs", () -> new ReefsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        DENSITY_FUNCTIONS.register("terrain_script", TerrainScriptFunction.CODEC::codec);
        DENSITY_FUNCTIONS.register("open_ground", OpenGroundFunction.CODEC::codec);
        DENSITY_FUNCTIONS.register("rises", RiseFunction.CODEC::codec);
        DENSITY_FUNCTIONS.register("stamp_region", StampRegionFunction.CODEC::codec);
    }

    public static void register(IEventBus modBus) {
        DENSITY_FUNCTIONS.register(modBus);
        FEATURES.register(modBus);
        BIOME_SOURCES.register(modBus);
        RuntimePlanets.register();
    }
}

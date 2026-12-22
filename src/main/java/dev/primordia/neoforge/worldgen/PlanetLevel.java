package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.Planet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;

import javax.annotation.Nullable;
import java.util.List;

/** The level of a planet made while the game runs ({@link RuntimePlanets}). It differs from any other in its seed: the recipe's, not the world's. */
public final class PlanetLevel extends ServerLevel {
    /** Nobody watches a planet load. */
    private static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos pos) {}

        @Override
        public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    };

    // Not final and given no value here on purpose: ServerLevel's constructor asks for the seed before this class's
    // fields are set, so the first ask looks the recipe up and keeps it.
    private PlanetRecipe recipe;
    private Planet planet;

    PlanetLevel(MinecraftServer server, ResourceKey<Level> key, LevelStem stem, PlanetRecipe recipe) {
        super(server, server.executor, server.storageSource, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), key, stem,
                QUIET, false, BiomeManager.obfuscateSeed(recipe.seed()), List.of(), false, server.overworld().getRandomSequences());
    }

    public PlanetRecipe recipe() {
        if (recipe == null) recipe = RuntimePlanets.recipe(getServer(), dimension().location().toString()).orElseThrow();
        return recipe;
    }

    /** This world as the Space stage's rules see it. */
    public Planet planet() {
        if (planet == null) planet = recipe().planet();
        return planet;
    }

    @Override
    public long getSeed() {
        return recipe().seed();
    }

    /** Whether chunks are still loading, saving or held here. */
    boolean busy() {
        ChunkMap chunks = getChunkSource().chunkMap;
        return chunks.hasWork();
    }
}

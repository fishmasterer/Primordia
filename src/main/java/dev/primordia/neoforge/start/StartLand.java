package dev.primordia.neoforge.start;

import dev.primordia.core.start.StartValley;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/** The land {@link StartValley} searches, as a world's noise makes it: no chunk is loaded, and several threads may ask at once. */
public record StartLand(ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, Taken taken) implements StartValley.Land {
    /** Whether something else is due to stand near a place. */
    public interface Taken {
        boolean at(int x, int z);
    }

    /** Blocks the ground falls or rises for each whole step of the world's depth function: its slope runs 1.5 to -1.5 over 384. */
    private static final int PER_DEPTH = 128;

    /** Biomes a new world likes to begin in. */
    public static final TagKey<Biome> START_BIOMES = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "start_valley"));

    /** The bare lie of the land, without the noise laid over it: one reading a column. */
    @Override
    public int rough(int x, int z) {
        int sea = seaLevel();
        return sea + (int) Math.round(random.router().depth().compute(new SinglePointContext(x, sea, z)) * PER_DEPTH);
    }

    /** Down from well above the bare lie of the land to the first solid block. A whole column by {@link #exact} takes 20 times as long. */
    @Override
    public int ground(int x, int z) {
        int y = Math.min(rough(x, z) + 32, heights.getMaxBuildHeight() - 1), low = heights.getMinBuildHeight();
        while (solid(x, y, z)) y += 8; // a peak higher than it should be
        while (y > low && !solid(x, y, z)) y -= 4;
        for (int k = 0; k < 3 && solid(x, y + 1, z); k++) y++;
        return y + 1;
    }

    private boolean solid(int x, int y, int z) {
        return y < heights.getMaxBuildHeight() && random.router().finalDensity().compute(new SinglePointContext(x, y, z)) > 0;
    }

    @Override
    public int exact(int x, int z) {
        return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
    }

    @Override
    public boolean wet(int x, int z, int deep) {
        return exact(x, z) <= seaLevel() - deep && gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random) == seaLevel();
    }

    @Override
    public int seaLevel() {
        return gen.getSeaLevel();
    }

    @Override
    public boolean land(int x, int z) {
        Holder<Biome> b = biome(x, ground(x, z), z);
        return b.is(BiomeTags.IS_OVERWORLD) && !b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_DEEP_OCEAN) && !b.is(BiomeTags.IS_RIVER) && !b.is(BiomeTags.IS_BEACH);
    }

    /** Grass underfoot and room between the trees: no snow, sand or bare rock, and no jungle, swamp or dark forest. */
    @Override
    public boolean green(int x, int z) {
        int y = ground(x, z);
        Holder<Biome> b = biome(x, y, z);
        return b.is(START_BIOMES) && b.value().warmEnoughToRain(new BlockPos(x, y, z));
    }

    @Override
    public boolean free(int x, int z) {
        return !taken.at(x, z);
    }

    @Override
    public boolean thawed(int x, int z) {
        BlockPos top = new BlockPos(x, seaLevel() - 1, z);
        return biome(x, top.getY(), z).value().warmEnoughToRain(top);
    }

    Holder<Biome> biome(int x, int y, int z) {
        return gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
    }
}

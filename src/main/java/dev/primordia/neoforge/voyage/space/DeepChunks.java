package dev.primordia.neoforge.voyage.space;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.galaxy.Asteroids;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.SystemLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes the Deep's chunks: empty, but for the asteroids of a star's belt ({@link Asteroids}). Each lump is whole within
 * its chunk and comes from the galaxy alone, so a chunk always comes out the same. Chunks are made off the server
 * thread, so this holds its own galaxy, which never changes.
 */
public final class DeepChunks extends ChunkGenerator {
    static final MapCodec<DeepChunks> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource)).apply(i, b -> new DeepChunks(b, null)));
    static final int MIN_Y = -384, HEIGHT = 768;

    @Nullable private final Galaxy galaxy;
    private final Map<Integer, SystemLayout> layouts = new ConcurrentHashMap<>();

    /** Which planets of a star are broken, by its address: their rubble is a belt. */
    private final Map<Integer, Set<Integer>> gone = new ConcurrentHashMap<>();

    /** Said on the server thread when a planet is broken, and as the server starts. Chunks made from now on know. */
    void gone(int star, Set<Integer> planets) {
        gone.put(star, Set.copyOf(planets));
        layouts.remove(star);
    }

    DeepChunks(BiomeSource biomes, @Nullable Galaxy galaxy) {
        super(biomes);
        this.galaxy = galaxy;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** The lump of rock in a chunk, if there is one. */
    Optional<Asteroids.Lump> lump(int chunkX, int chunkZ) {
        int star = SystemLayout.starAt(chunkX * 16 + 8, chunkZ * 16 + 8);
        if (galaxy == null || star < 0 || galaxy.star(star).isEmpty()) return Optional.empty();
        // Belts don't depend on the planets with a file, which can change on a reload.
        return Asteroids.in(layouts.computeIfAbsent(star, s -> SystemLayout.of(galaxy.star(s).orElseThrow(), List.of(), gone.getOrDefault(s, Set.of()))), chunkX, chunkZ);
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        lump(chunk.getPos().x, chunk.getPos().z).ifPresent(l -> {
            int r = (int) Math.ceil(l.radius());
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int x = l.x() - r; x <= l.x() + r; x++)
                for (int y = l.y() - r; y <= l.y() + r; y++)
                    for (int z = l.z() - r; z <= l.z() + r; z++)
                        if (l.fills(x, y, z)) chunk.setBlockState(at.set(x, y, z), block(l, x, y, z), false);
        });
        return CompletableFuture.completedFuture(chunk);
    }

    private static BlockState block(Asteroids.Lump l, int x, int y, int z) {
        int roll = (int) Math.floorMod(l.at(x, y, z), 100L), vein = (int) Math.floorMod(l.seed() >>> 9, 100L);
        return switch (l.kind()) {
            case ICE -> (roll < 70 ? Blocks.PACKED_ICE : roll < 90 ? Blocks.BLUE_ICE : Blocks.SNOW_BLOCK).defaultBlockState();
            case STONE -> (roll < 55 ? Blocks.STONE : roll < 80 ? Blocks.ANDESITE : Blocks.TUFF).defaultBlockState();
            case ORE -> (roll >= 30 ? roll < 75 ? Blocks.STONE : Blocks.TUFF // one ore a lump, a rare one in a few
                    : vein < 38 ? Blocks.IRON_ORE : vein < 66 ? Blocks.COPPER_ORE : vein < 80 ? Blocks.REDSTONE_ORE
                    : vein < 92 ? Blocks.GOLD_ORE : Blocks.DIAMOND_ORE).defaultBlockState();
        };
    }

    // ---- the rest is nothing ----------------------------------------------------------------------------------

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {}

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {}

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    @Override
    public int getMinY() { return MIN_Y; }

    @Override
    public int getGenDepth() { return HEIGHT; }

    @Override
    public int getSeaLevel() { return MIN_Y; }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) { return level.getMinBuildHeight(); }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(level.getMinBuildHeight(), new BlockState[0]);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {}
}

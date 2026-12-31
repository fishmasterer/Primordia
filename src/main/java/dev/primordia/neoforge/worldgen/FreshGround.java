package dev.primordia.neoforge.worldgen;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A chunk of a planet as its generator makes it, made again on the side: nothing of the world is touched. Held against
 * the chunk that stands, it tells what somebody has built or dug there, even out of the planet's own dirt and stone,
 * where the chunk's mark ({@link PlanetChanges}) can't say whose doing a change was.
 *
 * <p>It relies on what prune does: a planet's features stay inside their own chunk, and come out the same each time.
 */
public final class FreshGround {
    private FreshGround() {}

    /** Off the server's thread; a few hundredths of a second for each chunk. */
    public static CompletableFuture<ChunkAccess> make(PlanetLevel level, ChunkPos at) {
        return CompletableFuture.supplyAsync(() -> new Region(level, at).made(), Util.backgroundExecutor());
    }

    /**
     * Whether a block is somebody's doing, by what the planet put there. Plants that come and go, snow, flowing water,
     * grass that spreads, sand that fell away and a tree a city felled are not. In doubt, it is.
     */
    public static boolean somebodys(BlockState now, BlockState fresh) {
        if (now.is(fresh.getBlock())) return false;
        if (now.canBeReplaced()) {
            if (now.getFluidState().isSource() && fresh.getFluidState().isEmpty()) return true; // poured
            return !(fresh.canBeReplaced() || fresh.is(BlockTags.LOGS) || fresh.is(BlockTags.LEAVES) || fresh.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()
                    || fresh.getBlock() instanceof FallingBlock);
        }
        return !(now.is(BlockTags.DIRT) && fresh.is(BlockTags.DIRT));
    }

    /** What the generator writes to while it makes one chunk: that chunk, and bare ones round it that only know their biomes. */
    private static final class Region extends net.minecraft.server.level.WorldGenRegion {
        private final PlanetLevel level;
        private final ProtoChunk middle;
        private final Map<Long, ProtoChunk> round = new HashMap<>();

        Region(PlanetLevel level, ChunkPos at) {
            this(level, bare(level, at));
        }

        private Region(PlanetLevel level, ProtoChunk middle) {
            super(level, StaticCache2D.create(middle.getPos().x, middle.getPos().z, 0, (x, z) -> null), ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), middle);
            this.level = level;
            this.middle = middle;
            round.put(middle.getPos().toLong(), middle);
        }

        private static ProtoChunk bare(PlanetLevel level, ChunkPos at) {
            return new ProtoChunk(at, UpgradeData.EMPTY, level, level.registryAccess().registryOrThrow(Registries.BIOME), null);
        }

        ChunkAccess made() {
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            RandomState random = level.getChunkSource().randomState();
            var structures = level.structureManager().forWorldGenRegion(this);
            ChunkPos at = middle.getPos();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                ProtoChunk c = (ProtoChunk) getChunk(at.x + x, at.z + z);
                generator.createBiomes(random, Blender.empty(), structures, c).join();
                c.setPersistedStatus(ChunkStatus.BIOMES);
            }
            generator.fillFromNoise(Blender.empty(), random, structures, middle).join();
            middle.setPersistedStatus(ChunkStatus.NOISE);
            generator.buildSurface(this, structures, random, middle);
            middle.setPersistedStatus(ChunkStatus.SURFACE);
            generator.applyCarvers(this, level.getSeed(), random, level.getBiomeManager(), structures, middle, GenerationStep.Carving.AIR);
            middle.setPersistedStatus(ChunkStatus.CARVERS);
            Heightmap.primeHeightmaps(middle, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE));
            generator.applyBiomeDecoration(this, middle, structures);
            return middle;
        }

        @Override
        public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean must) {
            return round.computeIfAbsent(ChunkPos.asLong(x, z), k -> bare(level, new ChunkPos(x, z)));
        }

        @Override
        public boolean hasChunk(int x, int z) {
            return middle.getPos().getChessboardDistance(x, z) <= 1;
        }

        /** Never told to the world, which would take it for a change of its own. */
        @Override
        public boolean setBlock(BlockPos pos, BlockState state, int flags, int depth) {
            if (!middle.getPos().equals(new ChunkPos(pos))) return false;
            middle.setBlockState(pos, state, false);
            return true;
        }

        @Nullable
        @Override
        public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public boolean addFreshEntity(Entity e) {
            return false;
        }
    }
}

package dev.primordia.neoforge.arena;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.MapCodec;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;
import java.util.stream.Stream;

/**
 * Makes the ground of the arena world from {@link ArenaPlan}s or {@link ColosseumPlan}s: a row of them, {@link ArenaRules#APART} blocks apart, with
 * nothing between them. Chunks are made off the server thread, so the ground it is given must be safe to ask for from any.
 */
final class ArenaChunks extends ChunkGenerator {
    static final int HEIGHT = 192;

    /** An arena's plan with the game's own blocks and its biome. It never changes once made. */
    static final class Ground {
        /** Null for a colosseum's. */
        @Nullable final ArenaPlan plan;
        /** Null for an arena's. */
        @Nullable final ColosseumPlan colosseum;
        private final BlockState[] states;
        private final Holder<Biome> biome;

        /** @throws IllegalArgumentException if the plan names a block or biome the game doesn't have */
        Ground(ArenaPlan plan, RegistryAccess access) {
            this(plan, null, plan.palette(), ResourceLocation.fromNamespaceAndPath(Primordia.MODID, plan.land().biome()), access);
        }

        /** @throws IllegalArgumentException if the plan names a block or biome the game doesn't have */
        Ground(ColosseumPlan plan, ResourceLocation biome, RegistryAccess access) {
            this(null, plan, plan.palette(), biome, access);
        }

        private Ground(@Nullable ArenaPlan plan, @Nullable ColosseumPlan colosseum, List<String> names, ResourceLocation biome, RegistryAccess access) {
            this.plan = plan;
            this.colosseum = colosseum;
            states = new BlockState[names.size()];
            for (int i = 0; i < states.length; i++) states[i] = state(names.get(i));
            this.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, biome));
        }

        int half() { return plan != null ? ArenaPlan.HALF : ColosseumPlan.HALF; }

        BlockState at(int x, int y, int z) { return states[plan != null ? plan.number(x, y, z) : colosseum.number(x, y, z)]; }
    }

    /** A block as a command writes it. */
    static BlockState state(String name) {
        HolderLookup<net.minecraft.world.level.block.Block> blocks = BuiltInRegistries.BLOCK.asLookup();
        try {
            return BlockStateParser.parseForBlock(blocks, name, false).blockState();
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("No block " + name, e);
        }
    }

    /** Every arena has a biome of its own, for its sky and the colour of its leaves. */
    private static final class Biomed extends BiomeSource {
        private final MapCodec<Biomed> codec = MapCodec.unit(this);
        private final IntFunction<Ground> grounds;
        private final Holder<Biome> nothing;

        Biomed(IntFunction<Ground> grounds, Holder<Biome> nothing) {
            this.grounds = grounds;
            this.nothing = nothing;
        }

        @Override
        protected MapCodec<? extends BiomeSource> codec() {
            return codec;
        }

        @Override
        protected Stream<Holder<Biome>> collectPossibleBiomes() {
            return Stream.of(nothing);
        }

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
            Ground g = grounds.apply(ArenaRules.slot(QuartPos.toBlock(x), QuartPos.toBlock(z)));
            return g == null ? nothing : g.biome;
        }
    }

    private final MapCodec<ArenaChunks> codec = MapCodec.unit(this); // never saved: the world is made anew each time
    private final IntFunction<Ground> grounds;

    /** @param grounds the arena in each place of the row; null where there is none, and nothing is made */
    ArenaChunks(IntFunction<Ground> grounds, RegistryAccess access) {
        super(new Biomed(grounds, access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_VOID)));
        this.grounds = grounds;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return codec;
    }

    @Nullable
    private Ground ground(int x, int z) {
        return grounds.apply(ArenaRules.slot(x, z));
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        Ground g = ground(chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ());
        if (g == null) return CompletableFuture.completedFuture(chunk);
        return CompletableFuture.supplyAsync(() -> {
            fill(g, chunk);
            return chunk;
        }, net.minecraft.Util.backgroundExecutor());
    }

    private void fill(Ground g, ChunkAccess chunk) {
        int fromX = chunk.getPos().getMinBlockX(), fromZ = chunk.getPos().getMinBlockZ(), middle = ArenaRules.middle(ArenaRules.slot(fromX, fromZ)), half = g.half();
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG), surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int px = fromX + x - middle, pz = fromZ + z;
            if (px < -half || px >= half || pz < -half || pz >= half) continue;
            for (int y = ArenaPlan.LOW; y <= ArenaPlan.HIGH; y++) {
                BlockState b = g.at(px, y, pz);
                if (b.isAir()) continue;
                int h = y + ArenaRules.FLOOR;
                chunk.setBlockState(at.set(fromX + x, h, fromZ + z), b, false);
                floor.update(x, h, z, b);
                surface.update(x, h, z, b);
            }
        }
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return ArenaRules.FLOOR;
    }

    // ---- the rest is nothing: no caves, no plants but the plan's, no wildlife, no structures ----------------------

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}

    @Override
    public void createStructures(RegistryAccess access, net.minecraft.world.level.chunk.ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk,
                                 net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {}

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {}

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {}

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    @Override
    public int getMinY() { return 0; }

    @Override
    public int getGenDepth() { return HEIGHT; }

    @Override
    public int getSeaLevel() { return 0; }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(level.getMinBuildHeight(), new BlockState[0]);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {}
}

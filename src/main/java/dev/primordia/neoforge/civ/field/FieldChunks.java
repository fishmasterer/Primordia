package dev.primordia.neoforge.civ.field;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.ThingShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Makes the ground of the battle worlds from {@link FieldPlan}s (docs/battlefields.md). A battle world is one kind of
 * land cut into squares {@link #APART} blocks wide, a battlefield in the middle of each. Chunks are made off the server
 * thread, so the plans it is given must be safe to ask for from any.
 */
public final class FieldChunks extends ChunkGenerator {
    public static final MapCodec<FieldChunks> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource)).apply(i, b -> new FieldChunks(b, null)));
    /** How far apart battlefields are, middle to middle. */
    public static final int APART = 1024;
    static final int MIN_Y = 0, HEIGHT = 192;

    @Nullable private final BiFunction<Integer, Integer, FieldPlan> plans;
    private static final Map<String, BlockState> blocks = new ConcurrentHashMap<>(); // the game's own blocks, by name

    /** @param plans the battlefield of a square, by its place in squares from the middle; null leaves the square empty */
    public FieldChunks(BiomeSource biomes, @Nullable BiFunction<Integer, Integer, FieldPlan> plans) {
        super(biomes);
        this.plans = plans;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** Which square a block is in, along either way. */
    public static int square(int block) {
        return Math.floorDiv(block + APART / 2, APART);
    }

    private static BlockState block(String name) {
        return blocks.computeIfAbsent(name, n -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace(n)).orElseThrow(() -> new IllegalArgumentException("No block " + n)).defaultBlockState());
    }

    @Nullable
    private FieldPlan plan(ChunkAccess chunk) {
        return plans == null ? null : plans.apply(square(chunk.getPos().getMinBlockX()), square(chunk.getPos().getMinBlockZ()));
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        FieldPlan plan = plan(chunk);
        if (plan == null) return CompletableFuture.completedFuture(chunk);
        return CompletableFuture.supplyAsync(() -> {
            fill(plan, chunk);
            return chunk;
        }, net.minecraft.Util.backgroundExecutor());
    }

    private static void fill(FieldPlan plan, ChunkAccess chunk) {
        int fromX = chunk.getPos().getMinBlockX(), fromZ = chunk.getPos().getMinBlockZ();
        int left = fromX - square(fromX) * APART, back = fromZ - square(fromZ) * APART;
        int[][] ground = new int[18][18];
        for (int x = 0; x < 18; x++) for (int z = 0; z < 18; z++) ground[x][z] = plan.ground(left + x - 1, back + z - 1);
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG), surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockState stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int y = ground[x + 1][z + 1], slope = y - Math.min(Math.min(ground[x][z + 1], ground[x + 2][z + 1]), Math.min(ground[x + 1][z], ground[x + 1][z + 2]));
            int skin = Math.max(5, slope + 2);
            if (plan.place().land() == FieldLand.BADLANDS) skin = Math.max(skin, 16);
            for (int h = MIN_Y; h <= Math.max(y, FieldPlan.WATER); h++) {
                BlockState b = h > y ? h == FieldPlan.WATER && plan.frozen(left + x, back + z) ? Blocks.ICE.defaultBlockState() : water : h == MIN_Y ? Blocks.BEDROCK.defaultBlockState() : y - h >= skin ? stone : block(plan.block(left + x, back + z, y, slope, y - h));
                chunk.setBlockState(at.set(fromX + x, h, fromZ + z), b, false);
                floor.update(x, h, z, b);
                surface.update(x, h, z, b);
            }
            for (FieldPlan.Piece p : plan.pieces(left + x, back + z)) {
                if (p.block().contains("_grass") || !block(p.block()).canOcclude()) continue; // plants wait for the trees
                BlockState b = block(p.block());
                chunk.setBlockState(at.set(fromX + x, y + p.up(), fromZ + z), b, false);
                floor.update(x, y + p.up(), z, b);
                surface.update(x, y + p.up(), z, b);
            }
        }
    }

    /** The trees, then the small plants on ground that is still open, and snow over all of it where it lies. */
    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        FieldPlan plan = plan(chunk);
        if (plan == null) return;
        int fromX = chunk.getPos().getMinBlockX(), fromZ = chunk.getPos().getMinBlockZ();
        int left = fromX - square(fromX) * APART, back = fromZ - square(fromZ) * APART;
        var features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        for (FieldPlan.Tree t : plan.trees(left, back)) {
            BlockPos foot = new BlockPos(t.x() - left + fromX, plan.ground(t.x(), t.z()) + 1, t.z() - back + fromZ);
            long seed = StampField.mix(plan.place().seed() ^ t.x() * 341873128712L + t.z() * 132897987541L);
            if (t.kind().equals(FieldPlan.DEAD)) {
                ThingShapes.build(Dressing.Shape.BRANCHES, 6 + (int) Math.floorMod(seed, 5L), seed, (x, y, z, accent) -> {
                    BlockPos p = foot.offset(x, y, z);
                    if (y >= -1 && level.getBlockState(p).canBeReplaced()) level.setBlock(p, Blocks.OAK_WOOD.defaultBlockState(), Block.UPDATE_CLIENTS);
                });
                continue;
            }
            var tree = features.get(ResourceKey.create(Registries.CONFIGURED_FEATURE, ResourceLocation.withDefaultNamespace(t.kind())));
            if (tree == null) continue; // a data pack took it out
            // Its own dice, so the same ground grows the same tree whatever else was made before it.
            RandomSource dice = RandomSource.create(seed);
            tree.place(level, this, dice, foot);
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean snow = plan.place().land() == FieldLand.SNOW;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            for (FieldPlan.Piece p : plan.pieces(left + x, back + z)) {
                BlockState b = block(p.block());
                if (b.canOcclude()) continue;
                at.set(fromX + x, plan.ground(left + x, back + z) + p.up(), fromZ + z);
                if (level.isEmptyBlock(at) && b.canSurvive(level, at)) level.setBlock(at, b, Block.UPDATE_CLIENTS);
            }
            if (!snow) continue;
            at.set(fromX + x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, fromX + x, fromZ + z), fromZ + z);
            BlockState lies = Blocks.SNOW.defaultBlockState();
            if (level.isEmptyBlock(at) && lies.canSurvive(level, at)) {
                level.setBlock(at, lies, Block.UPDATE_CLIENTS);
                BlockState under = level.getBlockState(at.move(0, -1, 0));
                if (under.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY))
                    level.setBlock(at, under.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY, true), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        FieldPlan plan = plans == null ? null : plans.apply(square(x), square(z));
        return plan == null ? MIN_Y : Math.max(plan.ground(x - square(x) * APART, z - square(z) * APART), type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG ? MIN_Y : FieldPlan.WATER) + 1;
    }

    // ---- the rest is nothing: no caves, no wildlife, no structures ----------------------------------------------

    @Override
    public void createStructures(net.minecraft.core.RegistryAccess access, net.minecraft.world.level.chunk.ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk,
                                 net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {}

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
    public int getSeaLevel() { return FieldPlan.WATER + 1; }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(level.getMinBuildHeight(), new BlockState[0]);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {}
}

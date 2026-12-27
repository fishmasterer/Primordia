package dev.primordia.neoforge.start;

import com.mojang.serialization.Codec;
import dev.primordia.core.start.StartGround;
import dev.primordia.core.start.StartGround.Bone;
import dev.primordia.core.start.StartGround.Worn;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The part of a new world's start valley that falls in this chunk: the bones and the path, or in a later step the grass
 * and the tree by the ledge. Each chunk draws only its own blocks, so all of it comes out whole.
 */
public class StartFeature extends Feature<NoneFeatureConfiguration> {
    private final boolean growth;

    public StartFeature(Codec<NoneFeatureConfiguration> codec, boolean growth) {
        super(codec);
        this.growth = growth;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> c) {
        WorldGenLevel level = c.level();
        var valley = StartWorld.valley(level.getLevel());
        if (valley.isEmpty()) return false;
        Found f = valley.get();
        ChunkPos chunk = new ChunkPos(c.origin());
        if (Math.hypot(chunk.getMiddleBlockX() - f.start().x(), chunk.getMiddleBlockZ() - f.start().z()) > 256) return false;
        if (growth) return grow(c, f, chunk);
        path(level, f, chunk);
        for (Bone b : StartWorld.bones(level.getLevel(), chunk)) bone(level, b);
        return true;
    }

    private static void path(WorldGenLevel level, Found f, ChunkPos chunk) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (StartGround.fromPath(f, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()) > 16) return;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            Worn worn = StartGround.worn(f, x, z);
            if (worn == Worn.NONE) continue;
            m.set(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1, z);
            if (!level.getBlockState(m).is(BlockTags.DIRT)) continue;
            level.setBlock(m, (worn == Worn.BARE ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void bone(WorldGenLevel level, Bone b) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(b.x(), b.y(), b.z());
        BlockState bone = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, switch (b.axis()) {
            case X -> Direction.Axis.X;
            case Y -> Direction.Axis.Y;
            case Z -> Direction.Axis.Z;
        });
        if (level.isOutsideBuildHeight(m) || level.getBlockState(m).is(Blocks.BEDROCK)) return;
        level.setBlock(m, bone, Block.UPDATE_CLIENTS);
        if (!b.foot()) return;
        for (int n = 0; n < 24; n++) {
            BlockState under = level.getBlockState(m.move(Direction.DOWN));
            if (!under.isAir() && !under.canBeReplaced() && !under.is(BlockTags.LEAVES)) return;
            level.setBlock(m, bone.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y), Block.UPDATE_CLIENTS);
        }
    }

    /** Enough grass for a Nest's seeds within a few steps of the start, and a tree for its sticks behind it. */
    private static boolean grow(FeaturePlaceContext<NoneFeatureConfiguration> c, Found f, ChunkPos chunk) {
        WorldGenLevel level = c.level();
        Spot s = f.start();
        double yaw = Math.toRadians(f.yaw());
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            int x = s.x() + dx, z = s.z() + dz;
            if (x >> 4 != chunk.x || z >> 4 != chunk.z || dx * dx + dz * dz > 50) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
            // Before the eyes nothing stands in the way of the view; to the sides and behind there is grass to pick.
            double front = (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / Math.max(1, Math.hypot(dx, dz));
            if (front > 0.4 || dx * dx + dz * dz < 3) {
                for (int up = 1; up >= 0; up--) if (plant(level.getBlockState(at.above(up)))) level.setBlock(at.above(up), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                continue;
            }
            if (c.random().nextInt(3) != 0) continue;
            if (level.isEmptyBlock(at) && level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK)) level.setBlock(at, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // Behind the player's back, to one side: they turn from the view and there it is. The first of a few spots that takes one.
        double back = Math.toRadians(f.yaw() + 180);
        for (double turn : new double[]{0.5, -0.5, 0, 1, -1}) {
            int x = s.x() + (int) Math.round(-Math.sin(back + turn) * 11), z = s.z() + (int) Math.round(Math.cos(back + turn) * 11);
            if (x >> 4 != chunk.x || z >> 4 != chunk.z) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
            var tree = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(tree(level.getBiome(at)));
            if (tree.isPresent() && tree.get().value().place(level, c.chunkGenerator(), c.random(), at)) break;
        }
        return true;
    }

    private static boolean plant(BlockState s) {
        return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN);
    }

    private static ResourceKey<ConfiguredFeature<?, ?>> tree(Holder<Biome> b) {
        if (b.is(Biomes.SAVANNA) || b.is(Biomes.SAVANNA_PLATEAU) || b.is(Biomes.WINDSWEPT_SAVANNA)) return TreeFeatures.ACACIA;
        if (b.is(Biomes.BIRCH_FOREST) || b.is(Biomes.OLD_GROWTH_BIRCH_FOREST)) return TreeFeatures.BIRCH;
        if (b.is(Biomes.TAIGA) || b.is(Biomes.SNOWY_TAIGA)) return TreeFeatures.SPRUCE;
        return b.is(Biomes.CHERRY_GROVE) ? TreeFeatures.CHERRY : TreeFeatures.OAK;
    }
}

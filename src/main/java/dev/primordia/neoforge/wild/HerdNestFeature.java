package dev.primordia.neoforge.wild;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Places a wild herd nest on open, fairly flat ground: a patch of trampled earth with the nest in the middle and a
 * hay bale or two at the edge. Water, leaves and steep ground are skipped. The species is worked out later, when
 * the nest first ticks, from the biome and the spot.
 */
public class HerdNestFeature extends Feature<NoneFeatureConfiguration> {
    private static final int RADIUS = 2;

    public HerdNestFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        RandomSource rng = ctx.random();
        BlockPos origin = ctx.origin();
        // Under the Nether's roof there is no surface heightmap: drop from the placed height to a cavern floor.
        if (isNether(level)) {
            origin = caveFloor(level, origin);
            if (origin == null) return false;
        }
        boolean nether = isNether(level);
        if (dev.primordia.neoforge.home.HomeFindsWorld.inFootprint(level.getLevel(), origin.getX(), origin.getZ(), 4)) return false; // a find's ground is its own
        int y = surface(level, origin.getX(), origin.getY(), origin.getZ());
        BlockPos at = new BlockPos(origin.getX(), y, origin.getZ());
        if (!isGround(level.getBlockState(at.below())) || !level.getFluidState(at).isEmpty()) return false;
        // Fairly flat: every spot of the patch within one block of the middle.
        for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            int h = surface(level, at.getX() + dx, y, at.getZ() + dz);
            if (Math.abs(h - y) > 1) return false;
        }
        for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            if (dx * dx + dz * dz > RADIUS * RADIUS + 1) continue;
            int h = surface(level, at.getX() + dx, y, at.getZ() + dz);
            BlockPos ground = new BlockPos(at.getX() + dx, h - 1, at.getZ() + dz);
            if (isGround(level.getBlockState(ground))) {
                level.setBlock(ground, nether ? (rng.nextInt(3) == 0 ? Blocks.NETHER_WART_BLOCK.defaultBlockState() : Blocks.SOUL_SOIL.defaultBlockState())
                        : rng.nextInt(3) == 0 ? Blocks.PODZOL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState(), 2);
                BlockPos above = ground.above();
                if (level.getBlockState(above).canBeReplaced() && level.getFluidState(above).isEmpty()) {
                    level.setBlock(above, Blocks.AIR.defaultBlockState(), 2);
                    if (level.getBlockState(above.above()).canBeReplaced() && level.getFluidState(above.above()).isEmpty())
                        level.setBlock(above.above(), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        // A hay bale or two on the rim.
        for (int i = 0; i < 2; i++) {
            if (rng.nextBoolean()) continue;
            int dx = rng.nextBoolean() ? RADIUS : -RADIUS, dz = rng.nextInt(2 * RADIUS + 1) - RADIUS;
            if (rng.nextBoolean()) { int t = dx; dx = dz; dz = t; }
            int h = surface(level, at.getX() + dx, y, at.getZ() + dz);
            BlockPos rim = new BlockPos(at.getX() + dx, h, at.getZ() + dz);
            if (level.getBlockState(rim).isAir() && isGround(level.getBlockState(rim.below()))) level.setBlock(rim,
                    nether ? Blocks.BONE_BLOCK.defaultBlockState() : Blocks.HAY_BLOCK.defaultBlockState(), 2);
        }
        int ny = surface(level, at.getX(), y, at.getZ());
        level.setBlock(new BlockPos(at.getX(), ny, at.getZ()), HerdNests.HERD_NEST.get().defaultBlockState().setValue(HerdNestBlock.EGGS, 1 + rng.nextInt(2)), 2);
        return true;
    }

    /** The first free block above the ground near {@code yHint} (the placement's surface height), scanning a few blocks. */
    static int surface(WorldGenLevel level, int x, int yHint, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, yHint + 2, z);
        for (; m.getY() > yHint - 4; m.move(0, -1, 0)) {
            if (!level.getBlockState(m).canBeReplaced()) return m.getY() + 1;
        }
        return yHint;
    }

    /** Ground a herd would nest on: soil, sand, terracotta, stone or snowy soil, or the Nether's own ground. */
    static boolean isGround(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.ANIMALS_SPAWNABLE_ON) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.NYLIUM) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.SOUL_SAND)
                || s.is(Blocks.NETHER_WART_BLOCK) || s.is(Blocks.WARPED_WART_BLOCK);
    }

    static boolean isNether(WorldGenLevel level) {
        return level.getLevel().dimension() == net.minecraft.world.level.Level.NETHER;
    }

    /** The first open floor below {@code from}: Nether ground with three free blocks above it, no lava. Null if none. */
    static BlockPos caveFloor(WorldGenLevel level, BlockPos from) {
        BlockPos.MutableBlockPos m = from.mutable();
        for (int i = 0; i < 32 && m.getY() > level.getMinBuildHeight() + 4; i++, m.move(0, -1, 0)) {
            if (!isGround(level.getBlockState(m.below()))) continue;
            boolean open = true;
            for (int up = 0; up < 3; up++) {
                BlockPos p = m.above(up);
                if (!level.getBlockState(p).canBeReplaced() || !level.getFluidState(p).isEmpty()) { open = false; break; }
            }
            if (open) return m.immutable();
        }
        return null;
    }
}

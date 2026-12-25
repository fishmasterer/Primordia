package dev.primordia.neoforge.wild;

import com.mojang.serialization.Codec;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Bones mark fossils (onboarding step 4): a few weathered bone blocks on the surface above a shallow fossil vein,
 * so a Spore player who checks a bone pile finds the dig and learns that bones mean fossils below. Runs after the
 * ores, so it sees the veins already placed in its chunk.
 */
public class FossilMarkerFeature extends Feature<NoneFeatureConfiguration> {
    /** How deep under the surface a vein may lie and still be marked. */
    static final int DEPTH = 20;
    /** How far to each side of the column the search looks. */
    static final int SPREAD = 3;

    public FossilMarkerFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, origin.getX(), origin.getZ());
        BlockPos vein = shallowVein(level, origin.getX(), top, origin.getZ());
        if (vein == null) return false;
        if (dev.primordia.neoforge.home.HomeFindsWorld.inFootprint(level.getLevel(), vein.getX(), vein.getZ(), 2)) return false; // a find's ground is its own
        return mark(level, ctx.random(), vein.getX(), vein.getZ());
    }

    /** A fossil block within {@link #DEPTH} of the surface near this column, or null. */
    public static BlockPos shallowVein(WorldGenLevel level, int x, int top, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -SPREAD; dx <= SPREAD; dx++) for (int dz = -SPREAD; dz <= SPREAD; dz++) {
            for (int y = top - 1; y >= top - DEPTH; y--) {
                m.set(x + dx, y, z + dz);
                if (level.getBlockState(m).is(Primordia.FOSSIL.get())) return m.immutable();
            }
        }
        return null;
    }

    /** The first open spot on dry ground from the top of (x, z) down a few blocks (under an overhang), or null. */
    static BlockPos groundUnder(WorldGenLevel level, int x, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int y = top; y > top - 8; y--) {
            BlockPos at = new BlockPos(x, y, z);
            if (!level.getBlockState(at).canBeReplaced() || !level.getFluidState(at).isEmpty()) continue;
            if (HerdNestFeature.isGround(level.getBlockState(at.below()))) return at;
        }
        return null;
    }

    /** One to three bone blocks lying on dry ground over (x, z). False if there is no dry ground there. */
    public static boolean mark(WorldGenLevel level, RandomSource rng, int x, int z) {
        int placed = 0, want = 1 + rng.nextInt(3);
        for (int i = 0; i < 6 && placed < want; i++) {
            int bx = x + rng.nextInt(3) - 1, bz = z + rng.nextInt(3) - 1;
            BlockPos at = groundUnder(level, bx, bz);
            if (at == null) continue;
            Direction.Axis axis = rng.nextInt(3) == 0 ? Direction.Axis.Y : rng.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z;
            level.setBlock(at, Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis), 2);
            placed++;
        }
        return placed > 0;
    }
}

package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.PlanetOres;
import dev.primordia.core.galaxy.PlanetRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The feature {@code primordia:planet_ores}: a generated planet's ores ({@link PlanetOres}), once a chunk. A vein stops
 * at its chunk's edge, unlike the game's, so that a pruned chunk comes back whole whatever its neighbours did.
 */
public class PlanetOresFeature extends Feature<NoneFeatureConfiguration> {
    public PlanetOresFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        if (!(level.getLevel() instanceof PlanetLevel planet)) return false;
        PlanetRecipe recipe = planet.recipe();
        Block rock = StampPaintFeature.block(recipe.palette().rock()).getBlock();
        RandomSource r = context.random();
        int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15, low = level.getMinBuildHeight() + 5;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (PlanetOres.Ore ore : PlanetOres.of(recipe)) {
            BlockState block = StampPaintFeature.block(ore.block());
            for (int v = 0; v < ore.veins(); v++) {
                int x = r.nextInt(16), z = r.nextInt(16), y = low + r.nextInt(Math.max(1, ore.top() - low));
                // A short wander from the start, so a vein is a lump and not a ball.
                for (int n = 1 + r.nextInt(ore.size()); n > 0; n--) {
                    pos.set(x0 + x, y, z0 + z);
                    if (level.getBlockState(pos).is(rock)) {
                        level.setBlock(pos, block, Block.UPDATE_CLIENTS);
                        any = true;
                    }
                    switch (r.nextInt(3)) {
                        case 0 -> x = Math.max(0, Math.min(15, x + (r.nextBoolean() ? 1 : -1)));
                        case 1 -> z = Math.max(0, Math.min(15, z + (r.nextBoolean() ? 1 : -1)));
                        default -> y = Math.max(low, y + (r.nextBoolean() ? 1 : -1));
                    }
                }
            }
        }
        return any;
    }
}

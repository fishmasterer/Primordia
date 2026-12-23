package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.neoforge.voyage.Underfoot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The feature {@code primordia:small_finds}: the one small find a planet's chunk may have ({@link SmallFinds}), on open
 * ground under open sky. Last of a chunk's features, so nothing grows over it. It reads and writes its own chunk only,
 * so that a pruned chunk comes back with the same one.
 */
public class SmallFindsFeature extends Feature<NoneFeatureConfiguration> {
    public SmallFindsFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        int cx = context.origin().getX() >> 4, cz = context.origin().getZ() >> 4;
        SmallFinds.Deck deck = Underfoot.deck(level.getLevel()).orElse(null);
        if (deck == null) return false;
        SmallFinds.Kind kind = SmallFinds.in(deck, cx, cz).orElse(null);
        if (kind == null) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int[] spot : SmallFinds.spots(deck, cx, cz)) {
            int x = (cx << 4) + spot[0], z = (cz << 4) + spot[1];
            if (level.getLevel() instanceof PlanetLevel made && SmallFinds.keptClear(made.recipe(), x, z)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (level.getBlockState(pos.set(x, y - 1, z)).canBeReplaced()) y--; // grass, or a skin of snow
            if (y <= level.getMinBuildHeight() + 1 || y >= level.getMaxBuildHeight() - 1) continue;
            // The land's own ground, not the top of a tree or a rock on it.
            if (Math.abs(y - level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z)) > 1) continue;
            BlockState there = level.getBlockState(pos.set(x, y, z));
            if (!there.isAir() && !there.canBeReplaced() || !there.getFluidState().isEmpty()) continue;
            if (!level.getBlockState(pos.set(x, y - 1, z)).isFaceSturdy(level, pos, Direction.UP)) continue;
            level.setBlock(pos.set(x, y, z), Underfoot.block(kind), Block.UPDATE_CLIENTS);
            return true;
        }
        return false;
    }
}

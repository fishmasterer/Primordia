package dev.primordia.neoforge.moment;

import dev.primordia.core.moment.SleepStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** The world's ground as the giant of the long sleep stands on it: real tops of blocks, with trees left out and the water frozen as the scene draws it. */
public record SleepGround(Level level) implements SleepStage.Land {
    /** How high the ice is drawn in its block. */
    static final double ICE = 0.89 + 0.06;

    @Override
    public double top(int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return Double.NaN;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        for (; at.getY() >= level.getMinBuildHeight(); at.move(Direction.DOWN)) {
            BlockState s = level.getBlockState(at);
            if (s.getFluidState().is(FluidTags.WATER)) return at.getY() + ICE;
            if (!s.getFluidState().isEmpty()) return Double.NaN; // lava
            if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) continue;
            double high = s.getCollisionShape(level, at).max(Direction.Axis.Y);
            if (high > 0) return at.getY() + high;
        }
        return Double.NaN;
    }

    @Override
    public boolean blocked(int x, int z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > top(x, z) + 1.5; }
}

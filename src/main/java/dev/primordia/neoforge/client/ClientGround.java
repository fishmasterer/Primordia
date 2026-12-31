package dev.primordia.neoforge.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The top of the ground as a player's own game knows it. The server sends it two height maps only, {@code WORLD_SURFACE} and {@code MOTION_BLOCKING}: the
 * one without leaves is there but empty, and answers with the bottom of the world until a block changes in that column.
 */
public final class ClientGround {
    private ClientGround() {}

    /** The first free height over whatever stands there, trees' leaves left out. */
    public static int top(ClientLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        while (p.getY() > level.getMinBuildHeight() && over(level, p)) p.move(0, -1, 0);
        return p.getY();
    }

    /** Whether there is nothing to stand on right under here but leaves, or air among them. */
    private static boolean over(ClientLevel level, BlockPos.MutableBlockPos p) {
        var under = level.getBlockState(p.below());
        return under.getBlock() instanceof LeavesBlock || !under.blocksMotion() && under.getFluidState().isEmpty();
    }
}

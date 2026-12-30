package dev.primordia.neoforge.test;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Light in game tests. It is worked out on a thread of its own, and the test server's ticks don't wait for it: 400 can pass in half a second. */
public final class TestLight {
    private TestLight() {}

    /** Takes away what earlier tests left standing over the ground between two corners, from just above {@code high} up: arenas float 80 blocks up, and their floors stay. */
    public static void openSky(ServerLevel level, BlockPos low, BlockPos high) {
        for (int x = low.getX(); x <= high.getX(); x++) for (int z = low.getZ(); z <= high.getZ(); z++)
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > high.getY(); y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
    }

    /** Waits until the light between two corners fits the blocks there, so a new cave is dark. */
    public static void settle(ServerLevel level, BlockPos low, BlockPos high) {
        var light = level.getChunkSource().getLightEngine();
        List<CompletableFuture<?>> done = new ArrayList<>();
        for (int x = low.getX() >> 4; x <= high.getX() >> 4; x++) for (int z = low.getZ() >> 4; z <= high.getZ() >> 4; z++) done.add(light.waitForPendingTasks(x, z));
        level.getServer().managedBlock(() -> {
            light.tryScheduleUpdate(); // each time: asked once, it can come before the work has reached the queue, and then nothing ever wakes it
            return done.stream().allMatch(CompletableFuture::isDone);
        });
    }
}

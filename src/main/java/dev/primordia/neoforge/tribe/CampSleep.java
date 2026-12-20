package dev.primordia.neoforge.tribe;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Sleeping round a tribe's Totem (tribe playtest, Dec 2026). The chief sleeps on a nest woven beside the pole when they
 * sleep at the camp, and members with no bed in a Den or House sleep on nests round it at night
 * ({@link TribeLife.SleepGoal}). The nests unravel by day ({@link SleepingNestBlock}).
 */
public final class CampSleep {
    private CampSleep() {}

    /** The ring the chief's nest is woven on, in blocks from the pole. */
    static final int RING = 2;
    /** Spots tried round the ring: the four sides first, then the corners. */
    private static final int[][] SPOTS = {{0, RING}, {RING, 0}, {0, -RING}, {-RING, 0}, {RING, RING}, {-RING, RING}, {RING, -RING}, {-RING, -RING}};

    /** True if a sleeping nest can be woven at {@code pos}: open air with room above, on a sturdy floor. */
    static boolean open(Level level, BlockPos pos) {
        BlockState at = level.getBlockState(pos);
        return at.canBeReplaced() && at.getFluidState().isEmpty() && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** The spot at {@code (dx, dz)} from {@code ground}, stepped up or down a block to follow the ground. */
    private static Optional<BlockPos> onGround(Level level, BlockPos ground, int dx, int dz, boolean takeFreeNest) {
        for (int dy : new int[]{0, 1, -1}) {
            BlockPos q = ground.offset(dx, dy, dz);
            if (takeFreeNest && level.getBlockState(q).getBlock() instanceof SleepingNestBlock && !SleepingNestBlock.occupied(level, q, null))
                return Optional.of(q);
            if (open(level, q)) return Optional.of(q);
        }
        return Optional.empty();
    }

    /**
     * Where the chief sleeps at a camp whose Nest is at {@code nest}: a free sleeping nest on the ring round the pole,
     * or a spot one can be woven on. Empty if the ground round the Totem is all built over.
     */
    public static Optional<BlockPos> chiefSpot(Level level, BlockPos nest) {
        for (int[] s : SPOTS) {
            Optional<BlockPos> q = onGround(level, nest, s[0], s[1], true);
            if (q.isPresent()) return q;
        }
        return Optional.empty();
    }

    /** Where a player whose home is the camp at {@code nest} gets up after dying: open ground beside the pole. */
    public static BlockPos respawnSpot(Level level, BlockPos nest) {
        for (int[] s : SPOTS) {
            Optional<BlockPos> q = onGround(level, nest, s[0], s[1], false);
            if (q.isPresent()) return q.get();
        }
        return nest.above(3); // the top of the pole: better than world spawn
    }

    /** Weaves a sleeping nest at {@code pos} facing away from {@code centre} (head out, feet to the fire), if it isn't there. */
    public static void weave(ServerLevel level, BlockPos pos, BlockPos centre) {
        if (level.getBlockState(pos).getBlock() instanceof SleepingNestBlock) return;
        if (!open(level, pos)) return;
        int dx = pos.getX() - centre.getX(), dz = pos.getZ() - centre.getZ();
        Direction out = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
        level.setBlock(pos, dev.primordia.neoforge.Primordia.SLEEPING_NEST.get().defaultBlockState().setValue(SleepingNestBlock.FACING, out), Block.UPDATE_ALL);
    }
}

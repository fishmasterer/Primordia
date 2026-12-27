package dev.primordia.neoforge.client.ground;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What the ground is under a point, as it looks: its top, its block, and what kind of mark it takes. */
final class Surface {
    private Surface() {}

    /** What a foot does to the ground. */
    enum Kind {
        NONE(0, 0), SAND(0x57391A, 0.42f), SNOW(0x3F5E8C, 0.42f), MUD(0x120B07, 0.55f), WET_EARTH(0x160E08, 0.34f);

        final int print;
        final float dark;

        Kind(int print, float dark) {
            this.print = print;
            this.dark = dark;
        }

        static Kind of(BlockState s, boolean rain) {
            if (s.is(BlockTags.SNOW)) return SNOW;
            if (s.is(BlockTags.SAND)) return SAND;
            if (s.is(Blocks.MUD) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)) return MUD;
            if (s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.CLAY) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)) return rain ? MUD : NONE;
            return rain && s.is(BlockTags.DIRT) ? WET_EARTH : NONE;
        }
    }

    /**
     * The height of the top a shadow or print lies on in a column of blocks, looking from a step above {@code y} down, or NaN: there
     * is none within {@code down}, or a wall stands there. {@code at} is left on the block found.
     */
    static double top(BlockGetter level, BlockPos.MutableBlockPos at, int x, double y, int z, int down) {
        int from = (int) Math.floor(y + 1.05);
        for (int by = from; by >= from - 1 - down; by--) {
            at.set(x, by, z);
            BlockState s = level.getBlockState(at);
            if (s.isAir()) continue;
            if (s.isCollisionShapeFullBlock(level, at)) return by == from || by + 1 > y + 1.3 ? Double.NaN : by + 1;
            if (!(s.getBlock() instanceof SnowLayerBlock) && s.getCollisionShape(level, at).isEmpty()) continue;
            VoxelShape shape = s.getShape(level, at); // as it looks: a foot sinks a little into mud and snow
            if (shape.isEmpty()) continue;
            double top = by + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top > y + 1.3 || by == from && top >= by + 1) return Double.NaN;
            // Stairs, fences and the like have no one top to lie on.
            if (shape.min(net.minecraft.core.Direction.Axis.X) > 0.07 || shape.max(net.minecraft.core.Direction.Axis.X) < 0.93
                    || shape.min(net.minecraft.core.Direction.Axis.Z) > 0.07 || shape.max(net.minecraft.core.Direction.Axis.Z) < 0.93) return Double.NaN;
            return s.getBlock() instanceof net.minecraft.world.level.block.StairBlock ? Double.NaN : top;
        }
        return Double.NaN;
    }

    static boolean rains(Level level, BlockPos pos) { return level.isRainingAt(pos.above()); }
}

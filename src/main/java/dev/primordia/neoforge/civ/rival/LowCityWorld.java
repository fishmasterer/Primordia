package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/**
 * The ground under a city of the sea floor or the caves (docs/low-cities.md): the bed levelled, or a cavern dug out of the rock,
 * a column at a time as {@link BigCityWorld} lays its plan.
 */
final class LowCityWorld {
    private LowCityWorld() {}

    private static final BlockState WATER = Blocks.WATER.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** How deep a hollow under the streets is filled in the rock, and in the sea's bed. */
    private static final int FILL = 8, FILL_BED = 40;

    static boolean low(RivalCity c) {
        return c.dwelling() == Dwelling.WATER || c.dwelling() == Dwelling.UNDERGROUND;
    }

    private static boolean sea(RivalCity c) {
        return c.dwelling() == Dwelling.WATER;
    }

    /** Adds the ways down to a finished plan, {@link #top} blocks high. */
    static void ways(RivalCity c, int top, CityBuilder.Plan p) {
        if (sea(c)) LowGround.sea(p, c.ground(), top);
        else LowGround.caves(p, c.ground(), top);
    }

    /** How far over its streets the way down begins: at the sea's surface, or on the land as its noise makes it, which is the same every time it is asked. */
    static int top(ServerLevel level, RivalCity c) {
        if (!low(c)) return 0;
        if (sea(c)) return level.getSeaLevel() - c.y();
        int[] at = LowGround.way(c.ground());
        return Math.max(LowGround.VAULT + 8, RivalCities.land(level).ground(c.x() + at[0], c.z() + at[1]) - c.y()); // a flat test world has no rock over it
    }

    // ---- the ground -----------------------------------------------------------------------------------------------

    /** Makes one column of a city ready for what stands on it. */
    static void column(ServerLevel level, RivalCity c, @Nullable LowGround.Cavern cavern, int dx, int dz, BlockState top) {
        if (sea(c)) bed(level, c, c.x() + dx, c.z() + dz, c.y(), wet(level, new BlockPos(c.x() + dx, c.y(), c.z() + dz), top));
        else dig(level, c, cavern, dx, dz, top);
    }

    /** One column of the ground outside its wall, {@code d} blocks from it: a slope of the sea's bed, or the side of the cavern. */
    static void slope(ServerLevel level, RivalCity c, @Nullable LowGround.Cavern cavern, int dx, int dz, int d) {
        int x = c.x() + dx, z = c.z() + dz;
        if (!sea(c)) {
            dig(level, c, cavern, dx, dz, dev.primordia.neoforge.work.Building.stateOf(dev.primordia.core.civ.Land.CAVES.earth().at(x, 0, z)).orElse(Blocks.TUFF.defaultBlockState()));
            return;
        }
        int now = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, to = RivalCityLayout.taperHeight(c.y(), now, d, RivalCityLayout.WIDE_BANK);
        if (to == now) return;
        BlockState is = level.getBlockState(new BlockPos(x, now, z));
        if (RivalCityWorld.made(is)) return;
        bed(level, c, x, z, to, is.is(BlockTags.SAND) || is.is(Blocks.GRAVEL) ? is : Blocks.SAND.defaultBlockState());
    }

    /** The sea's bed at a height, with water over it up to what lay there before; nothing grows on it any more. */
    private static void bed(ServerLevel level, RivalCity c, int x, int z, int y, BlockState top) {
        int sea = level.getSeaLevel();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int yy = Math.max(sea - 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)); yy > y; yy--) {
            BlockState is = level.getBlockState(at.set(x, yy, z)), want = yy < sea ? WATER : AIR;
            if (is != want && !(yy >= sea && is.is(BlockTags.ICE))) level.setBlock(at, want, QUIET);
        }
        level.setBlock(at.set(x, y, z), top, Block.UPDATE_CLIENTS);
        for (int dy = 1; dy <= FILL_BED; dy++) {
            BlockState is = level.getBlockState(at.set(x, y - dy, z));
            if (!is.canBeReplaced() && is.getFluidState().isEmpty()) break;
            level.setBlock(at, dy <= 2 ? Blocks.SANDSTONE.defaultBlockState() : Blocks.STONE.defaultBlockState(), QUIET);
        }
    }

    private static BlockState rock(int y) {
        return y > 0 ? Blocks.STONE.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState();
    }

    /** One column of the cavern: open as high as it goes, solid underfoot, and nothing that flows or falls in its roof and walls. */
    private static void dig(ServerLevel level, RivalCity c, LowGround.Cavern cavern, int dx, int dz, BlockState top) {
        int high = cavern.high(dx, dz), wall = cavern.beside(dx, dz), x = c.x() + dx, z = c.z() + dz;
        if (high == 0 && wall == 0) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = Math.max(high, wall) + 2; y > high; y--) {
            BlockState is = level.getBlockState(at.set(x, c.y() + y, z));
            if (!is.getFluidState().isEmpty() || is.getBlock() instanceof FallingBlock || high > 0 && y == high + 1 && is.is(BlockTags.LEAVES)) level.setBlock(at, rock(at.getY()), QUIET);
        }
        for (int y = high; y > 0; y--) {
            BlockState is = level.getBlockState(at.set(x, c.y() + y, z));
            if (!is.isAir() && is.getDestroySpeed(level, at) >= 0) level.setBlock(at, AIR, QUIET);
        }
        if (high > 0) level.setBlock(at.set(x, c.y(), z), top, Block.UPDATE_CLIENTS);
        for (int dy = high > 0 ? 1 : 0; dy <= FILL; dy++) {
            BlockState is = level.getBlockState(at.set(x, c.y() - dy, z));
            if (is.isSolid() && !(is.getBlock() instanceof FallingBlock)) break;
            level.setBlock(at, rock(at.getY()), QUIET);
        }
    }

    /** A block as it is where it goes: under the sea water stands where there would be air, and in whatever can hold it. */
    static BlockState wet(ServerLevel level, BlockPos at, BlockState st) {
        if (at.getY() >= level.getSeaLevel()) return st.hasProperty(BlockStateProperties.WATERLOGGED) ? st.setValue(BlockStateProperties.WATERLOGGED, false) : st;
        if (st.isAir()) return WATER;
        return st.hasProperty(BlockStateProperties.WATERLOGGED) ? st.setValue(BlockStateProperties.WATERLOGGED, true) : st;
    }

    // ---- where it may stand ------------------------------------------------------------------------------------------

    /** What a city in the rock needs. */
    static DwellSites.Need need(dev.primordia.core.civ.rival.CityGround ground) {
        return new DwellSites.Need(ground.reach(CitySize.CITY), LowGround.HIGHEST, 0, 0);
    }
}

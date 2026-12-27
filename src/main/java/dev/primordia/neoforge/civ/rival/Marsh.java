package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.LandShapes;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.function.BiPredicate;

/** The land round a city that stands on a deck in the marsh: graded to the foot of its piles, wet beside them, with steps down from its gates. */
final class Marsh {
    private Marsh() {}

    /** How far out from the deck pools lie. */
    private static final int POOLS = 6;

    static void lay(ServerLevel level, RivalCityWorld.Ground c, int half) {
        int foot = c.y() - LandShapes.DECK;
        RivalCityWorld.taper(level, new RivalCityWorld.Ground(c.x(), foot, c.z(), c.mine(), c.top(), c.under()), half);
        for (int dx = -half; dx <= half; dx++)
            for (int dz = -half; dz <= half; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != half || !c.mine().test(c.x() + dx, c.z() + dz)) continue;
                for (int y = foot; y < c.y(); y++) set(level, new BlockPos(c.x() + dx, y, c.z() + dz), LandShapes.pile(dx, dz));
            }
        // Pools, only where the ground is level with the foot all round, so none runs off.
        int far = half + POOLS;
        for (int dx = -far; dx <= far; dx++)
            for (int dz = -far; dz <= far; dz++) {
                int d = Math.max(Math.abs(dx), Math.abs(dz)) - half;
                BlockPos at = new BlockPos(c.x() + dx, foot, c.z() + dz);
                double h = CampPlan.h(dx, 0, dz, 11);
                if (d <= 0 || Math.min(Math.abs(dx), Math.abs(dz)) <= CityGrid.VERGE || h > 0.65 || !c.mine().test(at.getX(), at.getZ()) || !holds(level, at)) continue;
                pool(level, at, h);
            }
        for (Direction out : Direction.Plane.HORIZONTAL)
            for (int side = -CityGrid.AVENUE; side <= CityGrid.AVENUE; side++)
                for (int i = 0; i < LandShapes.DECK; i++) {
                    BlockPos at = new BlockPos(c.x(), c.y() - i, c.z()).relative(out, half + 1 + i).relative(out.getClockWise(), side);
                    if (!c.mine().test(at.getX(), at.getZ())) continue;
                    if (RivalCityWorld.made(level.getBlockState(at.atY(foot)))) continue;
                    for (int y = foot; y < at.getY(); y++) set(level, at.atY(y), "mangrove_planks");
                    RivalCityWorld.clearAbove(level, at.getX(), at.getY(), at.getZ());
                    level.setBlock(at, Blocks.MANGROVE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, out.getOpposite()), Block.UPDATE_CLIENTS);
                }
    }

    /** How far down the steps before a gate a spot is, 0 the highest; -1 where there are none. */
    static int step(CityGround on, CitySize size, int dx, int dz) {
        for (CityGround.Gate g : on.gates(size)) {
            int x = dx - g.dx(), z = dz - g.dz(), out = x * g.outX() + z * g.outZ() - 1;
            if (out >= 0 && out < LandShapes.DECK && Math.abs(x * g.outZ() + z * g.outX()) <= CityGrid.AVENUE) return out;
        }
        return -1;
    }

    /**
     * As {@link #lay} for one strip of a city on a plan, once its land is graded: piles under its edge, steps before its gates and pools
     * by it. The pools are those of the strip before, which has all its neighbours by now.
     *
     * @param free where the land is the city's to change
     */
    static void strip(ServerLevel level, RivalCityWorld.Ground c, CityGround on, CitySize size, BiPredicate<Integer, Integer> free, int dx, int z0, int z1) {
        int foot = c.y() - LandShapes.DECK;
        for (int dz = z0; dz <= z1; dz++) {
            if (!c.mine().test(c.x() + dx, c.z() + dz)) continue;
            if (edge(on, size, dx, dz)) for (int y = foot; y < c.y(); y++) set(level, new BlockPos(c.x() + dx, y, c.z() + dz), LandShapes.pile(dx, dz));
            int i = step(on, size, dx, dz);
            if (i < 0 || !free.test(dx, dz)) continue;
            CityGround.Gate g = on.gateTowards(dx, dz, size);
            BlockPos at = new BlockPos(c.x() + dx, c.y() - i, c.z() + dz);
            if (RivalCityWorld.made(level.getBlockState(at.atY(foot)))) continue;
            for (int y = foot; y < at.getY(); y++) set(level, at.atY(y), "mangrove_planks");
            RivalCityWorld.clearAbove(level, at.getX(), at.getY(), at.getZ());
            level.setBlock(at, Blocks.MANGROVE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.fromDelta(-g.outX(), 0, -g.outZ())), Block.UPDATE_CLIENTS);
        }
        int x = dx - 1;
        for (int dz = z0; dz <= z1; dz++) {
            double d = on.beyond(x, dz, size), h = CampPlan.h(x, 0, dz, 11);
            BlockPos at = new BlockPos(c.x() + x, foot, c.z() + dz);
            if (d <= 0 || d > POOLS || h > 0.65 || !free.test(x, dz) || road(on, size, x, dz) || !c.mine().test(at.getX(), at.getZ()) || !holds(level, at)) continue;
            pool(level, at, h);
        }
    }

    /** Whether a spot is on the edge of the city's ground. */
    private static boolean edge(CityGround on, CitySize size, int dx, int dz) {
        if (on.beyond(dx, dz, size) > 0) return false;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (on.beyond(dx + i, dz + j, size) > 0) return true;
        return false;
    }

    private static boolean road(CityGround on, CitySize size, int dx, int dz) {
        for (CityGround.Gate g : on.gates(size)) if (Math.abs((dx - g.dx()) * g.outZ() + (dz - g.dz()) * g.outX()) <= CityGrid.VERGE && (dx - g.dx()) * g.outX() + (dz - g.dz()) * g.outZ() > 0) return true;
        return false;
    }

    private static void pool(ServerLevel level, BlockPos at, double h) {
        level.setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (h < 0.1 && level.getBlockState(at.above()).isAir()) level.setBlock(at.above(), Blocks.LILY_PAD.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Whether water put here stays: the ground's top, with ground or water under it and on every side. */
    private static boolean holds(ServerLevel level, BlockPos at) {
        if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - 1 != at.getY() || !RivalCityWorld.natural(level.getBlockState(at))) return false;
        if (!keeps(level, at.below())) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (!keeps(level, at.relative(d))) return false;
        return true;
    }

    private static boolean keeps(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return s.getFluidState().isSource() || s.blocksMotion() && s.isSolidRender(level, at) || s.is(Blocks.MUD);
    }

    private static void set(ServerLevel level, BlockPos at, String block) {
        Building.stateOf(block).ifPresent(s -> level.setBlock(at, s, Block.UPDATE_CLIENTS));
    }
}

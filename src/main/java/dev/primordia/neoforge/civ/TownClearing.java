package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The trees round a new building come down with the last of its work, so a town in a wood reads as a town and not as houses
 * lost among trunks. Only once, when it is first finished: a tree planted there later stays. Only trees that grew there, on the
 * town's own land, never on a plot another building has, and never one the citizens planted themselves.
 */
public final class TownClearing {
    private TownClearing() {}

    /** How far round a building's plot trees come down: over the street beside it, to its neighbour's wall. */
    static final int ROUND = 5;
    /** How far over and under the building's floor a trunk may stand. */
    private static final int UP = 12, DOWN = 6;
    /** How far from its trunk a tree's leaves are taken, and the most logs one tree may have: past that it is more than a tree. */
    private static final int LEAVES = 3, MOST = 400;

    /** Fells the trees round a finished building. Returns how many logs came down. */
    public static int round(ServerLevel level, Town t, TownBuilding.Placed built, int floor, List<TownBuilding.Placed> all) {
        BlockPos hall = Towns.hallOf(t);
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (TownBuilding.Placed b : all) taken.addAll(b.plots());
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        Set<Long> looked = new HashSet<>();
        int felled = 0;
        for (CityPlan.Plot p : built.plots())
            for (int dx = -ROUND; dx < CityPlan.PLOT + ROUND; dx++) for (int dz = -ROUND; dz < CityPlan.PLOT + ROUND; dz++) {
                int ox = p.minX() + dx, oz = p.minZ() + dz;
                if (!looked.add(BlockPos.asLong(ox, 0, oz)) || on(taken, ox, oz)) continue;
                BlockPos foot = new BlockPos(hall.getX() + ox, floor, hall.getZ() + oz);
                if (!level.isLoaded(foot) || Claims.ownerAt(level.getServer(), level.dimension(), foot).filter(land::equals).isEmpty()) continue;
                for (int y = -DOWN; y <= UP; y++) {
                    BlockPos at = foot.above(y);
                    // A trunk out of the ground; a log on planks or stone is somebody's.
                    if (level.getBlockState(at).is(BlockTags.LOGS) && level.getBlockState(at.below()).is(BlockTags.DIRT)) felled += fell(level, t, at, hall, taken);
                }
            }
        return felled;
    }

    private static boolean on(Set<CityPlan.Plot> plots, int x, int z) {
        for (CityPlan.Plot p : plots) if (x >= p.minX() && x < p.minX() + CityPlan.PLOT && z >= p.minZ() && z < p.minZ() + CityPlan.PLOT) return true;
        return false;
    }

    /** Takes down the tree a trunk belongs to, if it is one: joined logs with leaves that grew on them. */
    private static int fell(ServerLevel level, Town t, BlockPos foot, BlockPos hall, Set<CityPlan.Plot> taken) {
        Set<BlockPos> logs = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        logs.add(foot);
        next.add(foot);
        boolean grew = false;
        while (!next.isEmpty()) {
            BlockPos a = next.poll();
            for (BlockPos n : BlockPos.betweenClosed(a.offset(-1, 0, -1), a.offset(1, 1, 1))) {
                BlockState s = level.getBlockState(n);
                if (leaf(s)) grew = true;
                if (!s.is(BlockTags.LOGS) || !logs.add(n.immutable())) continue;
                if (logs.size() > MOST) return 0;
                next.add(n.immutable());
            }
        }
        if (!grew) return 0;
        // A log wall can touch a tree; one that reaches into a plot is left, tree and all. So is a tree the citizens put on a verge.
        for (BlockPos l : logs) if (on(taken, l.getX() - hall.getX(), l.getZ() - hall.getZ()) || TownDressLayer.dressing(level, t, hall, l, level.getBlockState(l))) return 0;
        List<BlockPos> gone = new ArrayList<>(logs);
        Set<BlockPos> leaves = new HashSet<>();
        for (BlockPos l : logs) for (BlockPos n : BlockPos.betweenClosed(l.offset(-LEAVES, -1, -LEAVES), l.offset(LEAVES, LEAVES, LEAVES))) {
            BlockState s = level.getBlockState(n);
            if ((leaf(s) || s.is(Blocks.VINE)) && !on(taken, n.getX() - hall.getX(), n.getZ() - hall.getZ())
                    && !leaves.contains(n) && !TownDressLayer.dressing(level, t, hall, n, s)) leaves.add(n.immutable());
        }
        gone.addAll(leaves);
        for (BlockPos at : gone) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        return logs.size();
    }

    private static boolean leaf(BlockState s) {
        return s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT);
    }
}

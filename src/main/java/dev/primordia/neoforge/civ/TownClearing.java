package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Trees standing on a plot come down when a building is ordered there, so a wood never blocks a town. The trees round a new
 * building come down with the last of its work, so a town in a wood reads as a town and not as houses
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
                    if (foot(level, at)) felled += fell(level, t, at, hall, taken);
                }
            }
        return felled;
    }

    private static boolean on(Set<CityPlan.Plot> plots, int x, int z) {
        for (CityPlan.Plot p : plots) if (x >= p.minX() && x < p.minX() + CityPlan.PLOT && z >= p.minZ() && z < p.minZ() + CityPlan.PLOT) return true;
        return false;
    }

    /**
     * The logs of the trees standing on the ground a building is about to take, so its builders can fell them first. Empty
     * of anything that is not a tree, or that reaches onto a plot in use: that still blocks the building.
     */
    static Set<BlockPos> standing(ServerLevel level, Town t, List<BlockPos> footprint, int floor, List<TownBuilding.Placed> all) {
        BlockPos hall = Towns.hallOf(t);
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (TownBuilding.Placed b : all) taken.addAll(b.plots());
        Set<BlockPos> wanted = new HashSet<>();
        for (BlockPos c : footprint) if (level.getBlockState(c).is(BlockTags.LOGS)) wanted.add(c.immutable());
        Set<BlockPos> out = new HashSet<>();
        if (wanted.isEmpty()) return out;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos c : wanted) {
            x0 = Math.min(x0, c.getX());
            x1 = Math.max(x1, c.getX());
            z0 = Math.min(z0, c.getZ());
            z1 = Math.max(z1, c.getZ());
        }
        // A branch may reach over the plot from a trunk beside it.
        for (BlockPos at : BlockPos.betweenClosed(x0 - ROUND, floor - DOWN, z0 - ROUND, x1 + ROUND, floor + UP, z1 + ROUND)) {
            if (out.contains(at) || !level.isLoaded(at) || !foot(level, at)) continue;
            Set<BlockPos> logs = tree(level, t, at.immutable(), hall, taken);
            if (logs.stream().anyMatch(wanted::contains)) out.addAll(logs);
        }
        return out;
    }

    /** Whether a log is part of a tree that may come down for the town. */
    public static boolean isTree(ServerLevel level, Town t, BlockPos log) {
        return !standing(level, t, List.of(log), log.getY(), TownSavedData.get(level.getServer()).buildings(t.id())).isEmpty();
    }

    /** Takes down the tree a log is part of, if it is one. */
    public static boolean fellAt(ServerLevel level, Town t, BlockPos log) {
        List<TownBuilding.Placed> all = TownSavedData.get(level.getServer()).buildings(t.id());
        Set<BlockPos> logs = standing(level, t, List.of(log), log.getY(), all);
        fell(level, t, logs, all);
        return !logs.isEmpty();
    }

    /** A trunk out of the ground; a log on planks or stone is somebody's. */
    private static boolean foot(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).is(BlockTags.LOGS) && level.getBlockState(at.below()).is(BlockTags.DIRT);
    }

    /** Takes down the tree a trunk belongs to, if it is one. Returns how many logs came down. */
    static int fell(ServerLevel level, Town t, BlockPos foot, BlockPos hall, Set<CityPlan.Plot> taken) {
        Set<BlockPos> logs = tree(level, t, foot, hall, taken);
        fell(level, t, logs, hall, taken);
        return logs.size();
    }

    /** The logs of the tree a trunk belongs to, if it is one: joined logs with leaves that grew on them, and nothing built onto them. */
    private static Set<BlockPos> tree(ServerLevel level, Town t, BlockPos foot, BlockPos hall, Set<CityPlan.Plot> taken) {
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
                if (logs.size() > MOST) return Set.of();
                next.add(n.immutable());
            }
        }
        if (!grew) return Set.of();
        for (BlockPos l : logs) {
            // A log wall can touch a tree; one that reaches into a plot is left, tree and all. So is a tree the citizens put on a verge.
            if (on(taken, l.getX() - hall.getX(), l.getZ() - hall.getZ()) || TownDressLayer.dressing(level, t, hall, l, level.getBlockState(l))) return Set.of();
            // So is one with a tree house, a door or a lantern on it. The town's own buildings, wall and lamps may touch it.
            for (Direction d : Direction.values()) {
                BlockPos n = l.relative(d);
                BlockState s = level.getBlockState(n);
                if (built(s) && !on(taken, n.getX() - hall.getX(), n.getZ() - hall.getZ()) && !TownDressLayer.dressing(level, n, s)) return Set.of();
            }
        }
        return logs;
    }

    /** Whether a block beside a trunk was put there by somebody: not ground, a plant or part of a tree. */
    private static boolean built(BlockState s) {
        if (s.is(BlockTags.LEAVES)) return !leaf(s);
        return !Building.treePart(s) && !TribeHuts.clearable(s) && !s.is(Blocks.MANGROVE_ROOTS) && !s.is(Blocks.MOSS_CARPET) && !(s.getBlock() instanceof BushBlock)
                && TownStreets.tierOf(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString()) < 0 && !TownStreetLayer.ours(s);
    }

    /** Takes down a tree's logs and the leaves that grew on them. */
    static void fell(ServerLevel level, Town t, Set<BlockPos> logs, List<TownBuilding.Placed> all) {
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (TownBuilding.Placed b : all) taken.addAll(b.plots());
        fell(level, t, logs, Towns.hallOf(t), taken);
    }

    private static void fell(ServerLevel level, Town t, Set<BlockPos> logs, BlockPos hall, Set<CityPlan.Plot> taken) {
        List<BlockPos> gone = new ArrayList<>(logs);
        Set<BlockPos> leaves = new HashSet<>();
        for (BlockPos l : logs) for (BlockPos n : BlockPos.betweenClosed(l.offset(-LEAVES, -1, -LEAVES), l.offset(LEAVES, LEAVES, LEAVES))) {
            BlockState s = level.getBlockState(n);
            if ((leaf(s) || s.is(Blocks.VINE)) && !on(taken, n.getX() - hall.getX(), n.getZ() - hall.getZ())
                    && !leaves.contains(n) && !TownDressLayer.dressing(level, t, hall, n, s)) leaves.add(n.immutable());
        }
        gone.addAll(leaves);
        for (BlockPos at : gone) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static boolean leaf(BlockState s) {
        return s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT);
    }
}

package dev.primordia.neoforge.tidepool;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The sink (docs/tide-pool.md, "Leaving the pool"): a lit hole at a pool's deepest point that leads down under the rock and up into
 * a cave, half of it flooded, with a dry ledge and a tunnel on from there to a bigger cave or to the open air, so nobody is
 * shut in. It is dug when somebody in the pool is full grown, whole or not at all: only out of natural stone and earth,
 * never where it would let water in, and never on another's land.
 *
 * <p>In a plan {@code u} runs from the hole into the cave and {@code v} across; heights are from the cave's lowest layer of water.
 */
public final class SinkCave {
    private SinkCave() {}

    /** How far round the pool its deepest point is looked for, and how many places are tried. */
    private static final int SEARCH = 12, TRIES = 10;
    /** The cave's lowest layer lies this far under the pool's floor. */
    private static final int DOWN = 14;
    /** The cave: where it begins and ends, half its width, how high it is, how deep its water, and where the ledge starts. */
    private static final int NEAR = 4, FAR = 12, HALF = 4, HIGH = 5, WATER = 2, LEDGE = 9;
    /** How far a tunnel runs: to a cave, or up to the sky. */
    private static final int TO_CAVE = 24, TO_SKY = 48;
    /** A cave with fewer blocks of air than this leads nowhere. */
    private static final int OPEN = 200;
    /** A floor this far below the floor round it is a sink that is there already. */
    private static final int DUG = 8;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), SEA = Blocks.WATER.defaultBlockState();

    /** Digs one in the pool round {@code pool}. Where its hole is, or empty: there is no room for one here. */
    public static Optional<BlockPos> dig(ServerPlayer p, BlockPos pool) {
        ServerLevel level = p.serverLevel();
        List<BlockPos> floors = new ArrayList<>();
        for (int dx = -SEARCH; dx <= SEARCH; dx++) for (int dz = -SEARCH; dz <= SEARCH; dz++) {
            BlockPos f = floor(level, pool.offset(dx, 0, dz));
            if (f != null) floors.add(f);
        }
        floors.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(f -> f.distSqr(pool)));
        if (floors.isEmpty()) return Optional.empty();
        BlockPos deepest = floors.getFirst();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos beside = floor(level, new BlockPos(deepest.getX(), pool.getY(), deepest.getZ()).relative(d, 3));
            if (beside != null && beside.getY() - deepest.getY() >= DUG) return Optional.of(beside.atY(beside.getY() + 1));
        }
        for (BlockPos f : floors.subList(0, Math.min(TRIES, floors.size()))) for (Direction d : Direction.Plane.HORIZONTAL) {
            Map<BlockPos, BlockState> plan = plan(p, level, pool, f, d);
            if (plan == null) continue;
            lay(level, plan);
            return Optional.of(f.above());
        }
        return Optional.empty();
    }

    /** The floor of the water in this column, or null: none here. */
    private static BlockPos floor(ServerLevel level, BlockPos at) {
        if (!level.hasChunkAt(at) || !wet(level, at)) return null;
        BlockPos.MutableBlockPos m = at.mutable();
        while (wet(level, m)) m.move(Direction.DOWN);
        return m.immutable();
    }

    private static boolean wet(ServerLevel level, BlockPos p) { return level.getFluidState(p).is(FluidTags.WATER); }

    /** Everything it changes, or null if the ground here won't have it. */
    private static Map<BlockPos, BlockState> plan(ServerPlayer p, ServerLevel level, BlockPos pool, BlockPos hole, Direction d) {
        Direction side = d.getClockWise();
        int y0 = hole.getY() - DOWN;
        if (y0 <= level.getMinBuildHeight() + 4) return null;
        BlockPos o = hole.atY(y0);
        // Whole rock all round the shaft and the cave, with the pool's floor for a lid.
        for (int u = -2; u <= FAR + 2; u++) for (int v = -HALF - 2; v <= HALF + 2; v++) {
            BlockPos column = o.relative(d, u).relative(side, v);
            if (!level.hasChunkAt(column) || !mine(p, level, column)) return null;
            for (int y = -2; y < (u <= NEAR ? DOWN - 1 : HIGH + 3); y++) if (!rock(level, column.above(y))) return null;
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        for (int u = 0; u < 2; u++) for (int v = 0; v < 2; v++) {
            BlockPos column = o.relative(d, u).relative(side, v), f = floor(level, column.atY(pool.getY()));
            if (f == null || Math.abs(f.getY() - hole.getY()) > 2) return null;
            for (int y = f.getY(); y >= y0; y--) {
                if (y >= y0 + DOWN - 1 && !rock(level, column.atY(y))) return null;
                plan.put(column.atY(y), SEA);
            }
        }
        for (int u = 2; u < NEAR; u++) for (int v = 0; v < 2; v++) for (int y = 0; y < WATER; y++) plan.put(o.relative(d, u).relative(side, v).above(y), SEA);
        for (int u = NEAR; u <= FAR; u++) for (int v = -HALF; v <= HALF; v++) for (int y = u < LEDGE ? 0 : WATER; y < HIGH; y++)
            plan.put(o.relative(d, u).relative(side, v).above(y), y < WATER ? SEA : AIR);
        if (!tunnel(p, level, o.relative(d, FAR + 1).above(WATER), d, side, plan)) return null;
        light(o, d, side, hole, plan);
        return plan;
    }

    /** From the ledge to a bigger cave or up into the open: the gentlest that gets there. */
    private static boolean tunnel(ServerPlayer p, ServerLevel level, BlockPos from, Direction d, Direction side, Map<BlockPos, BlockState> plan) {
        for (int rise = 0; rise <= 2; rise++) {
            Map<BlockPos, BlockState> run = new LinkedHashMap<>();
            for (int k = 0; k < (rise == 2 ? TO_SKY : TO_CAVE); k++) {
                BlockPos at = from.relative(d, k).above(k * rise / 2);
                if (!level.hasChunkAt(at) || !mine(p, level, at)) break;
                if (open(level, at) && open(level, at.above()) && (level.canSeeSky(at) || space(level, at) >= OPEN)) {
                    plan.putAll(run);
                    return true;
                }
                boolean good = true;
                for (int v = 0; v < 2 && good; v++) {
                    for (int y = 0; y < 3 && good; y++) {
                        BlockPos c = at.relative(side, -v).above(y);
                        good = (rock(level, c) || open(level, c)) && dry(level, c);
                        run.put(c, AIR);
                    }
                    BlockPos under = at.relative(side, -v).below();
                    if (open(level, under)) run.put(under, Blocks.STONE.defaultBlockState());
                }
                if (!good) break;
            }
        }
        return false;
    }

    /** Glow lichen down the shaft and round the cave, sea pickles in its water: light enough to find the way by. */
    private static void light(BlockPos o, Direction d, Direction side, BlockPos hole, Map<BlockPos, BlockState> plan) {
        BlockState lichen = Blocks.GLOW_LICHEN.defaultBlockState();
        for (int y = 2; y <= DOWN; y += 2) {
            plan.put(o.above(y), lichen.setValue(MultifaceBlock.getFaceProperty(d.getOpposite()), true).setValue(BlockStateProperties.WATERLOGGED, true));
            plan.put(o.relative(d).relative(side).above(y), lichen.setValue(MultifaceBlock.getFaceProperty(d), true).setValue(BlockStateProperties.WATERLOGGED, true));
        }
        BlockState pickles = Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 4).setValue(BlockStateProperties.WATERLOGGED, true);
        for (int[] at : new int[][]{{0, 0}, {5, 3}, {6, -2}, {8, 1}}) plan.put(o.relative(d, at[0]).relative(side, at[1]), pickles);
        for (int[] at : new int[][]{{6, -4}, {10, -4}, {7, 4}, {11, 4}}) {
            Direction wall = at[1] < 0 ? side.getOpposite() : side;
            plan.put(o.relative(d, at[0]).relative(side, at[1]).above(3), lichen.setValue(MultifaceBlock.getFaceProperty(wall), true));
        }
    }

    private static void lay(ServerLevel level, Map<BlockPos, BlockState> plan) {
        // Sand and gravel over what is dug out would come down.
        for (BlockPos p : List.copyOf(plan.keySet())) {
            BlockPos up = p.above();
            if (!plan.containsKey(up) && level.getBlockState(up).getBlock() instanceof FallingBlock) level.setBlock(up, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        plan.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }

    /** Stone or earth the world made. */
    private static boolean rock(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isSolidRender(level, p) && !s.hasBlockEntity() && RivalCityWorld.natural(s) && !RivalCityWorld.made(s);
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || s.getFluidState().isEmpty() && s.canBeReplaced();
    }

    private static boolean dry(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) if (!level.getFluidState(p.relative(d)).isEmpty()) return false;
        return level.getFluidState(p).isEmpty();
    }

    private static boolean mine(ServerPlayer p, ServerLevel level, BlockPos at) { return Claims.may(p, level.dimension(), at, ClaimAction.BREAK); }

    /** How much air hangs together from here, counted no further than matters. */
    private static int space(ServerLevel level, BlockPos from) {
        Set<BlockPos> seen = new HashSet<>(Set.of(from));
        ArrayDeque<BlockPos> next = new ArrayDeque<>(seen);
        while (!next.isEmpty() && seen.size() < OPEN) {
            BlockPos p = next.poll();
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (level.hasChunkAt(q) && open(level, q) && seen.add(q)) next.add(q);
            }
        }
        return seen.size();
    }
}

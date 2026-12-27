package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.LowTribeRules;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds the camps of {@link LowTribes}: on a stretch of seabed levelled and graded for it, or in a hall dug out of the
 * rock, with the way in dug through to the nearest cave. The first look is only a look: a place that turns out not to
 * fit is left as it was.
 */
final class LowCampBuilder {
    private LowCampBuilder() {}

    private static final BlockState WATER = Blocks.WATER.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();
    private static final int FLAGS = Block.UPDATE_CLIENTS;

    /** Builds this tribe's camp with its floor at about {@code floor}, and gives its Totem's lower half. Empty, with nothing touched, if it can't stand there. */
    static Optional<BlockPos> build(ServerLevel level, RivalTribe r, int floor) {
        int turns = RivalCampBuilder.turns(r);
        CampPlan.Pos t = CampPlan.totem(turns);
        BlockPos fire = new BlockPos(r.camp().x() - t.x(), floor, r.camp().z() - t.z());
        boolean sea = r.dwelling() == Dwelling.WATER;
        if (sea) {
            Optional<BlockPos> bed = seabed(level, fire);
            if (bed.isEmpty()) return Optional.empty();
            fire = bed.get();
            level(level, fire);
        } else {
            if (!r.dwelling().equals(Dwelling.UNDERGROUND) || !rock(level, fire)) return Optional.empty();
            Optional<BlockPos> out = cave(level, fire, turns);
            if (out.isEmpty()) return Optional.empty();
            hall(level, fire, turns);
            way(level, at(fire, LowTribeRules.WAY_OUT, turns), out.get());
        }
        stamp(level, fire, plan(r), sea);
        if (sea) BubbleColumnBlock.updateColumn(level, fire.above(2), level.getBlockState(fire.above()));
        Rivals.stockLow(level, fire.above(), CampPlan.REACH, r.seed(), sea);
        return Optional.of(at(fire, new CampPlan.Pos(CampPlan.TOTEM[0], CampPlan.TOTEM[1], CampPlan.TOTEM[2]), turns));
    }

    /** The blocks of this tribe's camp, from the ground under its hearth. */
    static Map<CampPlan.Pos, String> plan(RivalTribe r) {
        return CampPlan.turned(CampPlan.low(r.dwelling(), CampPlan.colour(r.index()), (int) r.seed(), RivalKind.ofIndex(r.index())), RivalCampBuilder.turns(r));
    }

    private static BlockPos at(BlockPos fire, CampPlan.Pos p, int turns) {
        CampPlan.Pos q = CampPlan.turned(p, turns);
        return fire.offset(q.x(), q.y(), q.z());
    }

    /** Something somebody built, or that the world did: a wreck, a ruin, a monument, a mine. No camp goes over it. */
    private static boolean kept(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return Rivals.built(level, p) || s.is(Blocks.PRISMARINE) || s.is(Blocks.PRISMARINE_BRICKS) || s.is(Blocks.DARK_PRISMARINE) || s.is(BlockTags.STONE_BRICKS)
                || s.is(Blocks.DEEPSLATE_TILES) || s.is(Blocks.DEEPSLATE_BRICKS) || s.is(Blocks.REINFORCED_DEEPSLATE) || s.is(Blocks.SCULK) || s.is(BlockTags.LOGS);
    }

    private static boolean kept(ServerLevel level, BlockPos fire, int reach, int up) {
        for (BlockPos p : BlockPos.betweenClosed(fire.offset(-reach, 0, -reach), fire.offset(reach, up, reach))) if (kept(level, p)) return true;
        return false;
    }

    // ---- the sea ------------------------------------------------------------------------------------------------

    private static int bed(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
    }

    /** The first free block over the water here, or over its ice. */
    private static int surface(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    /** The hearth's place on the real seabed here, if there is water enough over all of it and it isn't too steep. */
    private static Optional<BlockPos> seabed(ServerLevel level, BlockPos fire) {
        List<Integer> beds = new ArrayList<>();
        int half = (int) LowTribeRules.FLOOR, sea = Integer.MAX_VALUE;
        for (int dx = -half; dx <= half; dx += 4) for (int dz = -half; dz <= half; dz += 4) {
            int x = fire.getX() + dx, z = fire.getZ() + dz, top = surface(level, x, z);
            if (!level.getFluidState(new BlockPos(x, top - 3, z)).is(FluidTags.WATER)) return Optional.empty();
            beds.add(bed(level, x, z));
            sea = Math.min(sea, top);
        }
        beds.sort(null);
        int floor = beds.get(beds.size() / 2);
        DwellSites.Need need = DwellSites.Need.CAMP;
        if (sea - floor < need.room() + DwellSites.OVER || beds.get(beds.size() - 1) - beds.get(0) > need.steep() + 4) return Optional.empty();
        BlockPos at = new BlockPos(fire.getX(), floor, fire.getZ());
        return kept(level, at.below(3), half + LowTribeRules.TAPER, LowTribeRules.OPEN_WATER) ? Optional.empty() : Optional.of(at);
    }

    /** Levels the seabed for a camp, with a slope of sand round it. What grew there goes. */
    private static void level(ServerLevel level, BlockPos fire) {
        int out = (int) LowTribeRules.FLOOR + LowTribeRules.TAPER;
        for (int dx = -out; dx <= out; dx++) for (int dz = -out; dz <= out; dz++) {
            int d = (int) Math.ceil(Math.hypot(dx, dz) - LowTribeRules.FLOOR);
            int x = fire.getX() + dx, z = fire.getZ() + dz;
            if (d > LowTribeRules.TAPER || !level.isLoaded(new BlockPos(x, fire.getY(), z))) continue;
            int bed = bed(level, x, z), sea = surface(level, x, z), to = RivalCityLayout.taperHeight(fire.getY(), bed, d, LowTribeRules.TAPER);
            if (d > 0 && to == bed) continue;
            BlockState sand = level.getBlockState(new BlockPos(x, bed, z));
            if (!sand.is(BlockTags.SAND) && !sand.is(Blocks.GRAVEL)) sand = Blocks.SAND.defaultBlockState();
            for (int y = Math.min(bed, to); y <= to; y++) level.setBlock(new BlockPos(x, y, z), y < to - 2 ? Blocks.SANDSTONE.defaultBlockState() : sand, FLAGS);
            for (int y = to + 1; y < sea - 1 && y <= Math.max(bed, to + LowTribeRules.OPEN_WATER); y++) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.getBlockState(p).is(Blocks.WATER)) level.setBlock(p, WATER, FLAGS);
            }
        }
    }

    // ---- the rock -----------------------------------------------------------------------------------------------

    /** Whether the hall may be dug here: rock enough over all of it, and nothing in it that anybody made. */
    private static boolean rock(ServerLevel level, BlockPos fire) {
        int half = (int) LowTribeRules.FLOOR + 2, top = fire.getY() + DwellSites.Need.CAMP.room();
        for (int dx = -half; dx <= half; dx += 4) for (int dz = -half; dz <= half; dz += 4)
            if (bed(level, fire.getX() + dx, fire.getZ() + dz) < top + DwellSites.ROOF / 2) return false;
        return fire.getY() > level.getMinBuildHeight() + 8 && !kept(level, fire.below(), half + 2, DwellSites.Need.CAMP.room());
    }

    private static BlockState stone(BlockPos p) {
        return p.getY() > 0 ? Blocks.STONE.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState();
    }

    /** Open to walk in: nothing solid and nothing wet. */
    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getFluidState(p).isEmpty() && level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private static boolean cavern(ServerLevel level, BlockPos p) {
        if (!open(level, p) || !open(level, p.above()) || !level.getBlockState(p.below()).isSolid()) return false;
        int free = 0; // a cave and not a crack
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 0, -2), p.offset(2, 2, 2))) if (open(level, q)) free++;
        return free >= 40;
    }

    /** The nearest floor of a cave that a way can be dug to from this camp's gate, on the gate's side. */
    private static Optional<BlockPos> cave(ServerLevel level, BlockPos fire, int turns) {
        CampPlan.Pos g = LowTribeRules.WAY_OUT;
        BlockPos gate = at(fire, g, turns), best = null;
        int reach = LowTribeRules.WAY_REACH, least = Integer.MAX_VALUE;
        for (int on = 0; on <= reach; on++) for (int side = -(reach - on); side <= reach - on; side++) {
            BlockPos there = at(fire, new CampPlan.Pos(side, g.y(), g.z() + on), turns);
            if (!level.isLoaded(there)) continue;
            int far = on + Math.abs(side), rise = Math.min(LowTribeRules.WAY_RISE, far); // a step at a time
            for (int up = -rise; up <= rise; up++) {
                int cost = far + Math.abs(up);
                if (cost < least && cavern(level, there.above(up))) {
                    least = cost;
                    best = there.above(up).immutable();
                }
            }
        }
        return best == null || !level.isLoaded(gate) ? Optional.empty() : Optional.of(best);
    }

    /** Digs the hall and mends its walls and floor. Water, lava, sand and gravel round it are stopped up. */
    private static void hall(ServerLevel level, BlockPos fire, int turns) {
        int far = 18, high = DwellSites.Need.CAMP.room();
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            int tall = LowTribeRules.hall(x, z);
            boolean wall = LowTribeRules.wall(x, z);
            for (int y = -1; y <= high; y++) {
                BlockPos p = at(fire, new CampPlan.Pos(x, y, z), turns);
                BlockState s = level.getBlockState(p);
                if (s.getDestroySpeed(level, p) < 0) continue;
                if (tall > 0 && y > 0 && y <= tall) {
                    if (!s.isAir()) level.setBlock(p, AIR, FLAGS);
                } else if (!s.getFluidState().isEmpty() || s.getBlock() instanceof FallingBlock || (wall || tall > 0 && y <= 0) && !s.isCollisionShapeFullBlock(level, p)) level.setBlock(p, stone(p), FLAGS);
            }
            if (tall > 0) for (int y = -2; y >= -10; y--) { // over a deeper cave the floor stands on rock
                BlockPos p = at(fire, new CampPlan.Pos(x, y, z), turns);
                if (level.getBlockState(p).isSolid()) break;
                level.setBlock(p, stone(p), FLAGS);
            }
        }
    }

    /** Digs a way three wide from the gate to a cave's floor, going up or down a step at a time. */
    private static void way(ServerLevel level, BlockPos from, BlockPos to) {
        BlockPos p = from;
        dig(level, p);
        while (p.getX() != to.getX() || p.getZ() != to.getZ()) {
            int dx = to.getX() - p.getX(), dz = to.getZ() - p.getZ();
            p = Math.abs(dx) > Math.abs(dz) ? p.offset(Integer.signum(dx), 0, 0) : p.offset(0, 0, Integer.signum(dz));
            p = p.above(Integer.signum(to.getY() - p.getY()));
            dig(level, p);
        }
    }

    private static void dig(ServerLevel level, BlockPos p) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 4; y++) {
            BlockPos q = p.offset(x, y, z);
            BlockState s = level.getBlockState(q);
            if (s.getDestroySpeed(level, q) < 0 || kept(level, q)) continue;
            boolean in = Math.abs(x) < 2 && Math.abs(z) < 2 && y >= 0 && y < 4;
            if (in) {
                if (!s.isAir()) level.setBlock(q, AIR, FLAGS);
            } else if (!s.getFluidState().isEmpty() || s.getBlock() instanceof FallingBlock || x == 0 && z == 0 && y < 0 && !s.isSolid()) level.setBlock(q, stone(q), FLAGS);
        }
    }

    // ---- the camp -----------------------------------------------------------------------------------------------

    /** Things that need the block under or behind them there first. */
    private static boolean last(String block) {
        return RivalCampBuilder.hangs(block) || block.contains("kelp_plant") || block.endsWith(":kelp") || block.contains("seagrass") || block.contains("coral_fan") || block.contains("_coral[")
                || block.contains("pickle") || block.contains("dripstone[") || block.contains("pointed_dripstone") || block.contains("skull") || block.endsWith("red_mushroom")
                || block.endsWith("brown_mushroom") || block.contains("grub_nest") || block.contains("shell_bed");
    }

    private static void stamp(ServerLevel level, BlockPos fire, Map<CampPlan.Pos, String> plan, boolean sea) {
        List<Map.Entry<CampPlan.Pos, String>> all = new ArrayList<>(plan.entrySet());
        all.sort(Comparator.comparing((Map.Entry<CampPlan.Pos, String> e) -> last(e.getValue())).thenComparing(e -> e.getKey().y()));
        for (var e : all) {
            BlockPos at = fire.offset(e.getKey().x(), e.getKey().y(), e.getKey().z());
            Optional<BlockState> s = Building.stateOf(e.getValue());
            if (s.isEmpty() || !level.isLoaded(at) || level.getBlockState(at).getDestroySpeed(level, at) < 0 && level.getFluidState(at).isEmpty()) continue;
            BlockState want = s.get();
            if (sea) {
                if (want.isAir()) want = WATER;
                if (want.hasProperty(BlockStateProperties.WATERLOGGED)) want = want.setValue(BlockStateProperties.WATERLOGGED, true);
                if (want.is(Blocks.KELP)) want = want.setValue(GrowingPlantHeadBlock.AGE, GrowingPlantHeadBlock.MAX_AGE); // as tall as it was planted
            }
            level.setBlock(at, last(e.getValue()) ? want : Block.updateFromNeighbourShapes(want, level, at), FLAGS);
        }
    }
}

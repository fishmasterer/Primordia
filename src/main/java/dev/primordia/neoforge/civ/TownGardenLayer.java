package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownGardens;
import dev.primordia.core.claim.Claimant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;

/**
 * The citizens plant the town's empty wards ({@link TownGardens}): every 5 seconds a few cells of an open crop
 * field, on grass or dirt level with the Hall's ground, or with the ward the citizens levelled. A channel cell takes water only where it can't spill. A ward
 * someone has built in is left alone, and a building placed later clears what grows there.
 */
public final class TownGardenLayer {
    private TownGardenLayer() {}

    static void plant(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) plantFor(server, t, TownGardens.CELLS_PER_PASS);
    }

    /** Plants up to {@code budget} cells for one town; returns how many changed. */
    public static int plantFor(MinecraftServer server, Town town, int budget) {
        if (Towns.sizeState(server, town).citizens() == 0) return 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return 0;
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (var b : TownSavedData.get(server).buildings(town.id())) taken.addAll(b.plots());
        taken.addAll(HallGround.campPlots(server, town));
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int done = 0;
        for (TownGardens.Cell c : TownGardens.cells(Towns.size(server, town).rings, taken)) {
            if (done >= budget) break;
            if (!TownGroundLayer.ready(server, town, Math.max(Math.abs(c.x()), Math.abs(c.z())) + 1)) continue;
            BlockPos ground = new BlockPos(hall.getX() + c.x(), TownGroundLayer.floor(server, level, town, c.x(), c.z(), hall.getY()) - 1, hall.getZ() + c.z());
            if (!level.hasChunkAt(ground) || !TownWallLayer.ours(server, level, ground, land)) continue;
            if (plantOne(level, ground, c)) done++;
        }
        return done;
    }

    /** Tills and sows (or floods) one cell at {@code ground} if it is open ground; returns whether anything changed. */
    public static boolean plantOne(ServerLevel level, BlockPos ground, TownGardens.Cell c) {
        BlockState here = level.getBlockState(ground), above = level.getBlockState(ground.above());
        if (!TownGardens.tills(TownWallLayer.id(here))) return false;
        if (!above.isAir() && !(above.canBeReplaced() && above.getFluidState().isEmpty())) return false;
        if (c.water()) {
            if (!holdsWater(level, ground)) return false;
            if (!above.isAir()) level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(ground, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        level.setBlock(ground, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE), Block.UPDATE_ALL);
        BlockState crop = TownWallLayer.block("minecraft:" + c.crop());
        level.setBlock(ground.above(), crop, Block.UPDATE_ALL);
        return true;
    }

    /** Water stays put: solid under it and on every side, or water or farmland beside it. */
    static boolean holdsWater(ServerLevel level, BlockPos at) {
        if (!level.getBlockState(at.below()).isSolid()) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(at.relative(d));
            if (!s.isSolid() && !s.is(Blocks.WATER) && !s.is(Blocks.FARMLAND)) return false;
        }
        return true;
    }
}

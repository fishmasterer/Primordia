package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

/**
 * The citizens lay the town's streets ({@link TownStreets}): every 5 seconds, a few avenue and street blocks on the
 * town's own land turn to the size's surface, nearest the Hall first. Only natural ground and lower streets change, so
 * a player's own paving and buildings are left alone.
 */
public final class TownStreetLayer {
    private TownStreetLayer() {}

    static void lay(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) layFor(server, t, TownStreets.BLOCKS_PER_PASS);
    }

    /** Lays up to {@code budget} blocks for one town; returns how many went down. */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        int citizens = Towns.sizeState(server, town).citizens();
        if (citizens == 0) return 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return 0;
        CitySize size = Towns.size(server, town);
        int tier = TownStreets.tier(size);
        Block surface = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(TownStreets.block(tier)));
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        int laid = 0;
        List<int[]> cells = TownStreets.cells(size.rings);
        for (int[] c : cells) {
            if (laid >= budget) break;
            int x = hall.getX() + c[0], z = hall.getZ() + c[1];
            if (!level.hasChunkAt(new BlockPos(x, hall.getY(), z))) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            BlockPos at = new BlockPos(x, top, z);
            if (Math.abs(top - (hall.getY() - 1)) > TownStreets.MAX_STEP) continue;
            BlockState had = level.getBlockState(at);
            if (!TownStreets.replaces(BuiltInRegistries.BLOCK.getKey(had.getBlock()).toString(), tier)) continue;
            if (Claims.ownerAt(server, level.dimension(), at).filter(land::equals).isEmpty()) continue;
            BlockPos above = at.above();
            BlockState up = level.getBlockState(above);
            if (!up.isAir() && !up.canBeReplaced()) continue;
            if (!up.isAir()) level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(at, surface.defaultBlockState());
            laid++;
        }
        return laid;
    }
}

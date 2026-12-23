package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The citizens put up the town's wall ({@link TownWall}): every 5 seconds a few columns, the gates first and out to
 * the corners, level with the Hall's ground. A dip under the wall is filled, a low rise cut into; a hill or a pit is
 * gone round, and a player's own blocks are never taken. When the town grows, the smaller edge's leftovers come down
 * as the bigger one goes up. Someone else's claimed land is left alone.
 */
public final class TownWallLayer {
    private TownWallLayer() {}

    static void lay(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) layFor(server, t, TownWall.COLUMNS_PER_PASS);
    }

    /** The plan of a town's wall, its columns, its leftovers and what smaller walls put where: kept per wood and size. */
    record Work(List<TownWall.Column> columns, List<TownWall.Spot> outgrown, Map<Long, List<String>> earlier) {}

    private static final Map<String, Work> WORK = new HashMap<>();

    /** The work for a palette at a size, with every other look's wall in this biome as something it may replace. */
    static Work work(String palette, List<String> others, CitySize size) {
        return WORK.computeIfAbsent(palette + "/" + size, k -> {
            CityKit kit = TownWall.kit(palette);
            List<CityKit> before = others.stream().map(TownWall::kit).toList();
            CityBuilder.Plan plan = TownWall.plan(kit, size);
            return new Work(TownWall.columns(plan), TownWall.outgrown(kit, size, before), TownWall.earlier(kit, size, before));
        });
    }

    /** Puts up to {@code budget} columns of one town's wall (and takes down what it outgrew); returns how many changed. */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        if (Towns.sizeState(server, town).citizens() == 0) return 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return 0;
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        if (!level.hasChunkAt(hall)) return 0;
        List<String> others = new java.util.ArrayList<>();
        for (CityKit.Look l : CityKit.Look.values()) others.add(TownBuildings.palette(level, hall, l));
        Work w = work(TownBuildings.palette(server, town, level, hall), others, Towns.size(server, town));
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int ground = hall.getY() - 1, done = 0;
        for (TownWall.Spot s : w.outgrown()) {
            BlockPos at = new BlockPos(hall.getX() + s.x(), ground + s.y(), hall.getZ() + s.z());
            if (!level.hasChunkAt(at) || !ours(server, level, at, land)) continue;
            if (id(level.getBlockState(at)).equals(Blueprint.blockId(s.block())))
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (TownWall.Column c : w.columns()) {
            if (done >= budget) break;
            BlockPos base = new BlockPos(hall.getX() + c.x(), ground, hall.getZ() + c.z());
            if (!level.hasChunkAt(base) || !ours(server, level, base, land)) continue;
            if (layColumn(level, base, c, w.earlier())) done++;
        }
        return done;
    }

    /** Whether the town's wall stands: most of the columns it may build here are up. Its chunks have to be loaded, or what was {@code before} holds. */
    static boolean stands(MinecraftServer server, Town town, boolean before) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        if (level == null || !level.hasChunkAt(hall)) return before;
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int ground = hall.getY() - 1, may = 0, up = 0;
        for (TownWall.Column c : work(TownBuildings.palette(server, town, level, hall), List.of(), Towns.size(server, town)).columns()) {
            BlockPos base = new BlockPos(hall.getX() + c.x(), ground, hall.getZ() + c.z());
            if (!level.hasChunkAt(base)) return before;
            if (!ours(server, level, base, land) || !TownWall.buildsOn(groundAt(level, base.getX(), base.getZ(), ground))) continue;
            may++;
            if (c.spots().stream().allMatch(s -> TownWall.isAir(s.block()) || Building.matches(level, base.above(s.y()), s.block()))) up++;
        }
        return may > 0 && up >= may * 0.8;
    }

    /** Whether a spot is the town's to build on: its own land or no one's. */
    static boolean ours(MinecraftServer server, ServerLevel level, BlockPos at, Claimant land) {
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), at);
        return owner.isEmpty() || owner.get().equals(land);
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    static BlockState block(String id) {
        return Building.stateOf(id).orElse(Blocks.AIR.defaultBlockState());
    }

    /** The column's ground, relative to the Hall's: the top solid block that isn't a plant, leaves or a tree. */
    static int groundAt(ServerLevel level, int x, int z, int hallGround) {
        int top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, hallGround + TownWall.MAX_RISE + 8);
        for (int y = top; y >= hallGround - TownWall.MAX_DIP - 1; y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || (s.canBeReplaced() && s.getFluidState().isEmpty())) continue;
            return y - hallGround;
        }
        return -TownWall.MAX_DIP - 1;
    }

    /** Puts up one column if it needs it; returns whether anything changed. */
    public static boolean layColumn(ServerLevel level, BlockPos base, TownWall.Column c, Map<Long, List<String>> earlier) {
        int g = groundAt(level, base.getX(), base.getZ(), base.getY());
        if (!TownWall.buildsOn(g)) return false;
        boolean changed = false;
        // Fill a dip up to the Hall's ground under the wall (a gate's paving is the ground layer itself).
        for (int y = g + 1; y < c.bottom(); y++) {
            BlockPos at = base.above(y);
            BlockState have = level.getBlockState(at);
            if (have.canBeReplaced()) {
                level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                changed = true;
            }
        }
        for (TownWall.Spot s : c.spots()) {
            BlockPos at = base.above(s.y());
            if (Building.matches(level, at, s.block())) continue;
            BlockState have = level.getBlockState(at);
            List<String> before = earlier.get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z()));
            if (!TownWall.mayReplace(id(have), have.canBeReplaced(), before)) continue;
            if (TownWall.isAir(s.block())) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            } else {
                Optional<BlockState> want = Building.stateOf(s.block());
                if (want.isEmpty()) continue;
                level.setBlock(at, want.get(), Block.UPDATE_CLIENTS);
            }
            changed = true;
        }
        return changed;
    }
}

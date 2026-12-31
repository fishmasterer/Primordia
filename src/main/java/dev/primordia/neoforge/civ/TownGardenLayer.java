package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownGardens;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.civ.vehicle.Pads;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlockEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The citizens plant the town's empty wards ({@link TownGardens}): every 5 seconds a few cells of an open crop
 * field, or from town level 3 pieces of a garden, an orchard or a yard, on grass or dirt level with the Hall's ground, or with the ward the citizens levelled. A channel cell takes water only where it can't spill. A ward
 * someone has built in is left alone, and so is one that builders are at work in or that a Vehicle Workshop's pad reaches into
 * ({@link #sites}); a building placed later clears what grows there.
 */
public final class TownGardenLayer {
    private TownGardenLayer() {}

    static void plant(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) {
            int[] at = {FROM.get().getOrDefault(t.id(), 0)};
            plantFor(server, t, TownGardens.CELLS_PER_PASS, at, LOOK);
            FROM.get().put(t.id(), at[0]);
        }
    }

    /** The most wards looked at in a pass: a Capital's take several, so that no tick is long. */
    private static final int LOOK = 24;
    /** The ward each town's next pass starts at. */
    private static final ServerScoped<Map<UUID, Integer>> FROM = ServerScoped.of(HashMap::new); // memory-only: they start from the first again

    /** Plants up to {@code budget} cells for one town; returns how many changed. */
    public static int plantFor(MinecraftServer server, Town town, int budget) {
        return plantFor(server, town, budget, new int[] {0}, Integer.MAX_VALUE);
    }

    /** As above, on {@code look} wards from {@code from[0]} on, where the next pass's first is put: 0 after the last. */
    private static int plantFor(MinecraftServer server, Town town, int budget, int[] from, int look) {
        int first = from[0];
        from[0] = 0;
        if (Towns.sizeState(server, town).citizens() == 0) return 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return 0;
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (var b : TownSavedData.get(server).buildings(town.id())) taken.addAll(b.plots());
        taken.addAll(HallGround.campPlots(server, town));
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        List<int[]> sites = sites(server, level, hall);
        int done = 0;
        List<List<CityPlan.Plot>> wards = TownGardens.wards(Towns.size(server, town).rings);
        for (int i = first; i < wards.size(); i++) {
            if (done >= budget || i - first >= look) {
                from[0] = done >= budget ? i - 1 : i; // the last one may want more
                break;
            }
            List<CityPlan.Plot> ward = wards.get(i);
            if (!TownGardens.empty(ward, taken) || sites.stream().anyMatch(s -> TownGardens.touches(ward, s[0], s[1], s[2], s[3])) || !padless(level, hall, ward)) continue;
            TownGardens.Look as = TownGardens.look(ward.get(0), town.level());
            done += as == TownGardens.Look.FIELD ? field(server, level, town, hall, land, ward, budget - done) : garden(server, level, town, hall, land, ward, as, budget - done);
        }
        return done;
    }

    /** The ground builders are at work on, whoever they build for, as boxes from the Hall: what a player or a tribe has planned stands on no plot. */
    private static List<int[]> sites(MinecraftServer server, ServerLevel level, BlockPos hall) {
        String dim = level.dimension().location().toString();
        int reach = CityPlan.edge(CityPlan.MAX_RINGS) + 64; // no blueprint is wider
        List<int[]> out = new ArrayList<>();
        for (WorkOrder o : WorkData.get(server).board().all()) {
            if (!o.status().open() || !o.dimension().equals(dim) || Math.abs(o.x() - hall.getX()) > reach || Math.abs(o.z() - hall.getZ()) > reach) continue;
            Blueprints.get(o.blueprint()).ifPresent(bp -> {
                BlockPos[] b = Building.bounds(bp, new BlockPos(o.x(), o.y(), o.z()), o.turns());
                out.add(new int[] {b[0].getX() - hall.getX(), b[0].getZ() - hall.getZ(), b[1].getX() - hall.getX(), b[1].getZ() - hall.getZ()});
            });
        }
        return out;
    }

    /** Whether no Vehicle Workshop's pad reaches into a ward. Not known, so false, while land it could stand on isn't loaded. */
    private static boolean padless(ServerLevel level, BlockPos hall, List<CityPlan.Plot> ward) {
        int far = VehiclePad.LONG, x = hall.getX() + ward.get(0).wardMin()[0], z = hall.getZ() + ward.get(0).wardMin()[1], side = 2 * CityPlan.PLOT - 1;
        for (int cx = x - far >> 4; cx <= x + side + far >> 4; cx++) for (int cz = z - far >> 4; cz <= z + side + far >> 4; cz++) {
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            if (c == null) return false;
            for (BlockEntity be : c.getBlockEntities().values()) {
                if (!(be instanceof VehicleWorkshopBlockEntity)) continue;
                AABB pad = Pads.box(Pads.of(level, be.getBlockPos())).minmax(new AABB(be.getBlockPos()));
                if (TownGardens.touches(ward, (int) pad.minX - hall.getX(), (int) pad.minZ - hall.getZ(), (int) pad.maxX - 1 - hall.getX(), (int) pad.maxZ - 1 - hall.getZ())) return false;
            }
        }
        return true;
    }

    /** Lays up to {@code budget} blocks of a ward's garden, orchard or yard, one whole piece after the other. */
    private static int garden(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Claimant land, List<CityPlan.Plot> ward, TownGardens.Look look, int budget) {
        int done = 0;
        for (TownGardens.Piece p : TownGardens.pieces(ward, look)) {
            if (done >= budget) break;
            if (!TownGroundLayer.ready(server, town, Math.max(Math.abs(p.x()), Math.abs(p.z())) + 1)) continue;
            BlockPos ground = new BlockPos(hall.getX() + p.x(), TownGroundLayer.floor(server, level, town, p.x(), p.z(), hall.getY()) - 1, hall.getZ() + p.z());
            if (!level.hasChunksAt(ground.offset(-4, 0, -4), ground.offset(4, 0, 4)) || !TownWallLayer.ours(server, level, ground, land)) continue;
            int row = p.z() - ward.get(0).wardMin()[1];
            done += lay(level, ground, p, row == TownGardens.CHANNELS[0] || row == TownGardens.CHANNELS[1]);
        }
        return done;
    }

    /**
     * Lays one piece at {@code ground} if there is only open ground or a field; returns the blocks changed. A tree is there while
     * its trunk is, whatever became of its leaves.
     *
     * @param channel whether a field's water ran here
     */
    public static int lay(ServerLevel level, BlockPos ground, TownGardens.Piece p, boolean channel) {
        List<Map.Entry<BlockPos, BlockState>> todo = new ArrayList<>();
        for (TownGardens.Spot s : p.spots()) {
            BlockPos at = ground.offset(s.dx(), s.dy(), s.dz());
            BlockState have = level.getBlockState(at), want = Building.stateOf(s.block()).orElse(null);
            if (want == null) return 0;
            if (have.is(want.getBlock())) continue;
            if (s.leaf()) {
                if (have.isAir()) todo.add(Map.entry(at, want));
                continue;
            }
            boolean free = s.dy() == 0 ? TownGardens.tills(TownWallLayer.id(have)) || have.is(Blocks.FARMLAND) || have.is(Blocks.DIRT_PATH) || channel && have.is(Blocks.WATER)
                    : have.isAir() || have.is(BlockTags.CROPS) || have.canBeReplaced() && have.getFluidState().isEmpty();
            if (!free || want.is(Blocks.WATER) && !holdsWater(level, at)) return 0;
            if (!want.getCollisionShape(level, at).isEmpty() && s.dy() > 0 && !level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) return 0;
            todo.add(Map.entry(at, want));
        }
        if (todo.stream().allMatch(e -> e.getValue().is(BlockTags.LEAVES) && !e.getValue().getValue(LeavesBlock.PERSISTENT))) return 0;
        BlockState over = level.getBlockState(ground.above());
        if (over.is(BlockTags.CROPS)) level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        for (var e : todo) level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_ALL);
        return todo.size();
    }

    private static int field(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Claimant land, List<CityPlan.Plot> ward, int budget) {
        int done = 0;
        for (TownGardens.Cell c : TownGardens.field(ward)) {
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

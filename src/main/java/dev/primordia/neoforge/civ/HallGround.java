package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The ground a town's Hall goes up on, 21 by 9 blocks north of the square, before it does: whose land it is, how steep, and
 * what stands there. A camp's huts often do, as the first Hall goes beside the Totem, so the citizens move those
 * themselves; anything a player built stays, and the player hears what it is and where.
 */
final class HallGround {
    private HallGround() {}

    enum Why {
        /** Part of it is someone else's land. */
        LAND("land"),
        /** Too high a rise or too deep a dip. */
        STEEP("steep"),
        /** Something a player built, or one of the town's own buildings. */
        BUILT("built"),
        /** One of the camp's huts, which the citizens can't move by themselves. */
        HUT("hut"),
        /** One of the camp's huts, which they are moving now. */
        MOVING("moving");

        final String id;

        Why(String id) { this.id = id; }
    }

    /** What is in the way and where. */
    record Blocked(Why why, String what, BlockPos at) {}

    /** Takes the Hall's ground into the town's land where nobody holds it; a chunk of it somebody else has is in the way. */
    static Optional<Blocked> unclaimed(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Claimant land) {
        for (int x : new int[] {CityGrid.HALL_X0, CityGrid.HALL_X1})
            for (int z : new int[] {CityGrid.HALL_Z0, CityGrid.HALL_Z1}) {
                BlockPos at = hall.offset(x, 0, z);
                if (TownDressLayer.ours(server, level, at, land)) continue;
                ChunkRef chunk = Claims.chunk(level.dimension(), at);
                if (Claims.claim(server, chunk, land, 0, town.leader()) != ClaimMap.Result.CLAIMED) return Optional.of(new Blocked(Why.LAND, "", at));
            }
        return Optional.empty();
    }

    /** What keeps the Hall from going up, if anything. The camp's huts are moved from here once nothing else is in the way. */
    static Optional<Blocked> blocked(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, TownDressLayer.Hall h) {
        Set<BlockPos> inWay = new LinkedHashSet<>();
        for (TownWall.Spot s : h.spots()) {
            BlockPos at = TownDressLayer.at(hall, s);
            if (!Building.matches(level, at, s.block()) && !TownDressLayer.may(level, at, s, h.earlier()) && !TownDressLayer.tree(level, at)) inWay.add(at.immutable());
        }
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town.id());
        List<HutPlan> huts = new ArrayList<>();
        if (!inWay.isEmpty() && tribe.isPresent())
            for (HutPlan hut : TribeRoles.work(server, tribe.get()).huts())
                if (WorkData.get(server).board().get(hut.order()).filter(o -> o.dimension().equals(town.hall().dim()) && inWay.removeAll(standing(level, o))).isPresent()) huts.add(hut);
        if (!inWay.isEmpty()) {
            BlockPos at = inWay.iterator().next();
            return Optional.of(new Blocked(Why.BUILT, name(server, level, town, at), at));
        }
        for (int x = CityGrid.HALL_X0; x <= CityGrid.HALL_X1; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) {
                int g = ground(level, hall.getX() + x, hall.getZ() + z, hall.getY() - 1);
                if (g < -TownDress.MAX_DIP || g > TownDress.MAX_RISE) return Optional.of(new Blocked(Why.STEEP, "", hall.offset(x, g - 1, z)));
            }
        if (huts.isEmpty()) return Optional.empty();
        HutPlan hut = huts.get(0);
        BlockPos was = WorkData.get(server).board().get(hut.order()).map(o -> new BlockPos(o.x(), o.y(), o.z())).orElse(hall);
        Optional<BlockPos> to = move(server, level, town, hall, tribe.get(), hut);
        return Optional.of(new Blocked(to.isPresent() ? Why.MOVING : Why.HUT, hut.kind().title(), to.orElse(was)));
    }

    /** The blocks of a hut that stand as its plan has them; one a player swapped for their own is the player's. */
    private static Set<BlockPos> standing(ServerLevel level, WorkOrder o) {
        Set<BlockPos> out = new HashSet<>();
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return out;
        for (Blueprint.Placement p : Building.steps(bp.get(), o.turns())) {
            if (p.isAir()) continue;
            BlockPos at = Building.posOf(o, p);
            if (Building.stateOf(p.block()).filter(s -> level.getBlockState(at).is(s.getBlock())).isPresent()) out.add(at);
        }
        return out;
    }

    /** What stands at a spot, in words: the town's building there, or the block. */
    private static String name(MinecraftServer server, ServerLevel level, Town town, BlockPos at) {
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id()))
            if (WorkData.get(server).board().get(b.order()).filter(o -> TribeHuts.hutBlocks(o).contains(at)).isPresent()) return b.kind().displayName;
        return level.getBlockState(at).getBlock().getName().getString();
    }

    /** The natural ground of a column, relative to the ground under the Hall block, no further than the Hall can cope with and one more. */
    private static int ground(ServerLevel level, int x, int z, int hallGround) {
        int top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, hallGround + TownDress.MAX_RISE + 1);
        for (int y = top; y >= hallGround - TownDress.MAX_DIP; y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || (s.canBeReplaced() && s.getFluidState().isEmpty())) continue;
            if (y > hallGround && !TownStreets.natural(TownWallLayer.id(s)) && !TribeHuts.clearable(s)) continue; // built, not ground
            return y - hallGround;
        }
        return -TownDress.MAX_DIP - 1;
    }

    // ---- moving a hut -------------------------------------------------------------------------------------------------

    /** Moves a hut to a free plot of the city's outer wards, the nearest to the Totem that takes it. Returns where, or empty if it can't be moved. */
    private static Optional<BlockPos> move(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Tribe tribe, HutPlan hut) {
        WorkOrder o = WorkData.get(server).board().get(hut.order()).orElseThrow();
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty() || !TribeHuts.movable(server, level, tribe, hut)) return Optional.empty();
        Set<CityPlan.Plot> taken = new HashSet<>();
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id())) taken.addAll(b.plots());
        List<CityPlan.Plot> plots = new ArrayList<>(CityPlan.plots(CitySize.values()[CitySize.values().length - 1].rings));
        plots.removeIf(p -> p.ring() < 2 || taken.contains(p));
        BlockPos totem = new BlockPos(tribe.totem().x(), hall.getY(), tribe.totem().z());
        plots.sort(Comparator.comparingDouble(p -> TownBuildings.origin(hall, p, hall.getY()).distSqr(totem)));
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        for (CityPlan.Plot p : plots) {
            BlockPos flat = TownBuildings.origin(hall, p, hall.getY());
            if (!level.hasChunkAt(flat)) continue;
            Optional<TownStreetLayer.Column> ground = TownStreetLayer.survey(level, flat.getX(), flat.getZ(), hall.getY());
            if (ground.isEmpty() || ground.get().water()) continue;
            BlockPos at = flat.atY(ground.get().top() + 1);
            if (TribeHuts.footprint(bp.get(), at, o.turns()).stream().allMatch(c -> TownDressLayer.ours(server, level, c, land))
                    && TribeHuts.fits(level, bp.get(), at, o.turns()) && TribeHuts.move(server, level, tribe, hut, at)) return Optional.of(at);
        }
        return Optional.empty();
    }
}

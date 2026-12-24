package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.money.Money;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicIntegerArray;

/** The server's half of {@link CivShots}: where the town is, where the player stands and what gets built. */
final class CivShotsWorld {
    private CivShotsWorld() {}

    private static final Logger LOG = LogUtils.getLogger();

    static Town town(ServerPlayer p) {
        return Towns.ledBy(p).orElseThrow();
    }

    static BlockPos hall(ServerPlayer p) {
        var h = town(p).hall();
        return new BlockPos(h.x(), h.y(), h.z());
    }

    static void openHall(ServerPlayer p) {
        if (p.serverLevel().getBlockEntity(hall(p)) instanceof TownHallBlockEntity be) Towns.openScreen(p, be);
        else LOG.warn("Shots: no Town Hall at {}", hall(p));
    }

    /** Stands the player at an offset from the Hall, looking back at a point over it. */
    static void look(ServerPlayer p, double dx, double up, double dz, double tx, double tup, double tz) {
        BlockPos h = hall(p);
        view(p, h.getX() + 0.5 + dx, h.getY() + up, h.getZ() + 0.5 + dz, h.getX() + 0.5 + tx, h.getY() + tup, h.getZ() + 0.5 + tz);
    }

    static void view(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        double dx = tx - x, dy = ty - y - p.getEyeHeight(), dz = tz - z;
        p.teleportTo(p.serverLevel(), x, y, z, (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    /** Trees off a plot, as a player would clear it: a trunk in the way refuses a building. */
    private static void fell(ServerLevel level, int x0, int z0) {
        for (int x = x0 - 1; x <= x0 + CityPlan.PLOT; x++) for (int z = z0 - 1; z <= z0 + CityPlan.PLOT; z++) {
            BlockPos.MutableBlockPos at = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, new BlockPos(x, 0, z)).mutable().move(0, -1, 0);
            for (int i = 0; i < 40; i++, at.move(0, -1, 0)) {
                var s = level.getBlockState(at);
                if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                else if (s.isSolidRender(level, at)) break;
            }
        }
    }

    static void build(ServerPlayer p, TownBuilding kind) {
        ServerLevel level = p.serverLevel();
        BlockPos h = hall(p);
        for (CityPlan.Plot plot : CityPlan.plots(Towns.size(p.server, town(p)).rings)) {
            if (TownSavedData.get(p.server).buildings(town(p).id()).stream().anyMatch(b -> b.plots().contains(plot))) continue;
            fell(level, h.getX() + plot.minX(), h.getZ() + plot.minZ());
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(h.getX() + plot.minX() + 3, 0, h.getZ() + plot.minZ() + 3));
            if (TownBuildings.place(p, level, kind, ground).isPresent()) {
                LOG.info("Shots: {} planned at {}", kind, ground);
                return;
            }
        }
        LOG.warn("Shots: nowhere to put a {}", kind);
    }

    static Optional<dev.primordia.core.civ.rival.RivalCity> city(ServerPlayer p, int n) {
        List<UUID> ring = RivalCities.ensureRing(p.server, town(p));
        return n < ring.size() ? RivalCityData.get(p.server).get(ring.get(n)) : Optional.empty();
    }

    static void money(ServerPlayer p, String when) {
        UUID t = town(p).id();
        LOG.info("Shots: money {}: purse {}, fund {}, log {}", when, Money.balance(p), Money.fund(p.server, t), Money.fundLog(p.server, t));
    }

    static void park(ServerPlayer p, VehicleStarter kind, int dx, int dz) {
        VehicleDesign d = VehicleDesign.framed(kind.layout(Vehicles.speciesLooks(p)));
        VehicleEntity v = Vehicles.spawn(p.serverLevel(), hall(p).offset(dx, 0, dz), d, town(p).id(), 0);
        if (v != null) VehicleSavedData.get(p.server).addVehicle(town(p).id(), v.getUUID(), d.name());
    }

    /** Whether each of the first two cities round the town stands. Written by the server's thread. */
    static final AtomicIntegerArray BUILT = new AtomicIntegerArray(2);

    /** Loads the ground of the first cities round the town with nobody there, so they are laid and built while other pictures are taken. */
    static void raiseCities(ServerPlayer p) {
        ServerLevel level = p.server.overworld();
        for (int n = 0; n < BUILT.length(); n++) {
            var c = city(p, n);
            if (BUILT.get(n) != 0 || c.isEmpty()) continue;
            int[] shown = RivalCityData.get(p.server).shown(c.get().id());
            if (c.get().placed() && RivalCityWorld.builtSize(shown).isPresent()) {
                LOG.info("Shots: city {} stands at {} {} {}", c.get().name(), c.get().x(), c.get().y(), c.get().z());
                BUILT.set(n, 1);
                continue;
            }
            // It may move to another site near by when the ground doesn't suit it.
            // A few chunks a pass: all at once held the server up for 20 seconds, and every screen came late.
            int left = 8;
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
                if (left > 0 && level.setChunkForced((c.get().x() >> 4) + x, (c.get().z() >> 4) + z, true)) left--;
        }
    }
}

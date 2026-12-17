package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.vehicle.CaravanRules;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import java.util.Optional;
import java.util.UUID;

/**
 * Crewed vehicle routes (caravan-design.md): drive a cargo vehicle of your town to a city on an open route and it
 * learns the road. Parked at your Market, its crew runs it at dawn: crates come from its hold first, and the route
 * carries 1 more a day (2 for a wagon or barge).
 */
public final class Caravans {
    private Caravans() {}

    static final String ROUTE = "PrimordiaCaravanRoute";

    /** Extra crates a day this vehicle carries on its route. */
    public static int extra(VehicleEntity v) {
        return CaravanRules.extra(v.stats().cargo(), v.design().has(dev.primordia.core.civ.vehicle.VehiclePart.CARGO_CRATE));
    }

    /** The route a vehicle knows, if any. */
    public static Optional<UUID> route(VehicleEntity v) {
        return v.getPersistentData().hasUUID(ROUTE) ? Optional.of(v.getPersistentData().getUUID(ROUTE)) : Optional.empty();
    }

    /** Whether a vehicle can carry a route at all: your town's, with a hold. */
    public static boolean hauler(VehicleEntity v, UUID town) {
        return town.equals(v.town()) && extra(v) > 0;
    }

    /**
     * A member arrives at a city on an open route riding one of the town's cargo vehicles: it learns that road (and
     * forgets any other). Returns whether it was newly assigned.
     */
    public static boolean arrived(ServerPlayer p, Town town, UUID city, String cityName) {
        if (!(p.getRootVehicle() instanceof VehicleEntity v) || !hauler(v, town.id())) return false;
        if (route(v).filter(city::equals).isPresent()) return false;
        v.getPersistentData().putUUID(ROUTE, city);
        int extra = extra(v);
        p.sendSystemMessage(Component.literal("Your " + v.design().name() + " knows the road to " + cityName + " now. Park it at your Market "
                + "with crates in its hold and its crew runs it each dawn: " + extra + " more crate" + (extra == 1 ? "" : "s")
                + " a day on that route.").withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** The town's vehicle crewing the route to {@code city} today: parked at a finished Market, empty, not in a refit. */
    public static Optional<VehicleEntity> parked(MinecraftServer server, Town town, UUID city) {
        ServerLevel level = server.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(town.hall().dim())));
        if (level == null) return Optional.empty();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        VehicleEntity best = null;
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id())) {
            if (b.kind() != TownBuilding.MARKET || !b.done()) continue;
            BlockPos o = TownBuildings.origin(hall, b.plot(), hall.getY());
            if (!level.isLoaded(o)) continue;
            for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(o).inflate(CaravanRules.PARK, 6, CaravanRules.PARK),
                    v -> v.isAlive() && hauler(v, town.id()) && !v.refitting() && !v.isVehicle() && route(v).filter(city::equals).isPresent()))
                if (best == null || v.stats().cargo() > best.stats().cargo()) best = v;
        }
        return Optional.ofNullable(best);
    }

    public static void forTestsAssign(VehicleEntity v, UUID city) {
        v.getPersistentData().putUUID(ROUTE, city);
    }
}

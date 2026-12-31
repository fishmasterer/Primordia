package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.AirRules;
import dev.primordia.core.civ.war.SiegeLock;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.war.PlayerSieges;
import dev.primordia.neoforge.civ.war.SiegeGround;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Which skies are shut to a vehicle of the air: a walled city or town keeps its own from everyone who isn't of it ({@link AirRules}). */
final class Skies {
    private Skies() {}

    /** Once a second for each vehicle a player flies (a crew looks about for itself, {@link Flier}): it hears of the skies near it, and its pilot of what they should know. */
    static void second(ServerLevel level, VehicleEntity v) {
        if (v.flies() == null || !(v.getControllingPassenger() instanceof ServerPlayer p)) return;
        List<AirRules.Shut> shut = near(level, v.town(), v.getX(), v.getZ());
        v.setShut(shut);
        if (v.aloft() && level.isThundering()) Notify.bar(p, Notify.Tone.DANGER, "civ.vehicles.storm");
        else if (v.aloft() && shut.stream().anyMatch(s -> AirRules.shut(List.of(s.grown(3)), v.getX(), v.getZ())))
            Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.shut_sky");
    }

    /** How far out a player's town of a size covers the ground, as {@link RivalCityLayout#footprint} has it for a rival's. */
    private static int reach(CitySize size) {
        return TownWall.half(TownWall.ring(size)) + 1;
    }

    /** The shut skies within sight of a place. */
    static List<AirRules.Shut> near(ServerLevel level, UUID town, double x, double z) {
        List<AirRules.Shut> out = new ArrayList<>();
        MinecraftServer server = level.getServer();
        for (RivalCity c : Vehicles.citiesNear(level, x, z, AirRules.BY_WALL + AirRules.LOOK, town))
            if (RivalCityLayout.Wall.of(c.size()) != RivalCityLayout.Wall.NONE)
                out.addAll(AirRules.over(c.x() + 0.5, c.z() + 0.5, c.ground().covers(c.size()), AirRules.BY_WALL));
        // While a city is under siege its locked ground is shut to everyone, those who hold it and those who besiege it too.
        for (RivalCity c : SiegeGround.near(level, x, z, SiegeLock.MARGIN + AirRules.LOOK))
            out.addAll(AirRules.over(c.x() + 0.5, c.z() + 0.5, c.ground().covers(c.size()), SiegeLock.MARGIN));
        String dim = level.dimension().location().toString();
        int far = reach(CitySize.CAPITAL) + AirRules.BY_WALL + AirRules.LOOK;
        for (Town t : TownSavedData.get(server).all()) {
            var h = t.hall();
            if (t.id().equals(town) || h == null || !h.dim().equals(dim) || Math.abs(x - h.x()) > far || Math.abs(z - h.z()) > far) continue;
            CitySize size = Towns.size(server, t);
            if (RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.NONE) continue;
            out.add(AirRules.over(h.x() + 0.5, h.z() + 0.5, reach(size),
                    town != null && PlayerSieges.active(server, t.id()).filter(a -> a.attacker().equals(town)).isPresent()));
        }
        return out;
    }
}

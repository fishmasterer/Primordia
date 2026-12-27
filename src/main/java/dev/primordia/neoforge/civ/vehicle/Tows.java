package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tow home: an empty, idle vehicle of the town is called back to its pad, and stands there after the time a walk would take, so
 * calling never beats driving. It comes from wherever it was last seen, loaded or not.
 */
public final class Tows {
    private Tows() {}

    /** A vehicle on its way: the Workshop whose pad it comes to, and the game time it is there. */
    public record Tow(GlobalPos workshop, long at) {}

    private static final int LOOK_EVERY = 20;
    /** How many looks a vehicle has to turn up where it was last seen. */
    private static final int LOOKS = 10;
    private static final ServerScoped<Map<UUID, Integer>> missed = ServerScoped.of(HashMap::new); // memory-only: looks for vehicles that are being loaded

    /** Calls a vehicle home, or to this Workshop if its own is gone. Returns why it can't be, or how long it takes in seconds. */
    static com.mojang.datafixers.util.Either<Integer, String> call(ServerPlayer p, BlockPos here, UUID town, @Nullable UUID which) {
        MinecraftServer server = p.server;
        VehicleSavedData data = VehicleSavedData.get(server);
        if (which == null || !data.fleet(town).containsKey(which)) return no("civ.vehicles.tow.gone");
        if (data.tow(which).isPresent()) return no("civ.vehicles.tow.already");
        VehicleEntity v = Vehicles.find(server, town, which);
        GlobalPos from = v != null ? GlobalPos.of(v.level().dimension(), v.blockPosition()) : data.seen(which).orElse(null);
        if (from == null) return no("civ.vehicles.tow.unknown");
        if (v != null && !idle(v)) return no("civ.vehicles.tow.busy");
        GlobalPos to = GlobalPos.of(p.level().dimension(), here.immutable());
        if (v != null) to = v.home().filter(h -> stands(server, h)).orElse(to);
        double away = !from.dimension().equals(to.dimension()) ? -1 : Math.sqrt(from.pos().distSqr(to.pos()));
        int ticks = VehiclePad.towTicks(away);
        data.setTow(which, new Tow(to, server.overworld().getGameTime() + ticks));
        return com.mojang.datafixers.util.Either.left(ticks / 20);
    }

    private static com.mojang.datafixers.util.Either<Integer, String> no(String key) {
        return com.mojang.datafixers.util.Either.right(Notify.text(key).getString());
    }

    private static boolean stands(MinecraftServer server, GlobalPos workshop) {
        ServerLevel level = server.getLevel(workshop.dimension());
        return level != null && level.getBlockState(workshop.pos()).is(Vehicles.WORKSHOP.get());
    }

    /** Whether nobody uses a vehicle: no rider, no crew's orders, no work on it, and no fight round it. */
    private static boolean idle(VehicleEntity v) {
        return !v.isVehicle() && !v.refitting() && !v.aloft() && v.sortie() == null && !v.diggers() && v.trip() == null && !KnockOuts.fighting((ServerLevel) v.level(), v);
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % LOOK_EVERY != 0) return;
        VehicleSavedData data = VehicleSavedData.get(server);
        data.tows().forEach((id, tow) -> {
            if (tow.at() > now) return;
            UUID town = data.townOf(id).orElse(null);
            VehicleEntity v = town == null ? null : Vehicles.find(server, town, id);
            if (v != null) {
                missed.get().remove(id);
                arrive(server, data, v, tow);
                return;
            }
            GlobalPos seen = data.seen(id).orElse(null);
            ServerLevel level = seen == null ? null : server.getLevel(seen.dimension());
            if (town != null && level != null && missed.get().merge(id, 1, Integer::sum) <= LOOKS) {
                Errands.hold(level, seen.pos());
                return;
            }
            missed.get().remove(id);
            data.setTow(id, null);
            if (town != null) tell(server, town, "civ.vehicles.tow.lost", data.fleet(town).get(id));
        });
    }

    private static void arrive(MinecraftServer server, VehicleSavedData data, VehicleEntity v, Tow tow) {
        ServerLevel to = server.getLevel(tow.workshop().dimension());
        if (!idle(v) || to == null) {
            data.setTow(v.getUUID(), null);
            tell(server, v.town(), "civ.vehicles.tow.off", v.design().name());
            return;
        }
        to.getChunk(tow.workshop().pos());
        if (!stands(server, tow.workshop())) {
            data.setTow(v.getUUID(), null);
            tell(server, v.town(), "civ.vehicles.tow.no_pad", v.design().name());
            return;
        }
        // While the pad is taken it waits where it is.
        if (!Pads.park(to, tow.workshop().pos(), v)) {
            if (tow.at() + LOOK_EVERY > server.overworld().getGameTime()) tell(server, v.town(), "civ.vehicles.tow.waits", v.design().name());
            return;
        }
        data.setTow(v.getUUID(), null);
        Vec3 at = tow.workshop().pos().getCenter();
        to.playSound(null, at.x, at.y, at.z, dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_CREAK.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 0.9f);
        tell(server, v.town(), "civ.vehicles.tow.home", v.design().name());
    }

    private static void tell(MinecraftServer server, UUID town, String key, Object... args) {
        Optional<Town> t = TownSavedData.get(server).get(town);
        t.ifPresent(x -> Notify.newsAll(server, RivalCities.members(server, x), Notify.Tone.NEWS, key, args));
    }

    /** Makes every tow due now (tests). */
    public static void forTestsArrive(MinecraftServer server) {
        VehicleSavedData data = VehicleSavedData.get(server);
        data.tows().forEach((id, t) -> data.setTow(id, new Tow(t.workshop(), 0)));
    }
}

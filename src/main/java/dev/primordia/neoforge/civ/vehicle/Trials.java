package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Try it: a copy of a design to drive for a minute round the pad before anything is paid. It belongs to nobody, carries nothing, does
 * no work, can't be hurt and is never saved. It is gone, and its driver back where they stood, when the minute is over, when
 * they get off, or past {@link VehiclePad#TRIAL_RANGE} blocks.
 */
public final class Trials {
    private Trials() {}

    private record Trial(VehicleEntity vehicle, VehiclePad pad, Vec3 back, float yaw, long until) {}

    /** By driver. Not {@code perPlayer}: whoever logs off is set down first. */
    private static final ServerScoped<Map<UUID, Trial>> trials = ServerScoped.of(HashMap::new); // memory-only: a trial is never saved

    /** Starts a trial, or says why not. */
    static Optional<MutableComponent> start(ServerPlayer p, BlockPos workshop, VehicleDesign d) {
        end(p);
        if (p.isPassenger()) return Optional.of(Notify.text("civ.vehicles.trial.get_off"));
        ServerLevel level = p.serverLevel();
        VehiclePad pad = Pads.of(level, workshop);
        Pads.Survey lies = Pads.survey(level, pad);
        VehicleEntity v = Vehicles.VEHICLE.get().create(level);
        if (v == null) return Optional.empty();
        v.setTrial();
        v.setDesign(d, null, true);
        float yaw = Pads.facing(level, workshop).toYRot();
        Vec3 at = Pads.spot(level, pad, lies.floor(), v.railCar());
        boolean taken = Pads.on(level, pad) != null || level.getBlockEntity(workshop) instanceof VehicleWorkshopBlockEntity be && be.building().isPresent();
        if (taken || !lies.clear()) {
            // Past the end of the pad, where the ground is level with it.
            VehiclePad.Column c = pad.at(VehiclePad.LONG + 6, 0);
            at = new Vec3(c.x() + 0.5, lies.floor(), c.z() + 0.5);
        }
        v.moveTo(at.x, at.y + 0.01, at.z, yaw, 0);
        if (!level.noCollision(v, v.getBoundingBox()) || taken && !level.noCollision(v, v.getBoundingBox().inflate(1, 0, 1)))
            return Optional.of(Notify.text(taken ? "civ.vehicles.trial.no_room_past" : "civ.vehicles.trial.no_room"));
        v.setYBodyRot(yaw);
        v.setYHeadRot(yaw);
        Trial t = new Trial(v, pad, p.position(), p.getYRot(), level.getGameTime() + VehiclePad.TRIAL_SECONDS * 20L);
        level.addFreshEntity(v);
        p.startRiding(v, true);
        trials.get().put(p.getUUID(), t);
        if (!VehicleRules.canDrive(d, dev.primordia.neoforge.form.Movement.drawnHeight(p))) Notify.bar(p, Notify.Tone.NEWS, "civ.vehicle_entity.too_heavy_for_pull");
        return Optional.empty();
    }

    static void tick(MinecraftServer server) {
        if (trials.get().isEmpty()) return;
        for (UUID id : List.copyOf(trials.get().keySet())) {
            Trial t = trials.get().get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) p = t.vehicle().getFirstPassenger() instanceof ServerPlayer rides ? rides : null;
            VehicleEntity v = t.vehicle();
            long left = t.until() - v.level().getGameTime();
            if (p == null) {
                trials.get().remove(id);
                v.discard();
            } else if (left <= 0 || v.isRemoved() || p.getVehicle() != v || t.pad().from(v.getX(), v.getZ()) > VehiclePad.TRIAL_RANGE) end(p);
            else if (left % 20 == 0 && left <= VehiclePad.TRIAL_SECONDS * 20 - 60) Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.trial.left", left / 20);
        }
    }

    /** Ends a player's trial, if they are on one. */
    static void end(ServerPlayer p) {
        Trial t = trials.get().remove(p.getUUID());
        if (t == null) return;
        boolean here = p.isAlive() && p.level() == t.vehicle().level() && (p.getVehicle() == t.vehicle() || !p.isPassenger());
        t.vehicle().ejectPassengers();
        t.vehicle().discard();
        if (!here) return;
        p.resetFallDistance();
        p.setDeltaMovement(Vec3.ZERO);
        p.moveTo(t.back().x, t.back().y, t.back().z, t.yaw(), p.getXRot());
        if (p.connection != null) p.connection.teleport(t.back().x, t.back().y, t.back().z, t.yaw(), p.getXRot());
        Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.trial.over");
    }

    static void endAll() {
        for (Trial t : List.copyOf(trials.get().values())) if (t.vehicle().getFirstPassenger() instanceof ServerPlayer p) end(p);
        trials.get().clear();
    }

    /** The vehicle a player tries now (tests). */
    public static Optional<VehicleEntity> forTestsTrying(ServerPlayer p) {
        return Optional.ofNullable(trials.get().get(p.getUUID())).map(Trial::vehicle);
    }
}

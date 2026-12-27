package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.Work;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A vehicle's pen: up to {@link Work#PEN_ROOM} animals or villagers, kept with the vehicle as the game saves them and drawn standing in it.
 * They come out as they went in. Nothing takes them with it: whatever ends the vehicle, or takes its pen off, lets them out first.
 */
public final class Pens {
    private Pens() {}

    /** The biggest that fits, in blocks. */
    private static final float WIDE = 1.5f, TALL = 2.4f;
    /** What the drawn ones don't need: it is all sent to everyone near. */
    private static final List<String> UNSEEN = List.of("Brain", "Offers", "Gossips", "attributes", "Inventory", "neoforge:attachments", "NeoForgeData", "ArmorDropChances", "HandDropChances", "UUID",
            "Passengers", "leash", "Items", "active_effects", "Motion", "Pos");

    /** The driver tapped the key: with anyone aboard they walk out, and else those that stand by get in. */
    public static void press(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        if (v.getDeltaMovement().horizontalDistanceSqr() > 0.0025) {
            Notify.bar(p, Notify.Tone.HINT, "civ.work.pen.stop");
            return;
        }
        if (!v.penned().isEmpty()) {
            int n = v.penned().size();
            boolean all = open(level, v);
            Notify.bar(p, all ? Notify.Tone.NOTE : Notify.Tone.DANGER, all ? "civ.work.pen.out" : "civ.work.pen.no_room", n - v.penned().size());
            return;
        }
        int n = 0;
        for (Mob m : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(Work.PEN_REACH), m -> may(level, v, p, m)).stream()
                .sorted(Comparator.comparingDouble(v::distanceToSqr)).limit(Work.PEN_ROOM).toList()) if (board(level, v, m)) n++;
        Notify.bar(p, n > 0 ? Notify.Tone.NOTE : Notify.Tone.HINT, n > 0 ? "civ.work.pen.in" : "civ.work.pen.none", n);
    }

    /** Whether this one may be taken aboard: an animal or a villager of the game's own that is nobody else's, on land where the driver may. */
    static boolean may(ServerLevel level, VehicleEntity v, ServerPlayer p, Mob m) {
        if (!m.isAlive() || m.isPassenger() || m.isVehicle() || m.getBbWidth() > WIDE || m.getBbHeight() > TALL || !m.getType().canSerialize()) return false;
        if (m.getClass() != Villager.class && !(m instanceof Animal && !(m instanceof dev.primordia.neoforge.entity.CreatureEntity))) return false;
        if (m instanceof OwnableEntity o && o.getOwnerUUID() != null && !o.getOwnerUUID().equals(p.getUUID())) return false;
        if (m.isLeashed() && m.getLeashHolder() instanceof net.minecraft.world.entity.player.Player who && who != p) return false;
        return Works.free(level, v, p, m.blockPosition()) && Claims.may(p, level.dimension(), m.blockPosition(), ClaimAction.HURT_ANIMALS) && !Claims.sheltered(p, m);
    }

    static boolean board(ServerLevel level, VehicleEntity v, Mob m) {
        if (v.penned().size() >= Work.PEN_ROOM) return false;
        if (m.isLeashed()) m.dropLeash(true, true);
        if (m instanceof Villager w && w.isSleeping()) w.stopSleeping();
        CompoundTag tag = new CompoundTag();
        if (!m.save(tag)) return false;
        level.playSound(null, m.blockPosition(), SoundEvents.WOOD_STEP, SoundSource.NEUTRAL, 1f, 0.9f);
        m.discard();
        v.penned().add(tag);
        show(v);
        return true;
    }

    /** Lets out all there is room for by the vehicle. Returns whether that was everyone. */
    static boolean open(ServerLevel level, VehicleEntity v) {
        ListTag in = v.penned();
        if (in.isEmpty()) return true;
        level.playSound(null, v.blockPosition(), SoundEvents.FENCE_GATE_OPEN, SoundSource.NEUTRAL, 1f, 1f);
        for (int i = in.size() - 1; i >= 0; i--) {
            Entity e = EntityType.create(in.getCompound(i), level).orElse(null);
            if (e == null) continue; // of a mod that is gone: kept, in case it comes back
            Vec3 at = beside(level, v, e).orElse(null);
            if (at == null) continue;
            in.remove(i);
            set(level, v, e, at);
        }
        show(v);
        return in.isEmpty();
    }

    /** The vehicle is no more, or has no pen now: everyone gets out, on top of it if need be. */
    static void spill(ServerLevel level, VehicleEntity v) {
        open(level, v);
        ListTag in = v.penned();
        for (int i = in.size() - 1; i >= 0; i--) {
            CompoundTag tag = in.getCompound(i);
            in.remove(i);
            EntityType.create(tag, level).ifPresent(e -> set(level, v, e, v.position().add(0, 0.5, 0)));
        }
        show(v);
    }

    private static void set(ServerLevel level, VehicleEntity v, Entity e, Vec3 at) {
        e.moveTo(at.x, at.y, at.z, v.getYRot() + 180, 0);
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0;
        if (level.getEntity(e.getUUID()) != null) e.setUUID(net.minecraft.util.Mth.createInsecureUUID(level.random));
        level.addFreshEntity(e);
    }

    /** Ground to stand on by the vehicle: behind it first, then at its sides and ahead. */
    private static Optional<Vec3> beside(ServerLevel level, VehicleEntity v, Entity e) {
        double yaw = Math.toRadians(v.getYRot()), side = v.getBbWidth() / 2 + 1, back = v.length()[0] - 1, front = v.length()[1] + 1;
        double[][] places = {{0, back}, {-1, back}, {1, back}, {0, back - 1.2}, {-side, 0}, {side, 0}, {-side, back / 2}, {side, back / 2}, {-side, front / 2}, {side, front / 2}, {0, front}, {-1, front}, {1, front}};
        for (double[] at : places) {
            double x = v.getX() + at[0] * Math.cos(yaw) - at[1] * Math.sin(yaw), z = v.getZ() + at[0] * Math.sin(yaw) + at[1] * Math.cos(yaw);
            for (int up : new int[]{0, 1, -1, -2, 2}) {
                double y = level.getBlockFloorHeight(BlockPos.containing(x, v.getY() + up + 0.1, z));
                if (!net.minecraft.world.entity.vehicle.DismountHelper.isBlockFloorValid(y)) continue;
                double stand = Math.floor(v.getY() + up + 0.1) + y;
                Vec3 to = new Vec3(x, stand, z);
                if (level.noCollision(e, e.getDimensions(e.getPose()).makeBoundingBox(to).deflate(1e-3)) && level.getFluidState(BlockPos.containing(to)).isEmpty()) return Optional.of(to);
            }
        }
        return Optional.empty();
    }

    /** Sends everyone near who stands in it. */
    static void show(VehicleEntity v) {
        ListTag seen = new ListTag();
        for (Tag t : v.penned()) {
            CompoundTag c = ((CompoundTag) t).copy();
            UNSEEN.forEach(c::remove);
            seen.add(c);
        }
        CompoundTag all = new CompoundTag();
        if (!seen.isEmpty()) all.put("In", seen);
        v.showPenned(all);
    }
}

package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.ShipLayout;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Turrets (parts-and-flight.md section 3): hardpoints that fire by themselves at the ship's mark, for ships whose crew have
 * other work. The mark is what a crew weapon last hit or locked, for {@link Combat#MARK_TICKS}, or what the gunner looks at.
 * Spore's ships have no turrets: the pilot fires one tool at a time. Ours never choose a target of their own, so nothing
 * aboard ever starts a fight.
 */
public final class Turrets {
    private Turrets() {}

    /** The crew hit or locked this: the turrets go after it for a while. */
    static void mark(ShipEntity ship, Entity target) {
        if (!(target instanceof LivingEntity) || target == ship) return;
        ship.markOn = target.getUUID();
        ship.markUntil = ship.level().getGameTime() + Combat.MARK_TICKS;
    }

    /** The places of a ship's turrets, in blocks from its foot. */
    static List<Vec3> mounts(ShipEntity ship) {
        ShipLayout l = ship.design();
        List<Vec3> out = new ArrayList<>();
        for (ShipLayout.Placed p : l.of(dev.primordia.core.voyage.ship.ModuleKind.HARDPOINT)) {
            if (!ShipMesh.turret(p)) continue;
            double[] m = ShipMesh.middle(l, p);
            out.add(ship.position().add(new Vec3(m[0], m[1] + 0.3, m[2]).yRot(-ship.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD)));
        }
        return out;
    }

    /** One tick: when they are ready, every turret that can see the mark fires, as one volley. */
    static void tick(ServerLevel level, ShipEntity ship) {
        if (ship instanceof Voids.CorsairEntity || ship.crippled() || !ship.isAlive()) return;
        long now = level.getGameTime();
        if (now < ship.turretsReady || (now + ship.getId()) % 5 != 0) return;
        volley(level, ship, now);
    }

    /** The turrets fire now, if they can. Whether they did. */
    private static boolean volley(ServerLevel level, ShipEntity ship, long now) {
        // Someone must be at the helm or the gunner's seat: an empty ship's turrets are still.
        ServerPlayer gunner = null, pilot = ship.getControllingPassenger() instanceof ServerPlayer sp ? sp : null;
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp && ship.seatOf(sp) == BeltRules.GUNNER && BeltRules.GUNNER != ship.stationSeat() && sp != pilot) gunner = sp;
        ServerPlayer by = gunner != null ? gunner : pilot;
        if (by == null) return false;
        if (ship.power().of(PowerSystem.WEAPONS) > 0 && ship.running().of(PowerSystem.WEAPONS) == 0) return false; // its weapons have no power
        Optional<LivingEntity> mark = target(level, ship, by, gunner, now);
        if (mark.isEmpty()) return false;
        LivingEntity t = mark.get();
        if (t.invulnerableTime > 10) return false; // just hit: a volley now would be lost, so it waits and costs nothing
        List<Vec3> mounts = mounts(ship);
        if (mounts.isEmpty()) return false;
        Vec3 at = t.getBoundingBox().getCenter();
        List<Vec3> firing = new ArrayList<>();
        for (Vec3 m : mounts) {
            Vec3 d = at.subtract(m);
            if (!Combat.turretSees(d.x, d.y, d.z)) continue;
            HitResult wall = level.clip(new ClipContext(m, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ship));
            if (wall.getType() == HitResult.Type.MISS) firing.add(m);
        }
        if (firing.isEmpty()) return false;
        int cost = firing.size() * Combat.TURRET_ENERGY;
        if (ShipTools.energy(ship) < cost) return false;
        ship.turretsReady = now + Math.max(5, Math.round(Combat.TURRET_COOLDOWN * ship.powered().cooldown()));
        for (Vec3 m : firing) Voids.trail(level, m, at, ParticleTypes.END_ROD);
        level.playSound(null, ship.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.35f, 1.9f);
        if (!t.hurt(new ShipShot(by.damageSources().playerAttack(by), ShipPart.PULSE_CANNON), Combat.volley(firing.size()))) return false;
        // Paid for only when it lands, and it counts as the crew's shot: the same standing and burns as the cannon.
        ShipTools.setEnergy(ship, ShipTools.energy(ship) - cost);
        ClimateTools.mark(by, ship, level, ShipPart.PULSE_CANNON.sideEffect(), dev.primordia.core.voyage.SideEffect.Hit.COMBATANT);
        Standing.toolUsed(by, ShipPart.PULSE_CANNON, ship.blockPosition(), false);
        return true;
    }

    /** The turrets fire at once, ready or not. Whether they did. */
    public static boolean forTestsVolley(ShipEntity ship) {
        ship.turretsReady = 0;
        return !(ship instanceof Voids.CorsairEntity) && !ship.crippled() && volley((ServerLevel) ship.level(), ship, ship.level().getGameTime());
    }

    /** As if the mark were older than {@link Combat#MARK_TICKS}. */
    public static void forTestsForget(ShipEntity ship) {
        ship.markUntil = 0;
    }

    /**
     * What the turrets go after: a hostile the gunner looks at (a monster or a Corsair, never anyone a glance shouldn't start a
     * fight with), else the mark while it lasts.
     */
    private static Optional<LivingEntity> target(ServerLevel level, ShipEntity ship, ServerPlayer by, ServerPlayer gunner, long now) {
        if (gunner != null) {
            LivingEntity seen = ShipTools.aim(gunner, ship, Combat.TURRET_RANGE + 8).target();
            if (seen != null && seen.isAlive() && (seen instanceof net.minecraft.world.entity.monster.Enemy || seen instanceof Voids.CorsairEntity)
                    && ShipTools.mayHurt(by, ship, seen)) return Optional.of(seen);
        }
        if (ship.markOn == null || now > ship.markUntil) return Optional.empty();
        Entity e = level.getEntity(ship.markOn);
        if (!(e instanceof LivingEntity l) || !l.isAlive() || l.isRemoved()) {
            ship.markOn = null;
            return Optional.empty();
        }
        if (!ShipTools.mayHurt(by, ship, l)) return Optional.empty();
        return Optional.of(l);
    }
}

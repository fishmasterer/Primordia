package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.ModuleVariant;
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
 * Spore's ships have no turrets: the pilot fires one tool at a time. Ours never choose a target of their own; a creature that
 * is the ship's gunner has them fire back at whoever is after the ship ({@link Berths#foe}). So nothing aboard ever starts a fight.
 */
public final class Turrets {
    private Turrets() {}

    /** The crew hit or locked this: the turrets go after it for a while. */
    static void mark(ShipEntity ship, Entity target) {
        if (!(target instanceof LivingEntity) || target == ship) return;
        ship.markOn = target.getUUID();
        ship.markUntil = ship.level().getGameTime() + Combat.MARK_TICKS;
    }

    /** A turret where it stands in the world, what it fires and how far. */
    record Mount(Vec3 at, ModuleVariant.Gun gun, double range) {}

    /** A ship's turrets. */
    static List<Mount> mounts(ShipEntity ship) {
        ShipLayout l = ship.design();
        List<Mount> out = new ArrayList<>();
        boolean finder = AddOns.has(ship, AddOn.RANGE_FINDER);
        for (ShipLayout.Placed p : l.of(dev.primordia.core.voyage.ship.ModuleKind.HARDPOINT)) {
            if (!ShipMesh.turret(p)) continue;
            double[] m = ShipMesh.seated(l, p);
            ModuleVariant.Gun gun = Combat.turretGun(p.variant().orElseThrow());
            out.add(new Mount(ship.position().add(new Vec3(m[0], m[1] + 0.3, m[2]).yRot(-ship.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD)), gun, Combat.turretRange(gun.numbers().range(), finder)));
        }
        return out;
    }

    /** One tick: when they are ready, every turret that can see the mark fires, as one volley. */
    static void tick(ServerLevel level, ShipEntity ship) {
        if (ship instanceof Voids.CorsairEntity || ship.crippled() || !ship.isAlive()) return;
        long now = level.getGameTime();
        if (now < ship.turretsReady || (now + ship.getId()) % 5 != 0) return;
        volley(level, ship, now, (now + ship.getId()) % 20 == 0);
    }

    /** The turrets fire now, if they can. Whether they did. {@code look}: a creature at the guns looks round for a foe now. */
    private static boolean volley(ServerLevel level, ShipEntity ship, long now, boolean look) {
        // Someone must be at the helm or the gunner's seat: an empty ship's turrets are still.
        ServerPlayer gunner = null, pilot = ship.getControllingPassenger() instanceof ServerPlayer sp ? sp : null;
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp && ship.seatOf(sp) == BeltRules.GUNNER && BeltRules.GUNNER != ship.stationSeat() && ship.works(BeltRules.GUNNER) && sp != pilot) gunner = sp;
        ServerPlayer by = gunner != null ? gunner : pilot;
        if (by == null) return false;
        if (ship.power().of(PowerSystem.WEAPONS) > 0 && ship.running().of(PowerSystem.WEAPONS) == 0) return false; // its weapons have no power
        Optional<LivingEntity> mark = target(level, ship, by, gunner, now);
        // With nobody at the guns and nothing marked, a creature that is the gunner looks once a second for whom to fire back at.
        double slow = 1;
        int mate = mark.isEmpty() && gunner == null && look ? Berths.pips(ship, CrewWork.Job.GUNNER) : 0;
        if (mate > 0) {
            mark = Berths.foe(level, ship, by, mounts(ship).stream().mapToDouble(Mount::range).max().orElse(0));
            slow = CrewWork.volley(mate);
        }
        if (mark.isEmpty()) return false;
        LivingEntity t = mark.get();
        // Just hit: the volley waits its turn, and costs nothing. On a ship only the turrets' own last hit holds it up.
        if (t instanceof ShipEntity foe ? foe.struckByTurret(by) : t.invulnerableTime > 10) return false;
        List<Mount> mounts = mounts(ship);
        List<ShipPart> kinds = mounts.stream().map(m -> m.gun().tool()).distinct().toList();
        // Turrets of one kind fire together, and the kinds take turns: a hit is one kind of damage.
        for (int i = 0; i < kinds.size(); i++) {
            ShipPart tool = kinds.get((ship.turretTurn + i) % kinds.size());
            if (!volley(level, ship, by, t, mounts.stream().filter(m -> m.gun().tool() == tool).toList(), tool, kinds.size(), now)) continue;
            ship.turretTurn = (ship.turretTurn + i + 1) % kinds.size();
            if (slow > 1) ship.turretsReady = now + Math.round((ship.turretsReady - now) * slow);
            return true;
        }
        return false;
    }

    /** The turrets of one kind fire, those that see the mark. Whether it landed. */
    private static boolean volley(ServerLevel level, ShipEntity ship, ServerPlayer by, LivingEntity t, List<Mount> mounts, ShipPart tool, int kinds, long now) {
        Vec3 at = t.getBoundingBox().getCenter();
        List<Mount> firing = new ArrayList<>();
        int cost = 0, cooldown = 0;
        float damage = 0;
        for (Mount m : mounts) {
            Vec3 d = at.subtract(m.at());
            BeltRules.Tool gun = m.gun().numbers();
            if (!Combat.turretSees(d.x, d.y, d.z, m.range())) continue;
            HitResult wall = level.clip(new ClipContext(m.at(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ship));
            if (wall.getType() != HitResult.Type.MISS) continue;
            firing.add(m);
            cost += gun.energy();
            cooldown = Math.max(cooldown, gun.cooldown());
            damage += gun.damage();
        }
        cost = Combat.volleyEnergy(cost, AddOns.has(ship, AddOn.SHELL_HOIST));
        if (firing.isEmpty() || ShipTools.energy(ship) < cost) return false;
        ship.turretsReady = now + Math.max(5, Math.round(Combat.volleyTicks(cooldown, kinds) * ship.powered().cooldown()));
        var trail = tool == ShipPart.BEAM ? ShipTools.BEAM_TRAIL : tool == ShipPart.PARTICLE_BEAM ? ShipTools.PARTICLE_TRAIL : ParticleTypes.END_ROD;
        for (Mount m : firing) Voids.trail(level, m.at(), at, trail);
        level.playSound(null, ship.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.35f, 1.9f);
        if (!Strikes.hit(by, ship, t, tool, damage, true)) return false;
        // Paid for only when it lands, and it counts as the crew's shot: the same standing and burns as the weapon it is.
        ShipTools.setEnergy(ship, ShipTools.energy(ship) - cost);
        ClimateTools.mark(by, ship, level, tool.sideEffect(), dev.primordia.core.voyage.SideEffect.Hit.COMBATANT);
        if (tool.standing() < 0) Standing.toolUsed(by, tool, ship.blockPosition(), false);
        return true;
    }

    /** The turrets fire at once, ready or not. Whether they did. */
    public static boolean forTestsVolley(ShipEntity ship) {
        ship.turretsReady = 0;
        return !(ship instanceof Voids.CorsairEntity) && !ship.crippled() && volley((ServerLevel) ship.level(), ship, ship.level().getGameTime(), true);
    }

    /** How far a ship's turrets reach. */
    public static double forTestsReach(ShipEntity ship) {
        return mounts(ship).stream().mapToDouble(Mount::range).max().orElse(0);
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
            LivingEntity seen = ShipTools.aim(gunner, ship, mounts(ship).stream().mapToDouble(Mount::range).max().orElse(0) + 8).target();
            if (seen != null && seen.isAlive() && (seen instanceof net.minecraft.world.entity.monster.Enemy || seen instanceof Voids.CorsairEntity c && c.hostileTo(by))
                    && ShipTools.mayHurt(by, ship, seen)) return Optional.of(seen);
        }
        // Then the gunner's own mark, and then the ship's.
        if (gunner != null && Marks.own(gunner, ship).map(m -> level.getEntity(m.target())).orElse(null) instanceof ShipEntity own && own.isAlive() && ShipTools.mayHurt(by, ship, own)) return Optional.of(own);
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

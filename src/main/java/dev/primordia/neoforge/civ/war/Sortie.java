package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SortieRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A walled city's war wagon ({@link SortieRules}): once a night, against a ram or a siege tower at the wall, it drives
 * out of a side gate with two of the garrison aboard. Knocked out, or with its crew down, it stands where it is until
 * the night is over.
 */
final class Sortie {
    private Sortie() {}

    private static VehicleDesign wagon() {
        return new VehicleDesign("War wagon", VehiclePart.WAGON, List.of(new VehicleDesign.Fitted(VehiclePart.LEGS, Mount.UNDER),
                new VehicleDesign.Fitted(VehiclePart.SPRING_ENGINE, Mount.DECK), new VehicleDesign.Fitted(VehiclePart.IRON_PLATING, Mount.FRONT)), VehicleLooks.DEFAULT);
    }

    /** One second of it: out it comes once there is reason to, then it chases and strikes. */
    static void tick(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, long now) {
        if (!g.walled() || g.castle()) return; // a castle has no gate but the one that is stormed
        VehicleEntity wagon = n.sortie != null && level.getEntity(n.sortie) instanceof VehicleEntity v ? v : null;
        if (n.sortieDone && wagon == null) return;
        Vec3 near = wagon == null ? Vec3.atBottomCenterOf(s.banner) : wagon.position();
        Optional<VehicleEntity> foe = level.getEntities(Vehicles.VEHICLE.get(), g.area(), v -> t.id().equals(v.town()) && !v.knockedOut()
                        && (v.stats().ram() || v.stats().siegeTower()) && SortieRules.threat(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5, g.ring()))
                .stream().map(v -> (VehicleEntity) v).min(Comparator.comparingDouble(v -> v.position().distanceToSqr(near)));
        if (wagon == null) {
            foe.ifPresent(v -> send(level, s, c, t, g, n, v));
            return;
        }
        for (var e : List.copyOf(wagon.getPassengers())) if (e instanceof CreatureEntity x && x.isDowned()) x.stopRiding();
        if (wagon.knockedOut() || wagon.getPassengers().isEmpty() || foe.isEmpty()) {
            wagon.driveAt(null);
            return;
        }
        VehicleEntity v = foe.get();
        double[] way = SortieRules.way(wagon.getX() - g.x() - 0.5, wagon.getZ() - g.z() - 0.5, v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5, g.ring());
        wagon.driveAt(new Vec3(g.x() + 0.5 + way[0], wagon.getY(), g.z() + 0.5 + way[1]));
        if (now < n.strikeAt || !wagon.getBoundingBox().inflate(SortieRules.STRIKE_REACH).intersects(v.getBoundingBox())) return;
        n.strikeAt = now + SortieRules.STRIKE_TICKS;
        v.hurt(level.damageSources().mobAttack((LivingEntity) wagon.getPassengers().get(0)), (float) SortieRules.STRIKE);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.RAM_HIT.get(), SoundSource.HOSTILE, 1.2f, 1.1f);
    }

    private static void send(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, VehicleEntity foe) {
        List<CreatureEntity> crew = CityGuards.spare(level, n, SortieRules.CREW);
        if (crew.isEmpty()) return;
        SiegeRules.Gate gate = SortieRules.sideGate(foe.getX() - g.x() - 0.5, foe.getZ() - g.z() - 0.5);
        BlockPos at = CityGuards.ground(level, g.face(gate, SortieRules.OUT));
        if (!level.isLoaded(at)) return;
        VehicleEntity wagon = Vehicles.spawn(level, at, wagon(), null, dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(gate.dx, gate.dz));
        if (wagon == null) return;
        n.sortieDone = true;
        n.sortie = wagon.getUUID();
        wagon.sendOut(s.city);
        for (CreatureEntity e : crew) {
            e.teleportTo(wagon.getX(), wagon.getY(), wagon.getZ());
            e.startRiding(wagon, true);
        }
        level.playSound(null, at, PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.HOSTILE, 2, 1.1f);
        Sieges.tell(level.getServer(), t, Notify.text("civ.sieges.sortie", c.name(), gate.name().toLowerCase()).withStyle(ChatFormatting.RED));
    }

    /** The night is over: the wagon goes back in. */
    static void end(ServerLevel level, Sieges.Night n) {
        if (n.sortie != null && level.getEntity(n.sortie) instanceof VehicleEntity v) {
            v.ejectPassengers();
            v.discard();
        }
        n.sortie = null;
    }
}

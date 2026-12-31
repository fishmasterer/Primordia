package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.neoforge.civ.war.Machines;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.Champion;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The bolt thrower on a town's vehicle ({@link SiegeHooks}): crewed, it shoots at guards, raiders and enemy vehicles. A
 * player aboard aims it by looking; guards alone take the nearest. No block is ever changed.
 */
public final class BoltThrowers {
    private BoltThrowers() {}

    /** Ticks a bolt is in the air. */
    static final int FLIGHT = 5;
    /** How high over the ground a bolt leaves. */
    static final double MUZZLE = 1.7;

    /** A bolt on its way to who it was shot at. */
    private static final class Bolt {
        final ServerLevel level;
        final Display.BlockDisplay seen;
        final LivingEntity by, at;
        final Vec3 from;
        /** Only to be seen: what it does was dealt already. */
        final boolean shown;
        int age;

        Bolt(ServerLevel level, Display.BlockDisplay seen, LivingEntity by, LivingEntity at, Vec3 from, boolean shown) {
            this.level = level;
            this.shown = shown;
            this.seen = seen;
            this.by = by;
            this.at = at;
            this.from = from;
        }
    }

    private static final ServerScoped<List<Bolt>> bolts = ServerScoped.of(ArrayList::new); // memory-only: bolts in the air for a few ticks

    /** Shoots if someone is there to shoot at. Returns whether it did. */
    static boolean shoot(ServerLevel level, VehicleEntity v) {
        List<LivingEntity> crew = v.crew().toList();
        Optional<Player> rider = crew.stream().filter(e -> e instanceof Player).map(e -> (Player) e).findFirst();
        Vec3 from = v.position().add(0, MUZZLE * v.size(), 0);
        for (LivingEntity by : crew) {
            if (by instanceof Player && by != rider.get()) continue;
            Optional<LivingEntity> t = target(level, v, by, from);
            if (t.isEmpty()) continue;
            if (!Sieges.inParty(level, v)) return false;
            Machines.aimed(t.get()); // whoever can takes cover, and the bolt finds nobody there
            Vec3 way = t.get().getBoundingBox().getCenter().subtract(from);
            var seen = Vehicles.missile(level, from, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), new Vec3(0.1, 0.1, 1.1), way);
            bolts.get().add(new Bolt(level, seen, by, t.get(), from, false));
            level.broadcastEntityEvent(v, VehicleEntity.EVENT_THROW);
            level.playSound(null, v.blockPosition(), PrimordiaSounds.LAUNCHER_FIRE.get(), SoundSource.NEUTRAL, 1.1f, 1.0f);
            return true;
        }
        return false;
    }

    /** A shot that is only seen, at a foe somebody else counts the blow of: a colony's raid. A catapult throws a stone. */
    static void show(ServerLevel level, VehicleEntity v, LivingEntity at) {
        LivingEntity by = v.driver();
        if (by == null) return;
        Vec3 from = v.position().add(0, MUZZLE * v.size(), 0), way = at.getBoundingBox().getCenter().subtract(from);
        var seen = v.stats().boltThrower() ? Vehicles.missile(level, from, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), new Vec3(0.1, 0.1, 1.1), way)
                : Vehicles.missile(level, from, Blocks.COBBLESTONE.defaultBlockState(), new Vec3(0.5, 0.5, 0.5), way);
        bolts.get().add(new Bolt(level, seen, by, at, from, true));
        level.broadcastEntityEvent(v, VehicleEntity.EVENT_THROW);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.LAUNCHER_FIRE.get(), SoundSource.NEUTRAL, 1.1f, 1.0f);
    }

    /** The nearest foe in range and in sight; for a player, among those where they look. */
    private static Optional<LivingEntity> target(ServerLevel level, VehicleEntity v, LivingEntity by, Vec3 from) {
        double r = SiegeHooks.BOLT_RANGE * (1 + v.skill().sight());
        Vec3 look = by.getLookAngle(), eye = by.getEyePosition();
        return level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(r, 48, r), e -> {
            if (e == v || Machines.inCover(e) || !Sieges.boltFoe(level, v.town(), by, e)) return false;
            Vec3 at = e.getBoundingBox().getCenter(), d = at.subtract(eye);
            double dx = e.getX() - v.getX(), dz = e.getZ() - v.getZ();
            return dx * dx + dz * dz <= r * r && (!(by instanceof Player) || SiegeHooks.inLook(d.x, d.y, d.z, look.x, look.y, look.z))
                    && level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v)).getType() == HitResult.Type.MISS;
        }).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(v)));
    }

    static void tick() {
        if (bolts.get().isEmpty()) return;
        for (Bolt b : List.copyOf(bolts.get())) {
            b.age++;
            Vec3 at = b.from.lerp(b.at.getBoundingBox().getCenter(), Math.min(1.0, (double) b.age / FLIGHT));
            if (b.seen != null && !b.seen.isRemoved()) b.seen.teleportTo(at.x, at.y, at.z);
            if (b.age < FLIGHT) continue;
            if (b.shown) {
                if (b.seen != null) b.seen.discard();
                bolts.get().remove(b);
                continue;
            }
            // A champion takes no harm from a vehicle, only notice of who shot.
            if (b.at instanceof CreatureEntity c && Champion.could(c) != ChampionRules.Kind.NONE) c.champion().shotByVehicle(b.by);
            else if (b.at.isAlive() && !Machines.inCover(b.at)) b.at.hurt(new DamageSource(b.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.ARROW),
                    b.seen, b.by, b.from), (float) SiegeHooks.BOLT_DAMAGE);
            b.level.playSound(null, b.at.blockPosition(), PrimordiaSounds.LAUNCHER_HIT.get(), SoundSource.NEUTRAL, 0.7f, 1.3f);
            if (b.seen != null) b.seen.discard();
            bolts.get().remove(b);
        }
    }

    static void clear() {
        for (Bolt b : bolts.get()) if (b.seen != null) b.seen.discard();
        bolts.get().clear();
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static boolean forTestsShoot(ServerLevel level, VehicleEntity v) {
        return shoot(level, v);
    }

    public static void forTestsLand() {
        for (int i = 0; i < FLIGHT; i++) tick();
    }
}

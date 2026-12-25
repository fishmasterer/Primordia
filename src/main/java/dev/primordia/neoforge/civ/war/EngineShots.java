package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The shots of siege engines, a rival city's and a town's alike ({@link EngineRules}). Every shot warns first: a
 * ballista shows the line it will shoot along, stones and pots mark the ground they come down on. A shot at someone on
 * foot is a light hit with its engine's crew behind it, so it can be sidestepped or braced like any other. No block is
 * ever changed.
 */
public final class EngineShots {
    private EngineShots() {}

    /** One shot, from its first warning until it lands. */
    private static final class Shot {
        final ServerLevel level;
        final EngineRules.Kind kind;
        final LivingEntity crew, target;
        final Vec3 from;
        final Predicate<LivingEntity> foe;
        final BooleanSupplier works;
        final Runnable onRelease;
        /** Run where the shot lands, for one aimed at a place rather than at somebody. */
        Runnable landed;
        Vec3 spot;
        Display.BlockDisplay seen;
        int age;

        Shot(ServerLevel level, EngineRules.Kind kind, LivingEntity crew, Vec3 from, LivingEntity target, Predicate<LivingEntity> foe,
             @Nullable Vec3 spot, BooleanSupplier works, Runnable onRelease) {
            this.level = level;
            this.kind = kind;
            this.crew = crew;
            this.from = from;
            this.target = target;
            this.foe = foe;
            this.works = works;
            this.onRelease = onRelease;
            this.spot = target == null ? spot : aimAt(kind, target);
        }
    }

    private static final ServerScoped<List<Shot>> shots = ServerScoped.of(ArrayList::new); // memory-only: shots in the air for a second or two

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> clear());
    }

    private static Vec3 aimAt(EngineRules.Kind kind, LivingEntity t) {
        return kind.splash > 0 ? t.position() : t.getBoundingBox().getCenter();
    }

    /**
     * An engine takes aim.
     *
     * @param crew      whose shot it is, or null for none anyone can see
     * @param foe       who its shot may hurt
     * @param works     asked when the shot leaves: false if the crew fell or the engine was hit meanwhile
     * @param onRelease run as the shot leaves
     */
    public static void aim(ServerLevel level, EngineRules.Kind kind, @Nullable LivingEntity crew, Vec3 from, LivingEntity target, Predicate<LivingEntity> foe,
                    BooleanSupplier works, Runnable onRelease) {
        shots.get().add(new Shot(level, kind, crew, from, target, foe, null, works, onRelease));
        level.playSound(null, BlockPos.containing(from), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.HOSTILE, 1.2f, 1.3f);
    }

    /** An engine takes aim at a place: {@code landed} runs when the shot comes down there. */
    static void aimAt(ServerLevel level, EngineRules.Kind kind, @Nullable LivingEntity crew, Vec3 from, Vec3 spot, Predicate<LivingEntity> foe,
                      BooleanSupplier works, Runnable onRelease, Runnable landed) {
        Shot s = new Shot(level, kind, crew, from, null, foe, spot, works, onRelease);
        s.landed = landed;
        shots.get().add(s);
        level.playSound(null, BlockPos.containing(from), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.HOSTILE, 1.2f, 1.3f);
    }

    static void clear() {
        for (Shot s : shots.get()) if (s.seen != null) s.seen.discard();
        shots.get().clear();
    }

    static void tick() {
        if (shots.get().isEmpty()) return;
        for (Shot s : List.copyOf(shots.get())) if (step(s)) shots.get().remove(s);
    }

    /** One tick of a shot. Returns whether it is over. */
    private static boolean step(Shot s) {
        int release = EngineRules.release(s.kind), flight = EngineRules.flight(s.kind);
        s.age++;
        boolean marks = s.kind.splash > 0;
        if (s.age <= release && !marks && s.target != null) {
            if (!s.target.isAlive() || s.target.isRemoved()) return true;
            s.spot = aimAt(s.kind, s.target);
        }
        if (s.age % 4 == 1 && (marks || s.age <= release)) warn(s);
        if (s.age < release) return false;
        if (s.age == release) {
            if (!s.works.getAsBoolean()) return true;
            s.onRelease.run();
            s.level.playSound(null, BlockPos.containing(s.from), PrimordiaSounds.LAUNCHER_FIRE.get(), SoundSource.HOSTILE, 1.4f,
                    s.kind == EngineRules.Kind.BALLISTA ? 0.9f : 0.6f);
            s.seen = Vehicles.missile(s.level, s.from, switch (s.kind) {
                case BALLISTA -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
                case WALL_CATAPULT -> Blocks.COBBLESTONE.defaultBlockState();
                case FIRE_POTS -> Blocks.MAGMA_BLOCK.defaultBlockState();
            }, s.kind == EngineRules.Kind.BALLISTA ? new Vec3(0.12, 0.12, 1.4) : new Vec3(0.5, 0.5, 0.5), s.spot.subtract(s.from));
            return false;
        }
        double t = Math.min(1.0, (double) (s.age - release) / flight), arc = s.kind == EngineRules.Kind.WALL_CATAPULT ? 8 : 0;
        Vec3 at = s.from.lerp(s.spot, t).add(0, 4 * t * (1 - t) * arc, 0);
        if (s.seen != null && !s.seen.isRemoved()) s.seen.teleportTo(at.x, at.y, at.z);
        if (t < 1) return false;
        land(s);
        if (s.seen != null) s.seen.discard();
        return true;
    }

    /** The warning: a dotted line for a bolt, a ring on the ground for what comes down. */
    private static void warn(Shot s) {
        if (s.kind.splash <= 0) {
            Vec3 way = s.spot.subtract(s.from);
            int dots = (int) Math.max(4, way.length() / 1.5);
            for (int i = 1; i < dots; i++) dot(s.level, ParticleTypes.CRIT, s.from.add(way.scale((double) i / dots)));
            return;
        }
        ParticleOptions p = s.kind == EngineRules.Kind.FIRE_POTS ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            dot(s.level, p, s.spot.add(Math.cos(a) * s.kind.splash, 0.15, Math.sin(a) * s.kind.splash));
        }
    }

    private static void dot(ServerLevel level, ParticleOptions p, Vec3 at) {
        level.sendParticles(p, at.x, at.y, at.z, 1, 0, 0, 0, 0);
    }

    private static void land(Shot s) {
        DamageSource source = new DamageSource(s.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.ARROW),
                s.seen, s.crew, s.from);
        if (s.landed != null) s.landed.run();
        if (s.kind.splash <= 0) {
            if (s.target != null && s.target.isAlive() && s.target.getBoundingBox().inflate(EngineRules.BOLT_NEAR).contains(s.spot)) strike(s, s.target, source);
        } else {
            AABB box = new AABB(s.spot, s.spot).inflate(s.kind.splash, 3, s.kind.splash);
            // Riders are behind their vehicle, also when this very hit puts them down beside it.
            for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, box, x -> s.foe.test(x) && !(x.getVehicle() instanceof VehicleEntity))) {
                AABB b = e.getBoundingBox();
                double dx = Math.max(0, Math.max(b.minX - s.spot.x, s.spot.x - b.maxX)), dz = Math.max(0, Math.max(b.minZ - s.spot.z, s.spot.z - b.maxZ));
                if (dx * dx + dz * dz <= s.kind.splash * s.kind.splash) strike(s, e, source);
            }
            s.level.sendParticles(s.kind == EngineRules.Kind.FIRE_POTS ? ParticleTypes.LAVA : ParticleTypes.EXPLOSION, s.spot.x, s.spot.y + 0.3, s.spot.z,
                    s.kind == EngineRules.Kind.FIRE_POTS ? 20 : 1, 0.8, 0.2, 0.8, 0);
        }
        s.level.playSound(null, BlockPos.containing(s.spot), PrimordiaSounds.LAUNCHER_HIT.get(), SoundSource.HOSTILE, 1f, 1f);
    }

    /** A rider is not hit: what they ride takes it. */
    private static void strike(Shot s, LivingEntity e, DamageSource source) {
        if (e instanceof VehicleEntity v) {
            if (s.kind == EngineRules.Kind.FIRE_POTS && !EngineRules.burns(v.design())) return;
            v.hurt(source, (float) s.kind.damage);
            return;
        }
        if (e instanceof dev.primordia.neoforge.voyage.ShipEntity) {
            e.hurt(source, (float) s.kind.damage);
            return;
        }
        if (e.hurt(source, (float) EngineRules.onFoot(s.kind)) && s.kind == EngineRules.Kind.FIRE_POTS) e.igniteForSeconds(EngineRules.POT_BURNS);
    }

    // ---- what an engine shoots at ------------------------------------------------------------------------------

    /**
     * Vehicles first (the ones with someone aboard before the rest), people on foot only when no vehicle is in range;
     * the nearest of them. {@code range} is measured across.
     */
    static Optional<LivingEntity> target(ServerLevel level, Vec3 from, double range, Predicate<LivingEntity> foe) {
        AABB box = new AABB(from, from).inflate(range, 48, range);
        List<LivingEntity> in = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> foe.test(e) && !(e.getVehicle() instanceof VehicleEntity) && Sieges.flat(e.position(), from) <= range);
        return in.stream().min(Comparator.comparingInt((LivingEntity e) -> e instanceof VehicleEntity v ? v.getPassengers().isEmpty() ? 1 : 0 : 2)
                .thenComparingDouble(e -> Sieges.flat(e.position(), from)));
    }

    /** Whether nothing solid stands between an engine and a place. */
    static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()))
                .getType() == HitResult.Type.MISS;
    }

    /** Whether nothing solid stands between an engine and its target. */
    public static boolean clear(ServerLevel level, Vec3 from, LivingEntity t) {
        return level.clip(new ClipContext(from, t.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, t))
                .getType() == HitResult.Type.MISS;
    }

    static int inTheAir() {
        return shots.get().size();
    }
}

package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Creeper pods: hold to swell, let go to burst. It throws foes back and you up, and breaks nothing. */
final class Fuse extends MobPowers.Run {
    private final MobPowers.Done done = new MobPowers.Done();
    private boolean burst;

    private Fuse(ServerPlayer p) { super(p, MobPower.FUSE); }

    static MobPowers.Run start(ServerPlayer p) {
        if (p.isPassenger()) {
            MobPowers.refuse(p, "riding");
            return null;
        }
        MobPowers.slow(p, MobPower.FUSE_WALK, 1);
        ApexPowers.cry(p, SoundEvents.CREEPER_PRIMED, 1, 0.8f);
        return new Fuse(p);
    }

    @Override
    boolean takesAll() { return true; }

    @Override
    boolean afoot() { return true; }

    @Override
    int rests() { return burst ? power.rests : 0; }

    @Override
    int lasts() { return MobPower.FUSE_BURSTS; }

    @Override
    boolean tick() {
        if (age % 8 == 0) {
            ApexPowers.cry(p, SoundEvents.FIRE_EXTINGUISH, 0.35f, 1.2f + age * 0.02f);
            level.sendParticles(ParticleTypes.SMOKE, p.getX(), p.getY(0.7), p.getZ(), 4, p.getBbWidth() * 0.4, 0.2, p.getBbWidth() * 0.4, 0.01);
        }
        if (age < MobPower.FUSE_BURSTS) return true;
        bursts(1);
        return false;
    }

    @Override
    void release() {
        double k = MobPower.fuse(age);
        if (k >= 0) bursts(k);
        else MobPowers.refuse(p, "fuse_short");
        MobPowers.finish(this);
    }

    private void bursts(double k) {
        burst = true;
        Vec3 at = p.position();
        double r = MobPower.fuseRound(k);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> ApexPowers.foe(p, e, true) && away(at, e) <= r && sees(at, e));
        near.sort(Comparator.comparingDouble(e -> away(at, e)));
        for (LivingEntity e : near.subList(0, Math.min(near.size(), MobPower.FUSE_FOES))) {
            if (!MobPowers.hit(p, e, MobPower.fuseDamage(k, away(at, e)), done) || !e.isAlive() || ApexPowers.great(e) || !ApexPowers.control(e)) continue;
            Vec3 way = e.position().subtract(at).multiply(1, 0, 1);
            way = way.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : way.normalize();
            e.setDeltaMovement(way.x * MobPower.fuseBack(k), MobPower.fuseLift(k), way.z * MobPower.fuseBack(k));
            e.hurtMarked = true;
        }
        if (p.onGround() && !p.isInWater() && !ApexPowers.fixed(level)) {
            p.setDeltaMovement(p.getDeltaMovement().x, MobPower.fuseJump(k), p.getDeltaMovement().z);
            p.hurtMarked = true;
            RISES.get().put(p.getUUID(), new double[]{p.getY(), p.getY(), MobPowers.now(p), 0});
        }
        MobPowers.spend(p, power, power.rests);
        ApexPowers.show(level, ApexFx.BURST, at, 0.8 + 0.6 * k);
        ApexPowers.show(level, ApexFx.CLOUD, Dye.GREEN, at, r * 0.7, 18);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.6, at.z, k > 0.5 ? 4 : 2, r * 0.3, 0.3, r * 0.3, 0);
        ApexPowers.cry(p, SoundEvents.GENERIC_EXPLODE.value(), 0.9f, (float) (1.5 - 0.3 * k));
    }

    @Override
    void end() { MobPowers.slow(p, 1, 1); }

    /** From where it bursts to the nearest of a body. */
    private static double away(Vec3 at, LivingEntity e) { return Math.sqrt(e.getBoundingBox().distanceToSqr(at)); }

    /** Not through a wall. */
    private boolean sees(Vec3 at, LivingEntity e) {
        Vec3 from = at.add(0, 0.5, 0);
        for (double up : new double[]{0.15, 0.5, 0.85})
            if (level.clip(new ClipContext(from, new Vec3(e.getX(), e.getY(up), e.getZ()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return true;
        return false;
    }

    // ---- up, and down again ------------------------------------------------------------------------------------------------

    /** Who was thrown up by their own burst: where from, how high so far, when, and whether they have left the ground (their game says so, a moment late). */
    private static final ServerScoped<Map<UUID, double[]>> RISES = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds long

    static void risen(ServerPlayer p) {
        double[] r = RISES.get().get(p.getUUID());
        if (r == null) return;
        r[1] = Math.max(r[1], p.getY());
        double ticks = MobPowers.now(p) - r[2];
        if (!p.onGround()) r[3] = 1;
        if (ticks > MobPower.FUSE_FALL_TICKS || r[3] == 1 && ticks > 5 && p.onGround()) RISES.get().remove(p.getUUID());
    }

    static void falls(LivingFallEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        double[] r = RISES.get().remove(p.getUUID());
        if (r != null && MobPowers.now(p) - r[2] <= MobPower.FUSE_FALL_TICKS) e.setDistance((float) Math.max(0, e.getDistance() - (r[1] - r[0]) - MobPower.FUSE_SPARES));
    }
}

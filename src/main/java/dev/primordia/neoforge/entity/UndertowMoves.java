package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.WaterAndAir;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: Undertow's own moves ({@link ApexMoves}): a wave from its tail, a bite that rolls, and the way it goes under
 * before a surge ({@link ApexRush} runs that) so that only its sail shows. Not saved.
 */
final class UndertowMoves {
    private static final int RISES_TICKS = 8;

    private final CreatureEntity boss;
    private final Grip jaws;
    /** How far the wave has rolled past its body, or negative; whom it has reached, and whether it runs through water. */
    private double wave = -1;
    private final Set<LivingEntity> passed = new HashSet<>();
    private boolean wet;

    UndertowMoves(CreatureEntity boss) {
        this.boss = boss;
        jaws = new Grip(boss, Kind.DEATH_ROLL, ApexMoves.ROLL_TICKS, e -> {
            if (boss.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.SPLASH, e.getX(), e.getY(0.6), e.getZ(), 30, 0.6, 0.4, 0.6, 0.2);
            boss.playSound(PrimordiaSounds.CRUNCH.get(), 0.8f, 0.8f);
        });
    }

    boolean strikes(Kind k) {
        switch (k) {
            case TAIL_WAVE -> {
                wave = 0;
                wet = boss.isInWater();
                passed.clear();
                boss.playSound(PrimordiaSounds.TIDE_SPLASH.get(), 1.6f, 0.6f);
            }
            case DEATH_ROLL -> jaws.take();
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        if (wave >= 0) {
            if (combat.phase() == Phase.STRIKE && combat.kind() == Kind.TAIL_WAVE) roll(level);
            else wave = -1;
        }
        jaws.tick();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.CHARGE && boss.isInWater()) sinks(level);
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.TAIL_WAVE && boss.tickCount % 3 == 0)
            level.sendParticles(ParticleTypes.SPLASH, boss.getX(), boss.getY() + 0.4, boss.getZ(), 15, 1, 0.1, 1, 0.1);
    }

    void hurt(DamageSource source, float amount) { jaws.hurt(source, amount); }

    private void roll(ServerLevel level) {
        wave = Math.min(wave + ApexMoves.WAVE_SPEED, ApexMoves.WAVE_REACH);
        double front = boss.getBbWidth() / 2 + wave, half = Math.toRadians(MoveRules.shape(Kind.TAIL_WAVE).angle() / 2), yaw = Math.toRadians(boss.combat().lockedYaw());
        // It reaches each of them once, whether it caught them or not. In a pool it runs under whoever stands on dry ground.
        boss.partMoves().area(Kind.TAIL_WAVE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e)
                || (wet ? !e.isInWater() : !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE));
        int n = (int) Math.round(front * 5);
        for (int i = 0; i <= n; i++) {
            double a = yaw - half + 2 * half * i / n, x = boss.getX() - Math.sin(a) * front, z = boss.getZ() + Math.cos(a) * front;
            level.sendParticles(ParticleTypes.SPLASH, x, boss.getY() + 0.6, z, 4, 0.2, 0.3, 0.2, 0.1);
            if (i % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, x, boss.getY() + 0.8, z, 1, 0.1, 0.1, 0.1, 0.01);
        }
        if (wave < ApexMoves.WAVE_REACH) return;
        wave = -1;
        boss.combat().strikeDone();
    }

    /** Under until its back is level with the water, and a wake where its sail cuts the surface. */
    private void sinks(ServerLevel level) {
        double deep = boss.getFluidHeight(FluidTags.WATER);
        // Up again just before it goes, or it would run into the step from the deep to the shallows.
        boolean comes = boss.combat().ticksLeft() <= RISES_TICKS;
        double by = comes ? deep > WaterAndAir.SURGE_DRAUGHT ? 0.18 : 0 : deep < boss.getBbHeight() && !boss.onGround() ? -0.12 : 0;
        boss.setDeltaMovement(boss.getDeltaMovement().multiply(0.5, 0, 0.5).add(0, by, 0));
        if (boss.tickCount % 2 == 0) level.sendParticles(ParticleTypes.SPLASH, boss.getX(), boss.getY() + deep + 0.1, boss.getZ(), 6, 0.5, 0, 0.5, 0.05);
        if (boss.tickCount % 4 == 0) level.sendParticles(ParticleTypes.BUBBLE, boss.getX(), boss.getY() + deep * 0.7, boss.getZ(), 6, 0.7, 0.2, 0.7, 0.02);
    }
}

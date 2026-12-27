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
    /** A giant's sweep that sends out a second wave, and whom that has reached. */
    private boolean twice;
    private final Set<LivingEntity> passedAgain = new HashSet<>();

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
                twice = boss.brain().secondRing();
                passedAgain.clear();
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
        wave += ApexMoves.WAVE_SPEED;
        crest(level, wave, passed);
        // A giant's second follows close behind.
        double end = ApexMoves.WAVE_REACH + (twice ? ApexMoves.SECOND_WAVE_BEHIND : 0);
        if (twice && wave > ApexMoves.SECOND_WAVE_BEHIND) crest(level, wave - ApexMoves.SECOND_WAVE_BEHIND, passedAgain);
        if (wave < end) return;
        wave = -1;
        boss.combat().strikeDone();
    }

    /** One crest, {@code out} blocks past its body: whoever it reaches it reaches once, whether it caught them or not. */
    private void crest(ServerLevel level, double out, Set<LivingEntity> reached) {
        if (out > ApexMoves.WAVE_REACH) return;
        double front = boss.getBbWidth() / 2 + out, half = Math.toRadians(MoveRules.shape(Kind.TAIL_WAVE).angle() / 2), yaw = Math.toRadians(boss.combat().lockedYaw());
        // In a pool it runs under whoever stands on dry ground.
        boss.partMoves().area(Kind.TAIL_WAVE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !reached.add(e)
                || (wet ? !e.isInWater() : !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE));
        int n = (int) Math.round(front * 5);
        for (int i = 0; i <= n; i++) {
            double a = yaw - half + 2 * half * i / n, x = boss.getX() - Math.sin(a) * front, z = boss.getZ() + Math.cos(a) * front;
            if (boss.isGiant() && wet) // as tall as it is
                level.sendParticles(ParticleTypes.BUBBLE, x, boss.getY(0.5), z, 8, 0.2, (boss.getBbHeight() / 2 + dev.primordia.core.progress.GiantRules.WAVE_TALL) / 2, 0.2, 0.05);
            level.sendParticles(boss.isUnderWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH, x, boss.getY() + 0.6, z, 4, 0.2, 0.3, 0.2, 0.1);
            if (i % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, x, boss.getY() + 0.8, z, 1, 0.1, 0.1, 0.1, 0.01);
        }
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

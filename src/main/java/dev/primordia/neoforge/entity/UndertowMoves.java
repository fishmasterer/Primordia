package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.WaterAndAir;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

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
            ApexShow.once(boss, ApexFx.SPLASH, Dye.WATER, surface(e.position()), 0.9, 2.4);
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
                shown();
                ApexShow.slash(boss, ApexFx.SLASH, Dye.STEEL, 2.2, 160, -60, 0, 0.3, 1);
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
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.CHARGE && boss.isInWater()) sinks();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.TAIL_WAVE && boss.tickCount % 3 == 0)
            ApexShow.lasts(boss, 0, ApexFx.REACH, Dye.WATER, surface(boss.position()), boss.getBbWidth() / 2 + ApexMoves.WAVE_REACH, combat.lockedYaw(), MoveRules.shape(Kind.TAIL_WAVE).angle(), 0);
    }

    void hurt(DamageSource source, float amount) { jaws.hurt(source, amount); }

    private void roll(ServerLevel level) {
        wave += ApexMoves.WAVE_SPEED;
        crest(level, wave, passed);
        // A giant's second follows close behind.
        double end = ApexMoves.WAVE_REACH + (twice ? ApexMoves.SECOND_WAVE_BEHIND : 0);
        if (twice && wave > ApexMoves.SECOND_WAVE_BEHIND) {
            if (wave - ApexMoves.WAVE_SPEED <= ApexMoves.SECOND_WAVE_BEHIND) shown();
            crest(level, wave - ApexMoves.SECOND_WAVE_BEHIND, passedAgain);
        }
        if (wave < end) return;
        wave = -1;
        boss.combat().strikeDone();
    }

    /** One of its waves sets out. */
    private void shown() {
        double body = boss.getBbWidth() / 2;
        ApexShow.once(boss, ApexFx.WAVE, Dye.WATER, surface(boss.position()), body, body + ApexMoves.WAVE_REACH, ApexMoves.WAVE_REACH / ApexMoves.WAVE_SPEED, boss.combat().lockedYaw(), MoveRules.shape(Kind.TAIL_WAVE).angle(), 1.6);
    }

    /** One crest, {@code out} blocks past its body: whoever it reaches it reaches once, whether it caught them or not. */
    private void crest(ServerLevel level, double out, Set<LivingEntity> reached) {
        if (out > ApexMoves.WAVE_REACH) return;
        double front = boss.getBbWidth() / 2 + out, half = Math.toRadians(MoveRules.shape(Kind.TAIL_WAVE).angle() / 2), yaw = Math.toRadians(boss.combat().lockedYaw());
        // In a pool it runs under whoever stands on dry ground.
        boss.partMoves().area(Kind.TAIL_WAVE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !reached.add(e)
                || (wet ? !e.isInWater() : !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE));
        if (!wet || !boss.isGiant() && !boss.isUnderWater()) return;
        // Down in the water it is bubbles, as tall as the wave is.
        double tall = boss.isGiant() ? (boss.getBbHeight() / 2 + dev.primordia.core.progress.GiantRules.WAVE_TALL) / 2 : 0.3;
        int n = (int) Math.round(front * 5);
        for (int i = 0; i <= n; i++) {
            double a = yaw - half + 2 * half * i / n;
            level.sendParticles(ParticleTypes.BUBBLE, boss.getX() - Math.sin(a) * front, boss.isGiant() ? boss.getY(0.5) : boss.getY() + 0.6, boss.getZ() + Math.cos(a) * front, 8, 0.2, tall, 0.2, 0.05);
        }
    }

    /** Under until its back is level with the water, and a wake where its sail cuts the surface. */
    private void sinks() {
        double deep = boss.getFluidHeight(FluidTags.WATER);
        // Up again just before it goes, or it would run into the step from the deep to the shallows.
        boolean comes = boss.combat().ticksLeft() <= RISES_TICKS;
        double by = comes ? deep > WaterAndAir.SURGE_DRAUGHT ? 0.18 : 0 : deep < boss.getBbHeight() && !boss.onGround() ? -0.12 : 0;
        boss.setDeltaMovement(boss.getDeltaMovement().multiply(0.5, 0, 0.5).add(0, by, 0));
        if (boss.tickCount % 3 == 0) ApexShow.lasts(boss, 1, ApexFx.MOUND, Dye.WATER, surface(boss.position()), 1.1);
    }

    /** This spot, or over it where the water ends; the spot itself on dry ground. */
    Vec3 surface(Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        for (int up = 0; up < 6 && boss.level().getFluidState(p).is(FluidTags.WATER); up++) {
            at = new Vec3(at.x, p.getY() + boss.level().getFluidState(p).getHeight(boss.level(), p), at.z);
            p = p.above();
        }
        return at;
    }
}

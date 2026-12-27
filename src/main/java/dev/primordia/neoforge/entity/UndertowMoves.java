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
                wet = boss.isInWater();
                passed.clear();
                double body = boss.getBbWidth() / 2;
                ApexShow.once(boss, ApexFx.WAVE, Dye.WATER, surface(boss.position()), body, body + ApexMoves.WAVE_REACH, ApexMoves.WAVE_REACH / ApexMoves.WAVE_SPEED, boss.combat().lockedYaw(), MoveRules.shape(Kind.TAIL_WAVE).angle(), 1.6);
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
            if (combat.phase() == Phase.STRIKE && combat.kind() == Kind.TAIL_WAVE) roll();
            else wave = -1;
        }
        jaws.tick();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.CHARGE && boss.isInWater()) sinks();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.TAIL_WAVE && boss.tickCount % 3 == 0)
            ApexShow.lasts(boss, 0, ApexFx.REACH, Dye.WATER, surface(boss.position()), boss.getBbWidth() / 2 + ApexMoves.WAVE_REACH, combat.lockedYaw(), MoveRules.shape(Kind.TAIL_WAVE).angle(), 0);
    }

    void hurt(DamageSource source, float amount) { jaws.hurt(source, amount); }

    private void roll() {
        wave = Math.min(wave + ApexMoves.WAVE_SPEED, ApexMoves.WAVE_REACH);
        double front = boss.getBbWidth() / 2 + wave;
        // It reaches each of them once, whether it caught them or not. In a pool it runs under whoever stands on dry ground.
        boss.partMoves().area(Kind.TAIL_WAVE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e)
                || (wet ? !e.isInWater() : !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE));
        if (wave < ApexMoves.WAVE_REACH) return;
        wave = -1;
        boss.combat().strikeDone();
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

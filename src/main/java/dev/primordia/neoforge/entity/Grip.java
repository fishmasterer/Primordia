package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * Server side: an apex holding on to one of those it fights, for as long as its strike goes on or until it is hurt enough to
 * let go ({@link ApexMoves#HUG_BREAKS}), which stuns it. Not saved.
 */
final class Grip {
    private final CreatureEntity boss;
    private final Kind kind;
    private final int lasts;
    /** What is seen and heard each time it squeezes. */
    private final Consumer<LivingEntity> squeezes;
    @Nullable private LivingEntity held;
    /** Ticks it has held on, and what it has lost meanwhile. */
    private int ticks;
    private double lost;

    Grip(CreatureEntity boss, Kind kind, int lasts, Consumer<LivingEntity> squeezes) {
        this.boss = boss;
        this.kind = kind;
        this.lasts = lasts;
        this.squeezes = squeezes;
    }

    boolean holds() { return held != null; }

    /** Takes hold of one in its shape: whoever it was reaching for, if they are there. */
    void take() {
        var caught = boss.partMoves().area(kind);
        held = caught.contains(boss.combat().aim()) ? boss.combat().aim() : caught.isEmpty() ? null : caught.get(0);
        ticks = 0;
        lost = 0;
        if (held == null) boss.combat().strikeDone();
    }

    void tick() {
        CombatState combat = boss.combat();
        boolean on = combat.phase() == Phase.STRIKE && combat.kind() == kind;
        if (held != null) {
            if (on && held.isAlive()) squeeze();
            else held = null;
        }
        if (on && held == null) combat.strikeDone();
    }

    private void squeeze() {
        ticks++;
        LivingEntity in = held;
        double yaw = Math.toRadians(boss.combat().lockedYaw()), far = boss.getBbWidth() / 2 + in.getBbWidth() / 2 + 0.1;
        Vec3 chest = boss.position().add(-Math.sin(yaw) * far, 0.3, Math.cos(yaw) * far);
        in.setDeltaMovement(chest.subtract(in.position()).scale(0.5));
        in.resetFallDistance();
        in.hurtMarked = true;
        AllyMoves.pin(in, 2);
        if (ticks % ApexMoves.SQUEEZE_TICKS == 0) {
            in.hurt(boss.damageSources().mobAttack(boss), (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * ApexMoves.SQUEEZE));
            squeezes.accept(in);
        }
        if (ticks < lasts) return;
        held = null;
        in.knockback(1.2, Math.sin(yaw), -Math.cos(yaw)); // tossed away
        in.hurtMarked = true;
        boss.combat().strikeDone();
    }

    /** It lost {@code amount} of its health to {@code source}. */
    void hurt(DamageSource source, float amount) {
        if (held == null || source.getEntity() == null) return;
        lost += amount * (source.getEntity() == held ? ApexMoves.HELD_SHARE : 1);
        if (lost < boss.getMaxHealth() * ApexMoves.HUG_BREAKS) return;
        held = null;
        boss.combat().stun(ApexMoves.HUG_STUN_TICKS);
    }
}

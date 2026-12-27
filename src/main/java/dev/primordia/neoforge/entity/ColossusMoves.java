package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.EarthClod;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the Frostmane Colossus's own moves ({@link ApexMoves}): snow rolling out from its fists, ice it throws, a
 * hug a pack can break, and a blizzard to slam in. Nothing it throws or calls down leaves a block. Not saved.
 */
final class ColossusMoves {
    private static final BlockParticleOption SNOW = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
    private static final BlockParticleOption ICE = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());

    private final CreatureEntity boss;
    /** How far the snow has rolled past its body, or negative for none; whom it has passed. */
    private double snow = -1;
    private final Set<LivingEntity> passed = new HashSet<>();
    @Nullable private LivingEntity held;
    /** Ticks it has held on, and what it has lost meanwhile. */
    private int hug;
    private double lost;
    private int blizzard;

    ColossusMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case AVALANCHE -> {
                snow = 0;
                passed.clear();
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.6f);
            }
            case BOULDER -> {
                LivingEntity at = boss.combat().aim();
                if (at != null && at.isAlive() && boss.canAttack(at)) EarthClod.launchIce(boss, at.position().add(0, at.getBbHeight() * 0.5, 0));
                boss.playSound(PrimordiaSounds.SWING.get(), 1.4f, 0.6f);
                boss.combat().strikeDone();
            }
            case HUG -> {
                // Only one: whoever it was reaching for, if they are there.
                var caught = boss.partMoves().area(Kind.HUG);
                held = caught.contains(boss.combat().aim()) ? boss.combat().aim() : caught.isEmpty() ? null : caught.get(0);
                hug = 0;
                lost = 0;
                if (held == null) boss.combat().strikeDone();
            }
            case WHITEOUT -> {
                blizzard = ApexMoves.BLIZZARD_TICKS;
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.6f, 0.5f);
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (snow >= 0) {
            if (now == Kind.AVALANCHE) roll(level);
            else snow = -1;
        }
        if (held != null) {
            if (now == Kind.HUG && held.isAlive()) squeeze(level);
            else held = null;
        }
        if (now == Kind.HUG && held == null) combat.strikeDone();
        if (blizzard > 0) blow(level);
        if (combat.phase() == Phase.TELL && boss.tickCount % 3 == 0) {
            if (combat.kind() == Kind.BOULDER) level.sendParticles(ICE, boss.getX(), boss.getY() + 0.2, boss.getZ(), 10, 0.8, 0.1, 0.8, 0.1);
            if (combat.kind() == Kind.AVALANCHE) level.sendParticles(SNOW, boss.getX(), boss.getY() + 0.2, boss.getZ(), 8, 0.8, 0.1, 0.8, 0.05);
        }
    }

    void hurt(DamageSource source, float amount) {
        if (held == null || source.getEntity() == null) return;
        lost += amount * (source.getEntity() == held ? ApexMoves.HELD_SHARE : 1);
        if (lost < boss.getMaxHealth() * ApexMoves.HUG_BREAKS) return;
        held = null;
        boss.combat().stun(ApexMoves.HUG_STUN_TICKS);
    }

    void ownIce(DamageSource source) {
        boss.combat().stun(ApexMoves.BOULDER_STUN_TICKS); // open first, so it can't bounce off its front
        boss.hurt(source, (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * MoveRules.shape(Kind.BOULDER).damage()));
    }

    // ---- the avalanche --------------------------------------------------------------------------------------

    private void roll(ServerLevel level) {
        snow = Math.min(snow + ApexMoves.AVALANCHE_SPEED, ApexMoves.AVALANCHE_REACH);
        double front = boss.getBbWidth() / 2 + snow;
        // It passes each of them once, whether they jumped it or not.
        boss.partMoves().area(Kind.AVALANCHE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e));
        int lumps = (int) Math.round(front * 7);
        for (int i = 0; i < lumps; i++) {
            double a = i * Math.PI * 2 / lumps, x = Math.cos(a) * front, z = Math.sin(a) * front;
            if (boss.partMoves().ringTo(x, z) < 1) continue;
            level.sendParticles(SNOW, boss.getX() + x, boss.getY() + 0.25, boss.getZ() + z, 3, 0.15, 0.15, 0.15, 0.08);
        }
        if (snow < ApexMoves.AVALANCHE_REACH) return;
        snow = -1;
        boss.combat().strikeDone();
    }

    // ---- the hug --------------------------------------------------------------------------------------------

    private void squeeze(ServerLevel level) {
        hug++;
        double yaw = Math.toRadians(boss.combat().lockedYaw()), far = boss.getBbWidth() / 2 + held.getBbWidth() / 2 + 0.1;
        Vec3 chest = boss.position().add(-Math.sin(yaw) * far, 0.3, Math.cos(yaw) * far);
        held.setDeltaMovement(chest.subtract(held.position()).scale(0.5));
        held.resetFallDistance();
        held.hurtMarked = true;
        AllyMoves.pin(held, 2);
        LivingEntity in = held;
        if (hug % ApexMoves.SQUEEZE_TICKS == 0) {
            in.hurt(boss.damageSources().mobAttack(boss), (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * ApexMoves.SQUEEZE));
            level.sendParticles(SNOW, in.getX(), in.getY(0.6), in.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
            boss.playSound(PrimordiaSounds.CRUNCH.get(), 0.7f, 0.7f);
        }
        if (hug < ApexMoves.HUG_TICKS) return;
        held = null;
        in.knockback(1.2, Math.sin(yaw), -Math.cos(yaw)); // tossed away
        in.hurtMarked = true;
        boss.combat().strikeDone();
    }

    // ---- the blizzard ---------------------------------------------------------------------------------------

    /** Thick snow round every player near it, and frost at the edges of what they see; it never freezes anyone. */
    private void blow(ServerLevel level) {
        blizzard--;
        if (!boss.isAlive()) blizzard = 0;
        for (ServerPlayer p : level.players()) {
            if (p.distanceTo(boss) > ApexMoves.BLIZZARD_RANGE) continue;
            level.sendParticles(p, ParticleTypes.SNOWFLAKE, true, p.getX(), p.getY() + 1.8, p.getZ(), 45, 4, 1.8, 4, 0.12);
            if (blizzard % 2 == 0) level.sendParticles(p, ParticleTypes.CLOUD, true, p.getX(), p.getY() + 1.2, p.getZ(), 7, 4, 1, 4, 0.08);
            if (blizzard > 30) p.setTicksFrozen(Math.max(p.getTicksFrozen(), Math.min(p.getTicksFrozen() + 6, p.getTicksRequiredToFreeze() - 10)));
        }
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: the Ashen Ribwalker's own moves ({@link ApexMoves}): the long reap marks the band it cuts, hands of soul fire
 * follow whoever it fights, and its rags turn shots away. The fire is only seen: nothing burns. Not saved.
 */
final class RibwalkerMoves {
    /** One hand on its way up. */
    private static final class Hand {
        final Vec3 at;
        int left = ApexMoves.HAND_RISES_TICKS;

        Hand(Vec3 at) { this.at = at; }
    }

    private final CreatureEntity boss;
    private final List<Hand> hands = new ArrayList<>();
    /** Hands still to be called up, and ticks until the next. */
    private int toCome, untilNext;
    private int shroud;

    RibwalkerMoves(CreatureEntity boss) { this.boss = boss; }

    boolean shrouded() { return shroud > 0; }

    boolean strikes(Kind k) {
        switch (k) {
            case GRASP -> {
                toCome = ApexMoves.HANDS;
                untilNext = 0;
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.2f, 0.5f);
            }
            case SHROUD -> {
                shroud = ApexMoves.SHROUD_TICKS;
                boss.playSound(PrimordiaSounds.SWING.get(), 1.2f, 0.5f);
            }
            default -> { return false; }
        }
        boss.combat().strikeDone();
        return true;
    }

    void tick(ServerLevel level) {
        if (toCome > 0 && --untilNext <= 0) call();
        hands.removeIf(h -> rises(level, h));
        if (shroud > 0) wrap(level);
        CombatState combat = boss.combat();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.REAP && boss.tickCount % 3 == 0) band(level);
    }

    /** The next hand, under whoever it is fighting now. */
    private void call() {
        LivingEntity t = boss.getTarget();
        toCome--;
        untilNext = ApexMoves.HAND_EVERY_TICKS;
        if (t == null || !t.isAlive() || t.distanceTo(boss) > ApexMoves.GRASP_RANGE + 4) toCome = 0;
        else hands.add(new Hand(StalkerMoves.ground(boss.level(), t.position())));
    }

    /** @return whether it is over */
    private boolean rises(ServerLevel level, Hand h) {
        double r = ApexMoves.GRASP_RADIUS;
        if (--h.left > 0) {
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + h.left * 0.3;
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, h.at.x + Math.cos(a) * r, h.at.y + 0.1, h.at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
            return false;
        }
        // Five fingers and a palm.
        for (int f = 0; f < 5; f++) {
            double a = f * Math.PI * 2 / 5;
            for (double up = 0; up < 2; up += 0.25)
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, h.at.x + Math.cos(a) * 0.6, h.at.y + up, h.at.z + Math.sin(a) * 0.6, 1, 0.03, 0.03, 0.03, 0.005);
        }
        level.sendParticles(ParticleTypes.SOUL, h.at.x, h.at.y + 0.5, h.at.z, 8, 0.4, 0.3, 0.4, 0.03);
        level.playSound(null, h.at.x, h.at.y, h.at.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 0.8f, 0.6f);
        var shape = MoveRules.shape(Kind.GRASP);
        float damage = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(h.at, h.at).inflate(r + 1, 0.5, r + 1).expandTowards(0, 1, 0), boss.partMoves()::isFoe)) {
            if (Math.hypot(e.getX() - h.at.x, e.getZ() - h.at.z) > r + e.getBbWidth() / 2) continue;
            if (e instanceof Player p && p.isBlocking()) p.disableShield();
            if (!e.hurt(boss.damageSources().indirectMagic(boss, boss), damage)) continue;
            e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1, 0.2).add(0, shape.lift(), 0));
            e.hurtMarked = true;
        }
        return true;
    }

    private void wrap(ServerLevel level) {
        shroud--;
        double r = boss.getBbWidth() * 0.7;
        for (int i = 0; i < 3; i++) {
            double a = boss.tickCount * 0.35 + i * Math.PI * 2 / 3;
            level.sendParticles(ParticleTypes.ASH, boss.getX() + Math.cos(a) * r, boss.getY(0.3 + 0.25 * i), boss.getZ() + Math.sin(a) * r, 4, 0.1, 0.2, 0.1, 0);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, boss.getX() + Math.cos(a) * r, boss.getY(0.3 + 0.25 * i), boss.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /** Where the reap cuts: its outer edge, and the inner one it is safe within. */
    private void band(ServerLevel level) {
        var shape = MoveRules.shape(Kind.REAP);
        double body = boss.getBbWidth() / 2, half = Math.toRadians(shape.angle() / 2), yaw = Math.toRadians(boss.combat().lockedYaw());
        for (double r : new double[] {body + ApexMoves.REAP_INSIDE, body + shape.reach()}) {
            int n = (int) Math.round(r * 5);
            for (int i = 0; i <= n; i++) {
                double a = yaw - half + 2 * half * i / n;
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, boss.getX() - Math.sin(a) * r, boss.getY() + 0.1, boss.getZ() + Math.cos(a) * r, 1, 0, 0, 0, 0);
            }
        }
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossReach;
import dev.primordia.core.progress.StageGoals.Rank;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;

/**
 * Keeps a wild alpha with its herd (rules in {@link BossReach}): led too far off, it drops the fight and walks back,
 * recovering, with its hide closed to everyone. Not saved.
 */
public final class AlphaLeash {
    /** How often it sets off again, in case something else sent it elsewhere, and how fast it goes. */
    private static final int STEP_TICKS = 10;
    private static final double SPEED = 1.3;

    private final CreatureEntity boss;
    /** Where its herd is, for as long as it has someone to fight. */
    @Nullable private BlockPos herd;
    private int left;

    AlphaLeash(CreatureEntity boss) { this.boss = boss; }

    /** On its way back: it fights nobody. */
    public boolean returning() { return left > 0; }

    /** Every server tick, after its target is settled. */
    void tick() {
        if (boss.rank() != Rank.ALPHA || !boss.bossUnstick().applies()) {
            left = 0;
            herd = null;
            return;
        }
        if (returning()) {
            walk();
            return;
        }
        if (!boss.recovery().fighting() && (boss.getTarget() == null || !BossRecovery.playersSide(boss.getTarget()))) {
            herd = null;
            return;
        }
        if (herd == null) herd = boss.bossUnstick().home() != null ? boss.bossUnstick().home() : boss.blockPosition();
        if (!BossReach.tooFar(off()) || boss.combat().busy() || boss.bossUnstick().leaping()) return;
        left = BossReach.LEASH_WALK_TICKS;
        boss.recovery().turnBack();
        walk();
    }

    private double off() { return Math.hypot(boss.getX() - herd.getX() - 0.5, boss.getZ() - herd.getZ() - 0.5); }

    private void walk() {
        boss.setTarget(null);
        boss.setLastHurtByMob(null);
        if (off() <= BossReach.LEASH_BACK) {
            left = 0;
            herd = null;
            boss.getNavigation().stop();
        } else if (--left <= 0) {
            boss.bossUnstick().putHome();
            herd = null;
        } else if (left % STEP_TICKS == STEP_TICKS - 1) boss.getNavigation().moveTo(herd.getX() + 0.5, herd.getY(), herd.getZ() + 0.5, SPEED);
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.PackPlays.Command;
import dev.primordia.core.companion.PackTactics;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * A badly hurt companion falls back to its owner instead of fighting on until it is downed (rules in
 * {@link PackTactics}). It drops its target and comes to your side, where you can feed it; it rejoins the fight at
 * half health, or after half a minute whatever its health. Sent all in it doesn't, and called back by its owner
 * ({@code PackPlays.Command}) it comes whatever its health.
 */
public final class RetreatGoal extends Goal {
    private final CreatureEntity c;
    private int left;
    private long restUntil;
    /** It was called back, rather than badly hurt. */
    private boolean called;

    public RetreatGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean inFight() {
        return c.getTarget() != null || (c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 100);
    }

    private boolean should(boolean retreating) {
        return hasOwner() && PackPlan.command(c) != Command.ALL_IN
                && PackTactics.fallsBack(c.getHealth() / c.getMaxHealth(), c.order(), retreating);
    }

    private boolean hasOwner() {
        LivingEntity owner = c.getOwner();
        return c.isTame() && c.groupOwner().isEmpty() && !c.isDowned() && owner != null && owner.isAlive() && owner.level() == c.level()
                && c.distanceToSqr(owner) < 32 * 32;
    }

    /** Its owner wants it back, it has nothing to defend them from, and it isn't there yet. */
    private boolean comes() {
        return c.packFight().calledBack() && c.order() != Order.STAY && c.getTarget() == null && hasOwner()
                && c.distanceToSqr(c.getOwner()) > PackTactics.RETREAT_TO * PackTactics.RETREAT_TO;
    }

    @Override
    public boolean canUse() {
        called = comes();
        return called || c.isTame() && c.level().getGameTime() >= restUntil && inFight() && should(false);
    }

    @Override
    public boolean canContinueToUse() {
        return called ? comes() : left > 0 && should(true);
    }

    @Override
    public void start() {
        left = PackTactics.RETREAT_TICKS;
        if (called) return;
        c.packFight().fallingBack(true);
        c.setTarget(null);
        if (c.getOwner() instanceof ServerPlayer owner)
            owner.displayClientMessage(Notify.text("entity.creature_entity.falls_back", c.getName().getString()), true);
    }

    @Override
    public void stop() {
        if (!called) restUntil = c.level().getGameTime() + PackTactics.RETREAT_TICKS;
        c.packFight().fallingBack(false);
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        left--;
        if (c.getTarget() != null) c.setTarget(null); // the defend goals keep pointing it back at the fight
        LivingEntity owner = c.getOwner();
        if (owner == null) return;
        if (c.distanceToSqr(owner) > PackTactics.RETREAT_TO * PackTactics.RETREAT_TO) {
            if (left % 10 == 0 || c.getNavigation().isDone()) c.getNavigation().moveTo(owner, 1.3);
        } else {
            c.getNavigation().stop();
        }
    }
}

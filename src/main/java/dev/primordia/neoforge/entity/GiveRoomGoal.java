package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.Order;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A companion in front of its owner while they mine, build or win over a creature steps to their side or behind them.
 * Swinging an arm is what mining and building have in common, so that is what it goes by. It never leaves a fight for it.
 */
final class GiveRoomGoal extends Goal {
    private final CreatureEntity c;
    private int wait, busyUntil;
    private Vec3 to;

    GiveRoomGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false;
        wait = 5; // canUse runs every other tick
        if (!c.ownCompanion() || c.order() == Order.NEST || c.isOrderedToSit() || c.isDowned() || c.getTarget() != null || c.holdAt() != null
                || !(c.getOwner() instanceof ServerPlayer p) || p.level() != c.level()) return false;
        if (p.swinging || wooing(p)) busyUntil = c.tickCount + CompanionRules.WAY_TICKS;
        if (c.tickCount >= busyUntil || !CompanionRules.inTheWay(p.getYRot(), c.getX() - p.getX(), c.getZ() - p.getZ())) return false;
        to = aside(p);
        return true;
    }

    private boolean wooing(ServerPlayer p) {
        return !p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(8), o -> o.impress().active() && o.impress().includes(p)).isEmpty();
    }

    /** Behind the owner, to the side it already is on. */
    private Vec3 aside(ServerPlayer p) {
        double yaw = Math.toRadians(p.getYRot()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double side = (c.getX() - p.getX()) * fz - (c.getZ() - p.getZ()) * fx >= 0 ? 2 : -2;
        return p.position().add(-fx * 2 + fz * side, 0, -fz * 2 - fx * side);
    }

    @Override
    public void start() { c.getNavigation().moveTo(to.x, to.y, to.z, 1.2); }

    @Override
    public boolean canContinueToUse() { return !c.getNavigation().isDone() && c.getTarget() == null; }

    @Override
    public void stop() { c.getNavigation().stop(); }
}

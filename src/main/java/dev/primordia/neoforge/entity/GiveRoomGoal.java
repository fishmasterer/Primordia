package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.Order;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A companion in front of its owner steps to their side or behind them while they mine, build or win over a creature, and
 * also once they have stood still for a moment, so that the pack doesn't fill the view. Swinging an arm is what mining and
 * building have in common, so that is what it goes by. It never leaves a fight for it, nor an owner who has something for it.
 */
final class GiveRoomGoal extends Goal {
    /** An owner who has moved this far between two looks isn't standing still, blocks. */
    private static final double STILL = 0.15;

    private final CreatureEntity c;
    private int wait, busyUntil;
    /** Since when it has been in the way of an owner who stands still, or -1. */
    private int inWaySince = -1;
    private Vec3 ownerAt = Vec3.ZERO;
    private boolean left;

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
        boolean still = p.position().subtract(ownerAt).horizontalDistanceSqr() < STILL * STILL && !p.isPassenger();
        ownerAt = p.position();
        if (p.swinging || wooing(p)) busyUntil = c.tickCount + CompanionRules.WAY_TICKS;
        double dx = c.getX() - p.getX(), dz = c.getZ() - p.getZ();
        if (!CompanionRules.inTheWay(p.getYRot(), dx, dz)) {
            inWaySince = -1;
            return false;
        }
        if (c.tickCount >= busyUntil) {
            if (!still || hasSomethingForIt(p)) {
                inWaySince = -1;
                return false;
            }
            if (inWaySince < 0) inWaySince = c.tickCount;
            if (c.tickCount - inWaySince < CompanionRules.givesRoomAfter(p.getYRot(), dx, dz)) return false;
        }
        double yaw = Math.toRadians(p.getYRot());
        left = dx * Math.cos(yaw) + dz * Math.sin(yaw) >= 0;
        return true;
    }

    private static boolean wooing(ServerPlayer p) {
        return dev.primordia.neoforge.social.Social.wooed(p).isPresent();
    }

    /** Food in hand, a pouch or another window open, or crouched to reach its pouch. */
    private boolean hasSomethingForIt(ServerPlayer p) {
        return p.isCrouching() || p.containerMenu != p.inventoryMenu || c.offersFood(p);
    }

    @Override
    public void start() {
        inWaySince = -1;
        if (!go(left, true) && !go(!left, true)) go(left, false); // a wall on that side, or on both: as far as it can
    }

    private boolean go(boolean left, boolean allTheWay) {
        if (c.getOwner() == null) return true;
        double[] at = CompanionRules.aside(c.getOwner().getYRot(), left, c.getId());
        Vec3 to = c.getOwner().position().add(at[0], 0, at[1]);
        var path = c.getNavigation().createPath(to.x, to.y, to.z, 1);
        return path != null && (path.canReach() || !allTheWay) && c.getNavigation().moveTo(path, 1.2);
    }

    @Override
    public boolean canContinueToUse() { return !c.getNavigation().isDone() && c.getTarget() == null; }

    @Override
    public void stop() { c.getNavigation().stop(); }
}

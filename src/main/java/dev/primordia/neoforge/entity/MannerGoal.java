package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.Order;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * How a companion walks with its owner, by its nature: a playful one runs ahead and doubles back, a curious one stops to
 * look at things and catches up, a lazy one lets its owner go first, and a skittish one keeps close and starts at loud
 * noises. Never in a fight, a stalk or on an order.
 */
final class MannerGoal extends Goal {
    private static final int CHECK = 10;
    /** The owner is on their way at this many blocks a tick or more. */
    private static final double WALKS = 0.08;
    private static final double AHEAD = 7, CLOSE = 4.5, TOO_FAR = 12;

    private final CreatureEntity c;
    private int nextLook, nextAct, until;
    @Nullable private Vec3 ownerAt, way, to;
    @Nullable private LivingEntity sees;
    @Nullable private Personality doing;
    private boolean back, startled;

    MannerGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean free() {
        return c.ownCompanion() && c.travelsWithOwner() && c.order() != Order.STAY && c.getTarget() == null && c.holdAt() == null && !c.isDowned() && !c.isPassenger()
                && !c.isVehicle() && !c.isLeashed() && !c.isInWater() && !c.isGliding() && !c.elements().waits() && !c.isBaby();
    }

    @Override
    public boolean canUse() {
        Vec3 noise = c.temper().noise();
        if (noise == null && c.tickCount < nextLook || !free() || !(c.getOwner() instanceof ServerPlayer p) || p.level() != c.level()) return false;
        if (noise != null) {
            startled = true;
            Vec3 off = p.position().subtract(noise).multiply(1, 0, 1).normalize();
            to = p.position().add(off.scale(2));
            until = c.tickCount + 40;
            return true;
        }
        startled = false;
        Vec3 was = ownerAt;
        int since = c.tickCount - nextLook + CHECK;
        nextLook = c.tickCount + CHECK;
        ownerAt = p.position();
        if (was == null || since > CHECK * 3 || !p.onGround() || p.isCrouching()) return false;
        way = ownerAt.subtract(was).multiply(1, 0, 1);
        if (way.length() < WALKS * since || way.length() > since || c.distanceTo(p) > TOO_FAR) return false;
        way = way.normalize();
        doing = c.temper().temperament();
        Vec3 off = c.position().subtract(ownerAt).multiply(1, 0, 1);
        switch (doing) {
            case SKITTISH -> {
                if (off.length() < CLOSE) return false;
                until = c.tickCount + 40;
            }
            case LAZY -> {
                if (off.length() > 5 || off.dot(way) < 0.5) return false;
                until = c.tickCount + 30;
            }
            case PLAYFUL -> {
                if (c.tickCount < nextAct) return false;
                back = false;
                to = ownerAt.add(way.scale(AHEAD)).add(way.yRot((float) Math.PI / 2).scale(c.getRandom().nextInt(5) - 2));
                until = c.tickCount + 70;
                nextAct = until + 160 + c.getRandom().nextInt(240);
            }
            case CURIOUS -> {
                if (c.tickCount < nextAct) return false;
                sees = c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(9), e -> e != c && e != p && !c.isAlliedTo(e) && c.getSensing().hasLineOfSight(e))
                        .stream().findFirst().orElse(null);
                to = c.position().add(way.yRot(c.getRandom().nextBoolean() ? 1.3f : -1.3f).scale(4)).add(0, c.getRandom().nextDouble(), 0);
                until = c.tickCount + 45 + c.getRandom().nextInt(30);
                nextAct = until + 240 + c.getRandom().nextInt(300);
            }
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return c.tickCount < until && free() && !PackStalk.reads(c) && c.getOwner() instanceof ServerPlayer p && p.level() == c.level() && c.distanceTo(p) <= TOO_FAR + 4;
    }

    @Override
    public void start() {
        c.getNavigation().stop();
        if (startled) go(to, 1.5);
        else if (doing == Personality.PLAYFUL) go(to, 1.5);
    }

    private void go(Vec3 at, double speed) { c.getNavigation().moveTo(at.x, at.y, at.z, speed); }

    @Override
    public void stop() {
        c.getNavigation().stop();
        sees = null;
    }

    @Override
    public void tick() {
        LivingEntity owner = c.getOwner();
        if (owner == null) return;
        if (startled) {
            Vec3 noise = c.temper().noise();
            if (noise != null) c.getLookControl().setLookAt(noise.x, noise.y, noise.z);
            return;
        }
        switch (doing) {
            case SKITTISH -> {
                c.getLookControl().setLookAt(owner);
                if (c.distanceTo(owner) < 2.5) until = 0;
                else if (c.tickCount % 5 == 0) c.getNavigation().moveTo(owner, 1.1);
            }
            case LAZY -> c.getLookControl().setLookAt(owner);
            case PLAYFUL -> {
                if (!c.getNavigation().isDone()) return;
                if (back) until = 0;
                else {
                    back = true;
                    go(owner.position().add(way.yRot((float) Math.PI / 2).scale(1.5)), 1.4);
                }
            }
            case CURIOUS -> {
                if (sees != null && sees.isAlive()) c.getLookControl().setLookAt(sees);
                else c.getLookControl().setLookAt(to.x, to.y, to.z);
            }
        }
    }
}

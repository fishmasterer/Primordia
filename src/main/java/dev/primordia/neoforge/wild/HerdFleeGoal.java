package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.FoodChain;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A wild herd member running from a hunter after the alarm (see {@link FoodChains#alarm}): first to the point the
 * whole herd was given, so they leave together, then on away from the hunter for as long as it keeps coming.
 */
public final class HerdFleeGoal extends Goal {
    private final CreatureEntity c;
    private int repath;
    private static final int TRIES = 4;

    public HerdFleeGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        FoodChains.State s = c.foodChain();
        return s.threat() != null && s.threat().isAlive() && !c.isTame() && !c.isDowned() && !c.impress().active()
                && c.level().getGameTime() < s.panicUntil;
    }

    @Override
    public void start() {
        repath = 0;
        Vec3 to = c.foodChain().fleeTo;
        if (to == null || !c.elements().canStayAt(net.minecraft.core.BlockPos.containing(to)) || !c.getNavigation().moveTo(to.x, to.y, to.z, FoodChain.FLEE_SPEED)) away();
    }

    @Override
    public void stop() {
        c.getNavigation().stop();
    }

    @Override
    public void tick() {
        FoodChains.State s = c.foodChain();
        LivingEntity threat = s.threat();
        if (threat == null) return;
        // Still being chased: the panic lasts as long as the hunter is on someone close by.
        boolean hunting = threat instanceof CreatureEntity h && h.foodChain().prey() != null;
        if (hunting && c.distanceToSqr(threat) < FoodChain.ALARM_RANGE * FoodChain.ALARM_RANGE)
            s.panicUntil = c.level().getGameTime() + FoodChain.PANIC_TICKS;
        if (--repath <= 0 && c.getNavigation().isDone()) {
            repath = 5;
            away();
        }
    }

    private void away() {
        LivingEntity threat = c.foodChain().threat();
        if (threat == null) return;
        Vec3 to = null;
        for (int i = 0; i < TRIES && to == null; i++) { // not up the beach, nor out to sea
            to = DefaultRandomPos.getPosAway(c, 16, 7, threat.position());
            if (to != null && !c.elements().canStayAt(net.minecraft.core.BlockPos.containing(to))) to = null;
        }
        if (to != null) c.getNavigation().moveTo(to.x, to.y, to.z, FoodChain.FLEE_SPEED);
    }
}

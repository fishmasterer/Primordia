package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * What somebody on foot does about a vehicle in a siege, before anything else it was about to do (docs/sieges.md, "Machines and people"): it
 * steps out of the way of one that moves, keeps down while one aims at it, and goes for one it is to climb on. {@link Machines} says which.
 */
final class OnFootGoal extends Goal {
    /** Before the goals that have it fight, which start at 0. */
    static final int FIRST = -1;

    private final CreatureEntity c;

    OnFootGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        return c.isAlive() && !c.isDowned() && !c.champion().on() && !c.isPassenger() && Machines.task(c) != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        c.dropMove();
        c.setTarget(null);
        c.getNavigation().stop();
    }

    @Override
    public void stop() {
        c.getNavigation().stop();
    }

    @Override
    public void tick() {
        Machines.Task t = Machines.task(c);
        if (t == null) return;
        switch (t.kind()) {
            case ASIDE -> c.getMoveControl().setWantedPosition(t.to().x, t.to().y, t.to().z, 1.4);
            case PINNED -> {
                c.getNavigation().stop();
                c.getLookControl().setLookAt(c.getX(), c.getY() - 1, c.getZ() + 0.1);
            }
            case BOARD -> {
                if (!(c.level() instanceof net.minecraft.server.level.ServerLevel l) || !(l.getEntity(t.vehicle()) instanceof VehicleEntity v) || Machines.on(c)) return;
                Vec3 to = v.position();
                if (c.getNavigation().isDone() || c.tickCount % 10 == 0) c.getNavigation().moveTo(to.x, to.y, to.z, 1.25);
                c.getLookControl().setLookAt(v, 30, 30);
            }
        }
    }
}

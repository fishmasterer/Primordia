package dev.primordia.neoforge.social;

import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** A creature that has just come to trust someone comes up to them, touches heads and steps back ({@link ImpressEncounter#touch}). */
public final class TouchGoal extends Goal {
    private final CreatureEntity c;

    public TouchGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() { return c.impress().touching(c); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() { c.impress().touch(c); }

    @Override
    public void stop() { c.getNavigation().stop(); }
}

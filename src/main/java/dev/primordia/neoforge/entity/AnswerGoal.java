package dev.primordia.neoforge.entity;

import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** A pack creature getting out of the way of a wind-up, or bracing for it ({@link PackFight}); then it goes back to the fight. */
final class AnswerGoal extends Goal {
    private final CreatureEntity c;
    private int ticks;

    AnswerGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() { return c.isTame() && !c.combat().busy() && c.packFight().acting(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() { ticks = 0; }

    @Override
    public void stop() { c.getNavigation().stop(); }

    @Override
    public void tick() { c.packFight().act(ticks++); }
}

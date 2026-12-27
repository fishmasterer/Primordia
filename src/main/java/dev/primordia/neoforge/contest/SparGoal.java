package dev.primordia.neoforge.contest;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** How a creature fights a bout, at the Games and in a championship: it closes on its foe and strikes once a second, and does nothing else. */
public final class SparGoal extends Goal {
    private final CreatureEntity c;
    private final BooleanSupplier in;
    private final Supplier<LivingEntity> foe;
    private int cooldown;

    /**
     * @param in  whether it is still in the bout
     * @param foe whom it is after now; null for nobody
     */
    public SparGoal(CreatureEntity c, BooleanSupplier in, Supplier<LivingEntity> foe) {
        this.c = c;
        this.in = in;
        this.foe = foe;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.TARGET));
    }

    public static boolean reaches(CreatureEntity c, LivingEntity foe) { return c.distanceTo(foe) <= c.getBbWidth() / 2 + foe.getBbWidth() / 2 + 1.5; }

    @Override
    public boolean canUse() { return c.isAlive() && in.getAsBoolean(); }

    @Override
    public boolean canContinueToUse() { return canUse(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        if (cooldown > 0) cooldown--;
        LivingEntity at = foe.get();
        if (at == null) return;
        c.getLookControl().setLookAt(at, 30, 30);
        if (c.getNavigation().isDone() || Ticks.every(c, 10)) c.getNavigation().moveTo(at, 1.15);
        if (cooldown == 0 && reaches(c, at)) {
            c.swing(InteractionHand.MAIN_HAND);
            c.doHurtTarget(at);
            cooldown = 20;
        }
    }
}

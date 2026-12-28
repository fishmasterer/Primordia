package dev.primordia.neoforge.contest;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** How a creature fights a bout, in a championship: it closes on its foe and strikes once a second, and does nothing else. */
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

    /** Whether a blow gets there: close enough sideways, and no further up or down than from the ground to a top {@code ColosseumLid} leaves open. */
    public static boolean reaches(CreatureEntity c, LivingEntity foe) {
        double up = Math.max(foe.getY() - c.getY() - c.getBbHeight(), c.getY() - foe.getY() - foe.getBbHeight());
        return Math.hypot(foe.getX() - c.getX(), foe.getZ() - c.getZ()) <= c.getBbWidth() / 2 + foe.getBbWidth() / 2 + 1.5 && up <= 1.5;
    }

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
        if (c.isInWater() && Math.abs(at.getY() - c.getY()) > 1) c.setDeltaMovement(c.getDeltaMovement().add(0, Math.signum(at.getY() - c.getY()) * .03, 0));
        if (cooldown == 0 && reaches(c, at)) {
            c.swing(InteractionHand.MAIN_HAND);
            c.doHurtTarget(at);
            cooldown = 20;
        }
    }
}

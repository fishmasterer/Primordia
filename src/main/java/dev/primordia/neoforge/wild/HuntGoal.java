package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.spawn.HerdRhythm;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A hungry wild meat-eater's stalk (see {@link FoodChains}): it picks the weakest animal of another species in
 * sight, or a wild vanilla meat animal, and creeps up on it. When it is close enough, or the herd has seen it, it charges with its packmates and
 * the usual fight goal takes over. Runs only while the herd is out foraging, in place of its wandering.
 */
public final class HuntGoal extends Goal {
    private final CreatureEntity c;
    @Nullable private LivingEntity prey;
    private int stalked, repath, wait;

    public HuntGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The animal being stalked, for tests and commands. */
    @Nullable public LivingEntity stalking() { return prey; }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false; // a look round about every two seconds (idle goals are asked every other tick)
        wait = 20;
        if (!HerdRhythmGoal.applies(c) || !FoodChains.hungry(c)) return false;
        if (HerdRhythmGoal.phaseOf(c) != HerdRhythm.Phase.FORAGE) return false;
        prey = FoodChains.pickPrey(c);
        return prey != null;
    }

    @Override
    public boolean canContinueToUse() {
        return prey != null && FoodChains.stillPrey(prey) && c.elements().hunts(prey) && HerdRhythmGoal.applies(c) && stalked < FoodChain.STALK_TICKS
                && c.distanceToSqr(prey) < (FoodChain.SCAN_RANGE + 8.0) * (FoodChain.SCAN_RANGE + 8.0);
    }

    @Override
    public void start() {
        stalked = 0;
        repath = 0;
    }

    @Override
    public void stop() {
        // A stalk that ran out of time is a failed hunt; one that ended in the charge or a fight is not.
        if (prey != null && c.getTarget() == null && stalked >= FoodChain.STALK_TICKS)
            c.foodChain().retryAt = c.level().getGameTime() + FoodChain.RETRY_TICKS;
        prey = null;
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (prey == null) return;
        stalked++;
        c.getLookControl().setLookAt(prey, 30, 30);
        boolean seen = prey instanceof CreatureEntity p && p.foodChain().threat() == c;
        if (seen || c.distanceToSqr(prey) <= FoodChain.POUNCE_RANGE * FoodChain.POUNCE_RANGE) {
            FoodChains.charge(c, prey);
            return;
        }
        if (--repath <= 0) {
            repath = 10;
            c.getNavigation().moveTo(prey, FoodChain.STALK_SPEED);
            if (FoodChains.look(prey, c)) FoodChains.charge(c, prey); // seen: no point creeping any more
        }
    }
}

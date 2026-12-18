package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.HerdLife;
import dev.primordia.core.wild.spawn.HerdRhythm;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A wild herd's young (rules in {@link HerdLife}): each keeps to the grown member nearest it, trotting back when
 * it falls behind, and now and then plays with another young one, a chase with a hop in it. The rest of the time
 * it lives the herd's day like everyone else.
 */
public final class YoungGoal extends Goal {
    private final CreatureEntity c;
    @Nullable private CreatureEntity guardian, playmate;
    private HerdLife.Young doing = HerdLife.Young.STAY;
    private int wait, left, repath;

    public YoungGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** The grown one it keeps to, and what it is doing, for tests. */
    @Nullable public CreatureEntity guardian() { return guardian; }

    public HerdLife.Young doing() { return doing; }

    @Override
    public boolean canUse() {
        if (!c.isBaby() || --wait > 0) return false; // a look about once a second (idle goals are asked every other tick)
        wait = 10;
        if (!HerdRhythmGoal.applies(c) || !HerdLives.inHerd(c) || c.isAsleep()) return false;
        if (guardian == null || !guardian.isAlive() || guardian.isBaby() || c.distanceToSqr(guardian) > 24 * 24)
            guardian = HerdLives.guardian(c, 24);
        if (guardian == null) return false;
        boolean day = HerdRhythmGoal.phaseOf(c) != HerdRhythm.Phase.SLEEP;
        playmate = day ? FoodChains.herd(c, 8).stream().filter(m -> m != c && m.isBaby() && !m.isAsleep()).findFirst().orElse(null) : null;
        doing = HerdLife.next(c.distanceTo(guardian), playmate != null, c.getRandom().nextDouble());
        return doing != HerdLife.Young.STAY;
    }

    @Override
    public boolean canContinueToUse() {
        if (left <= 0 || !c.isBaby() || !HerdRhythmGoal.applies(c) || guardian == null || !guardian.isAlive()) return false;
        if (doing == HerdLife.Young.FOLLOW) return c.distanceToSqr(guardian) > HerdLife.STAY_CLOSE * HerdLife.STAY_CLOSE;
        return playmate != null && playmate.isAlive() && c.distanceToSqr(guardian) < HerdLife.GUARD_RANGE * HerdLife.GUARD_RANGE;
    }

    @Override
    public void start() {
        repath = 0;
        left = doing == HerdLife.Young.PLAY ? HerdLife.PLAY_TICKS : 200;
        if (doing == HerdLife.Young.PLAY) c.celebrate(); // the hop
    }

    @Override
    public void stop() {
        doing = HerdLife.Young.STAY;
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        left--;
        if (--repath > 0) return;
        repath = 10;
        if (doing == HerdLife.Young.FOLLOW && guardian != null) c.getNavigation().moveTo(guardian, 1.1);
        else if (doing == HerdLife.Young.PLAY && playmate != null) c.getNavigation().moveTo(playmate, 1.2);
    }
}

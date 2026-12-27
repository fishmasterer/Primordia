package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.neoforge.wild.spawn.WaterLifeGoal;
import net.minecraft.world.phys.Vec3;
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

    /** Living free with nothing else to do, on land or in the water. */
    private boolean free() { return c.isAquatic() ? WaterLifeGoal.applies(c) : HerdRhythmGoal.applies(c); }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false; // a look round about every two seconds (idle goals are asked every other tick)
        wait = 20;
        if (!free() || !FoodChains.hungry(c) || dev.primordia.core.wild.DeepLife.hangs(DeepLives.way(c))) return false;
        if (HerdRhythmGoal.phaseOf(c) != HerdRhythm.Phase.FORAGE) return false;
        prey = FoodChains.pickPrey(c);
        return prey != null;
    }

    @Override
    public boolean canContinueToUse() {
        return prey != null && FoodChains.stillPrey(prey) && c.elements().hunts(prey) && free() && stalked < FoodChain.STALK_TICKS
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
        SeaLife.Way way = FoodChains.way(c);
        Vec3 place = way == SeaLife.Way.PACK ? place() : null;
        // A pack in the sea goes on round a school that has seen it: the school balls up, and the pack closes on the ball.
        if (seen && place == null || SeaLife.strikes(way, c.distanceTo(prey), place != null && allInPlace, stalked)) {
            FoodChains.charge(c, prey);
            return;
        }
        if (--repath <= 0) {
            repath = 10;
            if (way == SeaLife.Way.LURK) { // it lies still and lets them come
                c.getNavigation().stop();
                return;
            }
            if (place != null) c.getNavigation().moveTo(place.x, place.y, place.z, 1.0);
            else c.getNavigation().moveTo(prey, FoodChain.STALK_SPEED);
            if (FoodChains.look(prey, c) && place == null) FoodChains.charge(c, prey); // seen: no point creeping any more
        }
    }

    /** Whether the whole pack was round the prey when last looked at. */
    private boolean allInPlace;

    /** This one's place round the prey, each of the pack with its own so that they close a school in; null for one alone. */
    @Nullable
    private Vec3 place() {
        var pack = FoodChains.pack(c).stream().sorted(java.util.Comparator.comparing(net.minecraft.world.entity.Entity::getUUID)).toList();
        if (pack.size() < 2) return null;
        CreatureEntity first = pack.getFirst();
        double from = Math.atan2(first.getZ() - prey.getZ(), first.getX() - prey.getX());
        allInPlace = true;
        Vec3 mine = null;
        for (int i = 0; i < pack.size(); i++) {
            double[] d = SeaLife.ring(i, pack.size(), from);
            Vec3 at = new Vec3(prey.getX() + d[0], prey.getY(), prey.getZ() + d[1]);
            if (pack.get(i) == c) {
                double[] next = SeaLife.round(c.getX() - prey.getX(), c.getZ() - prey.getZ(), d[0], d[1]);
                mine = new Vec3(prey.getX() + next[0], prey.getY(), prey.getZ() + next[1]);
            }
            if (pack.get(i).position().distanceToSqr(at) > SeaLife.IN_PLACE * SeaLife.IN_PLACE) allInPlace = false;
        }
        return mine;
    }
}

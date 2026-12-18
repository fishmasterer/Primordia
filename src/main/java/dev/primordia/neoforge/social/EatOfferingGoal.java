package dev.primordia.neoforge.social;

import dev.primordia.core.social.Memory;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.EnumSet;

/**
 * A wild creature eats food left on the ground for it: it walks to a dropped item it eats and takes one. If a
 * player threw it, the animal remembers them for it ({@link Memory#OFFERING}), which is how a species too shy to
 * be fed by hand is won over. Meat left for a hungry hunter takes the edge off its hunger for half a day.
 */
public final class EatOfferingGoal extends Goal {
    /** How far it notices food on the ground, and how long an item must have lain there. */
    public static final double RANGE = 8;
    public static final int MIN_AGE = 20;

    private final CreatureEntity c;
    @Nullable private ItemEntity food;
    private int wait, repath, left;

    public EatOfferingGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean eats(ItemEntity item) {
        return item.isAlive() && item.getAge() >= MIN_AGE && item.getItem().has(DataComponents.FOOD)
                && c.diet().accepts(CreatureEntity.isMeat(item.getItem()));
    }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false; // a look about every two seconds (idle goals are asked every other tick)
        wait = 20;
        if (!HerdRhythmGoal.applies(c) || c.isAsleep() || c.genome().isEmpty()) return false;
        food = c.level().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(RANGE, 3, RANGE), this::eats).stream()
                .min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        return food != null;
    }

    @Override
    public boolean canContinueToUse() {
        return food != null && left > 0 && eats(food) && HerdRhythmGoal.applies(c);
    }

    @Override
    public void start() {
        repath = 0;
        left = 300;
    }

    @Override
    public void stop() {
        food = null;
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ItemEntity item = food;
        if (item == null) return;
        left--;
        double reach = 1.2 + c.getBbWidth() / 2;
        if (c.distanceToSqr(item) > reach * reach) {
            if (--repath <= 0) {
                repath = 10;
                c.getNavigation().moveTo(item, 0.8);
            }
            return;
        }
        FoodProperties props = item.getItem().get(DataComponents.FOOD);
        boolean meat = CreatureEntity.isMeat(item.getItem());
        item.getItem().shrink(1);
        if (item.getItem().isEmpty()) item.discard();
        c.playEat();
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
        if (props != null) c.heal(props.nutrition());
        c.remember();
        if (meat) FoodChains.feed(c, FoodChain.SATED_TICKS / 2);
        if (item.getOwner() instanceof ServerPlayer p) Memories.note(c, p, Memory.OFFERING);
        food = null;
    }
}

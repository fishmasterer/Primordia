package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pack members defend any teammate of their owner, not only the owner: when a teammate nearby is hurt, the
 * creature goes after whoever hurt them (vanilla's owner goals already cover the owner).
 */
public class DefendTeammateGoal extends TargetGoal {
    public static final double RANGE = 16;

    private final CreatureEntity creature;
    private final Map<UUID, Integer> seen = new HashMap<>();
    private LivingEntity attacker;

    public DefendTeammateGoal(CreatureEntity creature) {
        super(creature, false);
        this.creature = creature;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (!creature.isTame() || creature.isOrderedToSit() || creature.isDowned() || creature.order() == Order.STAY
                || creature.order() == Order.NEST) return false;
        for (Player p : creature.level().getEntitiesOfClass(Player.class, creature.getBoundingBox().inflate(RANGE),
                p -> p.isAlive() && !p.getUUID().equals(creature.getOwnerUUID()) && Teams.allied(creature, p))) {
            LivingEntity by = p.getLastHurtByMob();
            int when = p.getLastHurtByMobTimestamp();
            if (by == null || when == seen.getOrDefault(p.getUUID(), Integer.MIN_VALUE)) continue;
            if (Teams.allied(creature, by) || !canAttack(by, TargetingConditions.DEFAULT)) continue;
            seen.put(p.getUUID(), when);
            attacker = by;
            return true;
        }
        return false;
    }

    @Override
    public void start() {
        mob.setTarget(attacker);
        super.start();
    }
}

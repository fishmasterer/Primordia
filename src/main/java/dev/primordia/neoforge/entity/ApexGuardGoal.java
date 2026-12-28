package dev.primordia.neoforge.entity;

import dev.primordia.core.progress.StageGoals;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A calmed apex guards the players who calmed it: when one of them is hurt within {@link StageGoals#APEX_GUARD_RANGE}
 * blocks, it goes for the attacker (never the player's own pack, and never another player without creature PvP).
 */
public class ApexGuardGoal extends TargetGoal {
    private final CreatureEntity apex;
    private final Map<UUID, Integer> seen = new HashMap<>();
    private LivingEntity attacker;

    public ApexGuardGoal(CreatureEntity apex) {
        super(apex, false);
        this.apex = apex;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (!apex.isApex() || apex.presence() || apex.isTame() || apex.guarding().isEmpty()) return false;
        for (Player p : apex.level().getEntitiesOfClass(Player.class, apex.getBoundingBox().inflate(StageGoals.APEX_GUARD_RANGE),
                p -> p.isAlive() && apex.guards(p))) {
            LivingEntity by = p.getLastHurtByMob();
            int when = p.getLastHurtByMobTimestamp();
            if (by == null || by == apex || when == seen.getOrDefault(p.getUUID(), Integer.MIN_VALUE)) continue;
            seen.put(p.getUUID(), when);
            if (by instanceof Player || apex.guards(by)) continue;
            if (by instanceof CreatureEntity c && c.isTame() && p.getUUID().equals(c.getOwnerUUID())) continue;
            if (!canAttack(by, TargetingConditions.DEFAULT)) continue;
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

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CombatRules;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * Melee with a readable wind-up for wild creatures (the 0.12.0 "no frustration" rule): when a strike is ready, the
 * creature growls and shows angry puffs for {@link CombatRules#WINDUP_TICKS}, then strikes only if the target is
 * still within reach (plus a small grace). Stepping back in time makes it miss. Tamed creatures strike at once,
 * so a pack still helps at full speed.
 */
public class WindupMeleeGoal extends MeleeAttackGoal {
    private final CreatureEntity creature;
    private int windup;

    public WindupMeleeGoal(CreatureEntity creature, double speed, boolean followEvenIfNotSeen) {
        super(creature, speed, followEvenIfNotSeen);
        this.creature = creature;
    }

    @Override
    public void stop() {
        super.stop();
        windup = 0;
        creature.setWindingUp(false);
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (creature.isTame()) {
            super.checkAndPerformAttack(target);
            return;
        }
        if (windup > 0) {
            if (--windup > 0) return;
            creature.setWindingUp(false);
            resetAttackCooldown();
            if (creature.inStrikeReach(target, CombatRules.WINDUP_REACH_GRACE) && mob.getSensing().hasLineOfSight(target)) {
                mob.swing(InteractionHand.MAIN_HAND);
                mob.doHurtTarget(target);
            }
            return;
        }
        if (canPerformAttack(target)) {
            windup = CombatRules.WINDUP_TICKS;
            creature.setWindingUp(true);
            dev.primordia.neoforge.voice.Voices.say(mob, dev.primordia.core.voice.Voice.Utterance.GROWL);
        }
    }
}

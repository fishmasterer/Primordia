package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.MoveRules;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * Melee for wild creatures as a Snap move ({@link MoveRules}): when a strike is ready the creature plants itself
 * and rears back for the tell, locks its aim for the last few ticks, then bites a narrow cone in front of it, and
 * is spent for a moment after. Stepping back or sideways in time makes it miss; the recovery is the time to hit
 * back. Tamed creatures strike at once, so a pack still helps at full speed.
 */
public class WindupMeleeGoal extends MeleeAttackGoal {
    private final CreatureEntity creature;

    public WindupMeleeGoal(CreatureEntity creature, double speed, boolean followEvenIfNotSeen) {
        super(creature, speed, followEvenIfNotSeen);
        this.creature = creature;
    }

    @Override
    public void tick() {
        // While a move runs (any move: its tell, a leap, the recovery) the move owns the body: no chasing or turning.
        if (!creature.isTame() && creature.combat().busy()) return;
        super.tick();
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (creature.isTame()) {
            super.checkAndPerformAttack(target);
            return;
        }
        if (!canPerformAttack(target)) return;
        resetAttackCooldown();
        // Its parts may give it something heavier than a snap: a crunch, gore sweep, double swipe or stomp.
        MoveRules.Kind move = creature.partMoves().choose(target);
        if (move != MoveRules.Kind.SNAP) {
            creature.partMoves().start(move);
            return;
        }
        creature.partMoves().snapped();
        creature.combat().tell(MoveRules.Kind.SNAP, () -> {
            snap(target);
            creature.combat().strikeDone();
        });
    }

    /** The strike: lands only if the target is still in reach (plus a small grace) and inside the cone in front. */
    private void snap(LivingEntity target) {
        if (!target.isAlive() || !creature.inStrikeReach(target, CombatRules.WINDUP_REACH_GRACE)
                || !mob.getSensing().hasLineOfSight(target)) return;
        if (!MoveRules.inCone(creature.combat().lockedYaw(), target.getX() - creature.getX(), target.getZ() - creature.getZ(),
                MoveRules.SNAP_CONE, target.getBbWidth() / 2, creature.getBbWidth() / 2)) return;
        mob.swing(InteractionHand.MAIN_HAND);
        mob.doHurtTarget(target);
    }
}

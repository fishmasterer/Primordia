package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.PackTactics;
import dev.primordia.core.companion.SignatureMoves;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * Melee for wild creatures as a Snap move ({@link MoveRules}): when a strike is ready the creature plants itself
 * and rears back for the tell, locks its aim for the last few ticks, then bites a narrow cone in front of it, and
 * is spent for a moment after. Stepping back or sideways in time makes it miss; the recovery is the time to hit
 * back. Tamed creatures strike at once (their signature move is the one with a tell). When two wild creatures are
 * already winding up on the same player or pack creature, the rest circle at a few blocks and wait their turn.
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
        if (creature.combat().busy() || creature.combat().pinned()) return;
        LivingEntity t = mob.getTarget();
        if (t != null && !creature.combat().slotFree(t)) {
            circle(t);
            return;
        }
        if (t != null && goRound(t)) return;
        super.tick();
    }

    private LivingEntity flanking;
    private int flanked;
    private double[] flankTo;
    private int flankRetry;

    /**
     * A second attacker goes round the back (rules in {@link PackTactics}): if an ally with a lower id, or the owner,
     * is already on this target and this creature is not yet behind it, it goes round by the target's side to the
     * spot behind instead of crowding its face. Pack creatures and wild packmates both do it.
     *
     * @return true if it is circling this tick
     */
    private boolean goRound(LivingEntity t) {
        if (t != flanking) {
            flanking = t;
            flanked = 0;
            flankTo = null;
            flankRetry = 0;
        }
        double dx = mob.getX() - t.getX(), dz = mob.getZ() - t.getZ();
        if (!PackTactics.goesRound(othersOn(t), MoveRules.zone(t.yBodyRot, dx, dz), flanked)) return false;
        flanked++;
        mob.getLookControl().setLookAt(t, 30, 30);
        // Keep to one way round: a new path every few ticks can pick the other side each time and get nowhere. It is
        // planned again only when the last one ran out or the spot behind the target has moved (it turned or walked).
        double[] to = PackTactics.flankPoint(t.getX(), t.getZ(), t.yBodyRot, PackTactics.FLANK_DISTANCE + t.getBbWidth() / 2 + mob.getBbWidth() / 2,
                dx, dz, freeSide(t));
        boolean moved = flankTo == null || (to[0] - flankTo[0]) * (to[0] - flankTo[0]) + (to[1] - flankTo[1]) * (to[1] - flankTo[1]) > 1.5 * 1.5;
        if (flanked < flankRetry) return false; // no way round a moment ago: straight in for now
        if (flanked == 1 || moved || mob.getNavigation().isDone()) {
            flankTo = to;
            if (!mob.getNavigation().moveTo(to[0], t.getY(), to[1], 1.2)) {
                // No path this time (in the air, or walled off): go straight in and look for a way round again shortly.
                flankTo = null;
                flankRetry = flanked + 10;
                return false;
            }
        }
        return true;
    }

    /** Allies already on {@code t} that go in first: the owner if close to it, and same-side creatures with a lower id. */
    private int othersOn(LivingEntity t) {
        int n = 0;
        LivingEntity owner = creature.getOwner();
        if (owner != null && owner.isAlive() && owner.distanceToSqr(t) < 5 * 5) n++;
        n += mob.level().getEntitiesOfClass(CreatureEntity.class, t.getBoundingBox().inflate(8),
                o -> o != creature && o.isAlive() && o.getId() < creature.getId() && o.getTarget() == t
                        && (creature.isTame() ? o.isTame() && creature.isAlliedTo(o)
                        : !o.isTame() && dev.primordia.neoforge.wild.FoodChains.sameHerd(creature, o))).size();
        return n;
    }

    /**
     * Which way round to go when dead ahead of {@code t}: away from the ally nearest it (the one holding its front
     * is in the way on its own side, and a flanker that picks that side only pushes against it). With no ally
     * about, by id, so two flankers split.
     *
     * @return true for the target's left ({@link PackTactics#flankPoint}'s {@code tie})
     */
    private boolean freeSide(LivingEntity t) {
        LivingEntity near = null;
        LivingEntity owner = creature.getOwner();
        if (owner != null && owner.isAlive() && owner.distanceToSqr(t) < 5 * 5) near = owner;
        for (CreatureEntity o : mob.level().getEntitiesOfClass(CreatureEntity.class, t.getBoundingBox().inflate(8),
                o -> o != creature && o.isAlive() && o.getTarget() == t && o.isTame() == creature.isTame()))
            if (near == null || o.distanceToSqr(t) < near.distanceToSqr(t)) near = o;
        if (near == null) return (mob.getId() & 1) == 0;
        double rad = Math.toRadians(t.yBodyRot);
        double lateral = (near.getX() - t.getX()) * Math.cos(rad) + (near.getZ() - t.getZ()) * Math.sin(rad);
        return lateral <= 0;
    }

    /** Waiting for an attack slot: keeps {@link SignatureMoves#WAIT_MIN}..{@link SignatureMoves#WAIT_MAX} blocks off, sidestepping round. */
    private void circle(LivingEntity t) {
        mob.getLookControl().setLookAt(t, 30, 30);
        double d = mob.distanceTo(t) - t.getBbWidth() / 2 - mob.getBbWidth() / 2;
        if (d > SignatureMoves.WAIT_MAX) {
            mob.getNavigation().moveTo(t, 1.0);
            return;
        }
        mob.getNavigation().stop();
        float back = d < SignatureMoves.WAIT_MIN ? -0.6f : 0f;
        mob.getMoveControl().strafe(back, (mob.getId() & 1) == 0 ? 0.5f : -0.5f);
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (creature.isTame()) {
            super.checkAndPerformAttack(target);
            return;
        }
        if (!canPerformAttack(target) || !creature.combat().slotFree(target)) return;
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

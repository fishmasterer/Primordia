package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.core.companion.PackTactics;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.neoforge.util.Ticks;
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
    /** A path that ends this close to its target, blocks between the two bodies, is as good as there. */
    private static final double LAST_STEP = 1.5;

    private final CreatureEntity creature;
    private final double speed;

    public WindupMeleeGoal(CreatureEntity creature, double speed, boolean followEvenIfNotSeen) {
        super(creature, speed, followEvenIfNotSeen);
        this.creature = creature;
        this.speed = speed;
    }

    @Override
    public boolean canUse() { return !creature.temper().hangsBack(creature.getTarget()) && super.canUse(); }

    @Override
    public void start() {
        super.start();
        if (ashore(mob.getTarget())) mob.getNavigation().stop();
    }

    /** On dry ground in reach of a boss in the water, which it doesn't follow in. */
    private boolean ashore(LivingEntity t) {
        return t instanceof CreatureEntity boss && creature.packFight().placeBoss() == boss && DryFeet.keeps(creature, boss);
    }

    @Override
    public void tick() {
        // While a move runs (any move: its tell, a leap, the recovery) the move owns the body: no chasing or turning.
        if (creature.combat().busy() || creature.combat().pinned() || creature.bossUnstick().leaping()) return;
        LivingEntity t = mob.getTarget();
        if (t != null && !creature.combat().slotFree(t)) {
            circle(t);
            return;
        }
        if (Champion.waits(creature, t)) {
            waitForPlace((CreatureEntity) t);
            return;
        }
        if (ashore(t)) {
            super.tick();
            mob.getNavigation().stop(); // it bites from where it stands
            return;
        }
        if (t != null && !holdsFront() && goRound(t)) return;
        super.tick();
        if (t != null) lastStep(t);
    }

    /**
     * A wide body counts its path as walked up to half its width early, which can leave a target that stands still just
     * out of reach for good: it takes the last step straight at it.
     */
    private void lastStep(LivingEntity t) {
        if (!mob.getNavigation().isDone() || mob.isWithinMeleeAttackRange(t) || Math.abs(t.getY() - mob.getY()) > mob.maxUpStep()
                || !mob.getSensing().hasLineOfSight(t)) return;
        double gap = t.position().subtract(mob.position()).horizontalDistance() - (t.getBbWidth() + mob.getBbWidth()) / 2;
        if (gap <= LAST_STEP) mob.getMoveControl().setWantedPosition(t.getX(), t.getY(), t.getZ(), speed);
    }

    /** A Bruiser stays in a boss's face, between it and its owner. */
    private boolean holdsFront() {
        return creature.packFight().placeBoss() != null && creature.packFight().place() == dev.primordia.core.companion.PackPlaces.Place.FRONT;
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
                dx, dz, (mob.getId() & 1) == 0, heldSide(t));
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

    /** The side of {@code t} an ally is already at: 1 its left, -1 its right, 0 for neither. */
    private int heldSide(LivingEntity t) {
        double rad = Math.toRadians(t.yBodyRot), rx = Math.cos(rad), rz = Math.sin(rad);
        for (CreatureEntity o : mob.level().getEntitiesOfClass(CreatureEntity.class, t.getBoundingBox().inflate(4),
                o -> o != creature && o.isAlive() && o.getTarget() == t)) {
            double lateral = (o.getX() - t.getX()) * rx + (o.getZ() - t.getZ()) * rz;
            if (Math.abs(lateral) > 0.5) return lateral > 0 ? 1 : -1;
        }
        return 0;
    }

    /** Allies already on {@code t} that go in first: the owner if close to it, and same-side creatures with a lower id. */
    private int othersOn(LivingEntity t) {
        int n = 0;
        LivingEntity owner = creature.getOwner();
        if (owner != null && owner.isAlive() && owner.distanceToSqr(t) < 5 * 5) n++;
        n += mob.level().getEntitiesOfClass(CreatureEntity.class, t.getBoundingBox().inflate(8),
                o -> o != creature && o.isAlive() && o.getId() < creature.getId() && o.getTarget() == t
                        && (creature.isTame() ? o.isTame() && creature.isAlliedTo(o)
                        : !o.isTame() && (dev.primordia.neoforge.wild.FoodChains.sameHerd(creature, o) || Sieges.together(creature, o)))).size();
        return n;
    }

    private static final int GUARD_LOOK_TICKS = 10;

    /** Enough of the kin are on a champion already: it goes for one of the guards, or keeps its distance until a place is free. */
    private void waitForPlace(CreatureEntity champion) {
        LivingEntity guard = Ticks.every(mob, GUARD_LOOK_TICKS) ? champion.champion().guardFor(creature) : null;
        if (guard != null) creature.setTarget(guard);
        else circle(champion, ChampionRules.WAIT_MIN, ChampionRules.WAIT_MAX);
    }

    /** Waiting for an attack slot: keeps {@link SignatureMoves#WAIT_MIN}..{@link SignatureMoves#WAIT_MAX} blocks off, sidestepping round. */
    private void circle(LivingEntity t) { circle(t, SignatureMoves.WAIT_MIN, SignatureMoves.WAIT_MAX); }

    private void circle(LivingEntity t, double least, double most) {
        mob.getLookControl().setLookAt(t, 30, 30);
        double d = mob.distanceTo(t) - t.getBbWidth() / 2 - mob.getBbWidth() / 2;
        if (d > most) {
            mob.getNavigation().moveTo(t, 1.0);
            return;
        }
        mob.getNavigation().stop();
        float back = d < least ? -0.6f : 0f;
        mob.getMoveControl().strafe(back, (mob.getId() & 1) == 0 ? 0.5f : -0.5f);
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (creature.isTame()) {
            super.checkAndPerformAttack(target);
            return;
        }
        if (creature.brain().runs()) return; // it only walks a boss there: BossBrain picks the moves
        if (!canPerformAttack(target) || !creature.combat().slotFree(target)) return;
        resetAttackCooldown();
        // Its parts may give it something heavier than a snap: a crunch, gore sweep, double swipe or stomp.
        creature.strikeAt(target);
    }
}

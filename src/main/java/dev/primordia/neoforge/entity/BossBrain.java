package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.BossReach;
import dev.primordia.core.companion.HealerRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.ThreatRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every move a wild alpha, giant or apex makes starts here ({@link BossMoves} has the rules): when it is free to act it
 * looks at the fight once and makes one move, where other creatures' parts each go off on a timer of their own. The
 * melee goal still walks it to its target. Not saved.
 */
public final class BossBrain {
    private static final int LOOK_TICKS = 2;

    private record Shot(LivingEntity by, long at) {}

    private final CreatureEntity boss;
    private final Deque<Shot> shots = new ArrayDeque<>();
    /** Whoever braced its hits lately, and the one whose guard it is about to break. */
    private final Map<LivingEntity, HealerRules.Counter> guards = new HashMap<>();
    @Nullable private LivingEntity turtle;
    private long turtleUntil;
    @Nullable private Kind last;
    @Nullable private BossMoves.Why why;
    private boolean moving;
    private long restUntil, answerAt;

    BossBrain(CreatureEntity boss) { this.boss = boss; }

    /** Whether it picks this creature's moves. */
    boolean runs() { return boss.recovery().applies() && !TidePool.isMicroSwimmer(boss); }

    /** The move it started last and the check that led to it (null before the first). */
    @Nullable public Kind lastMove() { return last; }

    @Nullable public BossMoves.Why lastWhy() { return why; }

    /** A blow landed on it. */
    void struck(DamageSource source, LivingEntity by) {
        if (!source.is(DamageTypeTags.IS_PROJECTILE) || by.distanceTo(boss) <= BossMoves.SHOT_FROM) return;
        if (shots.stream().noneMatch(s -> s.by == by && now() - s.at < BossMoves.SAME_SHOT_TICKS)) shots.addLast(new Shot(by, now()));
    }

    /** A new target: it turns its head and snorts, and only then acts. */
    void turnTo(LivingEntity t) {
        boss.getLookControl().setLookAt(t, 60, 60);
        boss.snort();
        restUntil = Math.max(restUntil, now() + ThreatRules.SNORT_TICKS);
    }

    private long now() { return boss.level().getGameTime(); }

    /** Every server tick, after its target is settled. */
    void tick() {
        if (!runs()) return;
        CombatState combat = boss.combat();
        boss.healerMark().tick();
        if (combat.busy()) {
            moving = true;
            return;
        }
        if (moving) {
            moving = false;
            boss.healerMark().moveOver();
            restUntil = Math.max(restUntil, now() + BossMoves.REST_TICKS);
        }
        // A target out of reach comes first, and is BossUnstick's to deal with: nothing else starts during its leap.
        if (now() < restUntil || !Ticks.every(boss, LOOK_TICKS) || boss.bossUnstick().leaping() || combat.pinned() || boss.moves().isLunging()) return;
        LivingEntity t = boss.getTarget();
        if (t == null || !t.isAlive() || !boss.canAttack(t)) return;
        if (boss.healerMark().holds(t)) return;
        if (boss.healerMark().comes(t)) {
            if (!combat.slotFree(t)) return;
            boss.healerMark().struckOut();
            make(BossMoves.Why.HEALER, BossMoves.closeIn(moves(), inReach(t), boss.distanceTo(t), k -> ready(k, t)), t);
            return;
        }
        if (boss.moves().takesOff(t)) return;
        LivingEntity shooter = shooter(), behind = boss.partMoves().lurker();
        List<Kind> moves = moves();
        var look = new BossMoves.Fight(moves, shooter == null ? -1 : shooter.distanceTo(boss), crowd(t),
                inReach(t),
                MoveRules.zone(boss.getYRot(), t.getX() - boss.getX(), t.getZ() - boss.getZ()), behind != null, boss.distanceTo(t), last, boss.weakness().owesOpening(), perched(t), inReach(t) && t == turtle && now() < turtleUntil);
        var choice = BossMoves.next(look, k -> ready(k, shooter == null ? t : shooter));
        if (choice == null) return;
        LivingEntity at = choice.why() == BossMoves.Why.SHOOTER ? shooter
                : choice.why() == BossMoves.Why.TARGET && choice.move() == Kind.TAIL_SLAM && behind != null ? behind : t;
        if (!combat.slotFree(at)) return;
        if (choice.why() == BossMoves.Why.SHOOTER) {
            answerAt = now() + BossMoves.ANSWER_EVERY_TICKS;
            shots.clear();
        }
        if (choice.why() == BossMoves.Why.TURTLE) turtle = null;
        make(choice.why(), choice.move(), at);
    }

    private void make(BossMoves.Why because, Kind move, LivingEntity at) {
        last = move;
        why = because;
        boss.threat().aimed(move, at);
        start(move, at, because == BossMoves.Why.SHOOTER || because == BossMoves.Why.HEALER);
    }

    private boolean inReach(LivingEntity t) {
        return !boss.isNoAi() && boss.isWithinMeleeAttackRange(t) && boss.getSensing().hasLineOfSight(t);
    }

    /** {@code by} held up a guard against one of its hits: too many, and it breaks it. */
    public void braced(LivingEntity by) {
        if (!runs()) return;
        guards.values().removeIf(c -> c.over(now()));
        if (!guards.computeIfAbsent(by, w -> HealerRules.braced()).add(now())) return;
        turtle = by;
        turtleUntil = now() + HealerRules.BREAKER_WAITS_TICKS;
    }

    private void start(Kind k, LivingEntity at, boolean answer) {
        switch (k) {
            case CHARGE -> boss.startCharge(at, answer ? (int) Math.ceil(boss.distanceTo(at) / MoveRules.CHARGE_RUN_SPEED) : StageGoals.CHARGE_TICKS);
            case POUNCE -> boss.startPounce();
            case SPIT, QUILL_FAN, ACID_LOB -> boss.moves().shoot(at); // takes the shot token: shots at one target take turns
            case ROAR, LUNGE -> boss.moves().start(k, at);
            case SNAP -> boss.partMoves().snapAt(at);
            default -> boss.partMoves().start(k, at);
        }
    }

    /** Whether {@code t} stands out of its reach on a column it can shake them off. */
    private boolean perched(LivingEntity t) {
        if (!BossReach.quakes(boss.isGiant(), boss.isApex(), boss.fight().has(Kind.STOMP))) return false;
        return !boss.inStrikeReach(t, 0) && t.distanceTo(boss) <= BossReach.QUAKE_RANGE && PartMoves.onColumn(t);
    }

    private List<Kind> moves() {
        List<Kind> body = boss.fight().moves();
        // Its rank gives an apex the charge and a giant the stomp, whatever its parts.
        Kind own = boss.isApex() ? Kind.CHARGE : boss.isGiant() ? Kind.STOMP : null;
        if (own == null || body.contains(own)) return body;
        var all = new ArrayList<>(body);
        all.add(own);
        return all;
    }

    private boolean ready(Kind k, LivingEntity t) {
        if (k.weight != MoveRules.Weight.LIGHT && boss.threat().dueABreak(t)) return false;
        // No running at a wall under someone it has found no way to: that would only stun it.
        boolean way = !boss.bossUnstick().stuck();
        return switch (k) {
            case SNAP -> true;
            case CHARGE -> way && boss.chargeReady();
            case POUNCE -> way && boss.pounceReady(t);
            case LUNGE -> way && boss.moves().ready(k, t);
            case SPIT, QUILL_FAN, ACID_LOB, ROAR -> boss.moves().ready(k, t);
            default -> boss.partMoves().ready(k);
        };
    }

    /** Whoever landed the last of enough shots from afar, if it is due an answer and it can give one. */
    @Nullable
    private LivingEntity shooter() {
        shots.removeIf(s -> now() - s.at > BossMoves.SHOTS_WITHIN_TICKS);
        if (shots.size() < BossMoves.SHOTS || now() < answerAt || !boss.onGround()) return null;
        LivingEntity by = shots.getLast().by;
        if (!boss.threat().canFight(by) || !boss.getSensing().hasLineOfSight(by) || boss.threat().dueABreak(by)) return null;
        boolean shot = BossMoves.answer(moves(), by.distanceTo(boss), k -> ready(k, by)) != Kind.CHARGE;
        return shot || boss.bossUnstick().canReach(by) ? by : null;
    }

    private int crowd(LivingEntity t) {
        double r = BossMoves.CROWD_RANGE;
        return boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r), e -> e != boss && e.distanceTo(boss) <= r
                && (e == t || boss.threat().fighting(e) && boss.threat().canFight(e) || e instanceof Mob m && m.getTarget() == boss && !BossRecovery.down(e))).size();
    }
}

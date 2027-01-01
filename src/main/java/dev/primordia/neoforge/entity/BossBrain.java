package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossReach;
import dev.primordia.core.companion.HealerRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.Shot;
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

    private record Hit(LivingEntity by, long at) {}

    private final CreatureEntity boss;
    private final Deque<Hit> shots = new ArrayDeque<>();
    /** Whoever braced its hits lately, and the one whose guard it is about to break. */
    private final Map<LivingEntity, HealerRules.Counter> guards = new HashMap<>();
    @Nullable private LivingEntity turtle;
    private long turtleUntil;
    @Nullable private Kind last;
    @Nullable private BossMoves.Why why;
    private int made;
    /** Light moves it has made running. */
    private int lights;
    private boolean moving;
    private long restUntil, answerAt;
    /** What is left of the signature it is making, and whether it is making one. */
    private final Deque<Kind> signature = new ArrayDeque<>();
    private boolean signing;
    private long signatureAt;
    /** The move running is the second of a chain, and the rest the first one would have had. */
    /** How many moves it has made in a row, without a rest. */
    private int row = 1;
    private int owedRest;

    private final ApexKit kit;

    BossBrain(CreatureEntity boss) {
        this.boss = boss;
        kit = new ApexKit(boss);
    }

    public ApexKit kit() { return kit; }

    /** Whether it picks this creature's moves. */
    boolean runs() { return boss.recovery().applies() && !TidePool.isMicroSwimmer(boss); }

    /** The move it started last and the check that led to it (null before the first). */
    @Nullable public Kind lastMove() { return last; }

    @Nullable public BossMoves.Why lastWhy() { return why; }

    /** How many moves it has started. */
    public int made() { return made; }

    /** A blow landed on it. */
    void struck(DamageSource source, LivingEntity by) {
        if (!source.is(DamageTypeTags.IS_PROJECTILE) || by.distanceTo(boss) <= BossMoves.SHOT_FROM) return;
        if (shots.stream().noneMatch(s -> s.by == by && now() - s.at < BossMoves.SAME_SHOT_TICKS)) shots.addLast(new Hit(by, now()));
    }

    /** Something {@code by} threw or shot from a vehicle hit it or came down beside it. That counts from any distance: they can't throw closer up. */
    void shotAt(LivingEntity by) {
        shots.addLast(new Hit(by, now()));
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
        kit.tick();
        CombatState combat = boss.combat();
        boss.healerMark().tick();
        if (combat.busy()) {
            moving = true;
            return;
        }
        if (moving) {
            moving = signing = false;
            row = 1;
            signature.clear();
            boss.healerMark().moveOver();
            restUntil = Math.max(restUntil, now() + BossMoves.REST_TICKS);
        }
        // A target out of reach comes first, and is BossUnstick's to deal with: nothing else starts during its leap.
        if (now() < restUntil || !Ticks.every(boss, LOOK_TICKS) || boss.bossUnstick().leaping() || boss.ground().bounding() || combat.pinned() || boss.moves().isLunging()) return;
        if (boss.phase().due()) {
            begun(BossMoves.Why.PHASE, Kind.FURY);
            boss.phase().roar();
            return;
        }
        LivingEntity t = boss.getTarget();
        if (t == null || !t.isAlive() || !boss.canAttack(t)) return;
        if (boss.healerMark().holds(t)) return;
        if (boss.healerMark().comes(t)) {
            if (!combat.slotFree(t)) return;
            Kind in = BossMoves.closeIn(moves(), inReach(t), boss.distanceTo(t), k -> ready(k, t));
            if (in == Kind.CHARGE && !boss.rush().chargesAt(t)) return; // it walks up to them
            boss.healerMark().struckOut();
            make(BossMoves.Why.HEALER, in, t);
            return;
        }
        if (boss.moves().takesOff(t)) return;
        LivingEntity shooter = shooter(), behind = boss.partMoves().lurker();
        var look = look(t, shooter, behind, perched(t), inReach(t) && t == turtle && now() < turtleUntil);
        if (shooter == null && !look.perched() && !look.turtle() && signs(t)) return;
        var choice = BossMoves.next(look, k -> ready(k, shooter == null ? t : shooter));
        if (choice == null) return;
        LivingEntity at = choice.why() == BossMoves.Why.SHOOTER ? shooter : aimOf(choice, t, behind);
        if (!combat.slotFree(at)) return;
        if (choice.why() == BossMoves.Why.SHOOTER) {
            answerAt = now() + BossMoves.ANSWER_EVERY_TICKS;
            shots.clear();
        }
        if (choice.why() == BossMoves.Why.TURTLE) turtle = null;
        make(choice.why(), choice.move(), at);
    }

    private BossMoves.Fight look(LivingEntity t, @Nullable LivingEntity shooter, @Nullable LivingEntity behind, boolean perched, boolean turtle) {
        return new BossMoves.Fight(moves(), shooter == null ? -1 : shooter.distanceTo(boss), crowd(t), inReach(t),
                MoveRules.zone(boss.getYRot(), t.getX() - boss.getX(), t.getZ() - boss.getZ()), behind != null, boss.distanceTo(t), last,
                boss.weakness().owesOpening() || lights >= BossMoves.LIGHTS && boss.weakness().applies(), perched, turtle);
    }

    private static LivingEntity aimOf(BossMoves.Choice c, LivingEntity t, @Nullable LivingEntity behind) {
        return c.why() == BossMoves.Why.TARGET && c.move() == Kind.TAIL_SLAM && behind != null ? behind : t;
    }

    // ---- phases ---------------------------------------------------------------------------------------------

    /** Starts its signature at {@code t}, if it is in its last phase and it is time for one. */
    private boolean signs(LivingEntity t) {
        if (!boss.phase().signs() || now() < signatureAt) return false;
        var s = boss.phase().signature();
        List<Kind> body = boss.fight().moves();
        if (s == BossPhases.Signature.STORMCIRCLE && !boss.rush().chargesAt(t)) return false;
        if (!s.starts(body, inReach(t), boss.distanceTo(t)) || !footed() || boss.bossUnstick().stuck() || !boss.getSensing().hasLineOfSight(t)
                || boss.threat().dueABreak(t) || !boss.combat().slotFree(t)) return false;
        signatureAt = now() + BossPhases.SIGNATURE_EVERY_TICKS;
        signing = true;
        signature.addAll(s.moves(body));
        sign(t);
        return true;
    }

    /** On the ground, or in water. */
    private boolean footed() { return boss.onGround() || boss.isInWater(); }

    /** Someone within reach of its jaws: its target if it can. */
    private LivingEntity drawnIn(LivingEntity t) {
        if (inReach(t)) return t;
        return boss.threat().closest(this::inReach).orElse(t);
    }

    private void sign(LivingEntity t) {
        Kind k = signature.removeFirst();
        begun(BossMoves.Why.SIGNATURE, k);
        boss.threat().aimed(k, t);
        switch (k) {
            case QUILL_FAN -> boss.moves().fan(t);
            case PULL -> boss.rush().pull();
            case SNAP -> start(k, drawnIn(t), false);
            case POUNCE -> boss.startPounce(boss.phase().signature() == BossPhases.Signature.DEATH_GLIDE);
            default -> start(k, t, false);
        }
    }

    /** A move is over: whether it goes straight into the next one of its chain or signature, instead of resting. */
    boolean carriesOn() {
        if (!runs()) return false;
        LivingEntity t = boss.getTarget();
        boolean there = t != null && t.isAlive() && boss.canAttack(t) && boss.getSensing().hasLineOfSight(t);
        if (signing) {
            if (signature.isEmpty() || !there || boss.rush().perched() || boss.distanceTo(t) > BossPhases.SIGNATURE_RANGE) return false;
            sign(t);
            return boss.combat().phase() == MoveRules.Phase.TELL;
        }
        if (boss.rush().landed() && last == Kind.CHARGE) return false; // beached, or down from a dive: its opening
        if (!there || why != BossMoves.Why.TARGET && why != BossMoves.Why.CROWD
                || boss.phase().due() || !BossPhases.chains(boss.phase().plan(), boss.phase().now(), boss.phase().temper(), row)) return false;
        Kind first = last;
        LivingEntity behind = boss.partMoves().lurker();
        var choice = BossMoves.chain(look(t, null, behind, false, false), first, k -> ready(k, t));
        if (choice == null) return false;
        LivingEntity at = aimOf(choice, t, behind);
        if (!boss.combat().slotFree(at) || Shot.isShot(choice.move()) && !boss.combat().shotFree(at)) return false;
        owedRest = row == 1 ? boss.weakness().rest(first) : Math.max(owedRest, boss.weakness().rest(first));
        row++;
        boss.combat().cancel();
        make(choice.why(), choice.move(), at);
        return boss.combat().phase() == MoveRules.Phase.TELL;
    }

    /** Ticks it rests after {@code k}, the last move it made in a row. */
    int rest(Kind k) {
        int rest = boss.weakness().rest(k);
        if (!runs()) return rest;
        if (k == Kind.CHARGE) rest = boss.rush().rest(rest);
        if (k == Kind.CHARGE && boss.rush().landed()) return rest;
        if (signing) return BossPhases.SIGNATURE_REST_TICKS;
        return BossPhases.rest(boss.phase().plan(), boss.phase().now(), boss.phase().temper(), row > 1 ? Math.max(owedRest, rest) : rest, row > 1);
    }

    /** Whether the move it is making is part of an ambush. */
    boolean ambushes() { return signing && boss.phase().signature() == BossPhases.Signature.AMBUSH; }

    /** Whether the stomp or the tail sweep it is making comes twice. */
    boolean secondRing() {
        return runs() && boss.isGiant() && boss.phase().now() >= 2;
    }

    /** A giant of the sea sweeps its tail where one on land stomps. It has no earth to throw, so it surges at whoever shoots. */
    private boolean seaGiant() { return boss.isGiant() && boss.isAquatic(); }

    /** Whether it answers shooters with earth. */
    boolean throwsEarth() { return runs() && !seaGiant() && (!boss.burrows() || kit.keptAbove()) && boss.isGiant() && boss.phase().now() >= 2; }

    /** Whether it goes under the ground and comes up beneath them instead. */
    private boolean heaves() { return runs() && boss.burrows() && !kit.keptAbove() && boss.phase().now() >= 2; }

    /** Whether it is a giant that has begun to answer whoever shoots at it. */
    boolean mindsShots() { return throwsEarth() || heaves(); }

    private void make(BossMoves.Why because, Kind move, LivingEntity at) {
        begun(because, move);
        boss.threat().aimed(move, at);
        start(move, at, because == BossMoves.Why.SHOOTER || because == BossMoves.Why.HEALER);
    }

    private void begun(BossMoves.Why because, Kind move) {
        last = move;
        why = because;
        made++;
        lights = move.weight == MoveRules.Weight.LIGHT ? lights + 1 : 0;
    }

    private boolean inReach(LivingEntity t) {
        return !boss.isNoAi() && boss.isWithinMeleeAttackRange(t) && boss.getSensing().hasLineOfSight(t);
    }

    /** {@code by} held up a guard against one of its hits: too many, and it breaks it. */
    public void braced(LivingEntity by) {
        if (boss.arena() != null && boss.arena().trial() != null) boss.arena().trial().braced(by);
        if (!runs()) return;
        guards.values().removeIf(c -> c.over(now()));
        if (!guards.computeIfAbsent(by, w -> HealerRules.braced()).add(now())) return;
        turtle = by;
        turtleUntil = now() + HealerRules.BREAKER_WAITS_TICKS;
    }

    private void start(Kind k, LivingEntity at, boolean answer) {
        switch (k) {
            case CHARGE -> boss.startCharge(at, answer ? (int) Math.ceil(boss.distanceTo(at) / MoveRules.CHARGE_RUN_SPEED) : StageGoals.CHARGE_TICKS);
            case POUNCE -> boss.startPounce(false);
            case SPIT, QUILL_FAN, ACID_LOB, BEAM, RAIL, STUN_BOLT, STUN_FAN -> boss.moves().shoot(at); // takes the shot token: shots at one target take turns
            case ROAR, LUNGE -> boss.moves().start(k, at);
            case SNAP -> boss.partMoves().snapAt(at);
            case EARTH -> boss.partMoves().throwEarth(at);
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
        Kind own = boss.isApex() ? ApexMoves.charges(boss.phase().signature()) ? Kind.CHARGE : null : boss.isGiant() ? seaGiant() ? Kind.TAIL_WAVE : Kind.STOMP : null;
        if (boss.isApex()) body = ApexMoves.moves(boss.phase().signature(), body);
        if (own == null || body.contains(own) && !throwsEarth() && !heaves()) return body;
        var all = new ArrayList<>(body);
        if (!all.contains(own)) all.add(own);
        if (throwsEarth()) all.add(Kind.EARTH);
        if (heaves()) all.add(Kind.UPHEAVAL);
        return all;
    }

    private boolean ready(Kind k, LivingEntity t) {
        if (k.weight != MoveRules.Weight.LIGHT && boss.threat().dueABreak(t)) return false;
        // No running at a wall under someone it has found no way to: that would only stun it.
        boolean way = !boss.bossUnstick().stuck();
        return switch (k) {
            case SNAP -> true;
            case CHARGE -> way && boss.chargeReady() && boss.rush().chargesAt(t);
            case CROWN_DIVE -> way && boss.partMoves().ready(k) && (t.isInWater() || boss.rush().chargesAt(t)); // beached once, it doesn't come down on a sandbar
            case POUNCE -> way && boss.pounceReady(t);
            case LUNGE -> way && boss.moves().ready(k, t);
            case SPIT, QUILL_FAN, ACID_LOB, BEAM, RAIL, STUN_BOLT, STUN_FAN, ROAR -> boss.moves().ready(k, t);
            case EARTH, BOULDER -> boss.partMoves().ready(k) && boss.combat().shotFree(t);
            case DROP, DUST_STEP, PLOUGH, LAVA_TRAIL, ROLL_UP -> way && footed() && boss.partMoves().ready(k);
            case UPHEAVAL -> footed() && kit.digs() && boss.partMoves().ready(k); // the ground is its way
            case SAND_SWIM -> way && footed() && kit.digs() && boss.partMoves().ready(k);
            case DUST_KICK -> way && boss.partMoves().ready(k) && boss.chargeReady(); // a charge comes out of the cloud
            default -> boss.partMoves().ready(k);
        };
    }

    /** Whoever landed the last of enough shots from afar, if it is due an answer and it can give one. */
    @Nullable
    private LivingEntity shooter() {
        shots.removeIf(s -> now() - s.at > BossMoves.SHOTS_WITHIN_TICKS);
        if (shots.size() < BossMoves.SHOTS || now() < answerAt || !footed()) return null;
        LivingEntity by = shots.getLast().by;
        if (!boss.threat().canFight(by) || !boss.getSensing().hasLineOfSight(by) || boss.threat().dueABreak(by)) return null;
        boolean shot = BossMoves.answer(moves(), by.distanceTo(boss), k -> ready(k, by)) != Kind.CHARGE;
        return shot || boss.bossUnstick().canReach(by) && boss.rush().chargesAt(by) ? by : null;
    }

    private int crowd(LivingEntity t) {
        double r = BossMoves.CROWD_RANGE;
        return boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r), e -> e != boss && e.distanceTo(boss) <= r
                && (e == t || boss.threat().fighting(e) && boss.threat().canFight(e) || e instanceof Mob m && m.getTarget() == boss && !BossRecovery.down(e))).size();
    }
}

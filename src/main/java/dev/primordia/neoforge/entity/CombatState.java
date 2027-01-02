package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Server side: the tell, strike and recovery of a wild creature's current move ({@link MoveRules}). One per
 * creature. Whoever starts a move (the melee goal, {@link CreatureMoves}, the pounce or the apex charge) hands
 * over what the strike does; the state runs the tell, locks the aim, calls the strike, and then holds the creature
 * spent until the recovery is over. Tame creatures use it only for their signature move ({@link AllyMoves}): their
 * plain bites still land at once. At most {@link SignatureMoves#ATTACK_SLOTS} wild creatures may be in a tell or
 * strike against one player or pack creature at a time ({@link #slotFree}); the rest circle and wait.
 */
final class CombatState {
    private final CreatureEntity c;
    private Kind kind = Kind.SNAP;
    /** How long it winds up, set as each move starts. */
    private MoveRules.Tempo tempo = MoveRules.Tempo.WILD;
    /** A player parried the running move: its recovery lasts this much longer. */
    private int parried;
    private Phase phase = Phase.NONE;
    /** A shot has already met the running move as it was wound up. */
    private boolean met;
    private int left;
    /** How long the phase it is in lasts in all. */
    private int length;
    private float lockedYaw;
    private Runnable strike = () -> {};
    /** What the running move was started on (its attack slot is on this one). */
    @org.jetbrains.annotations.Nullable private LivingEntity aimedAt;
    /** Whom the running move is aimed at when that isn't its target (a boss answering a shooter), else null. */
    @org.jetbrains.annotations.Nullable private LivingEntity at;
    /** The move running is a pack creature's signature move (tame creatures keep it; others are dropped). */
    private boolean ally;
    /** Pinned by an ally's pincers: no turning or walking for this many ticks. */
    private int pinLeft;
    private float pinYaw;

    CombatState(CreatureEntity c) { this.c = c; }

    Phase phase() { return phase; }

    Kind kind() { return kind; }

    /** Busy with a move: the melee goal and other moves wait. */
    boolean busy() { return phase != Phase.NONE; }

    /** Spent or stunned: hits do {@link MoveRules#OPEN_MULTIPLIER}x. */
    boolean open() { return MoveRules.open(phase); }

    /** Open for long enough that a whole pack goes in ({@link dev.primordia.core.companion.PackPlays#opening}). */
    boolean opening() { return dev.primordia.core.companion.PackPlays.opening(phase, length); }

    /** Ticks left of the phase it is in. */
    int ticksLeft() { return left; }

    /** The yaw the strike was aimed along (valid from the aim lock on). */
    float lockedYaw() { return lockedYaw; }

    /** Starts a pack creature's signature move: as {@link #tell}, but kept while tame. */
    void allyTell(Kind k, Runnable onStrike) {
        tell(k, onStrike);
        ally = true;
    }

    /**
     * Whether a wild creature may start a move on {@code target} now: a player or pack creature has at most
     * {@link SignatureMoves#ATTACK_SLOTS} wild attackers in a tell or strike at once. Anything else is always free.
     */
    boolean slotFree(LivingEntity target) {
        if (target == null || c.isTame() || !takesSlots(target)) return true;
        int attacking = c.level().getEntitiesOfClass(CreatureEntity.class, target.getBoundingBox().inflate(32),
                o -> o != c && !o.isTame() && o.combat().attackingTarget() == target).size();
        return SignatureMoves.slotFree(attacking);
    }

    /** Whom the move is aimed at now. */
    @org.jetbrains.annotations.Nullable LivingEntity aim() { return at != null ? at : c.getTarget(); }

    /**
     * Starts a shot's tell at {@code target}, or returns false: a move is running, or another creature is already winding
     * up a shot at the same target ({@link Shot#tokenFree}). Any creature may use it on any target, tame, wild or boss.
     */
    boolean shoot(Shot s, LivingEntity target, Runnable onStrike) {
        if (busy() || !shotFree(target)) return false;
        tell(s.kind, target, onStrike);
        ally = c.isTame();
        return true;
    }

    /** Whether nobody else is winding up a shot at {@code target}. */
    boolean shotFree(LivingEntity target) {
        int others = c.level().getEntitiesOfClass(CreatureEntity.class, target.getBoundingBox().inflate(32),
                o -> o != c && o.combat().shootingAt() == target).size();
        return Shot.tokenFree(others);
    }

    /** Who it is winding up a shot at; null when it isn't. */
    @org.jetbrains.annotations.Nullable LivingEntity shootingAt() {
        return phase == Phase.TELL && Shot.isShot(kind) ? aimedAt : null;
    }

    /** Hurt for {@code damage}: a heavy shot being wound up is lost, and its recharge runs on. A boss shoots through it. */
    void hurt(double damage) {
        if (phase == Phase.TELL && Shot.spoiledBy(kind, damage) && !c.staggers()) set(Phase.RECOVERY, MoveRules.Weight.LIGHT.recovery);
    }

    /** Whether a shot that hurts it now meets a move it is winding up ({@code Talent.SPOIL}): one shot a move, and not each of a burst. */
    boolean meets() { return phase == Phase.TELL && !met && (met = true); }

    /** What it winds up comes to nothing, and its recharge runs on, as a heavy shot's does. */
    void spoil() { if (phase == Phase.TELL) spend(MoveRules.Weight.LIGHT.recovery); }

    /** Players and pack creatures are the ones a wild crowd takes turns on. */
    static boolean takesSlots(LivingEntity target) {
        return target instanceof Player || (target instanceof CreatureEntity ce && ce.isTame());
    }

    /** In a tell or strike, holding an attack slot on this one; null otherwise. */
    @org.jetbrains.annotations.Nullable LivingEntity attackingTarget() {
        return phase == Phase.TELL || phase == Phase.STRIKE ? aimedAt : null;
    }

    /** Held by pincers: no turning or walking for {@code ticks}. */
    void pin(int ticks) {
        if (pinLeft <= 0) pinYaw = c.getYRot();
        pinLeft = Math.max(pinLeft, ticks);
    }

    void unpin() { pinLeft = 0; }

    boolean pinned() { return pinLeft > 0; }

    /** Thrown and landed badly (an ally's gore sweep): spent for {@code ticks}, dropping whatever it was doing. */
    void spend(int ticks) {
        lockedYaw = c.getYRot();
        set(Phase.RECOVERY, Math.max(ticks, phase == Phase.RECOVERY ? left : 0));
    }

    /** Starts a move's tell; {@code onStrike} runs when it ends. The strike must call {@link #strikeDone} or {@link #stun}. */
    void tell(Kind k, Runnable onStrike) { tell(k, null, onStrike); }

    /** As above, at someone who may not be its target (null: its target, whoever that is as the tell runs). */
    void tell(Kind k, @org.jetbrains.annotations.Nullable LivingEntity at, Runnable onStrike) {
        this.at = at == c.getTarget() ? null : at;
        ally = false;
        parried = 0;
        met = false;
        aimedAt = aim();
        kind = k;
        strike = onStrike;
        lockedYaw = c.getYRot();
        tempo = MoveRules.Tempo.of(c.isTame(), c.fightsAsBoss());
        int held = c.isApex() && BossPhases.holds(k) && c.getRandom().nextInt(BossPhases.HOLDS_ONE_IN) == 0 ? c.phase().temper().holds() : 0;
        set(Phase.TELL, MoveRules.duration(k, Phase.TELL, tempo, PrimordiaConfig.get(PrimordiaConfig.RELAXED_FIGHTS)) + held);
        c.getNavigation().stop();
        PackFight.windUp(c);
        if (tempo != MoveRules.Tempo.TAME && aimedAt instanceof net.minecraft.server.level.ServerPlayer p)
            dev.primordia.neoforge.progress.Prompts.windUp(p, MoveRules.shape(k).blockable());
        dev.primordia.neoforge.voice.Voices.say(c, k.weight == MoveRules.Weight.LIGHT
                ? dev.primordia.core.voice.Voice.Utterance.WARN_LIGHT : dev.primordia.core.voice.Voice.Utterance.WARN_HEAVY);
    }

    /** Ticks left of its phase. */
    int left() { return left; }

    /** Whether it winds up and no longer turns after whoever it aims at. */
    boolean aimLocked() { return phase == Phase.TELL && MoveRules.aimLocked(kind.weight, tempo, left); }

    /** Tests: straight into {@code k}'s strike, which does nothing by itself. */
    void strikeForTest(Kind k) {
        tell(k, () -> {});
        set(Phase.STRIKE, MoveRules.LEAP_TIMEOUT_TICKS);
    }

    /** A player parried its strike: it rests {@code ticks} longer, now or once it lands. */
    void parry(int ticks) {
        if (parried > 0) return; // once a move
        if (phase == Phase.STRIKE) parried = ticks;
        else if (phase == Phase.RECOVERY) {
            parried = ticks;
            set(Phase.RECOVERY, left + ticks);
        }
    }

    boolean parried() { return parried > 0; }

    /** Between two blows of one strike: aims the next at {@code at}, turning by {@code most} degrees at most. */
    void aimAgain(LivingEntity at, double most) {
        lockedYaw = (float) MoveRules.turnToward(lockedYaw, MoveRules.yawToward(at.getX() - c.getX(), at.getZ() - c.getZ()), most);
        hold(lockedYaw);
    }

    /** While it strikes: heads this way from now on. */
    void heads(float yaw) {
        lockedYaw = yaw;
        hold(yaw);
    }

    /** Its head glints at the one it aims at. */
    void glint() {
        if (!ally && takesSlots(aimedAt)) Glints.flash(c, kind, lockedYaw);
    }

    /** The strike is over (hit or miss): the creature is spent for its move's recovery. */
    void strikeDone() {
        if (phase != Phase.STRIKE || parried == 0 && c.brain().carriesOn()) return; // a boss's next move has begun
        set(Phase.RECOVERY, c.brain().rest(kind) + parried);
    }

    /** Ran into a wall (or worse): stunned and open for {@code ticks}. */
    void stun(int ticks) {
        if (phase == Phase.NONE) lockedYaw = c.getYRot();
        set(Phase.STUNNED, ticks);
    }

    /** Ticks it still stands stunned, 0 when it doesn't. */
    int stunLeft() { return phase == Phase.STUNNED ? left : 0; }

    /** Drops whatever move is running, with no recovery (the creature was tamed, calmed or downed). */
    void cancel() {
        if (phase != Phase.NONE) set(Phase.NONE, 0);
    }

    /** Once per server tick. */
    void tick() {
        if (pinLeft > 0) {
            pinLeft--;
            c.getNavigation().stop();
            c.setDeltaMovement(0, c.getDeltaMovement().y, 0);
            if (phase == Phase.NONE || phase == Phase.TELL) {
                lockedYaw = pinYaw;
                hold(pinYaw);
            }
        }
        if (phase == Phase.NONE) return;
        if (!c.isAlive() || (c.isTame() && !ally) || c.isDowned()) { cancel(); return; }
        switch (phase) {
            case TELL -> {
                c.getNavigation().stop();
                LivingEntity t = aim();
                if (!MoveRules.aimLocked(kind.weight, tempo, left) && t != null && pinLeft <= 0) {
                    double want = MoveRules.yawToward(t.getX() - c.getX(), t.getZ() - c.getZ());
                    // A move that strikes behind (the tail slam) aims its rear at the target, not its face.
                    if (MoveRules.shape(kind).area() == MoveRules.Area.REAR_ARC) want += 180;
                    lockedYaw = (float) MoveRules.turnToward(lockedYaw, want, 30);
                }
                hold(lockedYaw);
                if (t != null && pinLeft <= 0) comeOn(t);
                // The aim is locked: the head glints, white or red, for whoever it is about to hit.
                if (left == MoveRules.aimLock(kind.weight, tempo)) glint();
                if (--left <= 0) {
                    set(Phase.STRIKE, dev.primordia.core.companion.ApexMoves.strikeLimit(kind));
                    strike.run();
                }
            }
            case STRIKE -> {
                // The move ends its own strike; this only catches one that never reported back.
                if (--left <= 0) strikeDone();
            }
            case RECOVERY, STUNNED -> {
                c.getNavigation().stop();
                hold(lockedYaw);
                if (c.level() instanceof ServerLevel sl && c.tickCount % 8 == 0) {
                    // Panting: breath puffs from the front of the body. Stunned: sparks circling over its head.
                    double yaw = Math.toRadians(lockedYaw), r = c.getBbWidth() * 0.55;
                    if (phase == Phase.STUNNED) {
                        double a = c.tickCount * 0.6;
                        sl.sendParticles(ParticleTypes.ENCHANTED_HIT, c.getX() + Math.cos(a) * r, c.getY() + c.getBbHeight() + 0.2,
                                c.getZ() + Math.sin(a) * r, 2, 0.05, 0.05, 0.05, 0);
                    } else {
                        sl.sendParticles(ParticleTypes.POOF, c.getX() - Math.sin(yaw) * r, c.getY(0.7), c.getZ() + Math.cos(yaw) * r,
                                1, 0.02, 0.02, 0.02, 0.01);
                    }
                }
                if (--left <= 0) set(Phase.NONE, 0);
            }
            default -> {}
        }
    }

    /**
     * An apex of a harder land comes on while it winds up a close blow ({@link BossPhases#comesOn}): after {@code t} until its
     * aim locks, then straight ahead. Backing away no longer gets anyone out of it; stepping out of its line does.
     */
    private void comeOn(LivingEntity t) {
        if (ally || !c.isApex() || !c.brain().runs()) return;
        double on = c.phase().temper().comesOn();
        if (on <= 0 || !BossPhases.comesOn(kind) || !c.onGround() && !c.isInWater()) return;
        double dx = t.getX() - c.getX(), dz = t.getZ() - c.getZ(), yaw = Math.toRadians(lockedYaw), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        boolean locked = MoveRules.aimLocked(kind.weight, tempo, left);
        double far = locked ? dx * fx + dz * fz : Math.hypot(dx, dz);
        double go = BossPhases.comesOn(c.phase().temper(), kind, far - (c.getBbWidth() + t.getBbWidth()) / 2);
        if (go <= 0 || far < 1e-3) return;
        if (!locked) { fx = dx / far; fz = dz / far; }
        c.setDeltaMovement(fx * go, c.getDeltaMovement().y, fz * go);
        c.hurtMarked = true;
    }

    /** Keeps the body, head and look on one heading: no turning while aim is locked or the creature is spent. */
    private void hold(float yaw) {
        c.setYRot(yaw);
        c.setYBodyRot(yaw);
        c.setYHeadRot(yaw);
    }

    private void set(Phase p, int ticks) {
        if (p == Phase.RECOVERY) c.weakness().spent(ticks);
        phase = p;
        left = length = ticks;
        c.syncCombat(kind, phase, ticks);
    }
}

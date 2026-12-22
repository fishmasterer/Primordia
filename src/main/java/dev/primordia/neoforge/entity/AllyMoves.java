package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.core.companion.SignatureMoves.Signature;
import dev.primordia.core.companion.StaggerRules;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Server side: a pack creature's signature move (combat-allies-reputation plan, A2). Its body sets the move
 * ({@link SignatureMoves#of}); it runs through the same {@link CombatState} tell and recovery as a wild move, so it
 * reads the same and leaves the ally spent for a moment, and recharges for {@link SignatureMoves#COOLDOWN_TICKS}.
 * It never touches a player unless creature PvP is on ({@link CreatureEntity#canAttack}).
 */
final class AllyMoves {
    private final CreatureEntity c;
    private long readyAt, followUpAt;

    AllyMoves(CreatureEntity c) { this.c = c; }

    Signature signature() { return SignatureMoves.of(c.fight()); }

    /** Charged and waiting for a target in range. */
    boolean ready() { return signature().isShot() ? c.moves().shotReady() : c.level().getGameTime() >= readyAt; }

    boolean followUpReady(long now) { return now >= followUpAt; }

    void followedUp(long now) { followUpAt = now + dev.primordia.core.companion.BondPerks.FOLLOW_UP_COOLDOWN_TICKS; }

    /** Once per server tick, for tame creatures, after the combat state. */
    void tick() {
        if (!c.isTame() || c.isDowned() || c.combat().busy() || c.isCharging() || !dev.primordia.neoforge.util.Ticks.every(c, 4) || !ready()) return;
        LivingEntity t = c.getTarget();
        if (t == null || !t.isAlive() || !c.canAttack(t)) return;
        Signature s = signature();
        if (s.isShot()) return; // CreatureMoves looses it, on the shot's own recharge
        if (!SignatureMoves.inRange(s, c.distanceTo(t), c.getBbWidth() / 2, t.getBbWidth() / 2)
                || !c.getSensing().hasLineOfSight(t)) return;
        readyAt = c.level().getGameTime() + dev.primordia.core.companion.BondPerks.signatureCooldown(c.bond.tier());
        c.combat().allyTell(s.kind, () -> strike(s));
    }

    private void strike(Signature s) {
        LivingEntity t = c.getTarget();
        boolean live = t != null && t.isAlive() && c.canAttack(t);
        switch (s) {
            case PIN -> {
                if (live && inCone(t, s.kind)) {
                    hit(t, s.kind);
                    pin(t, SignatureMoves.PIN_TICKS);
                    c.playSound(PrimordiaSounds.CRUNCH.get(), 0.8f, 1.6f);
                }
            }
            case GORE_SWEEP -> {
                for (LivingEntity e : c.partMoves().area(MoveRules.Kind.GORE_SWEEP)) spend(e, SignatureMoves.GORE_SPENT_TICKS);
            }
            case TAIL_SLAM -> c.partMoves().area(MoveRules.Kind.TAIL_SLAM);
            case CHARGE -> {
                c.startAllyCharge(); // the run ends the strike: on contact, a wall, or running past
                return;
            }
            case STAND_GUARD -> {
                dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ROAR);
                standGuard(t);
            }
            case SPIT, QUILL_FAN, ACID_LOB -> {}
            case ROAR -> {
                c.moves().roar();
                if (live && t instanceof CreatureEntity big)
                    big.addStagger(StaggerRules.capacity(big.getMaxHealth()) * StaggerRules.ROAR_SHARE);
            }
            case MAUL -> {
                if (live && inCone(t, s.kind)) {
                    double bite = CreatureEntity.biteMultiplier(c, true, t);
                    hit(t, s.kind, bite);
                }
            }
            case NIP -> {
                if (live && inCone(t, s.kind)) {
                    hit(t, s.kind);
                    taunt(t, c, SignatureMoves.NIP_TAUNT_TICKS);
                }
            }
        }
        c.combat().strikeDone();
    }

    /** A charge ran into its target: knocks an ordinary body down, or fills a quarter of a big one's stagger bar. */
    void chargeHit(LivingEntity t) {
        if (t instanceof CreatureEntity ce && ce.staggers()) {
            ce.addStagger(StaggerRules.capacity(ce.getMaxHealth()) * SignatureMoves.CHARGE_STAGGER_SHARE);
        } else if (t instanceof CreatureEntity ce) {
            ce.combat().stun(SignatureMoves.CHARGE_KNOCKDOWN_TICKS);
        } else {
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SignatureMoves.CHARGE_KNOCKDOWN_TICKS, 9), c);
        }
    }

    /** Bellows: its target, and anything hunting its owner close by, turn on it for a few seconds. */
    private void standGuard(LivingEntity t) {
        if (t != null && t.isAlive() && c.canAttack(t)) taunt(t, c, SignatureMoves.GUARD_TAUNT_TICKS);
        LivingEntity owner = c.getOwner();
        if (owner == null) return;
        var shape = MoveRules.shape(MoveRules.Kind.GUARD);
        for (Mob m : c.level().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(shape.reach()),
                m -> m != t && m.isAlive() && m.getTarget() == owner && c.canAttack(m))) {
            taunt(m, c, SignatureMoves.GUARD_TAUNT_TICKS);
        }
        if (c.level() instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.ANGRY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 3, 0.3, 0.1, 0.3, 0);
    }

    private boolean inCone(LivingEntity t, MoveRules.Kind k) {
        var shape = MoveRules.shape(k);
        double dx = t.getX() - c.getX(), dz = t.getZ() - c.getZ();
        return Math.sqrt(dx * dx + dz * dz) - t.getBbWidth() / 2 - c.getBbWidth() / 2 <= shape.reach() + 0.5
                && MoveRules.inCone(c.combat().lockedYaw(), dx, dz, shape.angle(), t.getBbWidth() / 2, c.getBbWidth() / 2);
    }

    private void hit(LivingEntity t, MoveRules.Kind k) { hit(t, k, 1); }

    private void hit(LivingEntity t, MoveRules.Kind k, double mult) {
        var shape = MoveRules.shape(k);
        c.swing(InteractionHand.MAIN_HAND);
        float dmg = (float) (c.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage() * mult);
        if (dmg > 0 && t.hurt(c.damageSources().mobAttack(c), dmg) && shape.knockback() > 0) {
            t.knockback(shape.knockback(), c.getX() - t.getX(), c.getZ() - t.getZ());
            t.hurtMarked = true;
        }
        c.setLastHurtMob(t);
    }

    /** Holds {@code t} still: a creature can't turn or walk; anything else is slowed to a stop. */
    static void pin(LivingEntity t, int ticks) {
        if (t instanceof CreatureEntity ce) ce.combat().pin(ticks);
        else t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 9));
    }

    /** Thrown and landed spent: a creature drops its move and is open; anything else is slowed. */
    static void spend(LivingEntity t, int ticks) {
        if (t instanceof CreatureEntity ce) ce.combat().spend(ticks);
        else t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 3));
    }

    /** Makes {@code t} attack {@code by} for {@code ticks} (a creature holds to it; a vanilla mob just switches). */
    static void taunt(LivingEntity t, LivingEntity by, int ticks) {
        if (t instanceof CreatureEntity ce) ce.taunt(by, ticks);
        else if (t instanceof Mob m) m.setTarget(by);
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.RecoveryRules;
import dev.primordia.core.companion.ThreatRules;
import dev.primordia.neoforge.form.Shaken;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.nether.NetherParts;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One wild alpha's, giant's or apex's threat list (rules in {@link ThreatRules}), and its target for as long as a fight
 * lasts. Before the first blow, and while it is calm, its ordinary target goals choose as they always did. Not saved.
 */
public final class BossThreat {
    /** Fighters further off than this are out of the fight for now. */
    private static final double RANGE = 64;
    /** Healing or getting someone up is noticed by bosses this near the one who was helped. */
    private static final double HELP_RANGE = 32;
    /** How often it weighs up its target. */
    private static final int LOOK_TICKS = 5;
    /** On a player it turned to so another gets a break, it stays until it has made a move at them, or this long. */
    private static final int SHARE_TICKS = 100;
    /** How far a splash potion's healing reaches. */
    private static final double SPLASH = 5;

    private static final class Entry {
        final ThreatRules.Score score;
        /** Last time it did anything in the fight, or was hit in it. */
        long seen;

        Entry(long now) {
            score = new ThreatRules.Score(now);
            seen = now;
        }
    }

    private final CreatureEntity boss;
    private final Map<LivingEntity, Entry> fighters = new HashMap<>();
    private boolean leading;
    @Nullable private LivingEntity chosen;
    /** Whether it has roared at whoever this fight is with. */
    private boolean roared;
    /** The player its last heavy moves were aimed at, and how many in a row. */
    @Nullable private LivingEntity heavyOn;
    private int heavies;
    /** A player it turned to so that {@link #heavyOn} gets a break. */
    @Nullable private LivingEntity sharing;
    private long shareUntil;

    BossThreat(CreatureEntity boss) { this.boss = boss; }

    // ---- what counts -----------------------------------------------------------------------------------------

    private record Splash(LivingEntity thrower, Vec3 at, long tick) {}

    /** The healing potion bursting right now: the healing it does follows at once, and doesn't say who threw it. */
    @Nullable private static Splash splash;

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Start e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            UseAnim use = e.getItem().getUseAnimation();
            if (use != UseAnim.EAT && use != UseAnim.DRINK) return;
            for (CreatureEntity b : bossesFighting(p, ThreatRules.MEAL_RANGE))
                if (b.hasLineOfSight(p)) {
                    b.healerMark().healed(p);
                    if (b.threat().fighters.get(p).score.meal(b.getMaxHealth(), b.threat().now())) b.threat().see(p);
                }
        });
        NeoForge.EVENT_BUS.addListener((ProjectileImpactEvent e) -> {
            if (e.getProjectile() instanceof ThrownPotion t && !t.level().isClientSide && t.getOwner() instanceof LivingEntity by)
                splash = new Splash(by, t.position(), t.level().getGameTime());
        });
        NeoForge.EVENT_BUS.addListener((LivingHealEvent e) -> {
            LivingEntity who = e.getEntity();
            Splash s = splash;
            if (s == null || who.level().isClientSide) return;
            if (s.tick != who.level().getGameTime() || s.thrower.level() != who.level()) splash = null;
            else if (who.position().distanceToSqr(s.at) <= SPLASH * SPLASH) {
                if (Shaken.stops(s.thrower)) e.setCanceled(true);
                else healed(s.thrower, who, e.getAmount());
            }
        });
        // Regeneration someone else gives counts at once, for all it will heal.
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Added e) -> {
            var fx = e.getEffectInstance();
            if (e.getEntity().level().isClientSide || !fx.is(MobEffects.REGENERATION) || fx.isInfiniteDuration()
                    || !(e.getEffectSource() instanceof LivingEntity by) || by == e.getEntity()) return;
            healed(by, e.getEntity(), fx.getDuration() / (float) Math.max(1, 50 >> Math.min(5, fx.getAmplifier())));
        });
    }

    /** {@code healer} is about to give {@code patient} this much health back. */
    public static void healed(LivingEntity healer, LivingEntity patient, float amount) {
        double real = Math.min(amount, patient.getMaxHealth() - patient.getHealth());
        if (real <= 0 || Shaken.is(patient) || !BossRecovery.playersSide(healer)) return;
        for (CreatureEntity b : bossesFighting(patient, HELP_RANGE))
            if (b.hasLineOfSight(healer)) {
                b.threat().did(healer, real * ThreatRules.PER_HEALED);
                b.healerMark().healed(healer);
            }
    }

    /** {@code by} got {@code patient} up. */
    public static void gotUp(LivingEntity by, LivingEntity patient) {
        if (by == patient || !BossRecovery.playersSide(by)) return;
        for (CreatureEntity b : bossesFighting(patient, HELP_RANGE)) {
            b.threat().did(by, b.getMaxHealth() * ThreatRules.REVIVE_SHARE);
            if (b.hasLineOfSight(by)) b.healerMark().healed(by);
        }
    }

    private static List<CreatureEntity> bossesFighting(LivingEntity who, double range) {
        if (who.level().isClientSide) return List.of();
        return who.level().getEntitiesOfClass(CreatureEntity.class, who.getBoundingBox().inflate(range),
                b -> b != who && b.threat().fighters.containsKey(who) && b.distanceTo(who) <= range);
    }

    /** A blow passed between it and a fighter. {@code dealt} is the health the fighter took from it, 0 if it struck the blow. */
    void blow(LivingEntity fighter, float dealt) {
        if (dealt <= 0) {
            see(fighter);
            return;
        }
        did(fighter, dealt * ThreatRules.PER_DAMAGE);
        LivingEntity owner = fighter instanceof CreatureEntity c ? c.packFight().leader() : fighter instanceof OwnableEntity pet ? pet.getOwner() : null;
        double share = boss.champion().on() ? ChampionRules.LEADER_SHARE : ThreatRules.OWNER_SHARE;
        if (owner != null && owner != fighter && owner.level() == boss.level()) see(owner).score.shared(dealt * ThreatRules.PER_DAMAGE * share, now());
    }

    private void did(LivingEntity who, double amount) { see(who).score.did(amount, now()); }

    private Entry see(LivingEntity who) {
        Entry e = fighters.computeIfAbsent(who, w -> new Entry(now()));
        e.seen = now();
        return e;
    }

    private long now() { return boss.level().getGameTime(); }

    // ---- who it fights ---------------------------------------------------------------------------------------

    /** Whether a fight is on and this chooses its target. */
    public boolean leads() { return leading; }

    public double scoreOf(LivingEntity who) {
        Entry e = fighters.get(who);
        return e == null ? 0 : e.score.at(now());
    }

    /** Every fighter's score now, for the debug overlay. */
    public Map<LivingEntity, Double> scores() {
        Map<LivingEntity, Double> out = new HashMap<>();
        fighters.forEach((who, e) -> out.put(who, e.score.at(now())));
        return out;
    }

    boolean fighting(LivingEntity who) { return fighters.containsKey(who); }

    /** Whether anyone it fights is in the water with it. */
    boolean anySwims() {
        return fighters.keySet().stream().anyMatch(e -> e.isInWater() && e.isAlive() && !e.isRemoved() && e.level() == boss.level() && e.distanceTo(boss) <= RANGE && !BossRecovery.down(e) && boss.canAttack(e));
    }

    /** Up, near, in sight of its nose, and someone it may attack at all. */
    boolean canFight(LivingEntity e) {
        if (!e.isAlive() || e.isRemoved() || e.level() != boss.level() || e.distanceTo(boss) > RANGE || BossRecovery.down(e) || !boss.canAttack(e)) return false;
        // A Drifting Giant leaves whoever climbs out for someone still in the water.
        if (boss.isGiant() && boss.isAquatic() && !e.isInWater() && !boss.inStrikeReach(e, 0) && anySwims()) return false;
        return !(e instanceof ServerPlayer p && (Stealth.lostTo(boss, p) || NetherParts.lostTrack(boss, p) || boss.impress().isWith(p)));
    }

    /** Every server tick, after the target goals had their say. */
    void tick() {
        if (!boss.recovery().applies() || boss.isCalm()) clear();
        // The downed keep their place: they may be got up again.
        fighters.entrySet().removeIf(e -> e.getKey().isDeadOrDying() || e.getKey().isRemoved() || e.getKey().level() != boss.level()
                || now() - e.getValue().seen >= RecoveryRules.FIGHT_OVER_TICKS && !BossRecovery.down(e.getKey()));
        if (fighters.isEmpty()) roared = false;
        lead(fighters.keySet().stream().anyMatch(this::canFight));
        if (!leading) return;
        LivingEntity taunter = boss.taunter();
        if (taunter != null && canFight(taunter) && boss.bossUnstick().canReach(taunter)) {
            chosen = taunter;
            boss.healerMark().clear();
        } else if (!boss.combat().busy() && boss.healerMark().marked() != null && canFight(boss.healerMark().marked())) chosen = boss.healerMark().marked();
        else if (!boss.combat().busy() && (chosen == null || !canFight(chosen) || Ticks.every(boss, LOOK_TICKS))) choose();
        if (chosen != null && boss.getTarget() != chosen) boss.setTarget(chosen);
        if (chosen != null && !roared && boss.isApex()) {
            roared = true;
            dev.primordia.neoforge.voice.Voices.say(boss, dev.primordia.core.voice.Voice.Utterance.CHALLENGE);
        }
    }

    private void choose() {
        LivingEntity was = chosen != null ? chosen : boss.getTarget();
        if (was != null && !canFight(was)) was = null;
        LivingEntity next = share();
        if (next == null) {
            var list = new ArrayList<ThreatRules.Fighter<LivingEntity>>();
            fighters.forEach((who, e) -> {
                if (canFight(who)) list.add(new ThreatRules.Fighter<>(who, e.score.at(now()), who.distanceTo(boss)));
            });
            next = ThreatRules.pick(list, was, boss.bossUnstick()::canReach);
        }
        if (next == null) return;
        chosen = next;
        if (was != null && next != was) boss.brain().turnTo(next);
    }

    /** The other player who takes a turn after two heavy moves in a row at one, or null. */
    @Nullable
    private LivingEntity share() {
        if (sharing != null && now() < shareUntil && canFight(sharing)) return sharing;
        sharing = null;
        if (heavyOn == null || chosen != heavyOn) return null;
        LivingEntity other = partner(heavyOn);
        if (other == null) return null;
        shareUntil = now() + SHARE_TICKS;
        return sharing = other;
    }

    /** The player with the most threat, other than {@code p}, who has enough of it that {@code p} is due a break. */
    @Nullable
    private LivingEntity partner(LivingEntity p) {
        LivingEntity best = null;
        for (LivingEntity o : fighters.keySet())
            if (o != p && o instanceof Player && canFight(o) && ThreatRules.sharesPain(heavies, scoreOf(p), scoreOf(o))
                    && (best == null || scoreOf(o) > scoreOf(best)) && boss.bossUnstick().canReach(o)) best = o;
        return best;
    }

    /** The nearest fighter like this. */
    java.util.Optional<LivingEntity> closest(java.util.function.Predicate<LivingEntity> like) {
        return fighters.keySet().stream().filter(e -> canFight(e) && like.test(e)).min(java.util.Comparator.comparingDouble(boss::distanceTo));
    }

    /** Whether another heavy move at this one now would be one too many. */
    boolean dueABreak(LivingEntity who) { return who == heavyOn && partner(who) != null; }

    /** It starts this move at {@code who}. */
    void aimed(MoveRules.Kind move, LivingEntity who) {
        if (who == sharing) sharing = null;
        boolean heavy = who instanceof Player && move.weight != MoveRules.Weight.LIGHT;
        heavies = !heavy ? 0 : who == heavyOn ? heavies + 1 : 1;
        heavyOn = heavy ? who : null;
    }

    /** Takes its target over from the target goals, or hands it back. */
    private void lead(boolean on) {
        if (on == leading) return;
        leading = on;
        // Stopped here, not by the selector on its next tick: a goal that stops drops the target, and the chase with it.
        LivingEntity target = boss.getTarget();
        if (on) boss.targetSelector.getAvailableGoals().stream().filter(WrappedGoal::isRunning).forEach(WrappedGoal::stop);
        boss.targetSelector.setControlFlag(Goal.Flag.TARGET, !on);
        if (on) boss.setTarget(target);
        else if (boss.getTarget() == chosen) boss.setTarget(null);
        chosen = null;
    }

    /** The fight is over. */
    void clear() {
        fighters.clear();
        heavyOn = sharing = null;
        heavies = 0;
        boss.healerMark().clear();
    }
}

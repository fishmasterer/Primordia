package dev.primordia.neoforge.form;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of the ability keys: Lunge (Z), Roar (X), Dash (C) and Spit (G). Numbers live in {@link CombatRules}.
 * Each use plays a vanilla sound and particles, and big moments shake the screen of the players involved.
 */
public final class ActiveAbilities {
    private ActiveAbilities() {}

    /** Per player: ability id → game tick it was last used. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<String, Long>>> lastUsed = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: cooldowns, a restart resets them
    /**
     * What each effect id does. Datapack abilities pick one of these with their "effect" field, so a new
     * ability can reuse a built-in behaviour with its own numbers, key and required part.
     */
    private static final Map<String, java.util.function.BiConsumer<ServerPlayer, Long>> EFFECTS = new HashMap<>();
    static {
        effect(ActiveAbility.LUNGE.effect, ActiveAbilities::lunge);
        effect(ActiveAbility.ROAR.effect, (p, now) -> roar(p));
        effect(ActiveAbility.DASH.effect, ActiveAbilities::dash);
        effect(ActiveAbility.SPIT.effect, (p, now) -> spit(p));
    }

    /** Adds a coded effect that ability files can name. Call during mod construction, before data loads. */
    public static void effect(String id, java.util.function.BiConsumer<ServerPlayer, Long> run) {
        EFFECTS.put(id, run);
        dev.primordia.core.companion.Abilities.registerEffect(id);
    }
    /** The ability that started each player's current lunge, for its miss cooldown. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, ActiveAbility>> lastLunge = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: the current lunge
    /** Players mid-lunge: the game tick their lunge stops being able to bite. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> lunging = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: the current lunge
    /** Players mid-dash: the game tick their dodge ends. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> dodging = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the current dash
    /** True while a lunge deals its damage, so the bite passive doesn't roll on top of it. */
    static boolean lungeHitting;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ActiveAbilities::tick);
        NeoForge.EVENT_BUS.addListener(ActiveAbilities::incomingDamage);
        NeoForge.EVENT_BUS.addListener(ActiveAbilities::loggedOut);
    }

    /** Returns true if the ability fired. */
    public static boolean use(ServerPlayer p, int slot) {
        if (slot == PlayerHeavy.SLOT) return PlayerHeavy.use(p); // the Heavy key (plan C3)
        var ability = ActiveAbility.slot(slot).orElse(null);
        if (ability == null || !dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.ACTIVE_ABILITIES) || Forms.isDowned(p) || p.isSpectator()) return false;
        if (!ability.availableWith(Forms.abilities(p))) {
            p.displayClientMessage(Notify.text("form.active_abilities.needs_part_with", ability.displayName, ability.requires.substring(ability.requires.indexOf(':') + 1)), true);
            return false;
        }
        long now = p.level().getGameTime();
        var run = EFFECTS.get(ability.effect);
        if (run == null) return false; // the registry only accepts known effects, so this is a client/server mismatch
        Map<String, Long> used = lastUsed.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        int left = ability.cooldownLeft(used.getOrDefault(ability.id, -100000L), now);
        if (left > 0) {
            Net.send(p, new CombatFeedbackPayload(0, slot, left)); // keep the HUD honest
            return false;
        }
        used.put(ability.id, now);
        // A higher ability level (from a better tier of part, PartTiers) cools down faster, and a Stalker's lunge
        // does too (Lineage mark): start the cooldown part-way through.
        double share = dev.primordia.core.part.PartTiers.cooldownShare(level(p, ability));
        if (ability.effect.equals(ActiveAbility.LUNGE.effect)) share *= dev.primordia.neoforge.stage.Lineage.lungeCooldown(p);
        if (share < 1) used.put(ability.id, now - Math.round(ability.cooldownTicks * (1 - share)));
        Stealth.reveal(p, dev.primordia.core.companion.StealthRules.Reveal.ABILITY);
        if (ability.effect.equals(ActiveAbility.LUNGE.effect)) lastLunge.get().put(p.getUUID(), ability);
        run.accept(p, now);
        return true;
    }

    /** The level of an active ability for this body: the best tier of part granting what it needs (1 to 3). */
    public static int level(ServerPlayer p, ActiveAbility a) {
        return Math.max(1, Forms.abilityLevel(p, a.requires));
    }

    /** How hard an ability on the given effect hits at this player's level of it. */
    static double power(ServerPlayer p, String effect) {
        for (ActiveAbility a : dev.primordia.core.companion.Abilities.active())
            if (a.effect.equals(effect) && a.availableWith(Forms.abilities(p)))
                return dev.primordia.core.part.PartTiers.power(level(p, a));
        return 1;
    }

    /** Ticks left on an ability for a player (test hook and HUD sync). */
    public static int cooldownLeft(ServerPlayer p, ActiveAbility a) {
        Map<String, Long> used = lastUsed.get().get(p.getUUID());
        a = a.live();
        return used == null ? 0 : a.cooldownLeft(used.getOrDefault(a.id, -100000L), p.level().getGameTime());
    }

    public static boolean isLunging(Player p) { return lunging.get().containsKey(p.getUUID()); }

    public static boolean isDodging(Player p) {
        Long until = dodging.get().get(p.getUUID());
        return until != null && p.level().getGameTime() < until;
    }

    // ---- Lunge ---------------------------------------------------------------------------------------------

    private static void lunge(ServerPlayer p, long now) {
        Vec3 look = p.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : flat.normalize();
        double speed = CombatRules.lungeSpeed(p.getScale());
        p.setDeltaMovement(flat.x * speed, CombatRules.lungeLift(look.y), flat.z * speed);
        p.hurtMarked = true;
        p.resetFallDistance();
        lunging.get().put(p.getUUID(), now + CombatRules.LUNGE_WINDOW_TICKS);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), PrimordiaSounds.LEAP.get(), SoundSource.PLAYERS, 0.9f, 1.1f);
        // Bite at once if something is already in reach.
        lungeTick(p, now);
    }

    private static void lungeTick(ServerPlayer p, long now) {
        Long until = lunging.get().get(p.getUUID());
        if (until == null) return;
        double r = CombatRules.lungeHitRadius(p.getScale());
        LivingEntity target = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r),
                        e -> canLungeAt(p, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
        if (target != null) {
            lunging.get().remove(p.getUUID());
            lungeHit(p, target);
            return;
        }
        boolean landed = p.onGround() && now > until - CombatRules.LUNGE_WINDOW_TICKS + 3;
        if (now >= until || landed || p.isInWater()) {
            lunging.get().remove(p.getUUID());
            // A whiff only costs part of the cooldown.
            // Whichever ability on this player's keys runs the lunge effect (the built-in Lunge, or a datapack one).
            Map<String, Long> used = lastUsed.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
            ActiveAbility a = lastLunge.get().getOrDefault(p.getUUID(), ActiveAbility.LUNGE).live();
            int keep = (int) Math.round(a.cooldownTicks * CombatRules.LUNGE_MISS_COOLDOWN);
            used.put(a.id, now - (a.cooldownTicks - keep));
            Net.send(p, new CombatFeedbackPayload(0, a.key, a.cooldownLeft(used.get(a.id), now)));
        }
    }

    private static boolean canLungeAt(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || !e.isPickable() || e.isSpectator()) return false;
        if (e instanceof CreatureEntity c && c.isOwnedBy(p)) return false;
        if (e instanceof Player other && (!p.canHarmPlayer(other) || other.isCreative())) return false;
        if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isOwnedBy(p)) return false;
        return p.hasLineOfSight(e);
    }

    static void lungeHit(ServerPlayer p, LivingEntity target) {
        float damage = (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * CombatRules.LUNGE_DAMAGE * power(p, ActiveAbility.LUNGE.effect));
        boolean hurt;
        lungeHitting = true;
        try {
            hurt = target.hurt(p.damageSources().playerAttack(p), damage);
        } finally {
            lungeHitting = false;
        }
        // Stop short instead of sailing through the target.
        p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 0.5, 0.2));
        p.hurtMarked = true;
        if (!hurt) return;
        p.setLastHurtMob(target);
        double kb = CombatRules.LUNGE_KNOCKBACK + p.getAttributeValue(Attributes.ATTACK_KNOCKBACK) * 0.5;
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        target.knockback(kb, Mth.sin(yaw), -Mth.cos(yaw));
        ServerLevel level = p.serverLevel();
        level.playSound(null, target.getX(), target.getY(), target.getZ(), PrimordiaSounds.HIT_HEAVY.get(), SoundSource.PLAYERS, 1.0f, 0.9f);
        dev.primordia.neoforge.voice.Voices.say(p, dev.primordia.core.voice.Voice.Utterance.BITE);
        level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 14, 0.3, 0.3, 0.3, 0.3);
        Net.send(p, CombatFeedbackPayload.shake(CombatRules.lungeShake(p.getScale())));
    }

    // ---- Roar ----------------------------------------------------------------------------------------------

    private static void roar(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        double scale = p.getScale(), radius = CombatRules.roarRadius(scale) * power(p, ActiveAbility.ROAR.effect);
        dev.primordia.neoforge.voice.Voices.say(p, dev.primordia.core.voice.Voice.Utterance.ROAR);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2 / 24;
            level.sendParticles(ParticleTypes.POOF, p.getX() + Math.cos(a), p.getY() + 0.2, p.getZ() + Math.sin(a),
                    0, Math.cos(a), 0.02, Math.sin(a), 0.4);
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius), m -> roarAffects(p, m))) {
            double d = m.distanceTo(p);
            if (d > radius) continue;
            m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, CombatRules.ROAR_EFFECT_TICKS, 1));
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, CombatRules.ROAR_EFFECT_TICKS, 1));
            m.knockback(CombatRules.roarPush(scale, d, radius), p.getX() - m.getX(), p.getZ() - m.getZ());
            if (m instanceof Creeper c) c.setSwellDir(-1); // startled out of exploding
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, m.getX(), m.getEyeY() + 0.3, m.getZ(), 1, 0, 0, 0, 0);
        }
        // Soul Howl: the roar also slows everything it reaches, like soul sand, and rallies the pack.
        dev.primordia.neoforge.nether.NetherParts.howl(p, radius);
        // Big creatures in range take a chunk of stagger, even the apex the roar can't push.
        for (var c : level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(radius),
                c -> c.staggers() && c.distanceTo(p) <= radius))
            c.addStagger(dev.primordia.core.companion.StaggerRules.ROAR_SHARE * dev.primordia.core.companion.StaggerRules.capacity(c.getMaxHealth()));
        for (ServerPlayer o : level.players()) {
            double d = o.distanceTo(p);
            double shake = CombatRules.roarShake(scale, d, radius);
            if (shake > 0) Net.send(o, CombatFeedbackPayload.shake(shake));
        }
    }

    /** Hostile mobs and anything hunting you; never your pack, others' pets or bosses. */
    static boolean roarAffects(ServerPlayer p, Mob m) {
        if (!m.isAlive() || m.getType().is(Tags.EntityTypes.BOSSES)) return false;
        if (m instanceof CreatureEntity c && (c.isOwnedBy(p) || c.isTame())) return false;
        if (m instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) return false;
        return m instanceof Monster || m.getTarget() == p;
    }

    // ---- Dash ----------------------------------------------------------------------------------------------

    private static void dash(ServerPlayer p, long now) {
        if (Forms.has(p, dev.primordia.core.companion.Abilities.BLINK)) {
            dev.primordia.neoforge.nether.NetherParts.blink(p);
            dodging.get().put(p.getUUID(), now + CombatRules.DASH_DODGE_TICKS);
            return;
        }
        Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
        double speed = CombatRules.dashSpeed(p.onGround()) * power(p, ActiveAbility.DASH.effect);
        p.setDeltaMovement(dir.x * speed, p.onGround() ? 0.15 : Math.max(p.getDeltaMovement().y, 0), dir.z * speed);
        p.hurtMarked = true;
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, CombatRules.DASH_SPEED_TICKS, 1, false, false, true));
        dodging.get().put(p.getUUID(), now + CombatRules.DASH_DODGE_TICKS);
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.getX(), p.getY(), p.getZ(), PrimordiaSounds.HIT_SWIPE.get(), SoundSource.PLAYERS, 0.7f, 1.6f);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 8, 0.25, 0.05, 0.25, 0.02);
    }

    // ---- Spit ----------------------------------------------------------------------------------------------

    private static void spit(ServerPlayer p) {
        float damage = (float) (CombatRules.spitDamage(p.getAttributeValue(Attributes.ATTACK_DAMAGE)) * power(p, ActiveAbility.SPIT.effect));
        SpitGlob.launch(p, damage, CombatRules.spitSpeed(p.getScale()));
        p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), PrimordiaSounds.SPIT.get(), SoundSource.PLAYERS, 1.0f,
                (float) (1.3 - 0.4 * CombatRules.normalised(p.getScale())));
    }

    // ---- events --------------------------------------------------------------------------------------------

    private static void tick(PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer p && lunging.get().containsKey(p.getUUID())) {
            if (Forms.isDowned(p) || !p.isAlive()) { lunging.get().remove(p.getUUID()); return; }
            lungeTick(p, p.level().getGameTime());
        }
    }

    /** A dash dodges hits from mobs and players (not falls, fire or /kill). */
    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof Player p && isDodging(p) && e.getSource().getEntity() != null
                && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            e.setCanceled(true);
            if (p.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX(), p.getY(0.5), p.getZ(), 1, 0, 0, 0, 0);
            }
        }
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID id = e.getEntity().getUUID();
        lastUsed.get().remove(id);
        lastLunge.get().remove(id);
        lunging.get().remove(id);
        dodging.get().remove(id);
    }

    /** Test hook: run the lunge's per-tick check as if it were game tick {@code now}. */
    public static void tickLungeForTest(ServerPlayer p, long now) {
        lungeTick(p, now);
    }

    /** Test hook: forget cooldowns so a test can use an ability again at once. */
    public static void resetForTest(ServerPlayer p) {
        lastUsed.get().remove(p.getUUID());
        lunging.get().remove(p.getUUID());
        dodging.get().remove(p.getUUID());
    }
}

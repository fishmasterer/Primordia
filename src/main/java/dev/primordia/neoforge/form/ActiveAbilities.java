package dev.primordia.neoforge.form;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.ClawTechniques;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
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
        effect(ActiveAbility.LUNGE.effect, (p, now) -> lunge(p, now, false));
        effect(ActiveAbility.ROAR.effect, (p, now) -> roar(p));
        effect(ActiveAbility.DASH.effect, (p, now) -> Evade.dash(p));
        effect(ActiveAbility.SPIT.effect, PlayerShots::pull);
    }

    /** Adds a coded effect that ability files can name. Call during mod construction, before data loads. */
    public static void effect(String id, java.util.function.BiConsumer<ServerPlayer, Long> run) {
        EFFECTS.put(id, run);
        dev.primordia.core.companion.Abilities.registerEffect(id);
    }
    /** The ability that started each player's current lunge, for its miss cooldown. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, ActiveAbility>> lastLunge = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: the current lunge
    /** A lunge under way: the game tick it stops being able to bite, whether it came as a link, which leaves the ability's wait alone, and how far they had fallen before it. */
    private record Leap(long until, boolean linked, double fell) {}

    /** Players mid-lunge. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Leap>> lunging = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: the current lunge
    /** True while a lunge deals its damage, so the bite passive doesn't roll on top of it. */
    static boolean lungeHitting;

    public static boolean isLunging() { return lungeHitting; }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ActiveAbilities::tick);
        NeoForge.EVENT_BUS.addListener(ActiveAbilities::loggedOut);
    }

    /** Returns true if the ability fired. */
    public static boolean use(ServerPlayer p, int slot) {
        // A Spawnling's keys work its water parts (spark gland, ink sac) instead of land abilities.
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(p)) return dev.primordia.neoforge.tidepool.WaterPowers.use(p, slot);
        if (slot == PlayerHeavy.SLOT) return !PlayerShots.busy(p) && PlayerHeavy.use(p); // the Heavy key (plan C3)
        var ability = ActiveAbility.slot(slot, Forms.abilities(p)).orElse(null);
        boolean lunge = ability != null && ability.effect.equals(ActiveAbility.LUNGE.effect);
        // A shot being wound up commits you, and so does one that has just left, unless you know how to follow it.
        if (PlayerShots.busy(p) && !(lunge && PlayerShots.between(p) && dev.primordia.neoforge.skill.ShotTechniques.follows(p, p.level().getGameTime()))) return false;
        if (ability == null || !dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.ACTIVE_ABILITIES) || Forms.isDowned(p) || p.isSpectator()) return false;
        if (!ability.availableWith(Forms.abilities(p))) {
            p.displayClientMessage(Notify.text("form.active_abilities.needs_part_with", net.minecraft.network.chat.Component.keybind(slot == 3 ? "key.primordia.display4" : "key.primordia.ability" + (slot + 1)), ability.displayName, ability.requires.substring(ability.requires.indexOf(':') + 1)), true);
            return false;
        }
        long now = p.level().getGameTime();
        var run = EFFECTS.get(ability.effect);
        if (run == null) return false; // the registry only accepts known effects, so this is a client/server mismatch
        if (ability.effect.equals(ActiveAbility.DASH.effect)) return Evade.dash(p); // stamina, not a recharge
        if (ability.effect.equals(ActiveAbility.SPIT.effect)) { // it heats up instead of recharging
            if (!PlayerShots.cool(p, now)) return false;
            Stealth.reveal(p, dev.primordia.core.companion.StealthRules.Reveal.ABILITY);
            run.accept(p, now);
            return true;
        }
        Map<String, Long> used = lastUsed.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        int left = ability.cooldownLeft(used.getOrDefault(ability.id, -100000L), now);
        if (lunge && (PlayerHeavy.raked(p, now) | dev.primordia.neoforge.skill.ShotTechniques.followed(p, now))) { // a link (Talent.RAKE, Talent.FOLLOW_THE_SHOT): it comes at once, and its own wait runs on as it did
            Net.send(p, new CombatFeedbackPayload(0, slot, left)); // the key thought it was used
            Stealth.reveal(p, dev.primordia.core.companion.StealthRules.Reveal.ABILITY);
            lastLunge.get().put(p.getUUID(), ability);
            lunge(p, now, true);
            return true;
        }
        if (left > 0) {
            Net.send(p, new CombatFeedbackPayload(0, slot, left)); // keep the HUD honest
            return false;
        }
        used.put(ability.id, now);
        // A higher ability level (from a better tier of part, PartTiers) cools down faster, and a Stalker's lunge
        // does too (Lineage mark): start the cooldown part-way through.
        double share = dev.primordia.core.part.PartTiers.cooldownShare(level(p, ability));
        if (lunge) share *= dev.primordia.neoforge.stage.Lineage.lungeCooldown(p)
                * dev.primordia.core.skill.SkillRules.rest(dev.primordia.neoforge.skill.BodySkills.value(p, dev.primordia.core.skill.Skill.CLAWS)); // a practised bite is ready sooner
        if (share < 1) used.put(ability.id, now - Math.round(ability.cooldownTicks * (1 - share)));
        Stealth.reveal(p, dev.primordia.core.companion.StealthRules.Reveal.ABILITY);
        if (lunge) lastLunge.get().put(p.getUUID(), ability);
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
                return dev.primordia.core.part.PartTiers.power(level(p, a.on(Forms.abilities(p))));
        return 1;
    }

    /** Ticks left on an ability for a player (test hook and HUD sync). */
    public static int cooldownLeft(ServerPlayer p, ActiveAbility a) {
        Map<String, Long> used = lastUsed.get().get(p.getUUID());
        a = a.live().on(Forms.abilities(p));
        return used == null ? 0 : a.cooldownLeft(used.getOrDefault(a.id, -100000L), p.level().getGameTime());
    }

    public static boolean isLunging(Player p) { return lunging.get().containsKey(p.getUUID()); }

    // ---- Lunge ---------------------------------------------------------------------------------------------

    private static void lunge(ServerPlayer p, long now, boolean linked) {
        ClawTechniques.letsGo(p);
        var at = WorkStrikes.aim(p);
        Vec3 look = p.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : flat.normalize();
        double speed = CombatRules.lungeSpeed(p.getScale());
        p.setDeltaMovement(flat.x * speed, CombatRules.lungeLift(look.y), flat.z * speed);
        p.hurtMarked = true;
        double fell = p.onGround() ? 0 : p.fallDistance;
        p.resetFallDistance();
        lunging.get().put(p.getUUID(), new Leap(now + CombatRules.LUNGE_WINDOW_TICKS, linked, fell));
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), PrimordiaSounds.LEAP.get(), SoundSource.PLAYERS, 0.9f, 1.1f);
        // Bite at once if something is already in reach.
        lungeTick(p, now);
        // Jaws that close on a tree have met something: the leap ends there, and the wait is the whole one.
        if (at != null && lunging.get().containsKey(p.getUUID()) && WorkStrikes.land(p, d -> d.abilities().contains(lastLunge.get().getOrDefault(p.getUUID(), ActiveAbility.LUNGE).requires), at) > 0) {
            lunging.get().remove(p.getUUID());
            p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 0.5, 0.2));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), PrimordiaSounds.HIT_HEAVY.get(), SoundSource.PLAYERS, 0.8f, 1.1f);
        }
    }

    private static void lungeTick(ServerPlayer p, long now) {
        Leap leap = lunging.get().get(p.getUUID());
        if (leap == null) return;
        long until = leap.until();
        double r = CombatRules.lungeHitRadius(p.getScale());
        LivingEntity target = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r),
                        e -> canLungeAt(p, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
        if (target != null) {
            lunging.get().remove(p.getUUID());
            lungeHit(p, target, leap.fell());
            return;
        }
        boolean landed = p.onGround() && now > until - CombatRules.LUNGE_WINDOW_TICKS + 3;
        if (now >= until || landed || p.isInWater()) {
            lunging.get().remove(p.getUUID());
            if (leap.linked()) return;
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

    /** @param fell how far they had fallen when they leapt */
    private static void lungeHit(ServerPlayer p, LivingEntity target, double fell) {
        float damage = (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * CombatRules.LUNGE_DAMAGE * power(p, ActiveAbility.LUNGE.effect));
        boolean hurt;
        lungeHitting = true;
        try {
            hurt = target.hurt(dev.primordia.neoforge.entity.Stuns.playerBlow(p, dev.primordia.core.companion.MoveRules.Kind.LUNGE), damage);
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
        level.sendParticles(Motes.HIT.type(), target.getX(), target.getY(0.6), target.getZ(), 14, 0.3, 0.3, 0.3, 0.3);
        Net.send(p, CombatFeedbackPayload.shake(CombatRules.lungeShake(p.getScale())));
        ClawTechniques.lunged(p, target, fell);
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
            level.sendParticles(Motes.ANGRY.type(), m.getX(), m.getEyeY() + 0.3, m.getZ(), 1, 0, 0, 0, 0);
        }
        // Soul Howl: the roar also slows everything it reaches, like soul sand, and rallies the pack.
        dev.primordia.neoforge.nether.NetherParts.howl(p, radius);
        // Big creatures in range take a chunk of stagger, even the apex the roar can't push.
        for (var c : level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(radius),
                c -> c.staggers() && c.distanceTo(p) <= radius))
            c.addStagger(dev.primordia.core.companion.StaggerRules.ROAR_SHARE * c.staggerCapacity());
        dev.primordia.neoforge.civ.field.Fields.roared(p);
        dev.primordia.neoforge.vanilla.PillagerPeople.frighten(p, radius);
        dev.primordia.neoforge.voyage.Adventures.roared(p, radius);
        dev.primordia.neoforge.civ.rival.GapAsks.roared(p);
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

    // Dash and Blink are the body's sidestep on a key of their own (Evade): they cost stamina and don't recharge.

    // ---- events --------------------------------------------------------------------------------------------

    private static void tick(PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer p && lunging.get().containsKey(p.getUUID())) {
            if (Forms.isDowned(p) || !p.isAlive()) { lunging.get().remove(p.getUUID()); return; }
            lungeTick(p, p.level().getGameTime());
        }
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID id = e.getEntity().getUUID();
        lastUsed.get().remove(id);
        lastLunge.get().remove(id);
        lunging.get().remove(id);
    }

    /** Test hook: run the lunge's per-tick check as if it were game tick {@code now}. */
    public static void tickLungeForTest(ServerPlayer p, long now) {
        lungeTick(p, now);
    }

    /** Test hook: forget cooldowns so a test can use an ability again at once. */
    public static void resetForTest(ServerPlayer p) {
        lastUsed.get().remove(p.getUUID());
        lunging.get().remove(p.getUUID());
        PlayerShots.resetForTest(p);
    }
}

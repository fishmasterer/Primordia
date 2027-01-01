package dev.primordia.neoforge.form;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.StealthRules;
import dev.primordia.core.companion.StealthRules.Change;
import dev.primordia.core.companion.StealthRules.Reveal;
import dev.primordia.core.stage.StageRules;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of Stealth ({@link Abilities#STEALTH}, from padded feet). Rules and numbers are in {@link StealthRules}.
 *
 * <p>Hiding works through vanilla's own sight check: every mob that picks a target or decides to flee
 * ({@code NearestAttackableTargetGoal}, {@code AvoidEntityGoal}, wild creatures of a Hostile species) scales its
 * range by the target's visibility, which {@link #visibility} lowers. Hunters already on you are told to forget you
 * when they are out of spotting range.
 */
public final class Stealth {
    private Stealth() {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, StealthRules.State>> states = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: current hiding state
    /** The visibility each hidden player had on its last tick. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Double>> lastVisibility = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: last tick's visibility

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Stealth::tick);
        NeoForge.EVENT_BUS.addListener(Stealth::visibility);
        NeoForge.EVENT_BUS.addListener(Stealth::incomingDamage);
        NeoForge.EVENT_BUS.addListener(Stealth::loggedOut);
    }

    public static boolean isHidden(Player p) {
        StealthRules.State s = states.get().get(p.getUUID());
        return s != null && s.hidden();
    }

    /** Whether this player may hide at all right now. */
    /** Whether this player's body can hide at all (a stealth part, the right stage). */
    public static boolean canHideNow(Player p) {
        return canHide(p);
    }

    static boolean canHide(Player p) {
        return Forms.has(p, Abilities.STEALTH) && Stages.allows(p, StageRules.Feature.ACTIVE_ABILITIES)
                && !Forms.isDowned(p) && !p.isSpectator() && p.isAlive();
    }

    /** Stealth level 0..5: one per part instance that grants Stealth, like Spore's Sneak levels. */
    public static int level(Player p) {
        int n = 0;
        var g = Forms.genome(p).orElse(null);
        if (g == null) return 0;
        for (var pl : g.parts()) {
            var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(pl.partId()).orElse(null);
            if (def != null && def.abilities().contains(Abilities.STEALTH)) n += pl.instances();
        }
        return StealthRules.level(n);
    }

    /** Breaks stealth for a reason other than standing up (an ability key, an ambush, a hit). */
    public static void reveal(ServerPlayer p, Reveal why) {
        dev.primordia.neoforge.mobpower.MobPowers.acted(p);
        StealthRules.State s = states.get().get(p.getUUID());
        if (s == null) return;
        if (s.reveal(why, p.level().getGameTime())) revealed(p, why);
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        UUID id = p.getUUID();
        boolean can = canHide(p);
        StealthRules.State s = states.get().get(id);
        if (s == null) {
            if (!can) return;
            s = new StealthRules.State();
            states.get().put(id, s);
        }
        long now = p.level().getGameTime();
        boolean exposed = p.isSprinting() || p.isSwimming() || p.isInWater() || p.isFallFlying() || p.getAbilities().flying;
        Change c = s.tick(can, p.isShiftKeyDown(), exposed, now);
        if (c == Change.REVEALED) revealed(p, exposed ? Reveal.MOVED : Reveal.STOOD_UP);
        if (!s.hidden()) {
            lastVisibility.get().remove(id);
            if (!can && s.cooldownLeft(now) == 0 && s.fade() == 0) states.get().remove(id);
            return;
        }
        boolean moving = p.getX() != p.xo || p.getZ() != p.zo;
        double vis = StealthRules.visibility(level(p), p.getScale(), p.level().getMaxLocalRawBrightness(p.blockPosition()), moving);
        lastVisibility.get().put(id, vis);
        if (c == Change.HIDDEN) {
            p.playNotifySound(PrimordiaSounds.SCENT.get(), SoundSource.PLAYERS, 0.4f, 0.7f);
            Notify.bar(p, Notify.Tone.NOTE, "form.stealth.hidden_next_strike_ambush");
            shakeOffHunters(p, vis);
        } else if (p.tickCount % 10 == 0) {
            shakeOffHunters(p, vis);
        }
    }

    /** Mobs already hunting a hidden player lose track unless they are within spotting range. */
    static void shakeOffHunters(ServerPlayer p, double vis) {
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48), m -> m.getTarget() == p)) {
            if (beyond(m, p, vis)) {
                m.setTarget(null);
                m.getNavigation().stop();
            }
        }
    }

    private static boolean beyond(Mob m, ServerPlayer p, double vis) {
        double range = m.getAttribute(Attributes.FOLLOW_RANGE) == null ? 16 : m.getAttributeValue(Attributes.FOLLOW_RANGE);
        return m.distanceTo(p) > StealthRules.spotRange(range, vis);
    }

    /** Whether this player is hidden and too far off for {@code m} to spot. */
    public static boolean lostTo(Mob m, ServerPlayer p) {
        Double vis = lastVisibility.get().get(p.getUUID());
        return vis != null && isHidden(p) && beyond(m, p, vis);
    }

    private static void revealed(ServerPlayer p, Reveal why) {
        lastVisibility.get().remove(p.getUUID());
        if (why.cooldown && why != Reveal.STRUCK)
            Notify.bar(p, Notify.Tone.NOTE, "form.stealth.revealed");
    }

    private static void visibility(LivingEvent.LivingVisibilityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getLookingEntity() == null) return;
        Double vis = lastVisibility.get().get(p.getUUID());
        if (vis != null && isHidden(p)) e.modifyVisibility(vis);
    }

    /** The ambush: the first strike from hiding hits harder. Being hurt while hidden reveals you. */
    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (e.getSource().getEntity() instanceof ServerPlayer attacker && attacker != e.getEntity() && isHidden(attacker)) {
            e.setAmount((float) (e.getAmount() * StealthRules.AMBUSH_MULTIPLIER));
            reveal(attacker, Reveal.STRUCK);
            ServerLevel level = attacker.serverLevel();
            var v = e.getEntity();
            level.sendParticles(Motes.HIT.type(), v.getX(), v.getY(0.6), v.getZ(), 18, 0.3, 0.3, 0.3, 0.35);
            level.playSound(null, v.getX(), v.getY(), v.getZ(), PrimordiaSounds.HIT_AMBUSH.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
            Notify.bar(attacker, Notify.Tone.NEWS, "form.stealth.ambush");
            dev.primordia.neoforge.progress.Prompts.done(attacker, dev.primordia.core.journal.InstinctPrompts.Prompt.STEALTH);
        }
        if (e.getEntity() instanceof ServerPlayer victim && isHidden(victim) && e.getSource().getEntity() != null) {
            reveal(victim, Reveal.HURT);
        }
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        states.get().remove(e.getEntity().getUUID());
        lastVisibility.get().remove(e.getEntity().getUUID());
    }

    /** Test hook: hide a player at once (skips the fade), as if they had crouched for the full time. */
    public static void hideForTest(ServerPlayer p) {
        StealthRules.State s = states.get().computeIfAbsent(p.getUUID(), k -> new StealthRules.State());
        long now = p.level().getGameTime();
        for (int i = 0; i < StealthRules.FADE_TICKS && !s.hidden(); i++) s.tick(true, true, false, now);
        double vis = StealthRules.visibility(level(p), p.getScale(), p.level().getMaxLocalRawBrightness(p.blockPosition()), false);
        lastVisibility.get().put(p.getUUID(), vis);
        shakeOffHunters(p, vis);
    }

    /** Test hook: forget all stealth state for a player. */
    public static void resetForTest(ServerPlayer p) {
        states.get().remove(p.getUUID());
        lastVisibility.get().remove(p.getUUID());
    }
}

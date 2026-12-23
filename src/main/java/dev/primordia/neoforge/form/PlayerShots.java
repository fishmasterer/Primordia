package dev.primordia.neoforge.form;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.core.companion.Strain;
import dev.primordia.neoforge.network.ShotFeedbackPayload;
import dev.primordia.neoforge.network.StrainPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Spit key: your body's {@link Shot}, wound up like any creature's. You slow to a walk through the tell and a moment
 * after, and can't bite, lunge, dash or make a heavy move in that time; a hit taken in a heavy tell loses the shot. It
 * goes where you look when it leaves (a Space part's when you let go of the key, if you hold it to aim), or at whatever is close to the middle of your view.
 */
public final class PlayerShots {
    private PlayerShots() {}

    private record Windup(Shot shot, long firesAt) {}

    private static final ServerScoped<Map<UUID, Windup>> winding = ServerScoped.perPlayer(HashMap::new); // memory-only: a shot being wound up
    /** Players holding the key to aim: a Space part's shot waits, ready, until they let go. */
    private static final ServerScoped<java.util.Set<UUID>> aiming = ServerScoped.perPlayer(java.util.HashSet::new); // memory-only: a few seconds
    /** Until when a player is still committed to a shot that has left. */
    private static final ServerScoped<Map<UUID, Long>> spent = ServerScoped.perPlayer(HashMap::new); // memory-only: under a second

    /** How hot each player's Space part is. */
    private static final ServerScoped<Map<UUID, Strain>> heat = ServerScoped.perPlayer(HashMap::new); // memory-only: cold within 14 s

    public static Strain strain(Player p) { return heat.get().getOrDefault(p.getUUID(), Strain.COLD); }

    /** This player's shot is a Space part's, which overheats instead of recharging after each one. */
    static boolean runsHot(ServerPlayer p) { return Shot.of(Forms.abilities(p)).filter(Shot::fromSpace).isPresent(); }

    /** Cool enough to fire; if not, the player hears it sputter. */
    static boolean cool(ServerPlayer p, long now) {
        if (!strain(p).spent(now)) return true;
        heat(p, strain(p)); // keep the bar honest
        Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.TOO_HOT, 0));
        return false;
    }

    private static void heat(ServerPlayer p, Strain s) {
        heat.get().put(p.getUUID(), s);
        Net.send(p, new StrainPayload(s));
    }

    /** A shot left or was lost: it cost its heat, and may have been one too many. */
    private static void heated(ServerPlayer p, Shot s, long now) {
        Strain after = strain(p).shot(s, now, dev.primordia.core.part.PartTiers.cooldownShare(ActiveAbilities.level(p, ActiveAbility.SPIT.on(Forms.abilities(p)))));
        heat(p, after);
        if (!after.overheated()) return;
        p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), PrimordiaSounds.SHOT_OVERHEAT.get(), SoundSource.PLAYERS, 0.8f, 1);
        Notify.bar(p, Notify.Tone.NOTE, "form.player_shots.overheated");
    }

    /** A hot part smoulders; an overheated one steams, and its creature pants until it is cold. */
    private static void smoulder(ServerPlayer p, long now) {
        Strain s = heat.get().get(p.getUUID());
        if (s == null) return;
        double hot = s.at(now);
        if (hot <= 0) {
            heat.get().remove(p.getUUID());
            return;
        }
        if (s.overheated()) {
            if (now % 5 == 0) p.serverLevel().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(0.95), p.getZ(), 2, 0.2, 0.1, 0.2, 0.02);
            if (now % 30 == 0) p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), PrimordiaSounds.WINDED.get(), SoundSource.PLAYERS, 0.6f, 1);
        } else if (hot >= 0.5 && now % 8 == 0) {
            p.serverLevel().sendParticles(ParticleTypes.SMOKE, p.getX(), p.getY(0.95), p.getZ(), hot >= 0.7 ? 3 : 1, 0.15, 0.05, 0.15, 0.01);
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                tick(p, p.level().getGameTime());
                smoulder(p, p.level().getGameTime());
            }
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p) hurt(p, e.getNewDamage());
        });
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && busy(p)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            forget(e.getEntity().getUUID());
            heat.get().remove(e.getEntity().getUUID());
        });
    }

    /** Winding up a shot, or in the moment after one. */
    public static boolean busy(ServerPlayer p) {
        return winding.get().containsKey(p.getUUID()) || spent.get().getOrDefault(p.getUUID(), 0L) > p.level().getGameTime();
    }

    /** The key is held to aim, or let go to fire. Only a Space part's shot waits, and never past {@link ShotFeel#HOLD_TICKS}. */
    public static void hold(ServerPlayer p, boolean held) {
        Windup w = winding.get().get(p.getUUID());
        if (held && w != null && w.shot().fromSpace()) aiming.get().add(p.getUUID());
        else aiming.get().remove(p.getUUID());
    }

    static void wind(ServerPlayer p, long now) {
        Shot s = Shot.of(Forms.abilities(p)).orElse(Shot.SPIT);
        winding.get().put(p.getUUID(), new Windup(s, now + s.tell()));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, s.tell() + s.after(), 2, false, false));
        aiming.get().remove(p.getUUID());
        if (s.fromSpace()) {
            heat(p, strain(p).wind(now));
            p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), SpitGlob.charge(s), SoundSource.PLAYERS, 0.7f, 1);
            Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.CHARGE, s.ordinal()));
        } else dev.primordia.neoforge.voice.Voices.say(p, dev.primordia.core.voice.Voice.Utterance.GROWL);
    }

    /** Runs a player's wind-up (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p, long now) {
        Windup w = winding.get().get(p.getUUID());
        if (w == null) return;
        if (Forms.isDowned(p) || !p.isAlive()) {
            forget(p.getUUID());
            if (w.shot().fromSpace()) heated(p, w.shot(), now); // or the heat would never leave it
            return;
        }
        if (now < w.firesAt() || aiming.get().contains(p.getUUID()) && now < w.firesAt() + ShotFeel.HOLD_TICKS) {
            if (now >= w.firesAt()) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 8, 2, false, false));
            if (now % 4 == 0) preview(p, w.shot());
            return;
        }
        winding.get().remove(p.getUUID());
        aiming.get().remove(p.getUUID());
        spent.get().put(p.getUUID(), now + w.shot().after());
        double attack = p.getAttributeValue(Attributes.ATTACK_DAMAGE) * ActiveAbilities.power(p, ActiveAbility.SPIT.effect);
        SpitGlob.launch(p, w.shot(), aim(p, w.shot()), attack);
        if (w.shot().fromSpace()) {
            Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.FIRED, w.shot().ordinal()));
            heated(p, w.shot(), now);
        }
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), SpitGlob.sound(w.shot()), SoundSource.PLAYERS, 1.0f,
                (float) (1.3 - 0.4 * CombatRules.normalised(p.getScale())));
    }

    /** Where the shot goes: the target nearest the middle of the view, within a few degrees; else where the player looks. */
    private static Vec3 aim(ServerPlayer p, Shot s) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity best = null;
        double most = Math.cos(Math.toRadians(Shot.AIM_HELP_DEG));
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(s.range),
                e -> e != p && e.isAlive() && !e.isSpectator() && e.isPickable() && e.distanceTo(p) <= s.range && SpitGlob.mayHit(p, e))) {
            double on = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye).normalize().dot(look);
            if (on > most && p.hasLineOfSight(e)) {
                most = on;
                best = e;
            }
        }
        if (best != null) return SpitGlob.aimAt(p, best, s);
        Vec3 end = eye.add(look.scale(s.range));
        if (s != Shot.ACID) return end;
        var hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
    }

    /** The body gathers itself; for a lob, dots along the arc it would take now, seen by the shooter. */
    private static void preview(ServerPlayer p, Shot s) {
        p.serverLevel().sendParticles(s == Shot.QUILLS || s == Shot.RAIL ? ParticleTypes.CRIT : s.fromSpace() ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.ITEM_SLIME, p.getX(), p.getY(0.8), p.getZ(), 2, 0.25, 0.15, 0.25, 0);
        if (s != Shot.ACID) return;
        Vec3 at = p.getEyePosition().add(0, -0.1, 0), to = aim(p, s), v = SpitGlob.lob(at, to);
        int ticks = Shot.lobTicks(to.subtract(at).horizontalDistance());
        for (int i = 1; i <= ticks; i++) {
            at = at.add(v);
            v = v.scale(Shot.DRAG).add(0, -Shot.GRAVITY, 0);
            if (i % 2 == 0) p.serverLevel().sendParticles(p, ParticleTypes.END_ROD, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    /** Hurt in a heavy tell: the shot is lost, and its recharge runs on. */
    static void hurt(ServerPlayer p, float damage) {
        Windup w = winding.get().get(p.getUUID());
        if (w == null || !Shot.spoiledBy(w.shot().kind, damage)) return;
        winding.get().remove(p.getUUID());
        aiming.get().remove(p.getUUID());
        if (w.shot().fromSpace()) {
            Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.LOST, w.shot().ordinal()));
            heated(p, w.shot(), p.level().getGameTime());
        }
        Notify.bar(p, Notify.Tone.NOTE, "form.player_shots.spoiled");
    }

    private static void forget(UUID id) {
        winding.get().remove(id);
        aiming.get().remove(id);
        spent.get().remove(id);
    }

    /** Test hooks. */
    public static void resetForTest(ServerPlayer p) {
        forget(p.getUUID());
        heat.get().remove(p.getUUID());
    }

    public static void hurtForTest(ServerPlayer p, float damage) { hurt(p, damage); }

    /** Fires the shot being wound up now. */
    public static void fireForTest(ServerPlayer p) { tick(p, p.level().getGameTime() + 1000); }
}

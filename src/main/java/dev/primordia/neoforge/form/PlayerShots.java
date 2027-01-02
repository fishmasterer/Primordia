package dev.primordia.neoforge.form;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.core.companion.Strain;
import dev.primordia.core.companion.EarthThrow;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.network.ShotFeedbackPayload;
import dev.primordia.neoforge.network.StrainPayload;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.neoforge.skill.ShotTechniques;
import dev.primordia.neoforge.skill.Techniques;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.Weapons;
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
import java.util.Optional;
import java.util.UUID;

/**
 * Shooting as your creature. The Spit key puts you in ranged mode (client only, {@code ShotClient}), where attack is the
 * trigger and use aims; this keeps the rate of fire, the heat and where a shot goes. Each part fires its own way
 * ({@link FireRule}): at once and for as long as you hold it, once a pull, in a scatter or an arc. Only the rail spine winds
 * up; held, it waits until you let go, and a hit meanwhile loses it. Fired from the hip a shot strays a little and you may
 * run; aimed it goes where you look, or onto whatever is close to that, and you walk.
 */
public final class PlayerShots {
    private PlayerShots() {}

    /** What a player's trigger is doing. */
    private static final class Trigger {
        boolean held, aiming;
        /** When the part can fire again, when it was pulled too early (-1: it wasn't), and when a charge is full (-1: none). */
        long ready, early = -1, full = -1;
        /** What is being charged. */
        Shot shot;
        /** This pull is a link ({@code Talent.STEP_AND_SHOOT}): it waits for nothing and changes no wait. */
        boolean link;
    }

    private static final ServerScoped<Map<UUID, Trigger>> triggers = ServerScoped.perPlayer(HashMap::new); // memory-only: a finger on a button

    private static Trigger trigger(Player p) { return triggers.get().computeIfAbsent(p.getUUID(), id -> new Trigger()); }

    /** How hot each player's part is. */
    private static final ServerScoped<Map<UUID, Strain>> heat = ServerScoped.perPlayer(HashMap::new); // memory-only: cold within 12 s

    public static Strain strain(Player p) { return heat.get().getOrDefault(p.getUUID(), Strain.COLD); }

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

    /** Whether they have shot lately: the part is still warm. */
    public static boolean shooting(ServerPlayer p) { return strain(p).at(p.level().getGameTime()) > 0; }

    /** What a crafted tail's slam costs someone who shoots: this much of full heat. */
    static final double SLAM_HEAT = .25;

    static void slammed(ServerPlayer p) {
        long now = p.level().getGameTime();
        heated(p, strain(p).warmed(SLAM_HEAT, strain(p).coolTicks(), now));
    }

    /** A shot left or was lost: it cost its heat, and may have been one too many. */
    private static void heated(ServerPlayer p, FireRule rule, long now) {
        heated(p, strain(p).shot(rule, now, dev.primordia.core.part.PartTiers.cooldownShare(ActiveAbilities.level(p, ActiveAbility.SPIT.on(Forms.abilities(p))))));
    }

    private static void heated(ServerPlayer p, Strain after) {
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

    /** Winding up a shot, or in the moment after one, or taken up by a mob's power: no bite, lunge or heavy move, and no other shot. */
    public static boolean busy(ServerPlayer p) {
        if (dev.primordia.neoforge.mobpower.MobPowers.takesAll(p)) return true;
        Trigger t = triggers.get().get(p.getUUID());
        return t != null && (t.full >= 0 || !t.link && t.ready > p.level().getGameTime());
    }

    /** Only waiting for the next shot, and not winding one up or taken up by a mob's power. */
    static boolean between(ServerPlayer p) { return busy(p) && !charging(p) && !dev.primordia.neoforge.mobpower.MobPowers.takesAll(p); }

    /** Winding up a shot, or aiming one. */
    public static boolean readies(ServerPlayer p) {
        Trigger t = triggers.get().get(p.getUUID());
        return t != null && (t.full >= 0 || t.aiming);
    }

    /** Winding up a shot. */
    public static boolean charging(ServerPlayer p) {
        Trigger t = triggers.get().get(p.getUUID());
        return t != null && t.full >= 0;
    }

    /** The player's finger, as their client says: on the trigger now, pulled since last time, and whether they aim. */
    public static void trigger(ServerPlayer p, boolean held, boolean pulled, boolean aiming) {
        Trigger t = trigger(p);
        long now = p.level().getGameTime();
        t.held = held;
        t.aiming = aiming;
        if (!pulled) return;
        t.link = t.full < 0 && ShotTechniques.linked(p, now);
        if (t.full < 0 && !t.link && t.ready > now) t.early = now; // a click a moment too soon still counts
        else ActiveAbilities.use(p, ActiveAbility.SPIT.key);
        t.link = false;
    }

    /** The crafted shooter on the part a player shoots from. */
    public static Optional<Weapon> made(ServerPlayer p) { return Weapons.worn(p, Piece.Way.SHOT); }

    /** How a player's shot fires: as the crafted shooter on it does, or as the part itself. */
    private static FireRule rule(ServerPlayer p, Shot s) { return made(p).map(w -> w.shooter().rule()).orElseGet(() -> FireRule.of(s)); }

    /** What practice leaves of a shot's wind-up and of the wait for the next. */
    private static double sooner(ServerPlayer p) { return SkillRules.reload(BodySkills.value(p, Skill.SHOOTING)); }

    /** One pull of the trigger, allowed and cool enough: it fires, or starts to wind up. */
    static void pull(ServerPlayer p, long now) {
        if (EarthThrow.live(Forms.abilities(p))) {
            throwEarth(p, now);
            return;
        }
        Shot s = Shot.of(Forms.abilities(p)).orElse(Shot.SPIT);
        FireRule rule = rule(p, s);
        Trigger t = trigger(p);
        t.early = -1;
        if (rule.charge() == 0 || t.link) {
            fire(p, s, now);
            return;
        }
        t.shot = s;
        t.full = now + Math.round(rule.charge() * sooner(p));
        heat(p, strain(p).wind(now));
        p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), SpitGlob.charge(s), SoundSource.PLAYERS, 0.7f, 1);
        Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.CHARGE, s.ordinal()));
    }

    /** Runs a player's trigger (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p, long now) {
        Trigger t = triggers.get().get(p.getUUID());
        if (t == null) return;
        if (Forms.isDowned(p) || !p.isAlive() || p.isSpectator()) {
            Shot lost = t.full >= 0 ? t.shot : null;
            forget(p.getUUID());
            if (lost != null) heated(p, FireRule.of(lost), now); // or the heat would never leave it
            return;
        }
        if (t.aiming) {
            if (now % 4 == 0) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 8, 1, false, false));
                if (Shot.of(Forms.abilities(p)).filter(s -> rule(p, s).mode() == FireRule.Mode.LOB).isPresent()) preview(p);
            }
        }
        if (t.full >= 0) {
            if (now < t.full || t.held && now < t.full + ShotFeel.HOLD_TICKS) {
                if (now % 4 == 0) p.serverLevel().sendParticles(ParticleTypes.CRIT, p.getX(), p.getY(0.8), p.getZ(), 2, 0.25, 0.15, 0.25, 0);
                return;
            }
            Shot s = t.shot;
            t.full = -1;
            fire(p, s, now);
            return;
        }
        if (now < t.ready) return;
        boolean early = t.early >= 0 && now - t.early <= FireRule.EARLY_TICKS;
        t.early = -1;
        if (early || t.held && !strain(p).spent(now) && Shot.of(Forms.abilities(p)).filter(s -> FireRule.of(s).mode() == FireRule.Mode.AUTO).isPresent())
            ActiveAbilities.use(p, ActiveAbility.SPIT.key);
    }

    /** A weak body's crafted darts still tell, as its plain quills do ({@link Shot#MIN_DAMAGE}). */
    private static final double LEAST_ATTACK = Shot.MIN_DAMAGE / Shot.QUILLS.damage;

    private static void fire(ServerPlayer p, Shot s, long now) {
        Weapon made = made(p).orElse(null);
        FireRule rule = made == null ? FireRule.of(s) : made.shooter().rule();
        Trigger t = trigger(p);
        if (t.link) ShotTechniques.stepped(p, Long.MIN_VALUE);
        else t.ready = now + Math.round(rule.every() * sooner(p));
        double eye = eye(p), attack = p.getAttributeValue(Attributes.ATTACK_DAMAGE); // a better part cools faster (heated); hitting harder too would beat biting, from afar
        if (made == null) SpitGlob.launch(p, s, aim(p, s, true), attack, rule, eye);
        else SpitGlob.launch(p, made, aim(p, s, true), Math.max(LEAST_ATTACK, attack) * rule.damage(), rule, eye);
        Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.FIRED, s.ordinal()));
        heated(p, rule, now);
        ShotTechniques.volley(p);
        boolean rapid = rule.mode() == FireRule.Mode.AUTO;
        if (!rapid) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        p.level().playSound(null, p.getX(), p.getEyeY(), p.getZ(), SpitGlob.sound(s), SoundSource.PLAYERS, rapid ? 0.6f : 1.0f,
                (float) (1.3 - 0.4 * CombatRules.normalised(p.getScale()) + (p.getRandom().nextDouble() - 0.5) * 0.08));
    }

    /** The clawed arm's earth throw: a lob onto where you look, from solid ground, heating like a shot ({@link EarthThrow}). */
    public static boolean throwEarth(ServerPlayer p, long now) {
        if (!EarthThrow.canThrow(p.onGround(), p.isInWater() || p.isSwimming(), p.getAbilities().flying || p.isFallFlying())) {
            Notify.bar(p, Notify.Tone.NOTE, "form.earth_throw.no_ground");
            return false;
        }
        FireRule rule = EarthThrow.RULE;
        if (now < trigger(p).ready) return false; // the key, pressed again too soon
        trigger(p).ready = now + rule.every();
        Vec3 to = aimAt(p, rule);
        EarthClod.throwBy(p, to, EarthThrow.damage(p.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        Strain after = strain(p).shot(rule, now, dev.primordia.core.part.PartTiers.cooldownShare(ActiveAbilities.level(p, ActiveAbility.SPIT.on(Forms.abilities(p)))));
        heat(p, after);
        if (after.overheated()) Notify.bar(p, Notify.Tone.NOTE, "form.player_shots.overheated");
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.0f, 0.8f);
        return true;
    }

    /**
     * Where the shot goes: the target nearest the middle of the view, within a few degrees and not far off; else where the
     * player looks. Not aiming, it strays ({@code stray}).
     */
    private static Vec3 aim(ServerPlayer p, Shot s, boolean stray) {
        FireRule rule = rule(p, s).further(eye(p));
        return aimAt(p, rule.mode() == FireRule.Mode.LOB || made(p).isPresent() ? null : s, rule, rule.mode() == FireRule.Mode.LOB, stray);
    }

    /** How many times as fast and as far a shot of theirs flies now. */
    private static double eye(ServerPlayer p) { return trigger(p).aiming && Techniques.has(p, Talent.LONG_EYE) ? TechniqueRules.LONG_EYE : 1; }

    /** Where a lob comes down: on the target nearest the middle of the view, else on what you look at, within reach. */
    private static Vec3 aimAt(ServerPlayer p, FireRule rule) {
        return aimAt(p, null, rule, true, false);
    }

    private static Vec3 aimAt(ServerPlayer p, Shot s, FireRule rule, boolean lob, boolean stray) {
        boolean aiming = trigger(p).aiming;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double near = Math.min(rule.reach(), FireRule.HELP_RANGE);
        LivingEntity best = null;
        double most = Math.cos(Math.toRadians(aiming ? FireRule.HELP_AIMED_DEG : FireRule.HELP_DEG));
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(near),
                e -> e != p && e.isAlive() && !e.isSpectator() && e.isPickable() && e.distanceTo(p) <= near && SpitGlob.mayHit(p, e))) {
            double on = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye).normalize().dot(look);
            if (on > most && p.hasLineOfSight(e)) {
                most = on;
                best = e;
            }
        }
        Vec3 to;
        if (best != null) to = lob ? best.position() : best.position().add(0, best.getBbHeight() * 0.5, 0);
        else {
            to = eye.add(look.scale(rule.reach()));
            var hit = lob ? p.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)) : null;
            if (hit != null && hit.getType() != HitResult.Type.MISS) to = hit.getLocation();
        }
        if (best != null && s == Shot.SPIT) to = to.add(0, rule.drop(to.subtract(eye).horizontalDistance()), 0);
        if (!stray || aiming || rule.spread() <= 0 || ShotTechniques.steady(p)) return to;
        double off = Math.tan(Math.toRadians(rule.spread() * SkillRules.spread(BodySkills.value(p, Skill.SHOOTING)) * (dev.primordia.neoforge.dwell.PlayerElements.sense(p) == dev.primordia.core.dwell.Elements.Sense.CLEAR
                ? 1 : dev.primordia.core.dwell.Elements.BLIND_SPREAD))) * to.distanceTo(eye);
        var r = p.getRandom();
        return to.add((r.nextDouble() - 0.5) * 2 * off, (r.nextDouble() - 0.5) * 2 * off, (r.nextDouble() - 0.5) * 2 * off);
    }

    /** Aiming a lob: dots along the arc it would take now, seen by the shooter. */
    private static void preview(ServerPlayer p) {
        Vec3 at = p.getEyePosition().add(0, -0.1, 0), to = aim(p, Shot.ACID, false), v = SpitGlob.lob(at, to);
        int ticks = Shot.lobTicks(to.subtract(at).horizontalDistance());
        for (int i = 1; i <= ticks; i++) {
            at = at.add(v);
            v = v.scale(Shot.DRAG).add(0, -Shot.GRAVITY, 0);
            if (i % 2 == 0) p.serverLevel().sendParticles(p, ParticleTypes.END_ROD, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    /** Hurt while a shot winds up: it is lost, and its heat stays. */
    static void hurt(ServerPlayer p, float damage) {
        Trigger t = triggers.get().get(p.getUUID());
        if (t == null || t.full < 0 || !Shot.spoiledBy(t.shot.kind, damage)) return;
        t.full = -1;
        Net.send(p, new ShotFeedbackPayload(ShotFeedbackPayload.LOST, t.shot.ordinal()));
        heated(p, FireRule.of(t.shot), p.level().getGameTime());
        Notify.bar(p, Notify.Tone.NOTE, "form.player_shots.spoiled");
    }

    private static void forget(UUID id) { triggers.get().remove(id); }

    /** Test hooks. */
    public static void resetForTest(ServerPlayer p) {
        forget(p.getUUID());
        heat.get().remove(p.getUUID());
    }

    public static void hurtForTest(ServerPlayer p, float damage) { hurt(p, damage); }

    /** Fires the shot being wound up now, if one is. */
    public static void fireForTest(ServerPlayer p) { tick(p, p.level().getGameTime() + 1000); }
}

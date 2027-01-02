package dev.primordia.neoforge.form;

import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.EvadeRules.Build;
import dev.primordia.core.companion.EvadeRules.Result;
import dev.primordia.core.companion.EvadeRules.Step;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.StaggerRules;
import dev.primordia.core.companion.StealthRules;
import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.stage.StageRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nether.NetherParts;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.EvadePayload;
import dev.primordia.neoforge.network.EvadeStatePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Prompts;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.neoforge.skill.ClawTechniques;
import dev.primordia.neoforge.skill.EvadeTechniques;
import dev.primordia.neoforge.skill.ShotTechniques;
import dev.primordia.neoforge.skill.Techniques;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of the Evade key: sidestep, brace, parry and the stamina they cost ({@link EvadeRules}). A sidestep lets
 * every attacker's hits pass through; a brace works on creatures and, as a light hit, on other mobs; a parry on creatures only,
 * and on a mob's arrows for one who knows how to send them back ({@code Talent.SEND_IT_BACK}).
 */
public final class Evade {
    private Evade() {}

    private static final class State {
        final EvadeRules.Stamina stamina = new EvadeRules.Stamina();
        boolean bracing;
        long bracedAt = NEVER, untouchableUntil = NEVER, hopUntil = NEVER, showUntil = NEVER, heldAt = NEVER;
        /** The sidestep ({@link #untouchableUntil}) that has had its reward from an apex it went through. */
        long steppedThrough = NEVER;
        /** Whether this hold may parry: false when it came straight after another that didn't. */
        boolean mayParry = true, parried;
        int help;
        /** A sidestep asked for while a weapon was still coming back from a blow: it happens as soon as it may. */
        double[] waiting;
        EvadeStatePayload sent;
        /** What the last hit on a brace came to, and when. */
        Result met = Result.THROUGH;
        long metAt = NEVER;
    }

    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final ServerScoped<Map<UUID, State>> STATES = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a fight in progress
    private static final ResourceLocation BRACE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "brace");

    public static void register() {
        // First, so a hit that is dodged or stopped sets off nothing else (thorns, tail swipes, bites).
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Evade::incoming);
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p, now(p)); });
        NeoForge.EVENT_BUS.addListener((LivingKnockBackEvent e) -> { if (e.getEntity() instanceof Player p && steady(p)) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            Entity by = e.getSource().getEntity();
            if (e.getEntity() instanceof ServerPlayer p && by instanceof CreatureEntity) fighting(p);
            else if (by instanceof ServerPlayer p && e.getEntity() instanceof CreatureEntity) fighting(p);
        });
    }

    // ---- state ----------------------------------------------------------------------------------------------

    private static long now(Player p) { return p.level().getGameTime(); }

    private static State state(ServerPlayer p) {
        return STATES.get().computeIfAbsent(p.getUUID(), id -> {
            State s = new State();
            s.stamina.fill(EvadeRules.maxStamina(p.getScale()));
            return s;
        });
    }

    private static State known(Player p) { return p.level().isClientSide ? null : STATES.get().get(p.getUUID()); }

    /** Evade comes with a body that has crawled ashore, on foot and not winding up a shot. */
    public static boolean allowed(ServerPlayer p) {
        return Forms.isEvolved(p) && Stages.allows(p, StageRules.Feature.ACTIVE_ABILITIES) && !Forms.isDowned(p) && p.isAlive()
                && !p.isSpectator() && !p.isPassenger() && !p.isSleeping()
                && !dev.primordia.neoforge.mobpower.MobPowers.liesDown(p)
                && !PlayerShots.charging(p); // between two shots you may still dodge
    }

    public static Build build(Player p) {
        return Forms.genome(p).map(g -> Build.of(g, PartDataLoader.INSTANCE)).orElse(Build.PLAIN);
    }

    private static boolean relaxed() { return PrimordiaConfig.get(PrimordiaConfig.RELAXED_FIGHTS); }

    private static void fighting(ServerPlayer p) {
        if (Forms.isEvolved(p)) show(state(p), now(p) + EvadeRules.FIGHT_TICKS);
    }

    private static void show(State s, long until) { s.showUntil = Math.max(s.showUntil, until); }

    /** Hits pass through this player now (a sidestep, a Dash or a Blink). */
    public static boolean isDodging(Player p) {
        State s = known(p);
        return s != null && now(p) < s.untouchableUntil;
    }

    public static boolean isBracing(Player p) {
        State s = known(p);
        return s != null && s.bracing;
    }

    /** Braced on stout or armoured legs against the hit landing now, or a creature taught to brace with its player: it doesn't move them. */
    public static boolean steady(Entity e) {
        return e instanceof Player p ? known(p) instanceof State s && s.heldAt == now(p) && build(p).sturdy() : Techniques.held(e);
    }

    /** In the part of a sidestep that hits pass through. */
    public static boolean slips(Entity e) {
        return e instanceof ServerPlayer p && known(p) instanceof State s && now(p) < s.untouchableUntil + s.help;
    }

    public static double stamina(ServerPlayer p) { return state(p).stamina.left(); }

    public static boolean isWinded(ServerPlayer p) { return state(p).stamina.winded(now(p)); }

    // ---- the key --------------------------------------------------------------------------------------------

    public static void handle(ServerPlayer p, EvadePayload msg) {
        State s = state(p);
        s.help = EvadeRules.help(msg.help());
        switch (msg.action()) {
            case EvadePayload.HOLD -> hold(p);
            case EvadePayload.RELEASE -> release(p);
            case EvadePayload.STEP -> {
                release(p);
                // The press that became a sidestep was no brace: the next one may parry at once.
                if (step(p, msg.dx(), msg.dz())) s.bracedAt = NEVER;
            }
            default -> {}
        }
    }

    /** The key went down: a brace, at once, whether or not it turns out to be a tap. */
    public static boolean hold(ServerPlayer p) {
        State s = state(p);
        long now = now(p);
        if (s.bracing || !allowed(p) || s.stamina.winded(now)) return false;
        s.mayParry = s.parried || now - s.bracedAt >= EvadeRules.PARRY_AGAIN_TICKS;
        s.parried = false;
        s.bracing = true;
        s.bracedAt = now;
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !Techniques.has(p, Talent.MOVING_BRACE)) speed.addOrUpdateTransientModifier(new AttributeModifier(BRACE, EvadeRules.BRACE_WALK - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        Techniques.props(p, true);
        p.setSprinting(false);
        return true;
    }

    public static void release(ServerPlayer p) {
        State s = state(p);
        if (!s.bracing) return;
        s.bracing = false;
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(BRACE);
        Techniques.props(p, false);
    }

    /** A tap: sidestep along {@code (dx, dz)}, or backwards when still. Returns whether it happened. */
    public static boolean step(ServerPlayer p, double dx, double dz) {
        if (dev.primordia.neoforge.weapon.WeaponBlows.recovering(p) > 0) {
            state(p).waiting = new double[]{dx, dz};
            return true;
        }
        state(p).waiting = null;
        double len = Math.hypot(dx, dz);
        Vec3 ahead = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 dir = !Double.isFinite(len) || len < 0.1 ? ahead.scale(-1) : new Vec3(dx / len, 0, dz / len);
        Step step = build(p).step();
        // A Blink goes where you look, up or down too, when you are heading that way.
        if (step == Step.BLINK && dir.dot(ahead) > 0.9) dir = p.getLookAngle();
        return go(p, step, dir);
    }

    /** The Dash key: the body's Dash or Blink, the way you face. */
    static boolean dash(ServerPlayer p) {
        Step step = build(p).step();
        // A datapack may give Dash to other parts: they dash too. Under water it is a burst of swimming, up or down as well.
        if (step != Step.BLINK && p.isUnderWater()) return go(p, Step.DASH, p.getLookAngle());
        return step == Step.BLINK ? go(p, step, p.getLookAngle()) : go(p, Step.DASH, Vec3.directionFromRotation(0, p.getYRot()));
    }

    /** What a sidestep or a brace costs a player, as a share of what it does without Evading. */
    private static double eased(ServerPlayer p) {
        return SkillRules.evade(BodySkills.value(p, Skill.EVADING));
    }

    /** How far someone can go this way before a wall stops them, up to {@code blocks}. */
    private static double free(ServerPlayer p, Vec3 dir, double blocks) {
        Vec3 way = new Vec3(dir.x, 0, dir.z).normalize();
        double far = 0;
        while (far < blocks && p.level().noBlockCollision(p, p.getBoundingBox().move(way.scale(far + 0.5)).deflate(0.05))) far += 0.5;
        return Math.min(far, blocks);
    }

    private static boolean go(ServerPlayer p, Step step, Vec3 dir) {
        State s = state(p);
        long now = now(p);
        if (!allowed(p)) return false;
        boolean ground = p.onGround() || p.isInWater();
        if (!ground && step != Step.DASH && step != Step.BLINK && !build(p).winged()) return false;
        double cost = EvadeRules.stepCost(step, p.getScale(), relaxed()) * eased(p);
        if (s.stamina.winded(now) || s.stamina.left() < cost) {
            show(s, now + 40); // so the bar says why, outside a fight too
            sound(p, PrimordiaSounds.WINDED.get(), 0.5f);
            return false;
        }
        if (step == Step.BLINK) {
            if (!NetherParts.blink(p, dir)) return false;
        } else {
            double blocks = step.blocks * (ground ? 1 : EvadeRules.AIR_SHARE);
            if (step == Step.DASH) blocks *= ActiveAbilities.power(p, dev.primordia.core.companion.ActiveAbility.DASH.effect);
            double v = EvadeRules.stepSpeed(blocks, step.lift, ground);
            Vec3 past = EvadeTechniques.behind(p, dir);
            if (past != null) {
                p.teleportTo(past.x, past.y, past.z);
                p.setDeltaMovement(Vec3.ZERO);
            } else if (p.isUnderWater() && step == Step.DASH) p.setDeltaMovement(dir.scale(v * EvadeRules.SWIM_BURST));
            else p.setDeltaMovement(dir.x * v, ground ? step.lift : Math.max(p.getDeltaMovement().y, 0), dir.z * v);
            p.hurtMarked = true;
            p.resetFallDistance();
            if (past == null && step == Step.DASH && dev.primordia.neoforge.voyage.PrizeCrew.close(p)) cost = dev.primordia.core.companion.CloseRules.dashCost(true, cost, blocks, free(p, dir, blocks));
            sound(p, PrimordiaSounds.SWING.get(), 0.6f);
            p.serverLevel().sendParticles(Motes.CHARGE.type(), p.getX(), p.getY() + 0.1, p.getZ(), 8, 0.25, 0.05, 0.25, 0.02);
        }
        s.stamina.spend(cost, now);
        s.untouchableUntil = now + step.untouchable;
        ClawTechniques.letsGo(p);
        if (step == Step.HOP) s.hopUntil = now + EvadeRules.HOP_CLEAR_TICKS;
        Stealth.reveal(p, StealthRules.Reveal.ABILITY);
        ShotTechniques.stepped(p, now);
        EvadeTechniques.stepped(p);
        return true;
    }

    // ---- hits -----------------------------------------------------------------------------------------------

    /** The move a creature's hit belongs to: the one it is making, or a plain bite. */
    private static Kind kind(CreatureEntity c, DamageSource source) {
        if (source.getDirectEntity() instanceof SpitGlob g) return g.shot().kind;
        if (source.getDirectEntity() instanceof EarthClod clod) return clod.kind();
        if (source.getDirectEntity() != c) return Kind.SPIT;
        if (c.combatPhase() != Phase.STRIKE) return Kind.SNAP;
        var blow = c.combatBlow(); // a troop's on a battlefield: its heavy ones and shoves break a brace, as they break its own kind's guard
        return blow != null && !blow.guarded() ? Kind.SHOVE : c.combatKind();
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        DamageSource source = e.getSource();
        if (!(e.getEntity() instanceof ServerPlayer p) || !(known(p) instanceof State s) || source.getEntity() == null
                || source.getEntity() == p || e.getAmount() <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        long now = now(p);
        CreatureEntity c = source.getEntity() instanceof CreatureEntity ce ? ce : null;
        // An acid pool burns with nothing behind it to stop.
        boolean struck = c != null && source.getDirectEntity() != null && !source.is(DamageTypes.THORNS);
        Kind kind = struck ? kind(c, source) : Kind.SNAP;
        boolean over = struck && now < s.hopUntil && !p.onGround() && EvadeRules.hopClears(kind);
        // Timing help is for creature hits only, so it is never an edge over another player.
        if (now < s.untouchableUntil + (c != null ? s.help : 0) || over) {
            e.setCanceled(true);
            p.serverLevel().sendParticles(Motes.CLAW.type(), p.getX(), p.getY(0.5), p.getZ(), 1, 0, 0, 0, 0);
            if (source.getEntity() instanceof LivingEntity by) {
                BodySkills.evaded(p, by, SkillRules.SIDESTEPPED);
                EvadeTechniques.slipped(p);
            }
            if (c != null) {
                fighting(p);
                Prompts.done(p, Prompt.SIDESTEP);
                // Once a sidestep, however many blows it went through.
                if (struck && !over && s.steppedThrough != s.untouchableUntil) {
                    s.steppedThrough = s.untouchableUntil;
                    c.addStagger(c.staggerCapacity() * dev.primordia.core.companion.CloseFight.sidestepStagger(c.apexBody()));
                }
            }
            return;
        }
        if (!s.bracing) return;
        LivingEntity by = struck ? c : vanillaHit(source);
        if (by == null) return;
        Result r = meet(p, s, by, kind, source.getSourcePosition(), source.getDirectEntity() == by);
        switch (r) {
            case THROUGH -> {}
            case STOPPED, PARRIED -> {
                e.setCanceled(true);
                if (r != Result.PARRIED) break;
                if (source.getDirectEntity() instanceof EarthClod clod) clod.parried(p);
                else if (source.getDirectEntity() != by) EvadeTechniques.sendBack(p, source.getDirectEntity(), by);
            }
            case HALVED, BROKEN -> e.setAmount((float) (e.getAmount() * EvadeRules.HALVED));
        }
        if (r == Result.PARRIED) EvadeTechniques.parried(p, by);
        else if (r == Result.STOPPED || r == Result.HALVED) EvadeTechniques.braced(p, by);
    }

    /** The mob behind a plain blow or arrow, which a brace meets as a light hit; null for explosions, magic and players. */
    private static LivingEntity vanillaHit(DamageSource source) {
        if (!(source.getEntity() instanceof Mob m) || m instanceof CreatureEntity || source.is(DamageTypes.THORNS)
                || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.BYPASSES_SHIELD)) return null;
        return source.getDirectEntity() == m || source.getDirectEntity() instanceof AbstractArrow ? m : null;
    }

    /** A held key meets a mob's blow: takes the cost and plays it out, and says what is left of the hit. */
    private static Result meet(ServerPlayer p, State s, LivingEntity c, Kind kind, Vec3 from, boolean direct) {
        s.met = met(p, s, c, kind, from, direct);
        s.metAt = now(p);
        return s.met;
    }

    /** What their brace did to a hit in this tick: {@link Result#THROUGH} if there was none. */
    public static Result met(Player p) {
        State s = known(p);
        return s == null || s.metAt != now(p) ? Result.THROUGH : s.met;
    }

    private static Result met(ServerPlayer p, State s, LivingEntity c, Kind kind, Vec3 from, boolean direct) {
        Build b = build(p);
        long now = now(p);
        double dx = (from == null ? c.getX() : from.x) - p.getX(), dz = (from == null ? c.getZ() : from.z) - p.getZ();
        if (!b.covers(MoveRules.yawToward(dx, dz) - p.getYRot())) return Result.THROUGH;
        var held = OwnHands.braced(p);
        var side = held == null || !(c instanceof CreatureEntity by) || !direct ? null : by.combatSide();
        if (side != null && !held.meets(side)) return Result.THROUGH; // it comes from another side
        // A mob's arrow is only stopped, but for one who knows how to send it back.
        boolean inTime = (c instanceof CreatureEntity || !direct && Techniques.has(p, Talent.SEND_IT_BACK)) && s.mayParry && now - s.bracedAt <= EvadeRules.parryWindow(p.connection.latency(), s.help);
        // Heights, not the scale attribute: a big wild body is big by its design.
        boolean big = EvadeRules.tooBig(c.getBbHeight(), p.getScale() * 1.8);
        var out = EvadeRules.meet(kind, big, inTime, b, s.stamina.left(), relaxed(),
                Shot.byKind(kind).map(shot -> shot.count).orElse(1));
        if (out.result() == Result.THROUGH) return Result.THROUGH;
        fighting(p);
        Vec3 away = new Vec3(dx, 0, dz).normalize();
        ServerLevel level = p.serverLevel();
        double x = p.getX() + away.x * 0.6, y = p.getY(0.6), z = p.getZ() + away.z * 0.6;
        if (out.result() != Result.BROKEN) BodySkills.evaded(p, c, out.result() == Result.PARRIED ? SkillRules.PARRIED : SkillRules.BRACED);
        if (out.result() == Result.PARRIED) {
            s.parried = true;
            s.stamina.give(-out.cost(), EvadeRules.maxStamina(p.getScale()));
            sound(p, PrimordiaSounds.PARRY.get(), 1);
            level.sendParticles(ParticleTypes.CRIT, x, y, z, 16, 0.2, 0.2, 0.2, 0.4);
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 6, 0.1, 0.1, 0.1, 0.12);
            Net.send(p, CombatFeedbackPayload.shake(0.2));
            Prompts.done(p, Prompt.PARRY);
            if (direct && c instanceof CreatureEntity foe) { // a spat glob is only knocked aside: its spitter is too far off to feel it
                foe.parried(EvadeRules.PARRY_REST_TICKS);
                foe.addStagger(foe.staggerCapacity() * dev.primordia.core.companion.CloseFight.parryStagger(foe.apexBody()));
                if (b.horned()) {
                    c.knockback(EvadeRules.PARRY_THROW, -away.x, -away.z);
                    c.hurtMarked = true;
                }
            }
            return Result.PARRIED;
        }
        s.heldAt = now;
        if (side == null || out.result() != Result.STOPPED) s.stamina.spend(out.cost() * (out.result() == Result.BROKEN ? 1 : eased(p)), now);
        if (c instanceof CreatureEntity foe && !MoveRules.breaksGuard(kind)) foe.brain().braced(p);
        Prompts.done(p, Prompt.BRACE);
        boolean broken = out.result() == Result.BROKEN;
        sound(p, (broken ? PrimordiaSounds.BRACE_BREAK : PrimordiaSounds.BRACE).get(), 1);
        level.sendParticles(ParticleTypes.CRIT, x, y, z, 6, 0.2, 0.2, 0.2, 0.1);
        if (s.stamina.winded(now)) {
            release(p);
            if (!broken) sound(p, PrimordiaSounds.WINDED.get(), 0.8f);
        } else if (out.result() == Result.STOPPED && !b.sturdy()) {
            // A halved or broken brace is pushed by the hit itself.
            p.knockback(kind.weight == MoveRules.Weight.LIGHT ? EvadeRules.PUSH_LIGHT : EvadeRules.PUSH_HEAVY, away.x, away.z);
            p.hurtMarked = true;
        }
        if (b.spiky() && direct) c.hurt(p.damageSources().thorns(p), EvadeRules.SPIKE_DAMAGE);
        return out.result();
    }

    /** How much of a creature's roar reaches this player: 1, half through a brace, nothing through a parry or a sidestep. */
    public static double roar(ServerPlayer p, CreatureEntity c) {
        if (!(known(p) instanceof State s)) return 1;
        if (now(p) < s.untouchableUntil + s.help) return 0;
        if (!s.bracing) return 1;
        return switch (meet(p, s, c, Kind.ROAR, c.position(), true)) {
            case THROUGH -> 1;
            case PARRIED -> 0;
            default -> EvadeRules.HALVED;
        };
    }

    // ---- every tick -----------------------------------------------------------------------------------------

    /** Also called by tests, whose mock players don't tick. */
    public static void tick(ServerPlayer p, long now) {
        if (!(known(p) instanceof State s)) return;
        if (s.waiting != null && dev.primordia.neoforge.weapon.WeaponBlows.recovering(p) == 0) step(p, s.waiting[0], s.waiting[1]);
        double max = EvadeRules.maxStamina(p.getScale());
        s.stamina.tick(now, max, EvadeRules.refillPerTick(p.getScale()));
        if (s.bracing && (!allowed(p) || s.stamina.winded(now))) release(p);
        if (s.bracing) p.setSprinting(false);
        var view = new EvadeStatePayload((int) Math.round(s.stamina.left()), (int) Math.round(max), s.stamina.winded(now), s.bracing,
                now < s.showUntil);
        // The bar glides between updates, so every other tick is enough, and nothing at all while it is hidden.
        if (view.equals(s.sent) || (now % 2 != 0 && s.sent != null && view.winded() == s.sent.winded() && view.bracing() == s.sent.bracing())
                || (!view.shown() && s.sent != null && !s.sent.shown() && view.bracing() == s.sent.bracing())) return;
        s.sent = view;
        Net.send(p, view);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, volume, 1);
    }

    /** Test hooks. */
    public static void resetForTest(ServerPlayer p) {
        release(p);
        STATES.get().remove(p.getUUID());
    }

    public static void drainForTest(ServerPlayer p, double left) {
        State s = state(p);
        s.stamina.spend(s.stamina.left() - left, now(p));
    }
}

package dev.primordia.neoforge.form;

import dev.primordia.core.weapon.GiantBone;
import dev.primordia.neoforge.weapon.GiantBones;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.part.MovePower;
import dev.primordia.core.part.MovePower.Grade;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.neoforge.skill.ClawTechniques;
import dev.primordia.neoforge.skill.EvadeTechniques;
import dev.primordia.neoforge.skill.Techniques;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.weapon.TailBlows;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Heavy key (combat-allies-reputation plan, C3): your body makes its part move, with the same shape a wild
 * creature's or an ally's has. Pressing it locks your aim; after {@link HeavyMoves#WINDUP_TICKS} the move lands
 * along that aim, so it is a commitment best spent on an opening. {@link HeavyMoves#COOLDOWN_TICKS} to recharge, and less
 * with a better part: {@link MovePower} says what its tier and a pair of arms add, except with a crafted tail.
 * What techniques change about it (docs/skills.md, "Techniques") is in {@link TechniqueRules}.
 */
public final class PlayerHeavy {
    private PlayerHeavy() {}

    /** The ability slot the client sends for the Heavy key. */
    public static final int SLOT = 9;

    /** @param at the block it was aimed at, which the move's part may do its work on; or null */
    private record Windup(Kind kind, float yaw, long strikeAt, Weapon tail, boolean giant, Grade grade, @org.jetbrains.annotations.Nullable net.minecraft.core.BlockPos at) {}

    /** The second of two swipes, still to come: whom a giant's first one {@code met} isn't knocked down again. */
    private record Second(float yaw, long strikeAt, boolean giant, Grade grade, java.util.Set<UUID> met) {}

    /** A charge under way: ticks left, the way it runs, and for a giant's whom it has met, so that it hits each once. */
    private static final class Run {
        int left;
        float yaw;
        final boolean giant;
        final Grade grade;
        final java.util.Set<UUID> met = new java.util.HashSet<>();

        Run(int left, float yaw, boolean giant, Grade grade) { this.left = left; this.yaw = yaw; this.giant = giant; this.grade = grade; }
    }

    /** Moves that follow each other as links: those made so far, the last that landed with the way it went, and until when another may follow. */
    private static final class Chain {
        final Set<Kind> made = EnumSet.noneOf(Kind.class);
        Kind landed;
        float yaw;
        long until;
    }

    /** What a Heavy move that landed leaves open for the Lunge key ({@link Talent#RAKE}): until when, and whether that was made use of. */
    private static final class Rake {
        long until = Long.MIN_VALUE;
        boolean used;
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Rake>> rakes = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a second or two long
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Chain>> chains = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a second or two long
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Windup>> windups = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a move being wound up
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> readyAt = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: cooldowns
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Run>> charging = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a charge in progress
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Second>> seconds = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a second swipe to come

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> tick(e));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            forget(e.getEntity().getUUID());
            told.get().remove(e.getEntity().getUUID());
        });
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(4, PlayerHeavy::tellBlock);
    }

    /** The heavy move for this player now (a tail slam when something is behind them), or null. */
    public static Kind moveFor(ServerPlayer p) {
        var body = Forms.fight(p);
        return HeavyMoves.of(body, somethingBehind(p, body), Stuns.holdsBack(p), Techniques.has(p, Talent.SKID_SLAM));
    }

    /** Out of a fight a block is worked on by the part that is for it: the first of the body's Heavy moves that does, and otherwise the usual one. */
    private static Kind onBlock(ServerPlayer p, Kind usual, @org.jetbrains.annotations.Nullable net.minecraft.core.BlockPos at) {
        if (at == null || usual == null || !dev.primordia.neoforge.apexmove.ApexPowers.calm(p) || WorkStrikes.fits(p, usual, at)) return usual;
        var body = Forms.fight(p);
        return HeavyMoves.ORDER.stream().filter(k -> body.has(k) && WorkStrikes.fits(p, k, at)).findFirst().orElse(usual);
    }

    /** The move the key would make at the block this player looks at, if that works on it; else null. */
    @org.jetbrains.annotations.Nullable
    public static Kind atBlock(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Forms.isDowned(p)) return null;
        var at = WorkStrikes.aim(p);
        Kind k = at == null ? null : onBlock(p, moveFor(p), at);
        return k != null && WorkStrikes.fits(p, k, at) ? k : null;
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Kind>> told = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: what their HUD shows

    /** Their HUD names the move the key would make at the block they look at. */
    private static void tellBlock(ServerPlayer p) {
        Kind k = atBlock(p);
        if (k == (k == null ? told.get().remove(p.getUUID()) : told.get().put(p.getUUID(), k))) return;
        Net.send(p, dev.primordia.neoforge.network.HeavyOnBlockPayload.of(k));
    }

    /** The parts that give this player the move; as with a pair of tier I when none of theirs does. */
    private static Grade grade(ServerPlayer p, Kind k) {
        return Forms.genome(p).map(g -> MovePower.grade(g, PartDataLoader.INSTANCE, k)).filter(g -> g.count() > 0).orElse(Grade.ONE);
    }

    /** The move that pressing the key makes at once, as a link from the one that just landed or the charge under way, or null. */
    private static Kind follows(ServerPlayer p, long now) {
        Chain c = chains.get().get(p.getUUID());
        return c == null || now > c.until ? null : TechniqueRules.follows(c.landed, Techniques.own(p), Set.copyOf(Forms.fight(p).moves()), c.made).orElse(null);
    }

    /** A move that others may follow landed, or a charge began: until {@code until} the next may come. */
    private static void opens(ServerPlayer p, Kind k, float yaw, long until) {
        Chain c = chains.get().computeIfAbsent(p.getUUID(), id -> new Chain());
        c.made.add(k);
        c.landed = k;
        c.yaw = yaw;
        c.until = until;
    }

    /** How long after a move of this player's lands another may follow it as a link. */
    private static int window(ServerPlayer p) { return TechniqueRules.linkTicks(Techniques.own(p)); }

    /** A Heavy move hurt somebody: a Lunge may follow it at once, once for the move and not for each of its blows. */
    private static void rakes(ServerPlayer p, Kind k, long now) {
        if (TechniqueRules.RAKES.contains(k)) rakes.get().computeIfAbsent(p.getUUID(), id -> new Rake()).until = now + window(p);
    }

    /** Whether the Lunge key works now as a link, whatever its own wait. From now on it doesn't, until another Heavy move lands. */
    static boolean raked(ServerPlayer p, long now) {
        Rake r = rakes.get().get(p.getUUID());
        if (r == null || r.used || now > r.until || !Techniques.has(p, Talent.RAKE)) return false;
        return r.used = true;
    }

    /** Returns true if the wind-up started. */
    public static boolean use(ServerPlayer p) { return use(p, p.level().getGameTime()); }

    /** The same at a given time (also called by tests). */
    public static boolean use(ServerPlayer p, long now) {
        if (!Forms.isEvolved(p) || Forms.isDowned(p) || p.isSpectator()
                || !dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.ACTIVE_ABILITIES)) return false;
        UUID id = p.getUUID();
        if (windups.get().containsKey(id) || seconds.get().containsKey(id)) return false;
        Kind next = follows(p, now);
        boolean linked = next != null;
        if (!linked && charging.get().containsKey(id)) return false;
        var at = linked ? null : WorkStrikes.aim(p); // a link is part of a fight, and no work on a block
        Kind k = linked ? next : onBlock(p, moveFor(p), at);
        if (k == null) {
            p.displayClientMessage(Notify.text("form.player_heavy.body_has_no_heavy"), true);
            return false;
        }
        long left = readyAt.get().getOrDefault(id, 0L) - now;
        if (left > 0 && !linked) {
            Notify.bar(p, Notify.Tone.NOTE, "form.player_heavy.heavy_move_ready_in", (left + 19) / 20);
            return false;
        }
        Weapon tail = k == Kind.TAIL_SLAM ? TailBlows.of(p).orElse(null) : null;
        if (tail != null && PlayerShots.shooting(p)) {
            if (PlayerShots.strain(p).spent(now)) {
                Notify.bar(p, Notify.Tone.NOTE, "weapon.no.hot");
                return false;
            }
            PlayerShots.slammed(p);
        }
        Grade grade = grade(p, k);
        double quicker = SkillParts.TAIL.contains(k) ? SkillRules.heavy(BodySkills.value(p, Skill.TAIL)) : 1;
        int windup = linked || EvadeTechniques.stepsIn(p, now) ? TechniqueRules.LINK_WINDUP_TICKS : (int) Math.round(quicker * HeavyMoves.WINDUP_TICKS);
        float yaw = p.getYRot();
        if (linked) {
            Chain c = chains.get().get(id);
            Run run = charging.get().remove(id);
            if (run != null) {
                c.yaw = run.yaw;
                slows(p);
                p.hurtMarked = true;
            }
            if (k == Kind.TAIL_SLAM) yaw = c.yaw + 180; // the body skids round, so that what was ahead of it is behind it
            c.until = Long.MIN_VALUE; // nothing follows until this one lands
        } else {
            chains.get().remove(id);
            double sooner = SkillRules.rest(BodySkills.value(p, SkillParts.TAIL.contains(k) ? Skill.TAIL : Skill.CLAWS));
            int recharge = (int) Math.round(sooner * (tail == null ? MovePower.rest(k, grade) : tail.tail().recharge()));
            readyAt.get().put(id, now + recharge);
            Net.send(p, new CombatFeedbackPayload(0, SLOT, recharge));
        }
        rakes.get().remove(id);
        windups.get().put(id, new Windup(k, yaw, now + windup, tail, GiantBones.awake(p) && GiantBone.carries(k), grade, at));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, windup, 3, false, false));
        dev.primordia.neoforge.voice.Voices.say(p, dev.primordia.core.voice.Voice.Utterance.GROWL);
        Stealth.reveal(p, dev.primordia.core.companion.StealthRules.Reveal.ABILITY);
        return true;
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        tick(p, p.level().getGameTime());
    }

    /** Runs a player's wind-up and charge (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p, long now) {
        UUID id = p.getUUID();
        Techniques.tick(p);
        Run run = charging.get().get(id);
        if (run != null) { chargeTick(p, run, now); return; }
        Second s = seconds.get().get(id);
        if (s != null) {
            boolean gone = Forms.isDowned(p) || !p.isAlive();
            if (!gone && now < s.strikeAt()) return;
            seconds.get().remove(id);
            if (!gone && area(p, Kind.DOUBLE_SWIPE, s.yaw(), null, s.giant(), s.grade(), 1, s.met()) > 0) rakes(p, Kind.DOUBLE_SWIPE, now);
            return;
        }
        Windup w = windups.get().get(id);
        if (w == null) return;
        if (Forms.isDowned(p) || !p.isAlive()) { windups.get().remove(id); chains.get().remove(id); return; }
        if (now < w.strikeAt()) {
            if (now % 3 == 0) p.serverLevel().sendParticles(ParticleTypes.CRIT, p.getX(), p.getY(0.5), p.getZ(), 2, 0.3, 0.2, 0.3, 0);
            return;
        }
        windups.get().remove(id);
        if (w.giant()) GiantBones.spend(p);
        WorkStrikes.land(p, d -> d.moves().contains(w.kind().id()), w.at());
        if (w.kind() == Kind.CHARGE) {
            charging.get().put(id, new Run((int) Math.round(HeavyMoves.CHARGE_TICKS * MovePower.run(w.grade().tier()) * (w.giant() ? GiantBone.RUN : 1)), w.yaw(), w.giant(), w.grade()));
            p.playSound(PrimordiaSounds.CHARGE_PAW.get(), 1.0f, 1.0f);
            opens(p, Kind.CHARGE, w.yaw(), Long.MAX_VALUE); // as long as it runs
            Techniques.wedge(p, w.yaw());
            return;
        }
        java.util.Set<UUID> met = new java.util.HashSet<>();
        int hits = area(p, w.kind(), w.yaw(), w.tail(), w.giant(), w.grade(), 0, met);
        if (hits > 0) rakes(p, w.kind(), now);
        if (w.kind() == Kind.TAIL_SLAM && hits > 0) {
            opens(p, Kind.TAIL_SLAM, w.yaw(), now + window(p));
            Techniques.stomp(p);
        } else chains.get().remove(id);
        if (w.kind() == Kind.DOUBLE_SWIPE && MovePower.swipes(w.grade()) == 2)
            seconds.get().put(id, new Second(w.yaw(), now + MoveRules.SWIPE_GAP_TICKS, w.giant(), w.grade(), met));
    }

    /**
     * Hits everything hostile inside the move's shape, along the locked aim.
     *
     * @param tail  the crafted one it is made with, if it is: its own numbers hold then, whatever the {@code grade}
     * @param swipe which of a double swipe's two it is, from 0
     * @param met   whom a giant's has already knocked down
     */
    private static int area(ServerPlayer p, Kind k, float yaw, @org.jetbrains.annotations.Nullable Weapon tail, boolean giant, Grade grade, int swipe, java.util.Set<UUID> met) {
        var plain = tail == null ? further(MoveRules.shape(k), MovePower.reach(grade.tier())) : tail.tail().shape();
        double shake = shake(p, k), far = plain.reach() + shake + (giant ? GiantBone.REACH : 0), r = p.getBbWidth() / 2;
        boolean trips = TechniqueRules.TRIPS.contains(k) && Techniques.has(p, Talent.TRIP);
        int hits = 0;
        var source = tail == null ? Stuns.playerBlow(p, k) : new Stuns.Slam(p.damageSources().playerAttack(p), tail);
        var about = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r + far + 1, 2, r + far + 1), e -> foe(p, e));
        if (tail != null) about.sort(java.util.Comparator.comparingDouble(p::distanceToSqr)); // a blunt one knocks out the nearest
        for (LivingEntity e : about) {
            var shape = tail == null ? plain : TailBlows.shape(tail, e);
            double over = giant ? GiantBones.shape(shape, e).damage() / shape.damage() : 1;
            if (giant) shape = GiantBones.shape(shape, e);
            double dmg = attack(p) * (k == Kind.DOUBLE_SWIPE ? over * MovePower.swipe(grade, swipe) : tail == null ? shape.damage() * MovePower.damage(k, grade) : shape.damage());
            double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ();
            boolean near = MoveRules.hits(shape, k, yaw, dx, dz, e.getY() - p.getY(), r, e.getBbWidth() / 2, e.onGround());
            if (!near && (shake == 0 || !MoveRules.hits(further(shape, shake), k, yaw, dx, dz, e.getY() - p.getY(), r, e.getBbWidth() / 2, e.onGround()))) continue;
            if (shape.breaksShield() && k == Kind.HAMMER && e instanceof Player o && o.isBlocking()) o.disableShield();
            if (!e.hurt(source, (float) dmg)) continue;
            hits++;
            if (tail != null) TailBlows.landed(tail, e, PlayerShots.shooting(p));
            if (giant && met.add(e.getUUID())) GiantBones.landed(e);
            Vec3 away = new Vec3(dx, 0, dz);
            if (away.lengthSqr() < 1e-4) away = new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
            away = away.normalize();
            e.knockback(shape.knockback(), -away.x, -away.z);
            if (shape.lift() > 0) e.setDeltaMovement(e.getDeltaMovement().add(0, shape.lift(), 0));
            e.hurtMarked = true;
            if (trips) Techniques.trip(p, e);
            if (!near) Stuns.slow(e, TechniqueRules.SHAKE_SLOW_TICKS);
        }
        if (giant) GiantBones.shown(p, r + far);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        p.playSound(switch (k) {
            case TAIL_SLAM -> PrimordiaSounds.TAIL_SLAM.get();
            case STOMP -> PrimordiaSounds.STOMP.get();
            default -> PrimordiaSounds.HIT_SWIPE.get();
        }, 1.0f, 0.8f);
        double fy = Math.toRadians(yaw + (k == Kind.TAIL_SLAM ? 180 : 0)), d = r + 1;
        p.serverLevel().sendParticles(k == Kind.STOMP ? Motes.CHARGE.type() : Motes.CLAW.type(),
                p.getX() - Math.sin(fy) * (k == Kind.STOMP ? 0 : d), p.getY(0.4), p.getZ() + Math.cos(fy) * (k == Kind.STOMP ? 0 : d),
                k == Kind.STOMP ? 16 : 1, k == Kind.STOMP ? 1.2 : 0, 0, k == Kind.STOMP ? 1.2 : 0, 0);
        return hits;
    }

    /** How much further this move of theirs reaches by what they know. */
    private static double shake(ServerPlayer p, Kind k) {
        return TechniqueRules.SHAKES.contains(k) && Techniques.has(p, Talent.GROUND_SHAKE) ? TechniqueRules.SHAKE_REACH : 0;
    }

    /** A move's shape, reaching so many blocks further. */
    public static MoveRules.Shape further(MoveRules.Shape s, double by) {
        return new MoveRules.Shape(s.area(), s.angle(), s.reach() + by, s.damage(), s.knockback(), s.lift(), s.breaksShield(), s.blockable());
    }

    /** A charge is over: what is left of its speed. */
    private static void slows(ServerPlayer p) { p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 1, 0.2)); }

    private static void ends(ServerPlayer p, Run run, long now) {
        charging.get().remove(p.getUUID());
        slows(p);
        opens(p, Kind.CHARGE, run.yaw, now + window(p));
    }

    private static void chargeTick(ServerPlayer p, Run run, long now) {
        if (Techniques.has(p, Talent.TURNING_CHARGE)) run.yaw = TechniqueRules.turned(run.yaw, p.getYRot());
        double yaw = Math.toRadians(run.yaw), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        p.setDeltaMovement(fx * MoveRules.CHARGE_RUN_SPEED, p.getDeltaMovement().y, fz * MoveRules.CHARGE_RUN_SPEED);
        p.hurtMarked = true;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(run.giant ? 1.4 : 0.8), e -> foe(p, e))) {
            boolean giant = run.giant && !(e instanceof Player);
            if (run.giant && !run.met.add(e.getUUID())) continue;
            var shape = giant ? GiantBones.shape(MoveRules.shape(Kind.CHARGE), e) : MoveRules.shape(Kind.CHARGE);
            e.hurt(dev.primordia.neoforge.entity.Stuns.playerBlow(p, Kind.CHARGE), (float) (attack(p) * shape.damage() * MovePower.damage(Kind.CHARGE, run.grade)));
            e.knockback(shape.knockback(), -fx, -fz);
            e.hurtMarked = true;
            // Like an ally's charge: knocks an ordinary body down, fills a quarter of a big one's stagger bar.
            if (e instanceof CreatureEntity c && c.staggers())
                c.addStagger(c.staggerCapacity() * dev.primordia.core.companion.SignatureMoves.CHARGE_STAGGER_SHARE);
            else {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, dev.primordia.core.companion.SignatureMoves.CHARGE_KNOCKDOWN_TICKS, 9), p);
                ClawTechniques.down(p, e);
            }
            if (giant) GiantBones.landed(e);
            p.playSound(PrimordiaSounds.CHARGE_HIT.get(), 1.0f, 1.0f);
            if (giant && !Stuns.boss(e)) { // straight through
                Vec3 aside = new Vec3(-fz, 0, fx).scale((e.getX() - p.getX()) * -fz + (e.getZ() - p.getZ()) * fx >= 0 ? .6 : -.6);
                e.setDeltaMovement(e.getDeltaMovement().add(aside.x, shape.lift(), aside.z));
                continue;
            }
            ends(p, run, now);
            return;
        }
        if (run.giant && run.left % 2 == 0) GiantBones.trail(p);
        if (--run.left <= 0) ends(p, run, now);
    }

    private static double attack(ServerPlayer p) {
        return Math.max(2, p.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /** Anything you could hit with a sword, except your own pack, your team and, without PvP, other players. */
    public static boolean foe(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || !e.isAttackable()) return false;
        if (e instanceof CreatureEntity c && (c.isOwnedBy(p) || dev.primordia.neoforge.ownership.Ownership.allied(c, p))) return false;
        if (e instanceof Player o) return p.canHarmPlayer(o) && !dev.primordia.neoforge.team.Teams.allied(p, o);
        return !(e instanceof net.minecraft.world.entity.TamableAnimal t && t.isOwnedBy(p));
    }

    private static boolean somethingBehind(ServerPlayer p, MoveRules.Body body) {
        if (!body.has(Kind.TAIL_SLAM)) return false;
        double reach = TailBlows.of(p).map(w -> w.tail().shape()).orElseGet(() -> further(MoveRules.shape(Kind.TAIL_SLAM), MovePower.reach(grade(p, Kind.TAIL_SLAM).tier()))).reach() + shake(p, Kind.TAIL_SLAM) + p.getBbWidth() / 2;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach + 1),
                e -> e instanceof net.minecraft.world.entity.Mob && foe(p, e)))
            if (MoveRules.zone(p.getYRot(), e.getX() - p.getX(), e.getZ() - p.getZ()) == MoveRules.Zone.REAR) return true;
        return false;
    }

    /** Ticks until the Heavy key is ready again (0: ready). */
    public static int cooldownLeft(ServerPlayer p) {
        return (int) Math.max(0, readyAt.get().getOrDefault(p.getUUID(), 0L) - p.level().getGameTime());
    }

    private static void forget(UUID id) {
        windups.get().remove(id);
        readyAt.get().remove(id);
        charging.get().remove(id);
        seconds.get().remove(id);
        chains.get().remove(id);
        rakes.get().remove(id);
    }

    /** Test hook. */
    public static void resetForTest(ServerPlayer p) { forget(p.getUUID()); }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ShotFeedbackPayload;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the Space weapon parts' hits ({@link WeaponRules}): what they do to players is capped, and one that stuns stops at
 * the last point of health and knocks a wild creature out ({@link CreatureEntity#knockOut}). A hit the rules forbid is
 * cancelled before it gets here, so it leaves nothing behind either, not even the slow.
 */
public final class Stuns {
    private Stuns() {}

    /** A blow with a part of the body, a player's or a creature's. Otherwise it is the source it was made from. */
    private static class Blow extends DamageSource {
        /** The move it was; null for a shot. */
        @org.jetbrains.annotations.Nullable final Kind kind;
        Blow(DamageSource s, @org.jetbrains.annotations.Nullable Kind kind) {
            super(s.typeHolder(), s.getDirectEntity(), s.getEntity(), s.sourcePositionRaw());
            this.kind = kind;
        }
    }

    /** Whether this blow is one of the body's moves, and not a plain blow. */
    public static boolean isMove(DamageSource s) { return s instanceof Blow; }

    /** The move a blow was, if it was one. */
    public static java.util.Optional<Kind> move(DamageSource s) { return s instanceof Blow b ? java.util.Optional.ofNullable(b.kind) : java.util.Optional.empty(); }

    /** Damage from a Space weapon part. Otherwise it is the source it was made from. */
    public static final class Weapon extends Blow {
        final boolean stuns;
        public Weapon(DamageSource s, boolean stuns) { this(s, null, stuns); }

        private Weapon(DamageSource s, @org.jetbrains.annotations.Nullable Kind kind, boolean stuns) {
            super(s, kind);
            this.stuns = stuns;
        }
    }

    /** One slam of a crafted tail, whoever makes it: the same for all it hits. A blunt one of a player's knocks out one troop at most. */
    public static final class Slam extends Blow {
        public final dev.primordia.core.weapon.Weapon tail;
        private boolean spent;

        public Slam(DamageSource s, dev.primordia.core.weapon.Weapon tail) {
            super(s, Kind.TAIL_SLAM);
            this.tail = tail;
        }

        private boolean blunt() { return tail.tail().kind() == dev.primordia.core.weapon.Piece.Kind.BLUNT; }
    }

    /** Slows someone a crafted weapon hit: never a boss, and no more often than a stun may ({@link WeaponRules#SLOW_EVERY_TICKS}), with which it shares its wait. */
    public static void slow(LivingEntity target, int ticks) {
        if (boss(target) || target.isDeadOrDying()) return;
        if (maySlow(target)) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 1));
    }

    /** Holds someone where they stand, under the same limits as {@link #slow}: they can still turn and strike. Returns whether it did. */
    public static boolean hold(LivingEntity target, int ticks) { return !boss(target) && !target.isDeadOrDying() && maySlow(target) && grip(target, ticks); }

    /** The same by a move that has a wait of its own, so that how often is the move's to say and not this class's. Not for a boss. */
    public static boolean grip(LivingEntity target, int ticks) { return target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, HOLD)); }

    /** Whether somebody is held so now. */
    public static boolean held(LivingEntity target) {
        var slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        return slow != null && slow.getAmplifier() == HOLD;
    }

    /** Lets go of somebody who is held for no more than so many ticks yet: a longer hold is somebody else's. */
    public static void release(LivingEntity target, int atMost) {
        if (held(target) && target.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() <= atMost) target.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
    }

    /** A slowness that leaves no speed at all. */
    private static final int HOLD = 9;

    /** Whether nothing has slowed it lately; from now on something has. */
    private static boolean maySlow(LivingEntity target) {
        long now = target.level().getGameTime();
        slowed.get().values().removeIf(at -> now - at >= WeaponRules.SLOW_EVERY_TICKS);
        return slowed.get().putIfAbsent(target.getUUID(), now) == null;
    }

    /** {@code base}, as a blow of this kind deals it. */
    static DamageSource blow(DamageSource base, Kind k) {
        return WeaponRules.MELEE.contains(k) ? new Weapon(base, k, k.stuns()) : base;
    }

    /** A blow of this kind from a player's own body: it remembers the move, which decides whether it kills in a battle. */
    public static DamageSource playerBlow(ServerPlayer p, Kind k) {
        DamageSource base = p.damageSources().playerAttack(p);
        return WeaponRules.MELEE.contains(k) ? blow(base, k) : new Blow(base, k);
    }

    /** A blow of this kind from a creature's body, its own in every way: it remembers the move. */
    public static DamageSource creatureBlow(CreatureEntity c, Kind k) {
        DamageSource base = c.damageSources().mobAttack(c);
        return WeaponRules.MELEE.contains(k) ? blow(base, k) : new Blow(base, k);
    }

    /** What a companion's tail does by itself to whoever strikes it from behind: no move, and no bite either. */
    static DamageSource flick(CreatureEntity c) { return new Blow(c.damageSources().mobAttack(c), null); }

    /** When each creature or player was last slowed by a stun or a crafted weapon. */
    private static final ServerScoped<Map<UUID, Long>> slowed = ServerScoped.of(HashMap::new); // memory-only: seconds long

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Stuns::incoming);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Stuns::lands);
        NeoForge.EVENT_BUS.addListener(Stuns::landed);
    }

    /** In social stance with a stunning part on: blows are held back. */
    public static boolean holdsBack(Player p) { return Social.inStance(p) && Forms.abilities(p).contains(Abilities.STUN_TOUCH); }

    /** Whether this hit is a held-back one: a bare blow of such a player's own, or anything their pack does. */
    private static boolean heldBack(DamageSource s) {
        if (s instanceof Weapon w && w.stuns) return false;
        if (s.getEntity() instanceof CreatureEntity c)
            return c.isTame() && c.groupOwner().isEmpty() && c.getOwner() instanceof ServerPlayer o && holdsBack(o);
        return s.getEntity() instanceof ServerPlayer p && s.getDirectEntity() == p && s.is(DamageTypes.PLAYER_ATTACK)
                && p.getMainHandItem().isEmpty() && holdsBack(p);
    }

    public static boolean stuns(DamageSource s) { return s instanceof Weapon w && w.stuns || heldBack(s); }

    /**
     * A player's own blow that knocks a battle's troop out for certain: a stunning one, or one from a blunt part of their
     * body ({@link dev.primordia.core.companion.KnockoutRules}). Whatever is in hand, the plain blow is the body's.
     */
    private static boolean knocksOut(DamageSource s) {
        if (!(s.getEntity() instanceof ServerPlayer p)) return false;
        if (stuns(s) || lump(s)) return true;
        if (s.getDirectEntity() != p || !s.is(DamageTypes.PLAYER_ATTACK)) return false;
        if (s instanceof Slam m) return m.blunt();
        if (s instanceof Blow b && b.kind != null) return Forms.fight(p).blunt().contains(b.kind);
        // A weapon worn takes the place of whatever the arm under it was.
        var worn = dev.primordia.neoforge.weapon.Weapons.inUse(p);
        if (worn.isPresent()) return worn.get().stats().kind() == dev.primordia.core.weapon.Piece.Kind.BLUNT;
        return Forms.fight(p).blunt().contains(Kind.SNAP);
    }

    /** A crafted shooter's lump, near enough to knock out. */
    private static boolean lump(DamageSource s) { return s.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob g && g.knocksOut(); }

    /** A blow that would kill a battle's troop: a player's blunt one knocks it out, and after any other it may live. */
    private static void fells(LivingDamageEvent.Pre e, CreatureEntity c) {
        DamageSource s = e.getSource();
        float damage = e.getNewDamage(), health = c.getHealth(), extra = c.getAbsorptionAmount();
        if (damage < health + extra || s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (!knocksOut(s) && c.getRandom().nextDouble() < c.diesInBattle()) return;
        e.setNewDamage(WeaponRules.takes(damage, health, extra));
        if (s instanceof Slam m && m.blunt() && s.getEntity() instanceof ServerPlayer) {
            if (m.spent) return; // it stays up, on its last legs
            m.spent = true;
        }
        if (lump(s) && !((dev.primordia.neoforge.form.SpitGlob) s.getDirectEntity()).spend()) return;
        c.knockOut(null);
        NeoForge.EVENT_BUS.post(new BattleFallEvent(c, false, s));
        mark(s, ShotFeedbackPayload.KNOCKED_OUT);
    }

    /** Any shot a player fired, from whatever part, and the pool it leaves: they all come fast, so what they do to other players is capped. */
    private static boolean shotByPlayer(DamageSource s) {
        return (s.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob || s instanceof dev.primordia.neoforge.form.AcidPools.Burn) && s.getEntity() instanceof ServerPlayer;
    }

    /** A giant, an apex or a rival chief who stands and fights. */
    public static boolean boss(LivingEntity e) {
        return e instanceof CreatureEntity c && (c.isGiant() || c.isApex() || c.champion().on());
    }

    /** After every bonus and before armour: the halves, and the cap on what a player takes. */
    private static void incoming(LivingIncomingDamageEvent e) {
        LivingEntity target = e.getEntity();
        if (target.level().isClientSide) return;
        DamageSource s = e.getSource();
        if (heldBack(s)) e.setAmount(e.getAmount() * WeaponRules.HELD_BACK);
        else if (s instanceof Weapon w && w.stuns && boss(target)) e.setAmount(e.getAmount() * WeaponRules.BOSS_SHARE);
        if (target instanceof Player p && (s instanceof Weapon || heldBack(s) || shotByPlayer(s))) {
            Map<UUID, Float> done = budget(s, target.level().getGameTime());
            float before = done.getOrDefault(p.getUUID(), 0f), now = Math.min(e.getAmount(), WeaponRules.PLAYER_CAP - before);
            done.put(p.getUUID(), before + Math.max(0, now));
            if (now <= 0) e.setCanceled(true);
            else e.setAmount(now);
        }
    }

    private record Budget(long since, Map<UUID, Float> done) {}

    /** What each player's weapons, and their pack's, have done to other players lately. */
    private static final ServerScoped<Map<UUID, Budget>> budgets = ServerScoped.of(HashMap::new); // memory-only: seconds long

    private static Map<UUID, Float> budget(DamageSource s, long now) {
        ServerPlayer p = by(s);
        budgets.get().values().removeIf(b -> now - b.since() >= WeaponRules.CAP_TICKS);
        return budgets.get().computeIfAbsent(p != null ? p.getUUID() : s.getEntity() == null ? new UUID(0, 0) : s.getEntity().getUUID(), k -> new Budget(now, new HashMap<>())).done();
    }

    /** Test hook: forget what players have done to each other. */
    public static void resetForTest() {
        budgets.get().clear();
        slowed.get().clear();
    }

    /** What reaches its health: a stun leaves the last point, and knocks out what it would have killed. */
    private static void lands(LivingDamageEvent.Pre e) {
        LivingEntity target = e.getEntity();
        if (target.level().isClientSide) return;
        if (target instanceof CreatureEntity c && c.isBattling() && !boss(c)) {
            fells(e, c);
            return;
        }
        if (!stuns(e.getSource())) return;
        float damage = e.getNewDamage(), health = target.getHealth(), extra = target.getAbsorptionAmount();
        if (!WeaponRules.fells(damage, health, extra)) return;
        e.setNewDamage(WeaponRules.takes(damage, health, extra));
        if (target instanceof CreatureEntity c && !c.isTame()) {
            if (!boss(c) && !c.roams()) {
                c.knockOut(by(e.getSource()));
                mark(e.getSource(), ShotFeedbackPayload.KNOCKED_OUT);
            }
            else if (c.staggers() && !c.isOpen()) c.collapse();
        } else if (!(target instanceof Player) && !(target instanceof CreatureEntity)) {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, WeaponRules.REEL_TICKS, 3));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WeaponRules.REEL_TICKS, 1));
        }
    }

    /** The player behind a hit: whoever struck, or the owner of the creature that did. */
    @org.jetbrains.annotations.Nullable private static ServerPlayer by(DamageSource s) {
        if (s.getEntity() instanceof ServerPlayer p) return p;
        return s.getEntity() instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : null;
    }

    /** Tells whoever fired a bolt what it did. */
    private static void mark(DamageSource s, int event) {
        if (s.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob g && s.getEntity() instanceof ServerPlayer p)
            Net.send(p, new ShotFeedbackPayload(event, g.shot().ordinal()));
    }

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity target = e.getEntity();
        if (e.getNewDamage() > 0) mark(e.getSource(), target.isDeadOrDying() ? ShotFeedbackPayload.KILLED : ShotFeedbackPayload.HIT);
        if (!(target.level() instanceof ServerLevel level) || !(e.getSource() instanceof Weapon w) || !w.stuns) return;
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY(0.6), target.getZ(), 12,
                target.getBbWidth() * 0.4, target.getBbHeight() * 0.25, target.getBbWidth() * 0.4, 0.15);
        if (!(target instanceof Player) && !(target instanceof CreatureEntity c && c.isTame())) return;
        if (maySlow(target))
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, WeaponRules.SLOW_TICKS, 1));
    }
}

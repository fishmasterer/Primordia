package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.PackPlays;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.skill.TechniqueRules.Yields;
import dev.primordia.neoforge.civ.field.FieldLessons;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackPlan;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the techniques of Claws and jaws do in the world (docs/skills.md, "Techniques"). The numbers are in {@link TechniqueRules}; the Lunge that
 * follows a swipe is in {@link PlayerHeavy} and {@code ActiveAbilities}, and the wall that is caught in {@code form/WallCatches}.
 */
public final class ClawTechniques {
    private ClawTechniques() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClawTechniques::landed);
        NeoForge.EVENT_BUS.addListener((LivingKnockBackEvent e) -> { if (thrownNow(e.getEntity())) e.setCanceled(true); });
    }

    private static long now(LivingEntity e) { return e.level().getGameTime(); }

    // ---- a blow landed ----------------------------------------------------------------------------------------------

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        DamageSource s = e.getSource();
        if (hit.level().isClientSide || e.getNewDamage() <= 0 || !hit.isAlive() || s.getEntity() == hit) return;
        if (s.getEntity() instanceof ServerPlayer p) BodySkills.way(s).filter(w -> PlayerHeavy.foe(p, hit)).ifPresent(w -> {
            joins(p, hit, w);
            if (w == Skill.CLAWS && !Stuns.isMove(s)) bitten(p, hit);
        });
        else if (s.getEntity() instanceof CreatureEntity c && !c.isBattling() && !s.is(DamageTypes.THORNS)) { // in a battle blows are the battle's
            if (s.getDirectEntity() == c && (!Stuns.isMove(s) || Stuns.move(s).filter(TechniqueRules.BITES::contains).isPresent())) bites(c, hit);
            pins(c, hit);
        }
    }

    /** A player's plain bite landed. */
    private static void bitten(ServerPlayer p, LivingEntity e) {
        Lunged l = LUNGED.get().get(p.getUUID());
        if (l != null && l.who == e && Techniques.has(p, Talent.SHAKE)) {
            LUNGED.get().remove(p.getUUID());
            wrench(p, e);
        }
        if (drops(p, p.fallDistance, false)) dropped(p, e);
    }

    /** A player's Lunge landed. {@code fell}: how far they had fallen when they leapt. */
    public static void lunged(ServerPlayer p, LivingEntity e, double fell) {
        if (!e.isAlive() || !PlayerHeavy.foe(p, e)) return;
        if (Techniques.has(p, Talent.SHAKE)) LUNGED.get().put(p.getUUID(), new Lunged(e));
        boolean down = drops(p, Math.max(fell, p.fallDistance), true) ? dropped(p, e) : follow(p, e);
        if (Techniques.has(p, Talent.HOLD_ON)) hold(p, e, down);
    }

    // ---- out of a fall ----------------------------------------------------------------------------------------------

    /** Whether a bite of theirs that lands now comes out of a fall or a pounce. Their speed is that of their last step, as their own game told it. */
    private static boolean drops(ServerPlayer p, double fell, boolean lunge) {
        return !p.isInWater() && !p.onClimbable() && !p.isPassenger() && !p.getAbilities().flying && !p.isFallFlying() && !Movement.isGliding(p)
                && TechniqueRules.drops(p.onGround(), fell, p.getKnownMovement().horizontalDistance(), lunge);
    }

    /** A bite out of a fall: it trips, for whoever knows how, and brings theirs in. Returns whether it went down. */
    private static boolean dropped(ServerPlayer p, LivingEntity e) {
        boolean down = Techniques.has(p, Talent.DROP_BITE) && Techniques.trip(p, e);
        follow(p, e);
        return down;
    }

    // ---- holding on -------------------------------------------------------------------------------------------------

    /** Whom a player's jaws are shut on. */
    private static final class Grip {
        final LivingEntity who;
        /** Whether it is held where it stands; anything else carries them. And whether it is this that holds it, and no trip. */
        final boolean falls, ours;
        int left = TechniqueRules.HOLD_TICKS;

        Grip(LivingEntity who, boolean falls, boolean ours) {
            this.who = who;
            this.falls = falls;
            this.ours = ours;
        }
    }

    private static final ServerScoped<Map<UUID, Grip>> GRIPS = ServerScoped.perPlayer(HashMap::new); // memory-only: a second or two long

    private static void hold(ServerPlayer p, LivingEntity e, boolean down) {
        boolean falls = Techniques.yields(Techniques.size(p), e) == Yields.FALLS;
        if (falls) {
            e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
            e.hurtMarked = true;
        }
        if (falls && !down) FieldLessons.grips(e, TechniqueRules.HOLD_TICKS);
        GRIPS.get().put(p.getUUID(), new Grip(e, falls, falls && !down && Stuns.grip(e, TechniqueRules.HOLD_TICKS)));
    }

    /** Whom this player holds on to now, or null. */
    @org.jetbrains.annotations.Nullable
    public static LivingEntity holds(ServerPlayer p) {
        Grip g = GRIPS.get().get(p.getUUID());
        return g == null ? null : g.who;
    }

    /** Their jaws open: a sidestep, another leap, a wrench, or whatever else ends it before its time. */
    public static void letsGo(ServerPlayer p) {
        Grip g = GRIPS.get().remove(p.getUUID());
        if (g == null || !g.ours) return;
        Stuns.release(g.who, g.left + 1);
        FieldLessons.grips(g.who, 0);
    }

    /** How much air there is between two bodies along the ground. */
    private static double gap(LivingEntity a, LivingEntity b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()) - (a.getBbWidth() + b.getBbWidth()) / 2;
    }

    /** Once a tick, through {@link Techniques#tick}. */
    static void tick(ServerPlayer p) {
        Lunged l = LUNGED.get().get(p.getUUID());
        if (l != null && --l.left <= 0) LUNGED.get().remove(p.getUUID());
        Grip g = GRIPS.get().get(p.getUUID());
        if (g == null) return;
        LivingEntity e = g.who;
        g.left--;
        boolean there = e.isAlive() && !e.isRemoved() && e.level() == p.level() && !(e instanceof CreatureEntity c && c.isDowned());
        if (g.left <= 0 || !there || !p.isAlive() || Forms.isDowned(p) || p.isPassenger() || p.isSpectator()
                || Math.max(gap(p, e), Math.abs(e.getY() - p.getY())) > TechniqueRules.HOLD_LETS_GO || !g.falls && !carried(p, e)) letsGo(p);
    }

    /** The one they hold on to takes them along: they stay within a bite of it, and may move about it meanwhile. False if something is in the way. */
    private static boolean carried(ServerPlayer p, LivingEntity e) {
        double over = gap(p, e) - CombatRules.lungeHitRadius(p.getScale()), dy = e.getY() - p.getY();
        boolean lifted = Math.abs(dy) > p.maxUpStep() + 0.5;
        if (over <= 0 && !lifted) return true;
        Vec3 to = new Vec3(e.getX() - p.getX(), 0, e.getZ() - p.getZ());
        Vec3 go = over <= 0 || to.lengthSqr() < 1e-6 ? Vec3.ZERO : to.normalize().scale(over * 0.5).add(e.getX() - e.xo, 0, e.getZ() - e.zo);
        double most = TechniqueRules.HOLD_LETS_GO / 2;
        if (go.length() > most) go = go.normalize().scale(most);
        go = go.add(0, lifted ? Math.max(-1, Math.min(1, dy * 0.5)) : 0, 0);
        AABB at = p.getBoundingBox().deflate(0.01), there = at.move(go);
        if (!p.level().noBlockCollision(p, at.expandTowards(go)) && !p.level().noBlockCollision(p, there.move(0, p.maxUpStep(), 0))) return false;
        p.setDeltaMovement(go);
        p.hurtMarked = true;
        p.resetFallDistance();
        return true;
    }

    // ---- shaking ----------------------------------------------------------------------------------------------------

    /** On whom a player's last Lunge landed, for as long as a bite may still wrench it. */
    private static final class Lunged {
        final LivingEntity who;
        int left = TechniqueRules.SHAKE_TICKS;

        Lunged(LivingEntity who) { this.who = who; }
    }

    private static final ServerScoped<Map<UUID, Lunged>> LUNGED = ServerScoped.perPlayer(HashMap::new); // memory-only: a second or two long
    /** Who was thrown in this tick: the push of the bite itself, which comes after, would take half of it back. And when a hero last wrenched somebody big. */
    private static final ServerScoped<Map<UUID, Long>> THROWN = ServerScoped.of(HashMap::new), WRENCHED = ServerScoped.of(HashMap::new); // memory-only: seconds long

    private static boolean thrownNow(LivingEntity e) { return !e.level().isClientSide && !THROWN.get().isEmpty() && THROWN.get().getOrDefault(e.getUUID(), Long.MIN_VALUE) == now(e); }

    private static void wrench(LivingEntity by, LivingEntity e) {
        switch (Techniques.yields(Techniques.size(by), e)) {
            case FALLS -> {
                if (by instanceof ServerPlayer p) letsGo(p);
                throwOff(by, e);
            }
            case STAGGERS -> {
                CreatureEntity c = (CreatureEntity) e;
                c.addStagger(c.staggerCapacity() * TechniqueRules.SHAKE_STAGGER_SHARE);
            }
            case STANDS -> {}
        }
    }

    /** Pushes somebody away from whoever bites them so hard, and lets the bite's own push take none of it back. False for one who braces on stout legs. */
    static boolean shoved(LivingEntity by, LivingEntity e, double hard) {
        if (Evade.steady(e)) return false;
        if (e instanceof CreatureEntity c) c.unpin(); // what holds it still would hold it here
        Vec3 away = new Vec3(e.getX() - by.getX(), 0, e.getZ() - by.getZ());
        away = away.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, by.getYRot()) : away.normalize();
        e.knockback(hard, -away.x, -away.z);
        e.hurtMarked = true;
        long now = now(e);
        THROWN.get().values().removeIf(at -> at != now);
        THROWN.get().put(e.getUUID(), now);
        return true;
    }

    private static void throwOff(LivingEntity by, LivingEntity e) {
        if (!shoved(by, e, TechniqueRules.THROWN)) return;
        double up = TechniqueRules.THROWN_UP * (1 - Math.min(1, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
        e.setDeltaMovement(e.getDeltaMovement().x, up, e.getDeltaMovement().z);
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), PrimordiaSounds.HIT_HEAVY.get(), by.getSoundSource(), 1.0f, 0.7f);
    }

    // ---- what their creatures do with their own jaws ----------------------------------------------------------------

    /** A creature's bite landed: it holds, or wrenches what is held, if it was taught to or is a hero who knows how. */
    private static void bites(CreatureEntity c, LivingEntity e) {
        if (Techniques.spares(e)) return;
        boolean fixed = Stuns.held(e) || e instanceof CreatureEntity x && x.isPinned();
        if (fixed && Heroes.knows(c, Talent.SHAKE) && shakes(c, e)) return;
        int ticks = Heroes.knows(c, Talent.HOLD_ON) ? TechniqueRules.HOLD_TICKS : Techniques.teacher(c, Talent.KIN_HOLD) != null ? TechniqueRules.KIN_HOLD_TICKS : 0;
        if (ticks > 0 && Techniques.yields(Techniques.size(c), e) == Yields.FALLS) Stuns.hold(e, ticks);
    }

    /** A hero wrenches what is held. A small one is free again after it; a big one's bar fills so no more often than somebody can be held. */
    private static boolean shakes(CreatureEntity c, LivingEntity e) {
        Yields y = Techniques.yields(Techniques.size(c), e);
        if (y == Yields.STANDS) return false;
        if (y == Yields.STAGGERS) {
            long now = now(e);
            WRENCHED.get().values().removeIf(at -> now - at >= WeaponRules.SLOW_EVERY_TICKS);
            if (WRENCHED.get().putIfAbsent(e.getUUID(), now) != null) return false;
        } else Stuns.release(e, Integer.MAX_VALUE);
        wrench(c, e);
        return true;
    }

    /** Who last hurt somebody, of whose they are, and when. */
    private record Hurt(UUID by, UUID owner, double size, long at) {}

    private static final ServerScoped<Map<UUID, Hurt>> HURT = ServerScoped.of(HashMap::new); // memory-only: a second long
    /** Until when each is pinned. */
    private static final ServerScoped<Map<UUID, Long>> PINNED = ServerScoped.of(HashMap::new); // memory-only: two seconds long

    /** One of a player's own hurt somebody: the second of two pins it. */
    private static void pins(CreatureEntity c, LivingEntity e) {
        if (Techniques.spares(e)) return;
        ServerPlayer p = Techniques.teacher(c, Talent.TWO_PIN);
        if (p == null) return;
        long now = now(e);
        HURT.get().values().removeIf(h -> now - h.at > TechniqueRules.PIN_WITHIN_TICKS);
        PINNED.get().values().removeIf(until -> now >= until);
        Hurt was = HURT.get().put(e.getUUID(), new Hurt(c.getUUID(), p.getUUID(), Techniques.size(c), now));
        if (was == null || was.by.equals(c.getUUID()) || !was.owner.equals(p.getUUID()) || PINNED.get().containsKey(e.getUUID())
                || Techniques.yields(Math.max(was.size, Techniques.size(c)), e) != Yields.FALLS) return;
        if (e instanceof CreatureEntity x) x.pin(TechniqueRules.PIN_TICKS);
        else if (!Stuns.hold(e, TechniqueRules.PIN_TICKS)) return;
        PINNED.get().put(e.getUUID(), now + TechniqueRules.PIN_TICKS);
    }

    // ---- after whom they go -----------------------------------------------------------------------------------------

    static boolean goes(ServerPlayer p, CreatureEntity c, LivingEntity e) { return Techniques.foe(p, c, e) && PackPlan.sends(c, p, e); }

    /** Whom each player has struck in this fight, and when last. */
    private static final ServerScoped<Map<UUID, Map<UUID, Long>>> STRUCK = ServerScoped.perPlayer(HashMap::new); // memory-only: a fight in progress

    /** A player's blow landed on somebody, for the first time in this fight: theirs who are on nobody yet go for the same one. */
    private static void joins(ServerPlayer p, LivingEntity e, Skill way) {
        if (!Techniques.taught(p, Talent.JOIN_IN) && !(way == Skill.SHOOTING && Techniques.taught(p, Talent.POINT))) return;
        long now = now(p);
        Map<UUID, Long> struck = STRUCK.get().computeIfAbsent(p.getUUID(), id -> new HashMap<>());
        struck.values().removeIf(at -> now - at >= PackPlays.FIGHT_OVER_TICKS);
        if (struck.put(e.getUUID(), now) != null) return;
        if (FieldLessons.fights(p)) {
            FieldLessons.sends(p, e, false);
            return;
        }
        for (CreatureEntity c : Techniques.theirs(p)) {
            LivingEntity on = c.getTarget();
            if ((on == null || !on.isAlive() || on.getHealth() >= on.getMaxHealth()) && goes(p, c, e)) c.setTarget(e);
        }
    }

    /** A Lunge of a player's landed, or a bite out of a fall: theirs leap at the same one. Returns false, for it takes nobody down. */
    private static boolean follow(ServerPlayer p, LivingEntity e) {
        if (!Techniques.taught(p, Talent.FOLLOW_ME_IN)) return false;
        if (FieldLessons.fights(p)) {
            FieldLessons.leaps(p, e);
            return false;
        }
        Techniques.theirs(p).stream().filter(c -> c.onGround() && !c.midMove() && goes(p, c, e)).limit(TechniqueRules.TAUGHT_MOST).forEach(c -> {
            c.setTarget(e);
            double v = Math.min(TechniqueRules.FOLLOW_LEAP, CompanionRules.pounceSpeed(Math.max(0, gap(c, e)))); // no further than it is
            Vec3 to = new Vec3(e.getX() - c.getX(), 0, e.getZ() - c.getZ()).normalize().scale(v);
            if (v < 0.1 || c.ledgeAhead(to.x, to.z)) return;
            c.getNavigation().stop();
            c.setDeltaMovement(to.x, TechniqueRules.FOLLOW_UP, to.z);
            c.hurtMarked = true;
            c.playSound(PrimordiaSounds.LEAP.get(), 0.8f, 1.1f);
        });
        return false;
    }

    /** Somebody went down by a player's own doing: theirs turn on them, whatever they were at. */
    public static void down(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || !Techniques.taught(p, Talent.FINISH_IT)) return;
        if (FieldLessons.fights(p)) {
            FieldLessons.sends(p, e, true);
            return;
        }
        for (CreatureEntity c : Techniques.theirs(p)) if (c.getTarget() != e && goes(p, c, e)) c.setTarget(e);
    }
}

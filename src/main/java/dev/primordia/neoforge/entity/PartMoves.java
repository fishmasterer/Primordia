package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossReach;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.form.PlayerHeavy;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Map;

/**
 * Server side: the moves a wild creature's parts give it (deeper combat, step 2): crunch, gore sweep, double
 * swipe, tail slam and stomp. Each runs through {@link CombatState} (tell, aim lock, strike, recovery) and hits
 * everything hostile inside its {@link MoveRules#shape}, so a sidestep, a step back or a jump at the right moment
 * avoids it. Which moves a body has comes from its parts' JSON, never from their models.
 */
final class PartMoves {
    /** Blocks above its feet a stomp's ring clears: it runs over a single step and stops at anything taller. */
    private static final double STOMP_OVER = 1.5;

    private final CreatureEntity c;
    private final Map<Kind, Long> lastUsed = new EnumMap<>(Kind.class);
    private Kind last = Kind.SNAP;
    private int secondSwipe;
    private long rearSoftUntil;
    /** Ticks until a stomp's second ring lands, or 0. */
    private int secondRing;

    PartMoves(CreatureEntity c) { this.c = c; }

    /** The move to make on a target in melee reach (SNAP when none of its part moves fits). */
    Kind choose(LivingEntity t) {
        var zone = MoveRules.zone(c.getYRot(), t.getX() - c.getX(), t.getZ() - c.getZ());
        return MoveRules.chooseMelee(c.fight().moves(), zone, last, this::ready);
    }

    boolean ready(Kind k) {
        Long at = lastUsed.get(k);
        if (at == null) return true;
        int wait = dev.primordia.core.companion.ApexMoves.cooldown(k);
        if (k == Kind.TAIL_SLAM && c.tail().isPresent()) wait = wait * c.tail().get().tail().recharge() / dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS;
        return c.level().getGameTime() - at >= wait;
    }

    /** Sets {@code k} recharging as if it had just been made. */
    void spend(Kind k) { lastUsed.put(k, c.level().getGameTime()); }

    /** Starts a part move's tell; the strike lands on whatever is in its shape when the tell ends. */
    void start(Kind k, LivingEntity at) {
        if (!c.combat().slotFree(at)) return; // two others are already winding up on its target
        lastUsed.put(k, c.level().getGameTime());
        last = k;
        c.combat().tell(k, at, () -> strike(k));
    }

    /** A plain bite. It also counts as the last move, so two heavy moves can be back to back only with a snap between. */
    void snapAt(LivingEntity target) {
        last = Kind.SNAP;
        c.combat().tell(Kind.SNAP, () -> {
            snap(target);
            c.combat().strikeDone();
        });
    }

    /** The strike: lands only if the target is still in reach (plus a small grace) and inside the cone in front. */
    private void snap(LivingEntity target) {
        if (!target.isAlive() || !c.inStrikeReach(target, CombatRules.WINDUP_REACH_GRACE)
                || !c.getSensing().hasLineOfSight(target)) return;
        if (!MoveRules.inCone(c.combat().lockedYaw(), target.getX() - c.getX(), target.getZ() - c.getZ(),
                MoveRules.SNAP_CONE, target.getBbWidth() / 2, c.getBbWidth() / 2)) return;
        c.swing(InteractionHand.MAIN_HAND);
        c.doHurtTarget(target);
    }

    /** True for a moment after a tail slam: its rear is soft even when armoured. */
    boolean rearExposed() { return c.level().getGameTime() < rearSoftUntil; }

    /** Once per server tick, after the combat state. */
    void tick() {
        if (secondSwipe == MoveRules.AIM_LOCK_LIGHT) c.combat().glint();
        if (secondSwipe > 0 && --secondSwipe == 0) {
            // Second swipe: a short step forward along the locked aim, then the same arc again.
            double yaw = Math.toRadians(c.combat().lockedYaw());
            c.setDeltaMovement(-Math.sin(yaw) * 0.3, c.getDeltaMovement().y, Math.cos(yaw) * 0.3);
            c.hurtMarked = true;
            area(Kind.DOUBLE_SWIPE);
            c.combat().strikeDone();
        }
        secondRingTick();
        if (c.combat().phase() == MoveRules.Phase.TELL) tellMarks();
        else if (!c.combat().busy() && !c.isTame() && !c.brain().runs() && dev.primordia.neoforge.util.Ticks.every(c, 5)) tailWatch();
    }

    /** Something hit it from behind: a body with a tail weapon answers with a slam (after its tell), not instantly. */
    void hitFromBehind() {
        if (!c.isTame() && !c.brain().runs() && !c.combat().busy() && c.fight().has(Kind.TAIL_SLAM) && ready(Kind.TAIL_SLAM)) start(Kind.TAIL_SLAM, c.getTarget());
    }

    /** A wild body with a tail weapon slams anyone lingering behind it. */
    private void tailWatch() {
        if (lurker() != null) start(Kind.TAIL_SLAM, c.getTarget());
    }

    /** Someone a tail slam would catch behind it, or null; it only looks in a fight and with the slam ready. */
    @org.jetbrains.annotations.Nullable LivingEntity lurker() {
        if (c.getTarget() == null || !c.fight().has(Kind.TAIL_SLAM) || !ready(Kind.TAIL_SLAM)) return null;
        var shape = shape(Kind.TAIL_SLAM);
        double r = c.getBbWidth() / 2 + shape.reach();
        for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(r), this::isFoe)) {
            if (MoveRules.zone(c.getYRot(), e.getX() - c.getX(), e.getZ() - c.getZ()) == MoveRules.Zone.REAR
                    && MoveRules.hits(shape, Kind.TAIL_SLAM, c.getYRot(), e.getX() - c.getX(), e.getZ() - c.getZ(), e.getY() - c.getY(),
                    c.getBbWidth() / 2, e.getBbWidth() / 2, e.onGround())) return e;
        }
        return null;
    }

    /** Whether {@code e} stands on a narrow column. */
    static boolean onColumn(LivingEntity e) {
        if (!e.onGround() || e.isPassenger()) return false;
        var top = e.getOnPos();
        return BossReach.column((x, y, z) -> {
            var p = top.offset(x, y, z);
            return !e.level().getBlockState(p).getCollisionShape(e.level(), p).isEmpty();
        });
    }

    /** The ground shakes: everyone on a narrow column near it is thrown off, away from it. No block breaks. */
    private void quake() {
        playStrikeSound(Kind.QUAKE);
        stompDust();
        shakesOff(PartMoves::onColumn);
        c.combat().strikeDone();
    }

    /** Throws off every foe within a quake's reach that stands where {@code loose} says. */
    void shakesOff(java.util.function.Predicate<LivingEntity> loose) {
        var shape = MoveRules.shape(Kind.QUAKE);
        float damage = (float) (c.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
        for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(shape.reach()),
                e -> isFoe(e) && e.distanceTo(c) <= shape.reach() && e.onGround() && loose.test(e) && reaches(e))) {
            boolean blocks = e instanceof Player p && p.isBlocking(); // a shield doesn't hold up the column
            if (e instanceof Player p && blocks) p.disableShield();
            if (e.hurt(c.damageSources().mobAttack(c), damage) || blocks) push(e, Kind.QUAKE);
        }
    }

    /** Away from it, and up. */
    private void push(LivingEntity e, Kind k) { push(e, k, MoveRules.shape(k)); }

    private void push(LivingEntity e, Kind k, MoveRules.Shape shape) {
        double yaw = Math.toRadians(c.combat().lockedYaw());
        Vec3 away = new Vec3(e.getX() - c.getX(), 0, e.getZ() - c.getZ());
        if (away.lengthSqr() < 1e-4) away = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        away = away.normalize();
        e.knockback(shape.knockback(), -away.x, -away.z);
        if (shape.lift() > 0 && !dev.primordia.neoforge.form.Evade.steady(e)) e.setDeltaMovement(e.getDeltaMovement().add(0, shape.lift(), 0));
        e.hurtMarked = true;
    }

    private void strike(Kind k) {
        if (c.arena() != null && (k == Kind.STOMP || k == Kind.QUAKE || k == Kind.TAIL_SLAM)) c.arena().slammed(c.position(), c.getBbWidth() / 2 + shape(k).reach());
        if (k == Kind.QUAKE) {
            shakes(k, c.position(), c.getBbWidth() / 2 + shape(k).reach());
            quake();
            return;
        }
        if (c.brain().kit().strikes(k)) return;
        area(k);
        if (k == Kind.DOUBLE_SWIPE && !c.combat().parried()) { // a parry ends it there
            secondSwipe = MoveRules.SWIPE_GAP_TICKS + 1; // counted down from this tick on; the combat state waits in its strike phase for the second
            return;
        }
        if (k == Kind.TAIL_SLAM) rearSoftUntil = c.level().getGameTime() + MoveRules.TAIL_SOFT_TICKS;
        if (k == Kind.STOMP) stompDust();
        if (k == Kind.STOMP && c.brain().secondRing()) {
            secondRing = BossPhases.SECOND_RING_TICKS + 1; // counted down from this tick on; the combat state waits in its strike phase for it
            return;
        }
        c.combat().strikeDone();
    }

    private void secondRingTick() {
        if (secondRing <= 0) return;
        if (c.combat().phase() != MoveRules.Phase.STRIKE || c.combat().kind() != Kind.STOMP) { // knocked down meanwhile
            secondRing = 0;
            return;
        }
        ringMarks();
        if (secondRing == MoveRules.AIM_LOCK_HEAVY) c.combat().glint();
        if (--secondRing > 0) return;
        area(Kind.STOMP);
        stompDust();
        c.combat().strikeDone();
    }

    /** Winds up a clod of earth and throws it at {@code at}. */
    void throwEarth(LivingEntity at) {
        lastUsed.put(Kind.EARTH, c.level().getGameTime());
        last = Kind.EARTH;
        c.combat().tell(Kind.EARTH, at, () -> {
            if (at.isAlive() && c.canAttack(at)) dev.primordia.neoforge.form.EarthClod.launch(c, at.position());
            c.playSound(PrimordiaSounds.SWING.get(), 1.4f, 0.7f);
            c.combat().strikeDone();
        });
    }

    /** The shape of its move, with the crafted tail it wears for a tail slam. */
    private MoveRules.Shape shape(Kind k) { return k == Kind.TAIL_SLAM ? c.tail().map(w -> w.tail().shape()).orElse(MoveRules.shape(k)) : MoveRules.shape(k); }

    /** Hits everything hostile inside the move's shape. */
    java.util.List<LivingEntity> area(Kind k) { return area(k, e -> false); }

    /** What stands in its arena feels a blow into the ground. */
    void shakes(Kind k, Vec3 at, double far) { if (c.arena() != null && dev.primordia.core.companion.ApexMoves.shakes(k)) c.arena().slammed(at, far); }

    /** The same, but for whoever is {@code spared}. */
    java.util.List<LivingEntity> area(Kind k, java.util.function.Predicate<LivingEntity> spared) { return area(k, spared, 1); }

    /** As above, {@code harder} times as hard. */
    java.util.List<LivingEntity> area(Kind k, java.util.function.Predicate<LivingEntity> spared, double harder) {
        var hit = new java.util.ArrayList<LivingEntity>();
        var tail = k == Kind.TAIL_SLAM ? c.tail().orElse(null) : null;
        boolean giant = dev.primordia.neoforge.weapon.GiantBones.companion(c, k);
        var most = giant ? dev.primordia.core.weapon.GiantBone.giant(shape(k)) : shape(k);
        double yaw = c.combat().lockedYaw(), r = c.getBbWidth() / 2;
        playStrikeSound(k);
        shakes(k, c.position(), r + most.reach());
        double shake = TechniqueRules.SHAKES.contains(k) && Heroes.knows(c, Talent.GROUND_SHAKE) ? TechniqueRules.SHAKE_REACH : 0;
        boolean any = false, wall = k == Kind.TAIL_WAVE && c.isGiant() && c.isInWater(); // whoever is in the box over and under it is in its way
        var source = tail == null ? Stuns.creatureBlow(c, k) : new Stuns.Slam(c.damageSources().mobAttack(c), tail);
        for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(r + most.reach() + shake + 1, wall ? dev.primordia.core.progress.GiantRules.WAVE_TALL : 2, r + most.reach() + shake + 1), this::isFoe)) {
            if (spared.test(e) || !reaches(e)) continue;
            var shape = tail == null ? giant ? shape(k) : most : dev.primordia.neoforge.weapon.TailBlows.shape(tail, e);
            if (giant) shape = dev.primordia.neoforge.weapon.GiantBones.shape(shape, e);
            double attack = c.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage() * harder;
            double dx = e.getX() - c.getX(), dz = e.getZ() - c.getZ();
            boolean near = MoveRules.hits(shape, k, yaw, dx, dz, wall ? 0 : e.getY() - c.getY(), r, e.getBbWidth() / 2, e.onGround());
            if (!near && (shake == 0 || !MoveRules.hits(PlayerHeavy.further(shape, shake), k, yaw, dx, dz, e.getY() - c.getY(), r, e.getBbWidth() / 2, e.onGround()))) continue;
            if ((k == Kind.STOMP || k == Kind.AVALANCHE || k == Kind.SHELL_DROP || k == Kind.HEAVY_STOMP || k == Kind.LANDSLIDE || k == Kind.SAND_SCYTHE) && ringTo(dx, dz) < 1) continue; // behind a ridge or a pillar
            if (shape.breaksShield() && e instanceof Player p && p.isBlocking()) p.disableShield();
            if (!e.hurt(source, (float) attack)) continue;
            any = true;
            hit.add(e);
            push(e, k, shape);
            if (!near) Stuns.slow(e, TechniqueRules.SHAKE_SLOW_TICKS);
            if (c.isApex()) c.brain().kit().threw(e, k);
            if (tail != null) dev.primordia.neoforge.weapon.TailBlows.landed(tail, e, false);
            if (giant) dev.primordia.neoforge.weapon.GiantBones.landed(e);
            if (e instanceof ServerPlayer p && k.weight != MoveRules.Weight.LIGHT && !c.isTame()) BondFights.cover(p, c); // Trusted allies step in
            if (e instanceof ServerPlayer p && k.weight != MoveRules.Weight.LIGHT) {
                // Heavy hits shake the screen in step with the damage (the config toggle is applied client side).
                double s = Math.max(0.15, Math.min(0.7, attack / 20));
                dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(s));
            }
        }
        if (any) c.setLastHurtMob(c.getTarget());
        return hit;
    }

    /** Whether no wall is between them where that counts: aboard a ship that is boarded ({@link dev.primordia.core.companion.CloseRules}). */
    private boolean reaches(LivingEntity e) {
        return !dev.primordia.neoforge.voyage.PrizeCrew.close(c) || dev.primordia.core.companion.CloseRules.reaches(true, c.hasLineOfSight(e));
    }

    boolean isFoe(LivingEntity e) {
        if (e == c || !e.isAlive()) return false;
        if (c.isTame() && !c.canAttack(e)) return false; // a pack's moves never touch players without creature PvP
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return e == c.getTarget();
        if (c.arena() != null && c.arena().trial() != null) return c.arena().trial().tests(e); // it tests one of them, and spares the rest
        return e == c.getTarget() || c.moves().isEnemy(e);
    }

    private void playStrikeSound(Kind k) {
        if (!dev.primordia.neoforge.voice.Voices.blow(c, k)) switch (k) {
            case SHOVE -> c.playSound(PrimordiaSounds.SWING.get(), 1.2f, 0.8f);
            case CRUNCH, BREAK_CRUNCH -> c.playSound(PrimordiaSounds.CRUNCH.get(), 0.8f, 1.3f);
            case GORE_SWEEP, HAMMER, SNARE, REAP -> c.playSound(PrimordiaSounds.SWING.get(), 1.0f, 0.8f);
            case DOUBLE_SWIPE, RAKE, CLEAVE, STUN_JAB, STUN_SWEEP -> c.playSound(PrimordiaSounds.HIT_SWIPE.get(), 1.0f, 1.1f);
            case TAIL_SLAM, WHIRL, DROP -> c.playSound(PrimordiaSounds.TAIL_SLAM.get(), 1.2f, 0.85f);
            case STOMP -> c.playSound(PrimordiaSounds.STOMP.get(), 0.5f, 1.6f);
            case QUAKE -> c.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.7f);
            default -> {}
        }
        if (c.isApex() && cuts(k)) return;
        if (c.level() instanceof ServerLevel sl && (k == Kind.GORE_SWEEP || k == Kind.DOUBLE_SWIPE || k == Kind.RAKE || k == Kind.REAP || k == Kind.TAIL_SLAM || dev.primordia.core.companion.WeaponRules.MELEE.contains(k))) {
            double yaw = Math.toRadians(c.combat().lockedYaw() + (k == Kind.TAIL_SLAM ? 180 : 0)), d = c.getBbWidth() / 2 + 1;
            sl.sendParticles(Motes.CLAW.type(), c.getX() - Math.sin(yaw) * d, c.getY(0.4), c.getZ() + Math.cos(yaw) * d, 1, 0, 0, 0, 0);
        }
    }

    /** How often its claws have struck: from one side and then the other. */
    private int swipes;

    /** An apex's blows are drawn. */
    private boolean cuts(Kind k) {
        double reach = MoveRules.shape(k).reach();
        switch (k) {
            case GORE_SWEEP -> ApexShow.slash(c, ApexFx.SLASH, Dye.STEEL, reach, 75, -75, 14, 0.4, 1);
            case DOUBLE_SWIPE, RAKE -> {
                int side = ++swipes % 2 == 0 ? 1 : -1;
                ApexShow.slash(c, ApexFx.CLAWS, Dye.STEEL, reach, 60 * side, -60 * side, 28 * side, 0.45, 1.1);
            }
            case REAP -> ApexShow.slash(c, ApexFx.SLASH, Dye.SOUL, reach, 100, -100, 6, 0.4, 2.2);
            case WHIRL -> {
                ApexShow.slash(c, ApexFx.SLASH, Dye.STEEL, reach, -175, 175, 0, 0.3, 1.2);
                ApexShow.once(c, ApexFx.WAVE, ApexShow.ground(c), c.position(), c.getBbWidth() / 2 + 0.6, c.getBbWidth() / 2 + reach, 5, 0, 0, 0.3);
            }
            case SNARE -> ApexShow.slash(c, ApexFx.SLASH, Dye.GREEN, reach, 175, -175, 0, 0.12, 0.8);
            case TAIL_SLAM -> {
                double yaw = Math.toRadians(c.combat().lockedYaw() + 180), d = c.getBbWidth() / 2 + reach * 0.6;
                ApexShow.once(c, ApexFx.SPLASH, ApexShow.ground(c), c.position().add(-Math.sin(yaw) * d, 0, Math.cos(yaw) * d), 1.1, 2.6);
            }
            default -> { return false; }
        }
        return true;
    }

    /**
     * How much of the way to ({@code dx}, {@code dz}) from its feet a stomp's ring runs, up to 1: anything two blocks high
     * stops it.
     */
    double ringTo(double dx, double dz) {
        Vec3 from = c.position().add(0, STOMP_OVER, 0), to = from.add(dx, 0, dz);
        var hit = c.level().clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, c));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? 1 : hit.getLocation().distanceTo(from) / Math.max(1e-4, to.distanceTo(from));
    }

    /** Ground marks while a stomp winds up: a ring of dust where it will land. */
    private void tellMarks() {
        if (c.combat().kind() == Kind.QUAKE) columnCrumbles();
        if (c.combat().kind() == Kind.STOMP) ringMarks();
    }

    private void ringMarks() {
        if (c.tickCount % 3 != 0 || !(c.level() instanceof ServerLevel sl)) return;
        double r = c.getBbWidth() / 2 + MoveRules.shape(Kind.STOMP).reach();
        if (c.isApex()) {
            ApexShow.lasts(c, 15, ApexFx.REACH, ApexShow.ground(c), c.position(), r, 0, 0, 0);
            return;
        }
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI * 2 / 20;
            double far = r * ringTo(Math.cos(a) * r, Math.sin(a) * r);
            sl.sendParticles(Motes.CHARGE.type(), c.getX() + Math.cos(a) * far, c.getY() + 0.1, c.getZ() + Math.sin(a) * far, 1, 0.05, 0, 0.05, 0);
        }
    }

    /** Crumbs fall from the column its target stands on. */
    private void columnCrumbles() {
        LivingEntity t = c.combat().aim();
        if (t == null || c.tickCount % 3 != 0 || !(c.level() instanceof ServerLevel sl) || !onColumn(t)) return;
        var top = t.getOnPos();
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, sl.getBlockState(top)), top.getX() + 0.5, top.getY() + 0.5, top.getZ() + 0.5,
                12, 0.6, 0.3, 0.6, 0.05);
    }

    private void stompDust() {
        if (!(c.level() instanceof ServerLevel sl)) return;
        if (c.isApex()) {
            double body = c.getBbWidth() / 2;
            ApexShow.once(c, ApexFx.WAVE, ApexShow.ground(c), c.position(), body * 0.8, body + MoveRules.shape(Kind.STOMP).reach(), 6, 0, 0, 0.9);
            return;
        }
        var ground = c.getBlockStateOn();
        var dust = new BlockParticleOption(ParticleTypes.BLOCK, ground.isAir() ? Blocks.DIRT.defaultBlockState() : ground);
        double r = c.getBbWidth() / 2 + MoveRules.shape(Kind.STOMP).reach();
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2 / 24;
            double far = r * 0.7 * ringTo(Math.cos(a) * r * 0.7, Math.sin(a) * r * 0.7);
            sl.sendParticles(dust, c.getX() + Math.cos(a) * far, c.getY() + 0.1, c.getZ() + Math.sin(a) * far, 3, 0.2, 0.05, 0.2, 0.1);
        }
    }
}

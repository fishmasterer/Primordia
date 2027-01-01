package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Server side: the Miremother's own moves ({@link ApexMoves}): a tongue that draws in, a leap that comes down in its own
 * shadow, bubbles that drift after whoever it fights, and three croaks that only those up on dry ground get out of. Not saved.
 */
final class MireMoves {
    /** Blocks over the ground its bubbles float. */
    private static final double FLOATS = 0.9;

    /** Numbers its effects, so that a client can tell them apart. */
    private static int made;

    private static final class Bubble {
        final int id = ++made;
        Vec3 at;
        int age;

        Bubble(Vec3 at) { this.at = at; }
    }

    private final CreatureEntity boss;
    /** Whom its tongue holds, for how long it has, and what it has lost meanwhile. */
    @Nullable private LivingEntity held;
    private int holds;
    private double lost;
    /** Ticks since it leapt, or negative; from where to where. */
    private int leap = -1;
    private Vec3 from = Vec3.ZERO, spot = Vec3.ZERO;
    private final List<Bubble> bubbles = new ArrayList<>();
    /** Ticks it has been croaking, or negative. */
    private int croak = -1;

    MireMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case TONGUE -> {
                var caught = boss.partMoves().area(Kind.TONGUE, e -> !boss.getSensing().hasLineOfSight(e), 1);
                held = caught.contains(boss.combat().aim()) ? boss.combat().aim() : caught.isEmpty() ? null : caught.get(0);
                holds = 0;
                lost = 0;
                boss.playSound(PrimordiaSounds.APEX_MIRE_TONGUE.get(), 2, 1);
                if (boss.level() instanceof ServerLevel level) tongue(level);
                if (held == null) boss.combat().strikeDone();
            }
            case FLOP -> {
                leap = 0;
                from = boss.position();
                LivingEntity t = boss.combat().aim();
                spot = t == null ? from : StalkerMoves.ground(boss.level(), t.position());
                Vec3 to = spot.subtract(from).multiply(1, 0, 1);
                if (to.length() > ApexMoves.FLOP_MAX + 2) spot = StalkerMoves.ground(boss.level(), from.add(to.normalize().scale(ApexMoves.FLOP_MAX + 2)).add(0, 1, 0));
                spot = boss.bossUnstick().ring().inside(spot, boss.getBbWidth() / 2);
                if (boss.level() instanceof ServerLevel level) show(level, ApexFx.SPLASH, ++made, from, boss.getBbWidth() * 0.45, boss.getBbWidth() * 0.45 + 1);
                boss.playSound(PrimordiaSounds.LEAP.get(), 1.4f, 0.6f);
            }
            case BUBBLES -> {
                Vec3 mouth = ahead(boss.getBbWidth() / 2 + 0.8);
                double turn = boss.getRandom().nextDouble() * 2 * Math.PI;
                for (int i = 0; i < ApexMoves.BUBBLE_COUNT; i++) {
                    double a = turn + i * 2 * Math.PI / ApexMoves.BUBBLE_COUNT;
                    bubbles.add(new Bubble(mouth.add(Math.cos(a) * 1.3, FLOATS, Math.sin(a) * 1.3)));
                }
                boss.playSound(net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.4f, 0.6f);
                boss.combat().strikeDone();
            }
            case CROAK -> croak = 0;
            default -> { return false; }
        }
        return true;
    }

    /** Whether this is the Miremother herself: every apex carries these moves. */
    @Nullable private Boolean mire;

    /** The water is hers: she swims after whom she fights faster than they walk, and they find their feet in it ({@link Wading}). */
    private void water(ServerLevel level) {
        if (mire == null) mire = "mire".equals(boss.apexBody());
        if (!mire) return;
        LivingEntity aim = boss.combat().aim();
        boss.setSwimPace(aim == null ? 0 : ApexMoves.MIRE_SWIMS);
        if (aim == null || boss.tickCount % 10 != 0) return;
        boss.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, 0); // or she would go round by the mud flats
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.WADE_RANGE, 12, ApexMoves.WADE_RANGE), boss.partMoves()::isFoe)) Wading.keep(e);
    }

    void tick(ServerLevel level) {
        water(level);
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (held != null) {
            if (now == Kind.TONGUE && held.isAlive()) draw(level);
            else letGo();
        }
        if (leap >= 0) {
            if (now == Kind.FLOP) fly(level);
            else leap = -1;
        }
        if (croak >= 0) {
            if (now == Kind.CROAK) croaks(level);
            else croak = -1;
        }
        bubbles.removeIf(b -> over(level, b));
        if (combat.phase() != Phase.TELL || combat.ticksLeft() % ApexFxPayload.EVERY != 0) return;
        double half = boss.getBbWidth() / 2;
        switch (combat.kind()) {
            case TONGUE -> show(level, ApexFx.TONGUE_LINE, boss.getId(), boss.position(), combat.lockedYaw(), half + 0.5, half + ApexMoves.TONGUE_REACH, combat.kind().weight.tell(dev.primordia.core.companion.MoveRules.Tempo.BOSS));
            case CROAK -> show(level, ApexFx.CROAK_EDGE, boss.getId(), boss.position(), half + ApexMoves.croakReach(0));
            case BUBBLES -> show(level, ApexFx.FROTH, boss.getId(), ahead(half + 0.4).add(0, 0.3, 0), 0.9);
            default -> {}
        }
    }

    private static void show(ServerLevel level, ApexFx what, int id, Vec3 at, double... v) { ApexFxPayload.show(level, what, Dye.MUD, id, at, v); }

    /** It lost {@code amount} of its health to {@code source}: enough of that and its tongue lets go. */
    void hurt(DamageSource source, float amount) {
        if (held == null || source.getEntity() == null) return;
        lost += amount * (source.getEntity() == held ? ApexMoves.HELD_SHARE : 1);
        if (lost < boss.getMaxHealth() * ApexMoves.HUG_BREAKS) return;
        held = null;
        boss.combat().stun(ApexMoves.TONGUE_STUN_TICKS);
    }

    /** So many blocks along its aim. */
    private Vec3 ahead(double blocks) {
        double a = Math.toRadians(boss.combat().lockedYaw());
        return boss.position().add(-Math.sin(a) * blocks, 0, Math.cos(a) * blocks);
    }

    // ---- the tongue -----------------------------------------------------------------------------------------

    /** Shows its tongue, out to whom it holds or, if it caught nobody, as far as it goes. */
    private void tongue(ServerLevel level) {
        Vec3 mouth = ahead(boss.getBbWidth() / 2 + 0.2).add(0, boss.getBbHeight() * 0.45, 0), way = ahead(boss.getBbWidth() / 2 + ApexMoves.TONGUE_REACH).add(0, 0.7, 0).subtract(mouth);
        ApexFxPayload.showHeld(level, ApexFx.TONGUE, Dye.MUD, boss.getId(), held == null ? -1 : held.getId(), mouth, way.x, way.y, way.z, 1);
    }

    private void draw(ServerLevel level) {
        LivingEntity e = held;
        holds++;
        boss.combat().aimAgain(e, 20);
        if (holds % 2 == 0) tongue(level);
        Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
        boolean in = to.length() <= (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.4;
        if (!in && holds < ApexMoves.TONGUE_TICKS) {
            AllyMoves.pin(e, 2);
            to = to.normalize().scale(ApexMoves.TONGUE_PULL);
            e.setDeltaMovement(to.x, e.getDeltaMovement().y, to.z);
            e.hurtMarked = true;
            return;
        }
        letGo();
        if (in) {
            e.hurt(boss.damageSources().mobAttack(boss), (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * ApexMoves.GULP));
            boss.playSound(PrimordiaSounds.CRUNCH.get(), 1.2f, 0.6f);
        }
        boss.combat().strikeDone();
    }

    private void letGo() { held = null; }

    // ---- the leap -------------------------------------------------------------------------------------------

    private void fly(ServerLevel level) {
        leap++;
        boss.resetFallDistance();
        double r = boss.getBbWidth() / 2 + ApexMoves.FLOP_RADIUS;
        if (leap % ApexFxPayload.EVERY == 1) show(level, ApexFx.MIRE_SHADOW, boss.getId(), spot, r, boss.combat().lockedYaw(), ApexMoves.FLOP_TICKS);
        if (leap <= ApexMoves.FLOP_TICKS) {
            double u = (double) leap / ApexMoves.FLOP_TICKS;
            Vec3 next = from.lerp(spot, u).add(0, 4 * ApexMoves.FLOP_HEIGHT * u * (1 - u), 0), step = next.subtract(boss.position());
            boss.setDeltaMovement(step);
            boss.hasImpulse = true;
            boss.hurtMarked = true;
            if (leap < ApexMoves.FLOP_TICKS) return;
        }
        leap = -1;
        boss.setDeltaMovement(0, -0.5, 0);
        Vec3 at = boss.position();
        ApexHits.spot(boss, Kind.FLOP, at, r);
        double mud = r + ApexMoves.MUD_REACH;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(mud + 1, 1.5, mud + 1), boss.partMoves()::isFoe))
            if (ApexHits.near(e, at, mud) && !Evade.slips(e)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ApexMoves.MUD_TICKS, 1), boss);
        show(level, ApexFx.SPLASH, ++made, at, r, mud);
        boss.playSound(PrimordiaSounds.APEX_MIRE_FLOP.get(), 2.5f, 1);
        boss.combat().strikeDone();
    }

    // ---- the bubbles ----------------------------------------------------------------------------------------

    /** @return whether it has burst */
    private boolean over(ServerLevel level, Bubble b) {
        b.age++;
        var foes = level.getEntitiesOfClass(LivingEntity.class, new AABB(b.at, b.at).inflate(ApexMoves.BUBBLE_RANGE, 4, ApexMoves.BUBBLE_RANGE), boss.partMoves()::isFoe);
        LivingEntity after = null;
        for (LivingEntity e : foes) {
            double far = far(e, b.at);
            if (e.swinging && far <= ApexMoves.BUBBLE_POPS && e.getLookAngle().dot(b.at.subtract(e.getEyePosition())) > 0) {
                pop(level, b, false);
                return true;
            }
            if (b.age >= ApexMoves.BUBBLE_ARMS_TICKS && far <= ApexMoves.BUBBLE_TOUCH + e.getBbWidth() / 2 && Math.abs(e.getY(0.5) - b.at.y) < 1.5 && !Evade.slips(e)) {
                pop(level, b, true);
                return true;
            }
            if (after == null || far < far(after, b.at)) after = e;
        }
        if (b.age >= ApexMoves.BUBBLE_TICKS) {
            pop(level, b, false);
            return true;
        }
        if (after != null) {
            Vec3 to = after.position().subtract(b.at).multiply(1, 0, 1), next = b.at;
            // They keep out of each other's way, so they come from more than one side.
            if (to.length() > 0.1) next = next.add(to.normalize().scale(ApexMoves.BUBBLE_SPEED));
            for (Bubble o : bubbles) {
                Vec3 off = next.subtract(o.at).multiply(1, 0, 1);
                if (o != b && off.length() < 1.6 && off.length() > 1e-3) next = next.add(off.normalize().scale(0.06));
            }
            next = new Vec3(next.x, next.y + Math.max(-0.1, Math.min(0.1, after.getY() + FLOATS - next.y)), next.z);
            if (level.getBlockState(net.minecraft.core.BlockPos.containing(next)).getCollisionShape(level, net.minecraft.core.BlockPos.containing(next)).isEmpty()) b.at = next;
        }
        if (b.age % 2 == 1) show(level, ApexFx.BUBBLE, b.id, b.at);
        return false;
    }

    private static double far(LivingEntity e, Vec3 at) { return Math.hypot(e.getX() - at.x, e.getZ() - at.z); }

    private void pop(ServerLevel level, Bubble b, boolean harms) {
        if (harms) ApexHits.spot(boss, Kind.BUBBLES, b.at.add(0, -FLOATS, 0), ApexMoves.BUBBLE_RADIUS);
        show(level, ApexFx.POP, b.id, b.at, harms ? 1 : 0);
        level.playSound(null, b.at.x, b.at.y, b.at.z, net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, boss.getSoundSource(), 1.5f, harms ? 0.6f : 1.3f);
    }

    /** How many of its bubbles are about. */
    int bubbles() { return bubbles.size(); }

    // ---- the croaks -----------------------------------------------------------------------------------------

    private void croaks(ServerLevel level) {
        int n = croak++ / ApexMoves.CROAK_EVERY_TICKS;
        double r = boss.getBbWidth() / 2 + ApexMoves.croakReach(n);
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        if (croak % ApexMoves.CROAK_EVERY_TICKS != 0) {
            if (croak % ApexFxPayload.EVERY == 0) show(level, ApexFx.CROAK_EDGE, boss.getId(), boss.position(), r);
            return;
        }
        ApexHits.land(boss, Kind.CROAK, boss.getBoundingBox().inflate(r, 1, r), boss.position(), e -> ApexHits.near(e, boss.position(), r) && !dry(e));
        show(level, ApexFx.CROAK, ++made, boss.position(), boss.getBbWidth() / 2, r);
        boss.playSound(PrimordiaSounds.APEX_MIRE_CROAK.get(), 2.5f, 0.92f + 0.08f * n);
        if (croak < ApexMoves.CROAKS * ApexMoves.CROAK_EVERY_TICKS) return;
        croak = -1;
        boss.combat().strikeDone();
    }

    /** Whether it stands on firm ground well over the mud. A jump doesn't count. */
    private boolean dry(LivingEntity e) { return StalkerMoves.ground(boss.level(), e.position()).y - StalkerMoves.ground(boss.level(), boss.position()).y >= ApexMoves.CROAK_DRY; }
}

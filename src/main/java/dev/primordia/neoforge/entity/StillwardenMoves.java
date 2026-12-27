package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the Stillwarden's own moves ({@link ApexMoves}): legs that come down where its lantern shines, the light
 * itself, a weightless step, and the dark. Everything it is about to do can be seen, since Hush carries no sound. Not saved.
 */
final class StillwardenMoves {
    /** Blocks over its feet the light shines: over a single step, and stopped by anything taller. */
    private static final double LIGHT_HEIGHT = 1.4;

    private final CreatureEntity boss;
    /** Legs still to come down, ticks until the next, and where. */
    private int stabs, untilStab;
    private Vec3 spot = Vec3.ZERO;
    private boolean lit;
    /** Ticks the light has been sweeping, or negative; whom it has touched. */
    private int beam = -1;
    private final Set<LivingEntity> touched = new HashSet<>();
    /** Ticks it has been in the air, or negative; from where to where. */
    private int step = -1;
    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
    private int dark;

    StillwardenMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case STILTS -> {
                if (!lit) choose();
                stabs = ApexMoves.STILT_STABS;
                stab();
                untilStab++; // counted down from this tick on
            }
            case LANTERN -> {
                beam = 0;
                boss.playSound(PrimordiaSounds.APEX_WARDEN_LANTERN.get(), 2, 1);
                touched.clear();
            }
            case DUST_STEP -> {
                step = 0;
                from = boss.position();
                LivingEntity t = boss.combat().aim();
                Vec3 at = t == null ? from : StalkerMoves.ground(boss.level(), t.position());
                Vec3 way = at.subtract(from);
                if (way.horizontalDistance() > ApexMoves.STEP_MAX) at = StalkerMoves.ground(boss.level(), from.add(way.scale(ApexMoves.STEP_MAX / way.horizontalDistance())));
                to = boss.bossUnstick().ring().inside(at, boss.getBbWidth() / 2);
                boss.playSound(PrimordiaSounds.APEX_WARDEN_LANTERN.get(), 1.5f, 1);
            }
            case BLACKOUT -> {
                dark = ApexMoves.DARK_TICKS;
                ApexShow.once(boss, ApexFx.CLOUD, Dye.ASH, boss.position(), 3, 40);
                if (boss.level() instanceof ServerLevel level) for (ServerPlayer p : level.players())
                    if (p.distanceTo(boss) <= ApexMoves.DARK_RANGE && !p.isSpectator()) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, ApexMoves.DARK_TICKS, 0, false, false));
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        boolean tells = combat.phase() == Phase.TELL;
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (dark > 0) dark--;
        if (tells && combat.kind() == Kind.STILTS && combat.ticksLeft() <= ApexMoves.STILT_LIT_TICKS && !lit) choose();
        if (stabs > 0) {
            if (now != Kind.STILTS) stabs = 0;
            else {
                if (untilStab == ApexMoves.STILT_LIT_TICKS) choose();
                if (--untilStab <= 0) stab();
            }
        }
        if (lit && !(tells && combat.kind() == Kind.STILTS) && now != Kind.STILTS) lit = false; // knocked down meanwhile
        if (lit && dark == 0 && boss.tickCount % 2 == 0) ApexShow.lasts(boss, 0, ApexFx.SPOT, Dye.GOLD, spot, ApexMoves.STILT_RADIUS, boss.getBbHeight() + 1.5);
        if (beam >= 0) {
            if (now == Kind.LANTERN) sweep(level);
            else beam = -1;
        }
        if (tells && combat.kind() == Kind.LANTERN && boss.tickCount % 3 == 0) shine(-ApexMoves.BEAM_SWEEP / 2, 0.2);
        if (step >= 0) {
            if (now == Kind.DUST_STEP) floats(level);
            else step = -1;
        }
        if (tells && combat.kind() == Kind.DUST_STEP && boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, Dye.DUST, boss.position(), 1.1);
    }

    // ---- the legs -------------------------------------------------------------------------------------------

    /** Lights the spot the next leg lands on: under whoever it fights, or as near to them as it reaches. */
    private void choose() {
        LivingEntity t = boss.combat().aim();
        double most = boss.getBbWidth() / 2 + ApexMoves.STILT_RANGE;
        Vec3 at = t == null ? boss.position() : t.position(), way = at.subtract(boss.position()).multiply(1, 0, 1);
        if (way.length() > most) at = boss.position().add(way.normalize().scale(most)).add(0, 0.5, 0);
        spot = StalkerMoves.ground(boss.level(), at);
        lit = true;
        if (dark > 0) ApexShow.once(boss, ApexFx.FLASH, Dye.GOLD, spot, ApexMoves.STILT_RADIUS); // one flash, and no more
    }

    private void stab() {
        lit = false;
        ApexHits.spot(boss, Kind.STILTS, spot, ApexMoves.STILT_RADIUS);
        if (boss.level() instanceof ServerLevel level) {
            ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(level, spot), spot, 0.7, 2.2);
            // The leg itself, from its shoulder down to the spot, further than its body shows.
            Vec3 up = boss.position().add(0, boss.getBbHeight() * 0.7, 0).subtract(spot);
            ApexShow.once(boss, ApexFx.DASH, Dye.STEEL, spot, up.x, up.y, up.z);
            level.playSound(null, spot.x, spot.y, spot.z, PrimordiaSounds.APEX_WARDEN_STILT.get(), boss.getSoundSource(), 1.5f, 1);
        }
        if (--stabs > 0 && !boss.combat().parried()) {
            untilStab = ApexMoves.STILT_GAP_TICKS;
            return;
        }
        stabs = 0;
        boss.combat().strikeDone();
    }

    // ---- the light ------------------------------------------------------------------------------------------

    /** How far a line of light this many degrees to the right of its aim runs from its middle, and which way. */
    private Vec3 line(double off) {
        double yaw = Math.toRadians(boss.combat().lockedYaw() + off), far = boss.getBbWidth() / 2 + ApexMoves.BEAM_REACH;
        Vec3 eye = boss.position().add(0, LIGHT_HEIGHT, 0), way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        var hit = boss.level().clip(new ClipContext(eye, eye.add(way.scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return way.scale(hit.getType() == HitResult.Type.MISS ? far : hit.getLocation().distanceTo(eye));
    }

    private void shine(double off, double strong) {
        ApexShow.lasts(boss, 1, ApexFx.BEAM, Dye.GOLD, boss.position(), boss.combat().lockedYaw() + off, boss.getBbWidth() / 2, line(off).length(), LIGHT_HEIGHT, strong);
    }

    private void sweep(ServerLevel level) {
        beam++;
        double off = ApexMoves.BEAM_SWEEP * ((double) beam / ApexMoves.BEAM_TICKS - 0.5);
        shine(off, 1);
        Vec3 line = line(off), way = line.normalize();
        for (LivingEntity e : ApexHits.land(boss, Kind.LANTERN, boss.getBoundingBox().inflate(line.length()), boss.position(), e -> {
            Vec3 d = e.position().subtract(boss.position());
            double along = d.x * way.x + d.z * way.z, side = Math.abs(d.x * way.z - d.z * way.x), half = e.getBbWidth() / 2;
            return !touched.contains(e) && along > 0 && along - half <= line.length() && side <= ApexMoves.BEAM_HALF_WIDTH + half && Math.abs(d.y) <= 2.5;
        })) {
            touched.add(e);
            e.igniteForTicks(ApexMoves.BURN_TICKS);
        }
        if (beam < ApexMoves.BEAM_TICKS) return;
        beam = -1;
        boss.combat().strikeDone();
    }

    // ---- the step -------------------------------------------------------------------------------------------

    private void floats(ServerLevel level) {
        step++;
        boss.resetFallDistance();
        double u = Math.min(1, (double) step / ApexMoves.STEP_TICKS);
        Vec3 next = from.lerp(to, u).add(0, Math.sin(u * Math.PI) * ApexMoves.STEP_HEIGHT, 0);
        Vec3 by = u < 1 ? next.subtract(boss.position()) : new Vec3(0, -0.8, 0);
        boss.setDeltaMovement(by.length() > 1.5 ? by.normalize().scale(1.5) : by);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
        double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.DUST_STEP).reach();
        if (step % 3 == 1) ApexShow.lasts(boss, 2, ApexFx.TARGET, Dye.DUST, to, r, ApexMoves.STEP_TICKS);
        if (step <= ApexMoves.STEP_TICKS / 2 || !boss.onGround() && !boss.isInWater()) return;
        step = -1;
        boss.partMoves().area(Kind.DUST_STEP);
        boss.playSound(PrimordiaSounds.APEX_WARDEN_STEP.get(), 2.5f, 1);
        ApexShow.once(boss, ApexFx.SPLASH, Dye.DUST, boss.position(), r * 0.6, r + 0.5);
        ApexShow.once(boss, ApexFx.WAVE, Dye.DUST, boss.position(), boss.getBbWidth() / 2, r, 7, 0, 0, 0.8);
        boss.combat().strikeDone();
    }
}

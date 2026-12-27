package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the Stillwarden's own moves ({@link ApexMoves}): legs that come down where its lantern shines, the light
 * itself, a weightless step, and the dark. Everything it is about to do can be seen, since Hush carries no sound. Not saved.
 */
final class StillwardenMoves {
    private static final BlockParticleOption DUST = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.LIGHT_GRAY_CONCRETE_POWDER.defaultBlockState());
    private static final BlockParticleOption LEG = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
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
                boss.playSound(PrimordiaSounds.LEAP.get(), 1, 0.6f);
            }
            case BLACKOUT -> {
                dark = ApexMoves.DARK_TICKS;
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
        if (lit && dark == 0) ring(level, ParticleTypes.END_ROD, spot, ApexMoves.STILT_RADIUS, 8);
        if (beam >= 0) {
            if (now == Kind.LANTERN) sweep(level);
            else beam = -1;
        }
        if (tells && combat.kind() == Kind.LANTERN && boss.tickCount % 2 == 0) shine(level, -ApexMoves.BEAM_SWEEP / 2, ParticleTypes.END_ROD, 1.6);
        if (step >= 0) {
            if (now == Kind.DUST_STEP) floats(level);
            else step = -1;
        }
        if (tells && combat.kind() == Kind.DUST_STEP && boss.tickCount % 3 == 0) level.sendParticles(DUST, boss.getX(), boss.getY() + 0.1, boss.getZ(), 6, 0.8, 0.05, 0.8, 0.02);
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
        if (dark > 0 && boss.level() instanceof ServerLevel level) { // one flash, and no more
            level.sendParticles(ParticleTypes.FLASH, spot.x, spot.y + 0.4, spot.z, 1, 0, 0, 0, 0);
            ring(level, ParticleTypes.END_ROD, spot, ApexMoves.STILT_RADIUS, 24);
        }
    }

    private void stab() {
        lit = false;
        ApexHits.spot(boss, Kind.STILTS, spot, ApexMoves.STILT_RADIUS);
        if (boss.level() instanceof ServerLevel level) {
            level.sendParticles(DUST, spot.x, spot.y + 0.1, spot.z, 25, 0.5, 0.1, 0.5, 0.15);
            // The leg itself, from its shoulder down to the spot, further than its body shows.
            Vec3 shoulder = boss.position().add(0, boss.getBbHeight() * 0.7, 0), leg = spot.subtract(shoulder);
            for (double u = 0.25; u <= 1; u += 0.06) level.sendParticles(LEG, shoulder.x + leg.x * u, shoulder.y + leg.y * u, shoulder.z + leg.z * u, 4, 0.08, 0.08, 0.08, 0);
            level.playSound(null, spot.x, spot.y, spot.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 0.8f, 1.2f);
        }
        if (--stabs > 0 && !boss.combat().parried()) {
            untilStab = ApexMoves.STILT_GAP_TICKS;
            return;
        }
        stabs = 0;
        boss.combat().strikeDone();
    }

    private static void ring(ServerLevel level, ParticleOptions p, Vec3 at, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + level.getGameTime() * 0.2;
            level.sendParticles(p, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    // ---- the light ------------------------------------------------------------------------------------------

    /** How far a line of light this many degrees to the right of its aim runs from its middle, and which way. */
    private Vec3 line(double off) {
        double yaw = Math.toRadians(boss.combat().lockedYaw() + off), far = boss.getBbWidth() / 2 + ApexMoves.BEAM_REACH;
        Vec3 eye = boss.position().add(0, LIGHT_HEIGHT, 0), way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        var hit = boss.level().clip(new ClipContext(eye, eye.add(way.scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return way.scale(hit.getType() == HitResult.Type.MISS ? far : hit.getLocation().distanceTo(eye));
    }

    private void shine(ServerLevel level, double off, ParticleOptions p, double every) {
        Vec3 line = line(off);
        double long_ = line.length();
        for (double s = boss.getBbWidth() / 2; s < long_; s += every)
            level.sendParticles(p, boss.getX() + line.x * s / long_, boss.getY() + LIGHT_HEIGHT * 0.6, boss.getZ() + line.z * s / long_, 1, 0.02, 0.05, 0.02, 0);
    }

    private void sweep(ServerLevel level) {
        beam++;
        double off = ApexMoves.BEAM_SWEEP * ((double) beam / ApexMoves.BEAM_TICKS - 0.5);
        shine(level, off, ParticleTypes.END_ROD, 0.7);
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
        if (step % 2 == 0) ring(level, ParticleTypes.END_ROD, to, r, 14);
        if (step <= ApexMoves.STEP_TICKS / 2 || !boss.onGround() && !boss.isInWater()) return;
        step = -1;
        boss.partMoves().area(Kind.DUST_STEP);
        boss.playSound(PrimordiaSounds.STOMP.get(), 1.2f, 0.8f);
        for (int i = 0; i < 36; i++) {
            double a = i * Math.PI / 18;
            for (double q : new double[] {0.5, 1}) level.sendParticles(DUST, boss.getX() + Math.cos(a) * r * q, boss.getY() + 0.15, boss.getZ() + Math.sin(a) * r * q, 2, 0.15, 0.1, 0.15, 0.05);
        }
        boss.combat().strikeDone();
    }
}

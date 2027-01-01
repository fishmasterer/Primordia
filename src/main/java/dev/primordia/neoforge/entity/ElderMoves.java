package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server side: the Tidecrown Elder's own moves ({@link ApexMoves}): a riptide down a line into its mouth, a dive from over
 * whoever it fights, and rings that run out at its own depth. All three are aimed and got out of in the water's three
 * directions: it is fought at any depth ({@link CreatureEntity#dives}). Not saved.
 */
final class ElderMoves {
    private final CreatureEntity boss;
    /** Ticks its riptide has run, or negative, and the way it runs from its mouth. */
    private int rip = -1;
    private Vec3 way = new Vec3(0, 0, 1);
    /** Ticks since it dived, or negative; from where to where, and how far it has risen for it. */
    private int dive = -1;
    private Vec3 from = Vec3.ZERO, spot = Vec3.ZERO;
    private double risen;
    /** Ticks its rings have run, or negative. */
    private int ring = -1;

    ElderMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case RIPTIDE -> {
                rip = 0;
                way = aimed();
                boss.playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 2.5f, 0.6f);
            }
            case CROWN_DIVE -> {
                dive = 0;
                risen = 0;
                from = boss.position();
                LivingEntity t = boss.combat().aim();
                // The ring keeps it in its lair, but not at the top of it: it comes down to whatever depth they are at.
                Vec3 in = t == null ? from : boss.bossUnstick().ring().inside(t.position(), boss.getBbWidth() / 2);
                spot = t == null ? from : new Vec3(in.x, t.getY(), in.z);
                boss.rush().waveSound();
            }
            case TIDE_RING -> ring = 0;
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        Wading.hers(boss, level, "elder", 0);
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (rip >= 0) {
            if (now == Kind.RIPTIDE) draws(level);
            else rip = -1;
        }
        if (dive >= 0) {
            if (now == Kind.CROWN_DIVE) falls(level);
            else dive = -1;
        }
        if (ring >= 0) {
            if (now == Kind.TIDE_RING) rings(level);
            else ring = -1;
        }
        if (combat.phase() == Phase.NONE || combat.phase() == Phase.RECOVERY) levels();
        if (combat.phase() != Phase.TELL) return;
        switch (combat.kind()) {
            case RIPTIDE -> { if (boss.tickCount % 2 == 0) stream(level, aimed(), 0.5); }
            case CROWN_DIVE -> {
                // Up over them first, so that it is seen coming.
                boolean up = risen < ApexMoves.DIVE_RISE && !level.getFluidState(boss.blockPosition().above((int) Math.ceil(boss.getBbHeight()) + 1)).isEmpty();
                boss.setDeltaMovement(boss.getDeltaMovement().multiply(0.5, 0, 0.5).add(0, up ? ApexMoves.DIVE_RISES : 0, 0));
                if (up) risen += ApexMoves.DIVE_RISES;
                LivingEntity t = combat.aim();
                if (t != null && boss.tickCount % 2 == 0) circle(level, ParticleTypes.BUBBLE_COLUMN_UP, t.position().add(0, t.getBbHeight() / 2, 0), boss.getBbWidth() / 2 + ApexMoves.DIVE_RADIUS, 0.5);
            }
            case TIDE_RING -> {
                boss.setDeltaMovement(boss.getDeltaMovement().scale(0.5));
                if (boss.tickCount % 3 == 0) {
                    ApexShow.lasts(boss, 1, ApexFx.REACH, Dye.WATER, middle(), boss.getBbWidth() / 2 + ApexMoves.ringReach(0), 0, 0, 0);
                    circle(level, ParticleTypes.BUBBLE, middle(), boss.getBbWidth() / 2 + ApexMoves.ringReach(0), 0.1);
                }
            }
            default -> {}
        }
    }

    /** Between two moves it comes to the depth of whom it fights, so that they are in the way of its rings. */
    private void levels() {
        LivingEntity t = boss.combat().aim();
        if (t == null || !boss.isUnderWater() && !t.isInWater()) return;
        double dy = t.getY(0.5) - boss.getY(0.5);
        if (Math.abs(dy) < 1 || dy > 0 && !boss.isUnderWater() || !t.isInWater()) return;
        Vec3 v = boss.getDeltaMovement();
        boss.setDeltaMovement(v.x, Math.clamp(dy * 0.1, -ApexMoves.DIVE_RISES, ApexMoves.DIVE_RISES), v.z);
    }

    private Vec3 middle() { return boss.position().add(0, boss.getBbHeight() / 2, 0); }

    /** Its mouth: the front of it, half way up. */
    private Vec3 mouth() {
        double a = Math.toRadians(boss.combat().lockedYaw()), out = boss.getBbWidth() / 2;
        return middle().add(-Math.sin(a) * out, 0, Math.cos(a) * out);
    }

    /** From its mouth to the middle of whom it fights, up and down too; straight ahead of it if it fights nobody. */
    private Vec3 aimed() {
        LivingEntity t = boss.combat().aim();
        double a = Math.toRadians(boss.combat().lockedYaw());
        Vec3 to = t == null ? Vec3.ZERO : t.position().add(0, t.getBbHeight() / 2, 0).subtract(mouth());
        return to.lengthSqr() < 0.01 ? new Vec3(-Math.sin(a), 0, Math.cos(a)) : to.normalize();
    }

    /** Whatever shows in water and in air alike: it can be fought from a sandbar. */
    private ParticleOptions drops() { return boss.isInWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH; }

    // ---- the riptide ----------------------------------------------------------------------------------------

    /** Bubbles all along the line, running in to its mouth, {@code thick} of what they are in the strike. */
    private void stream(ServerLevel level, Vec3 along, double thick) {
        Vec3 m = mouth();
        for (double s = 1; s <= ApexMoves.RIP_REACH; s += 1) {
            Vec3 at = m.add(along.scale(s + (boss.tickCount % 4) * 0.25));
            level.sendParticles(drops(), at.x, at.y, at.z, (int) Math.ceil(6 * thick), ApexMoves.RIP_WIDE * 0.4, ApexMoves.RIP_WIDE * 0.4, ApexMoves.RIP_WIDE * 0.4, 0.02);
            if (thick >= 1) level.sendParticles(ParticleTypes.CURRENT_DOWN, at.x, at.y, at.z, 1, ApexMoves.RIP_WIDE * 0.5, ApexMoves.RIP_WIDE * 0.5, ApexMoves.RIP_WIDE * 0.5, 0);
        }
    }

    /** How far along the line from its mouth {@code e} is, or negative if it is not in it. */
    private double inLine(LivingEntity e) {
        Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(mouth());
        double along = to.dot(way);
        if (along < 0 || along > ApexMoves.RIP_REACH) return -1;
        return to.subtract(way.scale(along)).length() <= ApexMoves.RIP_WIDE + e.getBbWidth() / 2 ? along : -1;
    }

    private void draws(ServerLevel level) {
        rip++;
        boss.setDeltaMovement(boss.getDeltaMovement().scale(0.5));
        if (rip % 2 == 0) stream(level, way, 1);
        AABB all = boss.getBoundingBox().inflate(ApexMoves.RIP_REACH + 2);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, all, boss.partMoves()::isFoe)) {
            if (inLine(e) < 0 || Evade.slips(e)) continue;
            // One braced against it is drawn a third as fast.
            e.setDeltaMovement(way.scale(-ApexMoves.RIP_PULL * (Evade.steady(e) ? 1.0 / 3 : 1)));
            e.hurtMarked = true;
        }
        if (rip < ApexMoves.RIP_TICKS) return;
        rip = -1;
        Vec3 m = mouth();
        double near = ApexMoves.RIP_BITE;
        if (!ApexHits.land(boss, Kind.RIPTIDE, new AABB(m, m).inflate(near + 1), boss.position(), e -> e.position().add(0, e.getBbHeight() / 2, 0).distanceTo(m) <= near + e.getBbWidth() / 2).isEmpty())
            boss.playSound(PrimordiaSounds.CRUNCH.get(), 1.4f, 0.6f);
        boss.combat().strikeDone();
    }

    // ---- the dive -------------------------------------------------------------------------------------------

    private void falls(ServerLevel level) {
        dive++;
        boss.resetFallDistance();
        double r = boss.getBbWidth() / 2 + ApexMoves.DIVE_RADIUS;
        if (dive % 2 == 0) circle(level, ParticleTypes.BUBBLE_COLUMN_UP, spot.add(0, 0.5, 0), r, 1);
        if (dive <= ApexMoves.DIVE_TICKS) {
            // Slow off the mark and fast at the end, as something that falls.
            double u = (double) dive / ApexMoves.DIVE_TICKS;
            Vec3 step = from.lerp(spot, u * u).subtract(boss.position());
            boss.setDeltaMovement(step);
            boss.hasImpulse = true;
            boss.hurtMarked = true;
            if (dive < ApexMoves.DIVE_TICKS) return;
        }
        dive = -1;
        boss.setDeltaMovement(Vec3.ZERO);
        Vec3 at = boss.position();
        ApexHits.land(boss, Kind.CROWN_DIVE, new AABB(at, at).inflate(r + 1, ApexMoves.DIVE_TALL + 1, r + 1), at,
                e -> ApexHits.near(e, at, r) && Math.abs(e.getY(0.5) - boss.getY(0.5)) <= ApexMoves.DIVE_TALL);
        level.sendParticles(drops(), at.x, at.y + boss.getBbHeight() / 2, at.z, 120, r * 0.6, 1, r * 0.6, 0.3);
        if (!boss.isUnderWater()) ApexShow.once(boss, ApexFx.SPLASH, Dye.WATER, at, r, r + 2);
        boss.playSound(PrimordiaSounds.APEX_MIRE_FLOP.get(), 2.5f, 0.8f);
        boss.combat().strikeDone();
        if (!boss.isInWater()) boss.combat().stun(ApexMoves.DIVE_BEACHED_TICKS); // it came down on dry ground, and lies there
    }

    // ---- the rings ------------------------------------------------------------------------------------------

    private void rings(ServerLevel level) {
        int n = ring++ / ApexMoves.RING_EVERY_TICKS;
        double r = boss.getBbWidth() / 2 + ApexMoves.ringReach(n);
        boss.setDeltaMovement(boss.getDeltaMovement().scale(0.5));
        if (ring % ApexMoves.RING_EVERY_TICKS != 0) {
            if (ring % 3 == 0) circle(level, ParticleTypes.BUBBLE, middle(), r, 0.1);
            return;
        }
        Vec3 mid = middle();
        ApexHits.land(boss, Kind.TIDE_RING, boss.getBoundingBox().inflate(r, ApexMoves.RING_TALL, r), boss.position(),
                e -> ApexHits.near(e, mid, r) && Math.abs(e.getY(0.5) - mid.y) <= ApexMoves.RING_TALL + e.getBbHeight() / 2 && !Evade.slips(e));
        ApexShow.once(boss, ApexFx.WAVE, Dye.WATER, mid, boss.getBbWidth() / 2, r, 6, 0, 0, 1);
        circle(level, drops(), mid, r, ApexMoves.RING_TALL * 0.5);
        boss.rush().waveSound();
        if (ring < ApexMoves.RINGS * ApexMoves.RING_EVERY_TICKS) return;
        ring = -1;
        boss.combat().strikeDone();
    }

    /** A circle of them, level, {@code tall} blocks over and under. */
    private static void circle(ServerLevel level, ParticleOptions what, Vec3 mid, double r, double tall) {
        int n = (int) Math.ceil(r * 6);
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            level.sendParticles(what, mid.x + Math.cos(a) * r, mid.y, mid.z + Math.sin(a) * r, 2, 0.1, tall, 0.1, 0.01);
        }
    }
}

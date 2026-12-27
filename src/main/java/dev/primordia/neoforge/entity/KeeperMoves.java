package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the Keeper's own moves ({@link ApexMoves}): blows to a steady beat, a crack of fire that bends once,
 * and steam. After {@link Kind#REFORGE} it makes moves the kits of other apexes run. Not saved.
 */
final class KeeperMoves {
    /** Blocks over the floor the fire's way is checked: it runs over a single step and stops at anything taller. */
    private static final double OVER = 1.3;

    private final CreatureEntity boss;
    /** Blows still to come, and ticks until the next. */
    private int blows, untilBlow;
    /** How far the fire has run, or negative; the last point it reached, its way, and where its crack bends to, once that is chosen. */
    private double run = -1;
    private Vec3 fire = Vec3.ZERO, way = Vec3.ZERO;
    private Vec3 next;
    private final Set<LivingEntity> burnt = new HashSet<>();
    private Vec3 vent = Vec3.ZERO;
    private int steam;

    KeeperMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case HAMMERS -> {
                blows = ApexMoves.HAMMERS;
                blow();
                untilBlow++; // counted down from this tick on
            }
            case FORGE_LINE -> {
                way = ahead();
                fire = boss.position().add(way.scale(boss.getBbWidth() / 2));
                run = 0;
                next = null;
                burnt.clear();
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.8f);
            }
            case QUENCH -> {
                boss.partMoves().area(Kind.QUENCH);
                vent = boss.position();
                steam = ApexMoves.STEAM_TICKS;
                boss.playSound(net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, 1.6f, 0.5f);
                boss.combat().strikeDone();
            }
            case REFORGE -> {
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 1.5f);
                if (boss.level() instanceof ServerLevel level) sparks(level, 30);
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (blows > 0) {
            if (now == Kind.HAMMERS) beat();
            else blows = 0;
        }
        if (run >= 0) {
            if (now == Kind.FORGE_LINE) burns(level);
            else run = -1;
        }
        if (steam > 0) {
            // Thick for as long as it hides anything, then thinning out.
            double r = ApexMoves.STEAM_RADIUS * 0.5;
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, vent.x, vent.y + 1.2, vent.z, steam-- > 25 ? 12 : 3, r, 0.9, r, 0.004);
            level.sendParticles(ParticleTypes.CLOUD, vent.x, vent.y + 1, vent.z, 5, r, 0.8, r, 0.01);
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case HAMMERS, REFORGE -> sparks(level, 3);
            case FORGE_LINE -> {
                double body = boss.getBbWidth() / 2;
                for (double s = body; s <= body + ApexMoves.CRACK_BENDS; s += 0.7) glows(level, boss.position().add(ahead().scale(s)));
            }
            case QUENCH -> {
                double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.QUENCH).reach();
                for (int i = 0; i < 20; i++) {
                    double a = i * Math.PI / 10;
                    level.sendParticles(ParticleTypes.CLOUD, boss.getX() + Math.cos(a) * r, boss.getY() + 0.1, boss.getZ() + Math.sin(a) * r, 1, 0.05, 0, 0.05, 0);
                }
            }
            default -> {}
        }
    }

    private Vec3 ahead() { return way(boss.combat().lockedYaw()); }

    private static Vec3 way(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    private void sparks(ServerLevel level, int n) {
        Vec3 p = boss.position().add(ahead().scale(boss.getBbWidth() / 2 + 0.7));
        level.sendParticles(ParticleTypes.LAVA, p.x, p.y + 0.3, p.z, n, 0.4, 0.2, 0.4, 0);
        level.sendParticles(ParticleTypes.CRIT, p.x, p.y + 0.5, p.z, 2 * n, 0.4, 0.3, 0.4, 0.2);
    }

    // ---- the beat -------------------------------------------------------------------------------------------

    private void blow() {
        boss.partMoves().area(Kind.HAMMERS);
        boss.playSound(net.minecraft.sounds.SoundEvents.ANVIL_LAND, 0.7f, 0.7f);
        if (boss.level() instanceof ServerLevel level) sparks(level, 8);
        if (--blows > 0 && !boss.combat().parried()) {
            untilBlow = boss.phase().now() >= 3 ? ApexMoves.LAST_BEAT_TICKS : ApexMoves.BEAT_TICKS;
            return;
        }
        blows = 0;
        boss.combat().strikeDone();
    }

    /** Between two blows it takes one step after whoever it hammers, then holds its aim as before any other. */
    private void beat() {
        LivingEntity t = boss.combat().aim();
        if (t != null && untilBlow > MoveRules.AIM_LOCK_HEAVY) {
            boss.combat().aimAgain(t, ApexMoves.HAMMER_TURN / (ApexMoves.LAST_BEAT_TICKS - MoveRules.AIM_LOCK_HEAVY));
            Vec3 to = t.position().subtract(boss.position()).multiply(1, 0, 1);
            if (to.length() > (boss.getBbWidth() + t.getBbWidth()) / 2 + 0.8) {
                Vec3 step = to.normalize().scale(0.16);
                boss.setDeltaMovement(step.x, boss.getDeltaMovement().y, step.z);
                boss.hurtMarked = true;
            }
        }
        if (untilBlow == MoveRules.AIM_LOCK_HEAVY) boss.combat().glint();
        if (--untilBlow <= 0) blow();
    }

    // ---- the crack ------------------------------------------------------------------------------------------

    private static void glows(ServerLevel level, Vec3 p) { level.sendParticles(ParticleTypes.SMALL_FLAME, p.x, p.y + 0.08, p.z, 1, 0.05, 0, 0.05, 0); }

    private void burns(ServerLevel level) {
        double far = Math.min(run + ApexMoves.CRACK_SPEED, ApexMoves.CRACK_REACH);
        if (next == null && far >= ApexMoves.CRACK_BENDS - ApexMoves.CRACK_SHOWS) { // the rest of the crack opens
            LivingEntity t = boss.combat().aim();
            Vec3 bend = fire.add(way.scale(ApexMoves.CRACK_BENDS - run));
            double yaw = MoveRules.yawToward(way.x, way.z);
            if (t != null) yaw = MoveRules.turnToward(yaw, MoveRules.yawToward(t.getX() - bend.x, t.getZ() - bend.z), ApexMoves.CRACK_TURN);
            next = way(yaw);
        }
        if (next != null && run < ApexMoves.CRACK_BENDS) {
            Vec3 bend = fire.add(way.scale(ApexMoves.CRACK_BENDS - run));
            if (boss.tickCount % 2 == 0) for (double s = 0; s <= ApexMoves.CRACK_REACH - ApexMoves.CRACK_BENDS; s += 0.6) glows(level, bend.add(next.scale(s)));
        }
        if (far >= ApexMoves.CRACK_BENDS && run < ApexMoves.CRACK_BENDS && next != null) way = next;
        Vec3 to = fire.add(way.scale(far - run)), over = new Vec3(0, OVER, 0);
        boolean wall = level.clip(new ClipContext(fire.add(over), to.add(over), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() != HitResult.Type.MISS;
        if (!wall) {
            fire = to;
            run = far;
            double r = ApexMoves.CRACK_HALF_WIDTH;
            for (LivingEntity e : ApexHits.land(boss, Kind.FORGE_LINE, new AABB(fire, fire).inflate(r + 1, 1, r + 1), boss.position(), e -> !burnt.contains(e) && ApexHits.near(e, fire, r))) {
                burnt.add(e);
                e.igniteForTicks(ApexMoves.BURN_TICKS);
            }
            level.sendParticles(ParticleTypes.FLAME, fire.x, fire.y + 0.3, fire.z, 14, 0.25, 0.4, 0.25, 0.02);
            level.sendParticles(ParticleTypes.LAVA, fire.x, fire.y + 0.1, fire.z, 2, 0.2, 0, 0.2, 0);
        }
        if (!wall && run < ApexMoves.CRACK_REACH) return;
        run = -1;
        boss.combat().strikeDone();
    }
}

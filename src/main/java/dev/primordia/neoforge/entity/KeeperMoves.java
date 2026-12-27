package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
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
    private double nextYaw;
    private final Set<LivingEntity> burnt = new HashSet<>();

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
                ApexShow.once(boss, ApexFx.FIRE_LINE, Dye.FIRE, boss.position(), boss.combat().lockedYaw(), boss.getBbWidth() / 2, boss.getBbWidth() / 2 + clear(fire, way, ApexMoves.CRACK_BENDS), ApexMoves.CRACK_SPEED);
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.8f);
            }
            case QUENCH -> {
                boss.partMoves().area(Kind.QUENCH);
                ApexShow.once(boss, ApexFx.CLOUD, Dye.SNOW, boss.position(), ApexMoves.STEAM_RADIUS * 0.75, ApexMoves.STEAM_TICKS);
                ApexShow.once(boss, ApexFx.WAVE, Dye.WATER, boss.position(), boss.getBbWidth() / 2, boss.getBbWidth() / 2 + MoveRules.shape(Kind.QUENCH).reach(), 6, 0, 0, 1);
                boss.playSound(net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, 1.6f, 0.5f);
                boss.combat().strikeDone();
            }
            case REFORGE -> {
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 1.5f);
                sparks(2.2);
                ApexShow.once(boss, ApexFx.FIRE_RING, Dye.FIRE, boss.position(), boss.getBbWidth() / 2 + 0.6, 0.4, 1.6);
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
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case HAMMERS, REFORGE -> {
                if (boss.tickCount % 6 == 0) sparks(0.6);
            }
            case FORGE_LINE -> {
                double body = boss.getBbWidth() / 2;
                ApexShow.lasts(boss, 0, ApexFx.CRACK, Dye.FIRE, boss.position(), combat.lockedYaw(), body, body + ApexMoves.CRACK_BENDS, 1.1);
            }
            case QUENCH -> ApexShow.lasts(boss, 1, ApexFx.REACH, Dye.WATER, boss.position(), boss.getBbWidth() / 2 + MoveRules.shape(Kind.QUENCH).reach(), 0, 0, 0);
            default -> {}
        }
    }

    private Vec3 ahead() { return way(boss.combat().lockedYaw()); }

    private static Vec3 way(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    private void sparks(double size) {
        ApexShow.once(boss, ApexFx.SPARKS, Dye.FIRE, boss.position().add(ahead().scale(boss.getBbWidth() / 2 + 0.7)), size);
    }

    // ---- the beat -------------------------------------------------------------------------------------------

    private void blow() {
        boss.partMoves().area(Kind.HAMMERS);
        boss.playSound(net.minecraft.sounds.SoundEvents.ANVIL_LAND, 0.7f, 0.7f);
        sparks(1.6);
        ApexShow.once(boss, ApexFx.WAVE, Dye.MAGMA, boss.position(), boss.getBbWidth() / 2, boss.getBbWidth() / 2 + MoveRules.shape(Kind.HAMMERS).reach(), 5, boss.combat().lockedYaw(), MoveRules.shape(Kind.HAMMERS).angle(), 0.7);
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

    /** How far this way the fire can run from here, at most so far. */
    private double clear(Vec3 at, Vec3 to, double far) {
        Vec3 eye = at.add(0, OVER, 0);
        var hit = boss.level().clip(new ClipContext(eye, eye.add(to.scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.MISS ? far : hit.getLocation().distanceTo(eye);
    }

    private void burns(ServerLevel level) {
        double far = Math.min(run + ApexMoves.CRACK_SPEED, ApexMoves.CRACK_REACH);
        if (next == null && far >= ApexMoves.CRACK_BENDS - ApexMoves.CRACK_SHOWS) { // the rest of the crack opens
            LivingEntity t = boss.combat().aim();
            Vec3 bend = fire.add(way.scale(ApexMoves.CRACK_BENDS - run));
            double yaw = MoveRules.yawToward(way.x, way.z);
            if (t != null) yaw = MoveRules.turnToward(yaw, MoveRules.yawToward(t.getX() - bend.x, t.getZ() - bend.z), ApexMoves.CRACK_TURN);
            next = way(yaw);
            nextYaw = yaw;
        }
        if (next != null && run < ApexMoves.CRACK_BENDS) {
            Vec3 bend = fire.add(way.scale(ApexMoves.CRACK_BENDS - run));
            if (boss.tickCount % 3 == 0) ApexShow.lasts(boss, 2, ApexFx.CRACK, Dye.FIRE, bend, nextYaw, 0, ApexMoves.CRACK_REACH - ApexMoves.CRACK_BENDS, 1.1);
        }
        if (far >= ApexMoves.CRACK_BENDS && run < ApexMoves.CRACK_BENDS && next != null) {
            way = next;
            Vec3 bend = fire;
            ApexShow.once(boss, ApexFx.FIRE_LINE, Dye.FIRE, bend, nextYaw, 0, clear(bend, way, ApexMoves.CRACK_REACH - ApexMoves.CRACK_BENDS), ApexMoves.CRACK_SPEED);
        }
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
        }
        if (!wall && run < ApexMoves.CRACK_REACH) return;
        run = -1;
        boss.combat().strikeDone();
    }
}

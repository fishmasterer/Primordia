package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Server side: the Vinefang Stalker's own moves ({@link ApexMoves}): it falls out of the trees, roots with its tail,
 * slashes from three sides, and fades into the leaves before it ambushes. Not saved.
 */
final class StalkerMoves {
    private final CreatureEntity boss;
    /** Ticks since it leapt up for a drop, or negative for none; the spot it will come down on. */
    private int drop = -1;
    private Vec3 spot = Vec3.ZERO;
    /** Slashes still to come, and ticks until the next. */
    private int rakes, untilRake;
    /** Which side it goes round to, 1 or -1. */
    private int side = 1;
    /** Ticks it has been going round in the leaves, or negative. */
    private int fade = -1;
    private boolean hidden;

    StalkerMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case DROP -> {
                drop = 0;
                LivingEntity t = boss.combat().aim();
                spot = t == null ? boss.position() : t.position();
                boss.playSound(PrimordiaSounds.LEAP.get(), 1.4f, 0.8f);
            }
            case SNARE -> {
                for (LivingEntity e : boss.partMoves().area(Kind.SNARE)) {
                    AllyMoves.pin(e, ApexMoves.SNARE_TICKS);
                    ApexShow.once(boss, ApexFx.SNARE, Dye.VINE, ground(boss.level(), e.position()), ApexMoves.SNARE_TICKS, e.getBbWidth());
                }
                boss.combat().strikeDone();
            }
            case RAKE -> {
                rakes = ApexMoves.RAKES;
                side = boss.getRandom().nextBoolean() ? 1 : -1;
                rake();
                untilRake++; // counted down from this tick on
            }
            case FADE -> {
                fade = 0;
                side = boss.getRandom().nextBoolean() ? 1 : -1;
                hide(true);
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (drop >= 0) {
            if (now == Kind.DROP) drop(level);
            else drop = -1;
        }
        if (rakes > 0) {
            if (now == Kind.RAKE) rakeTick();
            else rakes = 0;
        }
        if (fade >= 0) {
            if (now == Kind.FADE) goRound();
            else fade = -1;
        }
        // In its ambush it stays in the leaves through each wind-up, and bursts out as it leaps.
        boolean stalks = now == Kind.FADE || combat.phase() == Phase.TELL && combat.kind() == Kind.POUNCE && boss.brain().ambushes();
        if (now != Kind.DROP && stalks != hidden) hide(stalks);
        if (hidden && now != Kind.DROP) eyes();
        if (combat.phase() == Phase.TELL && (combat.kind() == Kind.DROP || combat.kind() == Kind.FADE) && boss.tickCount % 6 == 0)
            leaves(boss.position(), 0.8);
    }

    /** A hit while it is hiding finds it. */
    void hurt(DamageSource source) {
        if (!hidden || drop >= 0 || source.getEntity() == null) return;
        hide(false);
        fade = -1;
        boss.combat().stun(ApexMoves.FOUND_TICKS);
    }

    private void hide(boolean on) {
        hidden = on;
        boss.setInvisible(on);
        leaves(boss.position(), 1.6);
        boss.playSound(PrimordiaSounds.SWING.get(), 0.8f, 0.6f);
    }

    // ---- the drop -------------------------------------------------------------------------------------------

    private void drop(ServerLevel level) {
        drop++;
        boss.resetFallDistance();
        if (drop <= ApexMoves.DROP_FALLS) {
            if (drop == 1) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 1.2);
            if (drop == ApexMoves.DROP_HIDDEN) hide(true);
            boolean up = drop <= ApexMoves.DROP_HIDDEN + 2;
            move(0, up ? ApexMoves.DROP_HEIGHT / (ApexMoves.DROP_HIDDEN + 2) : 0, 0);
            LivingEntity t = boss.combat().aim();
            if (drop <= ApexMoves.DROP_AIMED && t != null && t.isAlive()) spot = ground(level, t.position());
            if (drop > ApexMoves.DROP_HIDDEN && drop % 2 == 1) falling();
            if (drop < ApexMoves.DROP_FALLS) return;
            Vec3 from = above(level);
            if (from != null) boss.moveTo(from.x, from.y, from.z, boss.getYRot(), 0);
            hide(false);
        }
        move(0, -1.4, 0);
        if (drop <= ApexMoves.DROP_FALLS + 1 || !boss.onGround() && !boss.isInWater()) return;
        drop = -1;
        boss.partMoves().area(Kind.DROP);
        double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.DROP).reach();
        ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), boss.position(), r * 0.7, r + 0.8);
        leaves(boss.position(), 2.2);
        boss.combat().strikeDone();
    }

    /** The first firm ground at or a few blocks under {@code at}: they may be in the middle of a jump. */
    static Vec3 ground(net.minecraft.world.level.Level level, Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        for (int down = 0; down < 6; down++) {
            BlockPos under = p.below(down + 1);
            var shape = level.getBlockState(under).getCollisionShape(level, under);
            if (!shape.isEmpty()) return new Vec3(at.x, under.getY() + shape.max(net.minecraft.core.Direction.Axis.Y), at.z);
        }
        return at;
    }

    /** As high over its spot as it fits with nothing in between, or null if it doesn't fit there at all: then it comes down where it is. */
    @Nullable
    private Vec3 above(ServerLevel level) {
        Vec3 best = null;
        for (double up = 0.05; up <= ApexMoves.DROP_HEIGHT; up += 1) {
            Vec3 at = spot.add(0, up, 0);
            if (!level.noCollision(boss, boss.getDimensions(boss.getPose()).makeBoundingBox(at))) break;
            best = at;
        }
        return best;
    }

    /** Leaves whirl round all of where it will land, and its shadow grows on it. */
    private void falling() {
        double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.DROP).reach();
        ApexShow.lasts(boss, 0, ApexFx.TARGET, Dye.EARTH, spot, r, ApexMoves.DROP_FALLS - ApexMoves.DROP_HIDDEN + 2);
        ApexShow.lasts(boss, 1, ApexFx.LEAF_RING, Dye.LEAF, spot, r, 2.6);
    }

    private void leaves(Vec3 at, double size) { ApexShow.once(boss, ApexFx.LEAF_BURST, Dye.LEAF, at.add(0, 0.3, 0), size); }

    private void move(double x, double y, double z) {
        boss.setDeltaMovement(x, y, z);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
    }

    // ---- the rake -------------------------------------------------------------------------------------------

    private void rake() {
        boss.partMoves().area(Kind.RAKE);
        if (--rakes > 0 && !boss.combat().parried()) {
            untilRake = ApexMoves.RAKE_GAP_TICKS;
            return;
        }
        rakes = 0;
        boss.combat().strikeDone();
    }

    /** Between two slashes it slips round to the other side, then holds its aim as before any other light blow. */
    private void rakeTick() {
        LivingEntity t = boss.combat().aim();
        if (t != null && untilRake > MoveRules.AIM_LOCK_LIGHT) {
            Vec3 to = t.position().subtract(boss.position()).multiply(1, 0, 1);
            double far = to.length(), near = boss.getBbWidth() / 2 + t.getBbWidth() / 2 + 0.8;
            if (far > 1e-3) {
                Vec3 ahead = to.scale(1 / far);
                double in = Math.max(-0.2, Math.min(0.3, far - near));
                boss.setDeltaMovement(ahead.x * in - ahead.z * 0.34 * side, boss.getDeltaMovement().y, ahead.z * in + ahead.x * 0.34 * side);
                boss.hurtMarked = true;
            }
            boss.combat().aimAgain(t, ApexMoves.RAKE_TURN / (ApexMoves.RAKE_GAP_TICKS - MoveRules.AIM_LOCK_LIGHT));
        }
        if (untilRake == MoveRules.AIM_LOCK_LIGHT) boss.combat().glint();
        if (--untilRake > 0) return;
        side = -side;
        rake();
    }

    // ---- the ambush -----------------------------------------------------------------------------------------

    private void goRound() {
        LivingEntity t = boss.combat().aim();
        if (++fade >= ApexMoves.FADE_TICKS || t == null) {
            fade = -1;
            boss.combat().strikeDone();
            return;
        }
        Vec3 out = boss.position().subtract(t.position()).multiply(1, 0, 1);
        double far = Math.max(1e-3, out.length());
        out = out.scale(1 / far);
        double away = Math.max(-0.3, Math.min(0.3, ApexMoves.AMBUSH_ROUND - far));
        boss.setDeltaMovement(out.x * away - out.z * 0.36 * side, boss.getDeltaMovement().y, out.z * away + out.x * 0.36 * side);
        boss.hurtMarked = true;
        boss.combat().aimAgain(t, 30);
    }

    /** Two eyes, and now and then a leaf that moves. */
    private void eyes() {
        double yaw = Math.toRadians(boss.combat().lockedYaw()), r = boss.getBbWidth() * 0.6;
        if (boss.tickCount % 2 == 0) ApexShow.lasts(boss, 2, ApexFx.EYES, Dye.GOLD, boss.position().add(-Math.sin(yaw) * r, boss.getBbHeight() * 0.7, Math.cos(yaw) * r));
        if (boss.tickCount % 7 == 0) leaves(boss.position(), 0.5);
    }
}

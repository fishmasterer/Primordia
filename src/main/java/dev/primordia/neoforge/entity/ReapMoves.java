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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Server side: Goldenreap's own moves ({@link ApexMoves}): a snap of a scythe, three cuts from side to side as it steps
 * forward, a hop over whoever it fights, and a stillness in which the first to move is struck. Not saved.
 */
final class ReapMoves {
    private final CreatureEntity boss;
    /** Ticks since its first cut, or negative, and which side that was, 1 or -1. */
    private int mow = -1, side = 1;
    /** Ticks since it hopped, or negative; from where to where. */
    private int hop = -1;
    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
    /** Ticks it has been still, or negative; whom it watches, and where they stopped. */
    private int still = -1;
    private final Map<LivingEntity, Vec3> watched = new HashMap<>();

    ReapMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case SCYTHE -> {
                boss.partMoves().area(Kind.SCYTHE);
                ApexShow.slash(boss, ApexFx.SLASH, Dye.GOLD, MoveRules.shape(Kind.SCYTHE).reach(), 120, -30, 90, 0.4, 1);
                boss.playSound(PrimordiaSounds.APEX_MANTIS_SCYTHE.get(), 2, 1);
                boss.combat().strikeDone();
            }
            case MOW -> {
                mow = 0;
                side = 1;
                cut();
            }
            case HUSK -> {
                hop = 0;
                from = boss.position();
                to = landing();
                boss.playSound(PrimordiaSounds.APEX_MANTIS_LEAP.get(), 2, 1);
                straw(from, 2);
            }
            case STILLNESS -> {
                still = 0;
                watched.clear();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (mow >= 0) {
            if (now == Kind.MOW) mows();
            else mow = -1;
        }
        if (hop >= 0) {
            if (now == Kind.HUSK) hops(level);
            else hop = -1;
        }
        if (still >= 0) {
            if (now == Kind.STILLNESS) watches(level);
            else still = -1;
        }
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.STILLNESS && boss.tickCount % 3 == 0) stirs(0.5);
    }

    private void straw(Vec3 at, double size) { ApexShow.once(boss, ApexFx.LEAF_BURST, Dye.STRAW, at.add(0, 0.3, 0), size); }

    /** Straw turns round it slowly, the only thing that moves. */
    private void stirs(double high) { ApexShow.lasts(boss, 0, ApexFx.LEAF_RING, Dye.STRAW, boss.position(), boss.getBbWidth() / 2 + 1.2, high); }

    private Vec3 ahead() {
        double a = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    // ---- the mowing -----------------------------------------------------------------------------------------

    /** Cuts everyone on one side of its middle. Straight ahead of it both cuts meet. */
    private void cut() {
        Vec3 way = ahead();
        boss.partMoves().area(Kind.MOW, e -> {
            Vec3 d = e.position().subtract(boss.position());
            return (d.z * way.x - d.x * way.z) * side < -e.getBbWidth() / 2;
        });
        ApexShow.slash(boss, ApexFx.SLASH, Dye.GOLD, MoveRules.shape(Kind.MOW).reach(), -105 * side, 20 * side, 6 * side, 0.3, 1.1);
        straw(boss.position().add(way.scale(boss.getBbWidth() / 2 + 1)), 1.2);
        boss.playSound(PrimordiaSounds.APEX_MANTIS_MOW.get(), 2, 1);
        side = -side;
    }

    private void mows() {
        mow++;
        Vec3 pace = ahead().scale(ApexMoves.MOW_SPEED), next = boss.position().add(pace.scale(4));
        boolean stop = boss.combat().parried();
        if (!stop && !boss.bossUnstick().ring().outside(next.x, next.z)) {
            boss.setDeltaMovement(pace.x, boss.getDeltaMovement().y, pace.z);
            boss.hasImpulse = true;
        }
        if (!stop && mow % ApexMoves.CUT_EVERY_TICKS == 0) cut();
        if (!stop && mow < (ApexMoves.CUTS - 1) * ApexMoves.CUT_EVERY_TICKS) return;
        mow = -1;
        boss.combat().strikeDone();
    }

    // ---- the hop --------------------------------------------------------------------------------------------

    /** Past whoever it aims at, as far as its body fits; otherwise where it is. */
    private Vec3 landing() {
        LivingEntity t = boss.combat().aim();
        if (t == null) return from;
        Vec3 over = t.position().subtract(from).multiply(1, 0, 1);
        over = over.lengthSqr() < 1e-4 ? ahead() : over.normalize();
        double past = boss.getBbWidth() / 2 + t.getBbWidth() / 2 + ApexMoves.HOP_PAST;
        for (double s = past; s > -past - 1; s -= 1) {
            Vec3 at = boss.bossUnstick().ring().inside(StalkerMoves.ground(boss.level(), t.position().add(over.scale(s)).add(0, 0.5, 0)), boss.getBbWidth() / 2);
            if (Math.abs(at.y - from.y) < 3 && boss.level().noCollision(boss, boss.getDimensions(boss.getPose()).makeBoundingBox(at.add(0, 0.05, 0)))) return at;
        }
        return from;
    }

    private void hops(ServerLevel level) {
        hop++;
        boss.resetFallDistance();
        if (hop <= ApexMoves.HOP_TICKS) {
            double u = (double) hop / ApexMoves.HOP_TICKS;
            boss.setDeltaMovement(from.lerp(to, u).add(0, 4 * ApexMoves.HOP_HEIGHT * u * (1 - u), 0).subtract(boss.position()));
            boss.hasImpulse = true;
            boss.hurtMarked = true;
            if (hop % 5 == 0) straw(boss.position(), 0.6);
            return;
        }
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        LivingEntity t = boss.combat().aim();
        if (t != null) boss.combat().aimAgain(t, 30);
        double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.HUSK).reach();
        if (hop == ApexMoves.HOP_TICKS + 1) straw(boss.position(), 2);
        if (hop % 3 == 0) {
            ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), r, 0, 0, 0);
            ApexShow.lasts(boss, 0, ApexFx.LEAF_RING, Dye.STRAW, boss.position(), r * 0.8, 1.8);
        }
        if (hop < ApexMoves.HOP_TICKS + ApexMoves.CHAFF_TICKS) return;
        hop = -1;
        ApexHits.land(boss, Kind.HUSK, boss.getBoundingBox().inflate(r, 0.5, r), boss.position(), e -> ApexHits.near(e, boss.position(), r));
        ApexShow.slash(boss, ApexFx.SLASH, Dye.GOLD, r - boss.getBbWidth() / 2, 170, -170, 0, 0.35, 1.2);
        boss.playSound(PrimordiaSounds.APEX_MANTIS_MOW.get(), 2, 0.9f);
        boss.combat().strikeDone();
    }

    // ---- the stillness --------------------------------------------------------------------------------------

    private void watches(ServerLevel level) {
        still++;
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        if (still % 3 == 0) stirs(0.3);
        if (still < ApexMoves.STILL_GRACE_TICKS) return;
        if (still == ApexMoves.STILL_GRACE_TICKS) {
            double r = boss.getBbWidth() / 2 + ApexMoves.STILL_REACH;
            // Its players, since a pack doesn't know to stand still; without one near, whoever it is after.
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, boss.getBoundingBox().inflate(r, 4, r), boss.partMoves()::isFoe)) watched.put(p, p.position());
            LivingEntity t = boss.combat().aim();
            if (watched.isEmpty() && t != null) watched.put(t, t.position());
        }
        for (var w : watched.entrySet()) {
            LivingEntity e = w.getKey();
            if (!e.isAlive() || e.level() != level) continue;
            Vec3 at = w.getValue();
            if (still % 3 == 0) dev.primordia.neoforge.network.ApexFxPayload.show(level, ApexFx.WATCHED, Dye.GOLD, e.getId(), at);
            if (Math.hypot(e.getX() - at.x, e.getZ() - at.z) <= ApexMoves.STILL_MOVED) continue;
            strike(level, e);
            return;
        }
        if (still < ApexMoves.STILL_TICKS) return;
        still = -1;
        boss.combat().stun(ApexMoves.STILL_STUN_TICKS);
    }

    /** It is beside {@code e} at once, if there is room, and cuts. */
    private void strike(ServerLevel level, LivingEntity e) {
        still = -1;
        Vec3 off = boss.position().subtract(e.position()).multiply(1, 0, 1), was = boss.position();
        double near = (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.6;
        if (off.length() > near) {
            Vec3 at = StalkerMoves.ground(level, e.position().add(off.normalize().scale(near)).add(0, 0.5, 0));
            if (level.noCollision(boss, boss.getDimensions(boss.getPose()).makeBoundingBox(at.add(0, 0.05, 0)))) boss.moveTo(at.x, at.y, at.z, boss.getYRot(), 0);
        }
        boss.combat().aimAgain(e, 360);
        Vec3 back = was.subtract(boss.position());
        ApexShow.once(boss, ApexFx.DASH, Dye.GOLD, boss.position(), back.x, back.y, back.z);
        ApexShow.slash(boss, ApexFx.SLASH, Dye.GOLD, MoveRules.shape(Kind.SCYTHE).reach(), -90, 90, 25, 0.45, 1.3);
        straw(was, 1.4);
        ApexHits.land(boss, Kind.STILLNESS, e.getBoundingBox().inflate(0.5), boss.position(), x -> x == e);
        boss.playSound(PrimordiaSounds.APEX_MANTIS_SCYTHE.get(), 2.5f, 0.85f);
        boss.combat().strikeDone();
    }
}

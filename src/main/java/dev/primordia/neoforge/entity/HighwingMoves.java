package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Server side: Highwing's own moves on the ground ({@link ApexMoves}): gusts from its wings, and a fan of feathers that
 * comes back to it. {@link ApexRush} has its dive. Not saved.
 */
final class HighwingMoves {
    /** Blocks over the ground wind and feathers go: over a single step, and stopped by anything taller. */
    private static final double HEIGHT = 1.2;
    /** Ticks a feather goes one way. */
    private static final int FLIES = (int) Math.ceil(ApexMoves.FEATHER_REACH / ApexMoves.FEATHER_SPEED);

    private final CreatureEntity boss;
    /** Gusts still to come, and ticks until the next. */
    private int gusts, untilGust;
    /** Ticks the feathers have been out, or negative; where each of them would stick, and from where. */
    private int out = -1;
    private Vec3 from = Vec3.ZERO;
    private final List<Vec3> ends = new ArrayList<>();
    /** Whom they have cut this way. */
    private final Set<LivingEntity> cut = new HashSet<>();

    HighwingMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case GALE -> {
                gusts = ApexMoves.GUSTS;
                gust();
                untilGust++; // counted down from this tick on
            }
            case FEATHERS -> {
                out = 0;
                from = boss.position().add(0, HEIGHT, 0);
                ends.clear();
                cut.clear();
                double body = boss.getBbWidth() / 2;
                for (int i = 0; i < ApexMoves.FEATHERS; i++) {
                    Vec3 end = reaches(boss.combat().lockedYaw() + ApexMoves.FEATHER_FAN * ((double) i / (ApexMoves.FEATHERS - 1) - 0.5), body + ApexMoves.FEATHER_REACH);
                    ends.add(end);
                    Vec3 start = from.add(end.subtract(from).normalize().scale(body)), to = end.subtract(start);
                    ApexShow.once(boss, ApexFx.PLUME, Dye.FEATHER, start, to.x, to.y, to.z, Math.max(1, to.horizontalDistance() / ApexMoves.FEATHER_SPEED),
                            2 * (FLIES - to.horizontalDistance() / ApexMoves.FEATHER_SPEED) + ApexMoves.FEATHER_STICKS_TICKS);
                }
                boss.playSound(PrimordiaSounds.APEX_HIGHWING_FEATHERS.get(), 2, 1);
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (gusts > 0) {
            if (now != Kind.GALE) gusts = 0;
            else if (--untilGust <= 0) gust();
        }
        if (out >= 0) {
            if (now == Kind.FEATHERS) fly();
            else out = -1;
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        double body = boss.getBbWidth() / 2;
        if (combat.kind() == Kind.FEATHERS) for (int i = 0; i < ApexMoves.FEATHERS; i++)
            ApexShow.lasts(boss, 1 + i, ApexFx.LANE, Dye.GOLD, boss.position(), combat.lockedYaw() + ApexMoves.FEATHER_FAN * ((double) i / (ApexMoves.FEATHERS - 1) - 0.5), body + 0.3, body + 4, 0.28);
        if (combat.kind() == Kind.GALE) {
            double angle = MoveRules.shape(Kind.GALE).angle();
            ApexShow.lasts(boss, 1, ApexFx.REACH, ApexShow.ground(boss), boss.position(), body + ApexMoves.GALE_REACH, combat.lockedYaw(), angle, 0);
            ApexShow.lasts(boss, 2, ApexFx.DRAWS, Dye.STEEL, boss.position(), combat.lockedYaw(), body + 5, angle);
        }
    }

    private static Vec3 way(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    /** Where something thrown this way ends, at most this far off: at a wall if there is one. */
    private Vec3 reaches(double yaw, double far) {
        Vec3 eye = boss.position().add(0, HEIGHT, 0), to = eye.add(way(yaw).scale(far));
        var hit = boss.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
    }

    // ---- the gale -------------------------------------------------------------------------------------------

    /** Whether something solid stands between it and {@code e}. */
    private boolean sheltered(LivingEntity e) {
        Vec3 eye = boss.position().add(0, HEIGHT, 0);
        return boss.level().clip(new ClipContext(eye, e.position().add(0, HEIGHT, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() != HitResult.Type.MISS;
    }

    private void gust() {
        double body = boss.getBbWidth() / 2, r = ApexMoves.GALE_REACH;
        for (LivingEntity e : ApexHits.land(boss, Kind.GALE, boss.getBoundingBox().inflate(r + 1, 1.5, r + 1), boss.position(),
                e -> MoveRules.hits(Kind.GALE, boss.combat().lockedYaw(), e.getX() - boss.getX(), e.getZ() - boss.getZ(), e.getY() - boss.getY(), body, e.getBbWidth() / 2, e.onGround()) && !sheltered(e)))
            BossPhase.shove(e, boss.position(), e instanceof ServerPlayer p && Evade.isBracing(p) ? ApexMoves.GUST_STEADY : ApexMoves.GUST_PUSH);
        boss.playSound(PrimordiaSounds.APEX_HIGHWING_GALE.get(), 2.5f, 1);
        ApexShow.once(boss, ApexFx.GUST, Dye.STEEL, boss.position(), boss.combat().lockedYaw(), body, body + r, MoveRules.shape(Kind.GALE).angle());
        if (--gusts > 0 && !boss.combat().parried()) {
            untilGust = ApexMoves.GUST_GAP_TICKS;
            return;
        }
        gusts = 0;
        boss.combat().strikeDone();
    }

    // ---- the feathers ---------------------------------------------------------------------------------------

    private void fly() {
        int flies = FLIES, back = flies + ApexMoves.FEATHER_STICKS_TICKS;
        out++;
        boolean home = out > back;
        if (out > flies && !home) { // in the ground, trembling before they go back
            if (out == back) {
                cut.clear();
                boss.playSound(PrimordiaSounds.APEX_HIGHWING_FEATHERS.get(), 2, 1.15f);
            }
            return;
        }
        // Each as far along its own way as it has had time for; one that met a wall waits there.
        double gone = (home ? flies - (out - back) : out) * ApexMoves.FEATHER_SPEED + boss.getBbWidth() / 2;
        List<Vec3> now = new ArrayList<>();
        for (Vec3 end : ends) {
            Vec3 way = end.subtract(from);
            now.add(way.length() <= gone ? end : from.add(way.normalize().scale(gone)));
        }
        double r = boss.getBbWidth() / 2 + ApexMoves.FEATHER_REACH + 1;
        cut.addAll(ApexHits.land(boss, Kind.FEATHERS, new AABB(from, from).inflate(r, 1.5, r), from,
                e -> !cut.contains(e) && now.stream().anyMatch(p -> ApexHits.near(e, p, ApexMoves.FEATHER_WIDE + ApexMoves.FEATHER_SPEED / 2) && p.y > e.getY() - 0.2 && p.y < e.getY() + e.getBbHeight() + 0.3)));
        if (home && gone <= boss.getBbWidth() / 2 + ApexMoves.FEATHER_SPEED / 2) {
            out = -1;
            boss.combat().strikeDone();
        }
    }
}

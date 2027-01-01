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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Server side: the Screeback's own moves ({@link ApexMoves}): a ball that rolls twice, a fan of slates that leaves gaps in its back,
 * two claws straight down, and a wave of rocks that a boulder stops. A boulder also stops the ball, and cracks it. Not saved.
 */
final class ScreeMoves {
    /** It minds no wall for its first few ticks, or it could never start beside one. */
    private static final int GRACE = 3;
    /** This near to its ring a wall is the ring's, and it bounces off it. */
    private static final double EDGE = 2.5;

    private final CreatureEntity boss;
    /** Ticks it has rolled this way, or that it has been coming round again if it turns; negative for none. */
    private int roll = -1;
    private boolean turns, again, hidden;
    /** Whom this roll, these slates or this wave has met. */
    private final Set<LivingEntity> met = new HashSet<>();
    /** How far its slates have flown and its rocks have rolled past its body, or negative; and from where. */
    private double slates = -1, slide = -1;
    private Vec3 from = Vec3.ZERO;
    private final List<Vec3> ways = new ArrayList<>();
    /** Until when there are gaps in its back. */
    private int gapsUntil;

    ScreeMoves(CreatureEntity boss) { this.boss = boss; }

    /** Whether there are gaps between its slates, or cracks in them. */
    /** Whether it is a ball in the air, on its way to new ground. */
    private boolean carried;

    void carried(boolean on) {
        carried = on;
        if (on && !hidden) hide(true);
    }

    boolean gaps() { return boss.tickCount < gapsUntil; }

    boolean strikes(Kind k) {
        double body = boss.getBbWidth() / 2;
        switch (k) {
            case ROLL_UP -> {
                roll = 0;
                turns = again = false;
                met.clear();
                hide(true);
                boss.playSound(PrimordiaSounds.APEX_SCREE_ROLL.get(), 2, 1);
            }
            case SLATES -> {
                slates = 0;
                met.clear();
                ways.clear();
                from = boss.position();
                for (int i = 0; i < ApexMoves.SLATE_COUNT; i++) {
                    Vec3 way = way(boss.combat().lockedYaw() + fan(i));
                    ways.add(way);
                    double far = ApexMoves.SLATE_REACH;
                    ApexShow.once(boss, ApexFx.SLATE, Dye.DUST, from.add(way.scale(body)).add(0, 0.9, 0), way.x * far, -0.9, way.z * far, far / ApexMoves.SLATE_SPEED, 40);
                }
                gapsUntil = boss.tickCount + ApexMoves.GAPS_TICKS;
                boss.playSound(PrimordiaSounds.APEX_SCREE_SLATES.get(), 2, 1);
            }
            case DIG -> {
                boss.partMoves().area(Kind.DIG);
                Vec3 at = boss.position().add(way(boss.combat().lockedYaw()).scale(body + 1.3));
                ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), at, 1, 2.6);
                for (int s = -1; s <= 1; s += 2) ApexShow.slash(boss, ApexFx.CLAWS, Dye.STEEL, MoveRules.shape(Kind.DIG).reach(), 30 * s, 8 * s, 80, 0.9, 1.1);
                boss.playSound(PrimordiaSounds.APEX_SCREE_SLAM.get(), 2, 1);
                if (boss.combat().parried()) boss.combat().stun(ApexMoves.DIG_STUCK_TICKS); // both of them stuck in the ground
                else boss.combat().strikeDone();
            }
            case LANDSLIDE -> {
                slide = 0;
                met.clear();
                from = boss.position();
                ApexShow.once(boss, ApexFx.WAVE, Dye.DUST, from, body, body + ApexMoves.SLIDE_REACH, ApexMoves.SLIDE_REACH / ApexMoves.SLIDE_SPEED, 0, 0, 1.2);
                ApexShow.once(boss, ApexFx.ROCKS, Dye.DUST, from, body, body + ApexMoves.SLIDE_REACH, ApexMoves.SLIDE_REACH / ApexMoves.SLIDE_SPEED);
                boss.playSound(PrimordiaSounds.APEX_SCREE_SLAM.get(), 3, 0.85f);
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (roll >= 0) {
            if (now == Kind.ROLL_UP) rolls(level);
            else roll = -1; // knocked out of it
        }
        if (carried && boss.tickCount % 2 == 0) seen(ApexMoves.BALL_SPEED);
        if (hidden && roll < 0 && !carried) hide(false);
        if (slates >= 0) {
            if (now == Kind.SLATES) scatter(level);
            else slates = -1;
        }
        if (slide >= 0) {
            if (now == Kind.LANDSLIDE) slides();
            else slide = -1;
        }
        if (gaps() && boss.tickCount % 10 == 0) ApexShow.once(boss, ApexFx.SPARKS, Dye.GOLD, boss.position().add(0, boss.getBbHeight() * 0.8, 0), 0.7); // the gold shows between them
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        double body = boss.getBbWidth() / 2;
        Dye ground = ApexShow.ground(boss);
        switch (combat.kind()) {
            case ROLL_UP -> ApexShow.lasts(boss, 0, ApexFx.CRACK, ground, boss.position(), combat.lockedYaw(), body + 0.3, body + 7, 1.8);
            case SLATES -> {
                for (int i = 0; i < ApexMoves.SLATE_COUNT; i++) ApexShow.lasts(boss, i, ApexFx.CRACK, ground, boss.position(), combat.lockedYaw() + fan(i), body + 0.3, body + 3.5, 0.6);
            }
            case DIG -> ApexShow.lasts(boss, 0, ApexFx.TARGET, ground, boss.position().add(way(combat.lockedYaw()).scale(body + 1.3)), 1.6, Kind.DIG.weight.tell(MoveRules.Tempo.BOSS));
            case LANDSLIDE -> {
                ApexShow.lasts(boss, 0, ApexFx.REACH, ground, boss.position(), body + ApexMoves.SLIDE_REACH, 0, 0, 0);
                if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, ground, boss.position(), 1.6);
            }
            default -> {}
        }
    }

    private static Vec3 way(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    /** How far to one side of its aim a slate flies, degrees. */
    private static double fan(int i) { return ApexMoves.SLATE_FAN * ((double) i / (ApexMoves.SLATE_COUNT - 1) - 0.5); }

    // ---- the ball -------------------------------------------------------------------------------------------

    private void hide(boolean on) {
        hidden = on;
        boss.setInvisible(on);
        if (!on) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 1.4);
    }

    private void seen(double speed) { ApexShow.lasts(boss, 1, ApexFx.BALL, Dye.DUST, boss.position(), boss.combat().lockedYaw(), Math.min(boss.getBbHeight(), boss.getBbWidth() * 1.15), speed); }

    private void rolls(ServerLevel level) {
        roll++;
        if (turns) {
            boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
            LivingEntity t = boss.combat().aim();
            if (t != null) boss.combat().aimAgain(t, 60);
            seen(ApexMoves.BALL_SPEED);
            if (roll < ApexMoves.BALL_TURNS_TICKS) return;
            turns = false;
            again = true;
            roll = 0;
            met.clear();
            return;
        }
        var ring = boss.bossUnstick().ring();
        Vec3 step = way(boss.combat().lockedYaw()).scale(ApexMoves.BALL_SPEED), next = boss.position().add(step);
        boolean wall = roll > GRACE && boss.horizontalCollision, edge = ring.outside(next.x, next.z) || wall && atRing();
        if (wall && !edge) {
            cracks();
            return;
        }
        if (edge || roll > ApexMoves.BALL_TICKS) {
            boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
            ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position().add(step), edge ? 1.8 : 1);
            if (edge) boss.playSound(PrimordiaSounds.STOMP.get(), 1.3f, 1.1f);
            if (!again) {
                turns = true;
                roll = 0;
                return;
            }
            roll = -1;
            hide(false);
            boss.combat().strikeDone();
            return;
        }
        boss.setDeltaMovement(step.x, boss.getDeltaMovement().y, step.z);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
        met.addAll(boss.partMoves().area(Kind.ROLL_UP, met::contains));
        if (roll % 2 == 0) seen(ApexMoves.BALL_SPEED);
        if (roll % 4 == 0) {
            ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position().subtract(step), 0.9);
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), PrimordiaSounds.STOMP.get(), boss.getSoundSource(), 0.7f, 1.4f);
        }
    }

    /** Whether it has got as far as the wall round its lair. */
    private boolean atRing() {
        BlockPos middle = boss.bossUnstick().ring().centre();
        return middle != null && Math.hypot(boss.getX() - middle.getX() - 0.5, boss.getZ() - middle.getZ() - 0.5) + boss.getBbWidth() / 2 > boss.bossUnstick().ring().ring() - EDGE;
    }

    /** Head over heels into a boulder. */
    private void cracks() {
        roll = -1;
        hide(false);
        gapsUntil = boss.tickCount + ApexMoves.CRACK_STUN_TICKS + ApexMoves.GAPS_TICKS;
        Vec3 at = boss.position().add(way(boss.combat().lockedYaw()).scale(boss.getBbWidth() / 2)).add(0, 0.8, 0);
        ApexShow.once(boss, ApexFx.BURST, Dye.DUST, at, 2.2);
        ApexShow.once(boss, ApexFx.SPARKS, Dye.GOLD, at, 1.6);
        boss.playSound(PrimordiaSounds.APEX_SCREE_SLAM.get(), 2.5f, 1);
        boss.combat().stun(ApexMoves.CRACK_STUN_TICKS);
    }

    // ---- the slates -----------------------------------------------------------------------------------------

    private void scatter(ServerLevel level) {
        slates = Math.min(slates + ApexMoves.SLATE_SPEED, ApexMoves.SLATE_REACH);
        double out = boss.getBbWidth() / 2 + slates;
        for (Vec3 way : ways) {
            Vec3 at = from.add(way.scale(out)), eye = from.add(0, 0.9, 0);
            if (level.clip(new net.minecraft.world.level.ClipContext(eye, at.add(0, 0.9, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, boss)).getType()
                    != net.minecraft.world.phys.HitResult.Type.MISS) continue;
            Vec3 half = way.scale(ApexMoves.SLATE_SPEED / 2);
            met.addAll(ApexHits.land(boss, Kind.SLATES, new AABB(at, at).inflate(2, 1, 2).expandTowards(0, 1, 0), from, e -> !met.contains(e)
                    && (ApexHits.near(e, at, ApexMoves.SLATE_RADIUS) || ApexHits.near(e, at.subtract(half), ApexMoves.SLATE_RADIUS))));
        }
        if (slates < ApexMoves.SLATE_REACH) return;
        slates = -1;
        boss.combat().strikeDone();
    }

    // ---- the landslide --------------------------------------------------------------------------------------

    private void slides() {
        slide = Math.min(slide + ApexMoves.SLIDE_SPEED, ApexMoves.SLIDE_REACH);
        double front = boss.getBbWidth() / 2 + slide;
        // It passes each of them once, whether a stone was in its way or not.
        boss.partMoves().area(Kind.LANDSLIDE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !met.add(e));
        if ((int) (slide / ApexMoves.SLIDE_SPEED) % 4 == 0) boss.playSound(PrimordiaSounds.STOMP.get(), 1, 0.7f);
        if (slide < ApexMoves.SLIDE_REACH) return;
        slide = -1;
        boss.combat().strikeDone();
    }
}

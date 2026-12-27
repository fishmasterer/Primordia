package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: Cinderback's own moves ({@link ApexMoves}): rocks out of its vents, a line that stays hot, its shell dropped
 * flat, and rings of fire. The fire burns whoever stands in it and never a block. Not saved.
 */
final class CinderbackMoves {
    /** A rock on its way down, or a piece of the hot line. */
    private static final class Spot {
        final Vec3 at;
        int left;

        Spot(Vec3 at, int left) {
            this.at = at;
            this.left = left;
        }
    }

    private final CreatureEntity boss;
    private final List<Spot> rocks = new ArrayList<>(), line = new ArrayList<>();
    /** Rocks still to be coughed up, and ticks until the next. */
    private int toCome, untilNext;
    private final March march;
    /** Rings that have burst, or negative; ticks until the next. */
    private int burst = -1, untilBurst;

    CinderbackMoves(CreatureEntity boss) {
        this.boss = boss;
        march = new March(boss, Kind.LAVA_TRAIL, ApexMoves.TRAIL_SPEED, ApexMoves.TRAIL_TICKS);
    }

    boolean strikes(Kind k) {
        switch (k) {
            case EMBERS -> {
                toCome = ApexMoves.EMBERS;
                untilNext = 0;
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.3f, 0.6f);
                boss.combat().strikeDone();
            }
            case LAVA_TRAIL -> march.starts();
            case SHELL_DROP -> {
                boss.partMoves().area(Kind.SHELL_DROP);
                boss.playSound(PrimordiaSounds.STOMP.get(), 1.5f, 0.5f);
                double body = boss.getBbWidth() / 2, r = body + MoveRules.shape(Kind.SHELL_DROP).reach();
                ApexShow.once(boss, ApexFx.SPLASH, Dye.MAGMA, boss.position(), body, r * 0.8);
                ApexShow.once(boss, ApexFx.WAVE, Dye.ASH, boss.position(), body, r, 7, 0, 0, 1.3);
                boss.combat().strikeDone();
            }
            case ERUPT -> {
                burst = 0;
                burst();
                untilBurst++; // counted down from this tick on
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        if (toCome > 0 && --untilNext <= 0) cough(level);
        rocks.removeIf(r -> falls(level, r));
        if (march.on()) {
            march.tick(e -> true);
            Spot hot = new Spot(StalkerMoves.ground(level, boss.position()), ApexMoves.HOT_TICKS);
            line.add(hot);
            if (line.size() % 3 == 1) ApexShow.once(boss, ApexFx.PATCH, Dye.FIRE, hot.at, ApexMoves.HOT_HALF_WIDTH, ApexMoves.HOT_TICKS);
        }
        burns(level);
        if (burst >= 0) {
            if (combat.phase() != Phase.STRIKE || combat.kind() != Kind.ERUPT) burst = -1;
            else if (--untilBurst <= 0) burst();
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case EMBERS, LAVA_TRAIL -> {
                if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, Dye.MAGMA, boss.position().add(0, boss.getBbHeight() * 0.85, 0), 0.8);
            }
            case SHELL_DROP -> ApexShow.lasts(boss, 0, ApexFx.REACH, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2 + MoveRules.shape(Kind.SHELL_DROP).reach(), 0, 0, 0);
            case ERUPT -> {
                for (int i = 0; i < ApexMoves.ERUPT_RINGS.length; i++) {
                    double r = ApexMoves.ERUPT_RINGS[i];
                    ApexShow.lasts(boss, i, ApexFx.REACH, Dye.MAGMA, boss.position(), r + ApexMoves.ERUPT_HALF_WIDTH, 0, 0, r - ApexMoves.ERUPT_HALF_WIDTH);
                    ApexShow.lasts(boss, 4 + i, ApexFx.FLAMES, Dye.FIRE, boss.position(), r, 0, 0, 0.35);
                }
            }
            default -> {}
        }
    }

    // ---- the rocks ------------------------------------------------------------------------------------------

    /** The next rock: every other one at whoever it fights now, the rest round them. */
    private void cough(ServerLevel level) {
        LivingEntity t = boss.getTarget();
        boolean straight = (ApexMoves.EMBERS - toCome--) % 2 == 0;
        untilNext = ApexMoves.EMBER_EVERY_TICKS;
        if (t == null || !t.isAlive() || t.distanceTo(boss) > ApexMoves.EMBER_RANGE + 4) {
            toCome = 0;
            return;
        }
        double a = boss.getRandom().nextDouble() * Math.PI * 2, far = straight ? 0 : ApexMoves.EMBER_SCATTER * (0.5 + 0.5 * boss.getRandom().nextDouble());
        Spot rock = new Spot(StalkerMoves.ground(level, t.position().add(Math.cos(a) * far, 0, Math.sin(a) * far)), ApexMoves.EMBER_FALLS_TICKS);
        rocks.add(rock);
        ApexShow.once(boss, ApexFx.EMBER, Dye.FIRE, rock.at, ApexMoves.EMBER_RADIUS, ApexMoves.EMBER_FALLS_TICKS);
        ApexShow.once(boss, ApexFx.BURST, Dye.MAGMA, boss.position().add(0, boss.getBbHeight() * 0.9, 0), 1);
        boss.playSound(PrimordiaSounds.SWING.get(), 0.9f, 0.5f);
    }

    /** @return whether it is down */
    private boolean falls(ServerLevel level, Spot r) {
        double wide = ApexMoves.EMBER_RADIUS;
        if (--r.left > 0) return false;
        for (LivingEntity e : ApexHits.spot(boss, Kind.EMBERS, r.at, wide)) e.igniteForTicks(ApexMoves.BURN_TICKS);
        ApexShow.once(boss, ApexFx.SPLASH, Dye.MAGMA, r.at, wide * 0.7, wide * 1.8);
        ApexShow.once(boss, ApexFx.PATCH, Dye.FIRE, r.at, wide * 0.6, 30);
        level.playSound(null, r.at.x, r.at.y, r.at.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 0.8f, 0.7f);
        return true;
    }

    // ---- the hot line ---------------------------------------------------------------------------------------

    private void burns(ServerLevel level) {
        if (line.isEmpty()) return;
        line.removeIf(p -> --p.left <= 0);
        AABB all = null;
        for (Spot p : line) {
            AABB one = new AABB(p.at, p.at).inflate(ApexMoves.HOT_HALF_WIDTH + 1, 0.6, ApexMoves.HOT_HALF_WIDTH + 1);
            all = all == null ? one : all.minmax(one);
        }
        if (all == null || boss.tickCount % ApexMoves.HOT_EVERY_TICKS != 0) return;
        float damage = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * ApexMoves.HOT);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, all, boss.partMoves()::isFoe)) {
            if (line.stream().noneMatch(p -> ApexHits.near(e, p.at, ApexMoves.HOT_HALF_WIDTH) && Math.abs(e.getY() - p.at.y) < 0.6)) continue;
            if (e.hurt(boss.damageSources().mobAttack(boss), damage)) e.igniteForTicks(ApexMoves.BURN_TICKS / 2);
        }
    }

    // ---- the eruption ---------------------------------------------------------------------------------------

    private void burst() {
        double r = ApexMoves.ERUPT_RINGS[burst++];
        ApexHits.land(boss, Kind.ERUPT, boss.getBoundingBox().inflate(r + 1, 1, r + 1), boss.position(), e -> {
            double d = Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ());
            return Math.abs(d - r) <= ApexMoves.ERUPT_HALF_WIDTH + e.getBbWidth() / 2;
        }).forEach(e -> e.igniteForTicks(ApexMoves.BURN_TICKS));
        boss.playSound(PrimordiaSounds.STOMP.get(), 1.6f, 0.5f + 0.15f * burst);
        ApexShow.once(boss, ApexFx.FIRE_RING, Dye.FIRE, boss.position(), r, ApexMoves.ERUPT_HALF_WIDTH, 2.4);
        if (burst < ApexMoves.ERUPT_RINGS.length) {
            untilBurst = ApexMoves.ERUPT_GAP_TICKS;
            return;
        }
        burst = -1;
        boss.combat().strikeDone();
    }
}

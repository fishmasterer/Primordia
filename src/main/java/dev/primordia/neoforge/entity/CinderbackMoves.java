package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: Cinderback's own moves ({@link ApexMoves}): rocks out of its vents, a line that stays hot, its shell dropped
 * flat, and rings of fire. The fire burns whoever stands in it and never a block. The Nightbellow's rocks are cold: it shakes
 * them out of the roof. Not saved.
 */
final class CinderbackMoves {
    /** A rock on its way down, or a piece of the hot line. */
    private static final class Spot {
        final Vec3 at;
        /** Which of the marks that are there at once it has. */
        final int mark;
        int left;

        Spot(Vec3 at, int left, int mark) {
            this.at = at;
            this.left = left;
            this.mark = mark;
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

    /** Whether its rocks are stones off a roof, and no fire. */
    private boolean cold() { return boss.phase().signature() == BossPhases.Signature.NIGHTFALL; }

    private ParticleOptions dust(Vec3 at) { return new BlockParticleOption(ParticleTypes.BLOCK, (at.y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState()); }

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
                if (boss.level() instanceof ServerLevel level) {
                    double r = boss.getBbWidth() / 2 + MoveRules.shape(Kind.SHELL_DROP).reach();
                    ring(level, r, 40, true);
                    ring(level, r * 0.6, 24, true);
                }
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
            line.add(new Spot(StalkerMoves.ground(level, boss.position()), ApexMoves.HOT_TICKS, 0));
        }
        burns(level);
        if (burst >= 0) {
            if (combat.phase() != Phase.STRIKE || combat.kind() != Kind.ERUPT) burst = -1;
            else if (--untilBurst <= 0) burst();
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case EMBERS, LAVA_TRAIL -> level.sendParticles(cold() ? dust(boss.position()) : ParticleTypes.LAVA, boss.getX(), boss.getY(0.9), boss.getZ(), 4, 0.5, 0.1, 0.5, 0);
            case SHELL_DROP -> ring(level, boss.getBbWidth() / 2 + MoveRules.shape(Kind.SHELL_DROP).reach(), 20, false);
            case ERUPT -> {
                for (double r : ApexMoves.ERUPT_RINGS) for (int s = -1; s <= 1; s += 2) ring(level, r + s * ApexMoves.ERUPT_HALF_WIDTH, (int) (r * 5), false);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, boss.getX(), boss.getY(0.9), boss.getZ(), 6, 0.5, 0.2, 0.5, 0.02);
            }
            default -> {}
        }
    }

    private void ring(ServerLevel level, double r, int n, boolean bursts) {
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, x = boss.getX() + Math.cos(a) * r, z = boss.getZ() + Math.sin(a) * r;
            level.sendParticles(bursts ? ParticleTypes.LAVA : ParticleTypes.SMALL_FLAME, x, boss.getY() + 0.1, z, 1, 0, 0, 0, 0);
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
        rocks.add(new Spot(StalkerMoves.ground(level, t.position().add(Math.cos(a) * far, 0, Math.sin(a) * far)), ApexMoves.EMBER_FALLS_TICKS, toCome));
        if (!cold()) level.sendParticles(ParticleTypes.LAVA, boss.getX(), boss.getY() + boss.getBbHeight(), boss.getZ(), 8, 0.3, 0.2, 0.3, 0);
        boss.playSound(PrimordiaSounds.SWING.get(), 0.9f, 0.5f);
    }

    /** @return whether it is down */
    private boolean falls(ServerLevel level, Spot r) {
        double wide = ApexMoves.EMBER_RADIUS;
        ParticleOptions grit = cold() ? dust(r.at) : null;
        if (--r.left > 0) {
            // The stones' marks are the drawn ones, which show in the dark that comes with the roar.
            if (grit != null && r.left % 2 == 0) ApexShow.lasts(boss, 3 + r.mark, ApexFx.TARGET, ApexShow.ground(level, r.at), r.at, wide, ApexMoves.EMBER_FALLS_TICKS);
            else if (grit == null) for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + r.left * 0.25;
                level.sendParticles(grit != null ? grit : ParticleTypes.SMALL_FLAME, r.at.x + Math.cos(a) * wide, r.at.y + 0.1, r.at.z + Math.sin(a) * wide, 1, 0, 0, 0, 0);
            }
            if (r.left < 9) level.sendParticles(grit != null ? grit : ParticleTypes.FLAME, r.at.x, r.at.y + r.left * 1.1, r.at.z, grit != null ? 16 : 6, 0.2, 0.3, 0.2, 0.01);
            else if (grit != null) level.sendParticles(grit, r.at.x, r.at.y + ArenaRules.HALL_LOW, r.at.z, 2, 0.4, 0.1, 0.4, 0); // it trickles first
            return false;
        }
        for (LivingEntity e : ApexHits.spot(boss, Kind.EMBERS, r.at, wide)) if (grit == null) e.igniteForTicks(ApexMoves.BURN_TICKS);
        level.sendParticles(grit != null ? grit : ParticleTypes.LAVA, r.at.x, r.at.y + 0.2, r.at.z, 10, 0.5, 0.1, 0.5, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, r.at.x, r.at.y + 0.3, r.at.z, 6, 0.4, 0.2, 0.4, 0.02);
        level.playSound(null, r.at.x, r.at.y, r.at.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 0.8f, 0.7f);
        return true;
    }

    // ---- the hot line ---------------------------------------------------------------------------------------

    private void burns(ServerLevel level) {
        if (line.isEmpty()) return;
        line.removeIf(p -> --p.left <= 0);
        AABB all = null;
        for (Spot p : line) {
            if ((boss.tickCount + p.left) % 6 == 0) level.sendParticles(ParticleTypes.FLAME, p.at.x, p.at.y + 0.1, p.at.z, 3, ApexMoves.HOT_HALF_WIDTH * 0.5, 0, ApexMoves.HOT_HALF_WIDTH * 0.5, 0.005);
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
        if (boss.level() instanceof ServerLevel level) {
            ring(level, r, (int) (r * 6), true);
            for (int i = 0; i < r * 5; i++) {
                double a = i * Math.PI * 2 / (r * 5);
                level.sendParticles(ParticleTypes.FLAME, boss.getX() + Math.cos(a) * r, boss.getY() + 0.6, boss.getZ() + Math.sin(a) * r, 4, 0.3, 0.5, 0.3, 0.03);
            }
        }
        if (burst < ApexMoves.ERUPT_RINGS.length) {
            untilBurst = ApexMoves.ERUPT_GAP_TICKS;
            return;
        }
        burst = -1;
        boss.combat().strikeDone();
    }
}

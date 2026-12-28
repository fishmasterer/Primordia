package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Server side: the ground an apex has set alight behind it. It burns whoever it fights and stands in it, and never a block. */
final class BurningGround {
    /** Every so many spots a fire is seen, wide enough to cover those between. */
    private static final int SEEN_EVERY = 3;

    private record Spot(Vec3 at, int until) {}

    private final CreatureEntity boss;
    private final double half, damage;
    private final int lasts, every;
    private final List<Spot> spots = new ArrayList<>();
    private int lit;

    /**
     * @param half   how far to each side of its line it burns, blocks
     * @param lasts  ticks each spot burns
     * @param every  ticks between two burns
     * @param damage each, as a share of the boss's
     */
    BurningGround(CreatureEntity boss, double half, int lasts, int every, double damage) {
        this.boss = boss;
        this.half = half;
        this.lasts = lasts;
        this.every = every;
        this.damage = damage;
    }

    /** One more spot, on the ground under {@code at}. */
    void lights(ServerLevel level, Vec3 at) {
        Vec3 on = StalkerMoves.ground(level, at);
        spots.add(new Spot(on, boss.tickCount + lasts));
        if (boss.arena() != null) boss.arena().burned(on);
        if (lit++ % SEEN_EVERY == 0) ApexShow.once(boss, ApexFx.PATCH, Dye.FIRE, on, half, lasts);
    }

    void tick(ServerLevel level) {
        spots.removeIf(p -> boss.tickCount >= p.until);
        if (spots.isEmpty() || boss.tickCount % every != 0) return;
        AABB all = null;
        for (Spot p : spots) {
            AABB one = new AABB(p.at, p.at).inflate(half + 1, 0.6, half + 1);
            all = all == null ? one : all.minmax(one);
        }
        float hurts = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * damage);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, all, boss.partMoves()::isFoe)) {
            if (spots.stream().noneMatch(p -> ApexHits.near(e, p.at, half) && Math.abs(e.getY() - p.at.y) < 0.6)) continue;
            if (e.hurt(boss.damageSources().mobAttack(boss), hurts)) e.igniteForTicks(ApexMoves.BURN_TICKS / 2);
        }
    }
}

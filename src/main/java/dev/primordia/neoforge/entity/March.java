package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Server side: an apex walking steadily along its aim for the length of its strike, and hitting each it meets once. Not saved. */
final class March {
    private final CreatureEntity boss;
    private final Kind kind;
    private final double speed;
    private final int lasts;
    /** Ticks it has walked, or negative; whom it has met. */
    private int ticks = -1;
    private final Set<LivingEntity> met = new HashSet<>();

    March(CreatureEntity boss, Kind kind, double speed, int lasts) {
        this.boss = boss;
        this.kind = kind;
        this.speed = speed;
        this.lasts = lasts;
    }

    void starts() {
        ticks = 0;
        met.clear();
    }

    boolean on() { return ticks >= 0 && boss.combat().phase() == Phase.STRIKE && boss.combat().kind() == kind; }

    /** One step along its aim. */
    Vec3 pace() {
        double yaw = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(yaw) * speed, 0, Math.cos(yaw) * speed);
    }

    /** One tick of it, while it is {@link #on}. It stops at a wall and at the edge of its lair. @return whom it met just now */
    List<LivingEntity> tick(Predicate<LivingEntity> meets) {
        Vec3 pace = pace(), next = boss.position().add(pace.scale(3));
        var hit = boss.partMoves().area(kind, e -> met.contains(e) || !meets.test(e));
        met.addAll(hit);
        if (++ticks >= lasts || boss.combat().parried() || ticks > MoveRules.CHARGE_WALL_GRACE && boss.horizontalCollision || boss.bossUnstick().ring().outside(next.x, next.z)) {
            ticks = -1;
            boss.combat().strikeDone();
            return hit;
        }
        boss.setDeltaMovement(pace.x, boss.getDeltaMovement().y, pace.z);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
        return hit;
    }
}

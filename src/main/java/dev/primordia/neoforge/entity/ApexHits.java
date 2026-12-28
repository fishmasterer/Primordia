package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Blows an apex lands away from its own body: on a spot, along a lane, in a band. They hit as hard, throw as far and break
 * a shield as their move's {@link MoveRules#shape} says, but it is the caller that says where.
 */
final class ApexHits {
    private ApexHits() {}

    /** Everyone it fights whose feet are within {@code r} of a spot on the ground, thrown away from it. */
    static List<LivingEntity> spot(CreatureEntity boss, Kind k, Vec3 at, double r) {
        return land(boss, k, new AABB(at, at).inflate(r + 1, 0.6, r + 1).expandTowards(0, 1, 0), at, e -> near(e, at, r));
    }

    /** Whether the feet of {@code e} touch a circle this wide, whatever their height. */
    static boolean near(LivingEntity e, Vec3 at, double r) { return Math.hypot(e.getX() - at.x, e.getZ() - at.z) <= r + e.getBbWidth() / 2; }

    /** Everyone it fights inside {@code box} for whom {@code in} holds, thrown away from {@code from}. */
    static List<LivingEntity> land(CreatureEntity boss, Kind k, AABB box, Vec3 from, Predicate<LivingEntity> in) {
        var shape = MoveRules.shape(k);
        float damage = (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
        List<LivingEntity> hit = new ArrayList<>();
        boss.partMoves().shakes(k, box.getCenter(), box.getXsize() / 2);
        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, box, boss.partMoves()::isFoe)) {
            if (!in.test(e)) continue;
            if (shape.breaksShield() && e instanceof Player p && p.isBlocking()) p.disableShield();
            if (!e.hurt(boss.damageSources().mobAttack(boss), damage)) continue;
            hit.add(e);
            Vec3 away = e.position().subtract(from).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : away.normalize();
            if (shape.knockback() > 0) e.knockback(shape.knockback(), -away.x, -away.z);
            if (shape.lift() > 0 && !dev.primordia.neoforge.form.Evade.steady(e)) e.setDeltaMovement(e.getDeltaMovement().add(0, shape.lift(), 0));
            e.hurtMarked = true;
            if (e instanceof ServerPlayer p) {
                BondFights.cover(p, boss);
                dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(Math.max(0.15, Math.min(0.7, damage / 20))));
            }
        }
        return hit;
    }
}

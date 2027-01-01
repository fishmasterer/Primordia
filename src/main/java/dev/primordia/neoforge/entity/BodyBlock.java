package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CloseFight;
import dev.primordia.neoforge.form.Evade;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Server side: the body of an apex in the close-fight trial ({@link CloseFight}) is solid to those it fights. The game only nudges
 * two bodies apart, and a hitbox is square and no wider than four blocks, so a long apex that lunged stood right over whoever
 * it was after, who then saw nothing of what it did next.
 *
 * <p>Whoever is inside it is moved out by their own speed, never set down elsewhere: a wall stops them as it stops any walk, and
 * with a wall in the way they are moved along its body instead. A sidestep goes through it.
 */
final class BodyBlock {
    private BodyBlock() {}

    /** How far outside its body these feet are, blocks; negative inside it. */
    static double gap(CreatureEntity boss, LivingEntity e) {
        double r = boss.getBbWidth() / 2, half = CloseFight.halfLong(boss.genome().map(g -> g.spineLength()).orElse(0.0) * boss.getScale(), boss.getBbWidth());
        double[] out = CloseFight.out(e.getX(), e.getZ(), boss.getX(), boss.getZ(), boss.yBodyRot, half, r + 64, e.getBbWidth() / 2);
        return out == null ? 64 : 64 - out[2];
    }

    static void tick(CreatureEntity boss) {
        if (!CloseFight.on(boss.apexBody()) || boss.isInvisible() || boss.isKnockedOut() || boss.isTame() || !boss.isAlive()) return;
        double r = boss.getBbWidth() / 2, half = CloseFight.halfLong(boss.genome().map(g -> g.spineLength()).orElse(0.0) * boss.getScale(), boss.getBbWidth());
        for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(half + 1, 0, half + 1), boss.partMoves()::isFoe)) {
            if (e.isPassenger() || e.isVehicle() || e.isSpectator() || Evade.slips(e) || e.getY() >= boss.getY() + boss.getBbHeight() - 0.3) continue;
            double[] out = CloseFight.out(e.getX(), e.getZ(), boss.getX(), boss.getZ(), boss.yBodyRot, half, r, e.getBbWidth() / 2);
            if (out == null) continue;
            Vec3 v = e.getDeltaMovement();
            double nx = out[0], nz = out[1], speed = Math.min(out[2], CloseFight.PUSH_MOST);
            if (e.horizontalCollision) { // a wall is in the way: along its body, towards whichever end is nearer
                double yaw = Math.toRadians(boss.yBodyRot), fx = -Math.sin(yaw), fz = Math.cos(yaw);
                double side = (e.getX() - boss.getX()) * fx + (e.getZ() - boss.getZ()) * fz >= 0 ? 1 : -1;
                nx = fx * side;
                nz = fz * side;
                speed = CloseFight.PUSH_ASIDE;
            }
            double has = v.x * nx + v.z * nz;
            if (has >= speed) continue;
            e.setDeltaMovement(v.x + nx * (speed - has), v.y, v.z + nz * (speed - has));
            e.hurtMarked = true;
        }
    }
}

package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Ground height under a point in rig space, found by a short downward raycast against block collision
 * shapes (so slabs, stairs and carpets count). Heights are relative to the entity's feet.
 *
 * <p>Rig space: +z forward, +x the creature's right, +y up. The renderer mirrors x so this matches.
 */
public final class LevelGround implements CreatureRig.GroundHeight {
    /** Rays start this far above the entity's feet and search this far down. */
    static final double RAY_UP = CreatureRig.LOOK_UP, RAY_DOWN = CreatureRig.LOOK_DOWN;

    private final Entity entity;
    private final double ox, oy, oz, cos, sin, scale;

    /** @param scale blocks per rig unit (players are drawn scaled to their body height) */
    public LevelGround(Entity entity, double renderX, double renderY, double renderZ, float bodyYawDegrees, double scale) {
        this.scale = scale > 0 ? scale : 1;
        this.entity = entity;
        this.ox = renderX;
        this.oy = renderY;
        this.oz = renderZ;
        double yaw = Math.toRadians(bodyYawDegrees);
        this.cos = Math.cos(yaw);
        this.sin = Math.sin(yaw);
    }

    @Override
    public double at(double rx, double rz) {
        double x = rx * scale, z = rz * scale;
        // Rig (x right, z forward) -> world. Forward is (-sin, cos) for Minecraft yaw; right is (-cos, -sin).
        double wx = ox - x * cos - z * sin;
        double wz = oz - x * sin + z * cos;
        Vec3 from = new Vec3(wx, oy + RAY_UP * scale, wz);
        Vec3 to = new Vec3(wx, oy - RAY_DOWN * scale, wz);
        BlockHitResult hit = entity.level().clip(
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS) return -RAY_DOWN;
        if (hit.isInside()) return 0; // inside a wall there is no ground to step up on: the foot stays level with the others
        return (hit.getLocation().y - oy) / scale;
    }
}

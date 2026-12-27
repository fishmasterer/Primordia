package dev.primordia.neoforge.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.Optional;

/** Finds where to stand on real ground with a clear view of something, for the pictures the game takes of itself. */
public final class ClearView {
    private ClearView() {}

    /** How far from the wanted place it may be, along and up or down, and how far behind the eyes the camera is. */
    static final int AROUND = 7, UP = 6, CAMERA = 4;

    /** The open place nearest {@code want} that sees {@code to}, or none. */
    public static Optional<Vec3> of(ServerLevel level, Vec3 want, Vec3 to) {
        Vec3 best = null;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -AROUND; dx <= AROUND; dx++) for (int dz = -AROUND; dz <= AROUND; dz++) for (int dy = -UP; dy <= UP; dy++) {
            p.set(want.x + dx, want.y + dy, want.z + dz);
            Vec3 feet = Vec3.atBottomCenterOf(p);
            if (best != null && feet.distanceToSqr(want) >= best.distanceToSqr(want) || !stands(level, p, feet)) continue;
            Vec3 eyes = feet.add(0, EntityType.PLAYER.getDimensions().eyeHeight(), 0), behind = eyes.add(eyes.subtract(to).normalize().scale(CAMERA));
            if (clear(level, eyes, to) && clear(level, eyes, behind)) best = feet;
        }
        return Optional.ofNullable(best);
    }

    private static boolean stands(ServerLevel level, BlockPos p, Vec3 feet) {
        return level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                && level.getFluidState(p).isEmpty() && level.noCollision(EntityType.PLAYER.getDimensions().makeBoundingBox(feet));
    }

    /** Nothing in the way, grass and flowers aside; the last block and a half may be the thing itself. */
    private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(to) < 1.5;
    }
}

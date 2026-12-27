package dev.primordia.neoforge.moment;

import dev.primordia.core.moment.Spots;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** The world as the openings' views need to know it ({@link Spots}). */
public final class OpeningGround {
    private OpeningGround() {}

    public static Spots.Ground of(Level level) {
        return new Spots.Ground() {
            @Override
            public double top(double x, double z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)); }

            @Override
            public boolean clear(double[] a, double[] b) {
                return level.clip(new ClipContext(new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
            }
        };
    }
}

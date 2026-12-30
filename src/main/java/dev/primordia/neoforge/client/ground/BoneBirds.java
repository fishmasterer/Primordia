package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.air.Flock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Dark birds that circle over a player's old bones, for that player alone, to be seen from far off. Further away than the view
 * reaches, they are drawn at its edge, the same way and as small as they would be.
 */
public final class BoneBirds {
    private BoneBirds() {}

    private static final int MANY = 5, BACK = 0x2A2420, BELLY = 0x4A3C34;
    private static final double HIGH = 22, SIZE = 5;
    /** Never drawn smaller than from this far off, or nobody would see them. */
    private static final double SMALLEST = 110;
    private static final Flock.One ONE = new Flock.One();

    public static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, Vec3 cam, Vec3 bones, float partial) {
        BlockPos at = BlockPos.containing(bones);
        double ground = level.hasChunkAt(at) ? Math.max(bones.y, level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())) : Math.max(bones.y, level.getSeaLevel());
        Vec3 way = new Vec3(bones.x - cam.x, ground + HIGH - cam.y, bones.z - cam.z);
        double far = way.length(), edge = Math.min(110, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 * 0.7);
        double near = Math.min(1, edge / far), size = SIZE * near * Math.max(1, far / SMALLEST);
        double cx = way.x * near, cy = Math.max(way.y * near, far > edge ? edge * 0.16 : -1e9), cz = way.z * near;
        RenderType type = RenderType.entityCutoutNoCull(GroundTypes.plain());
        VertexConsumer vc = buffers.getBuffer(type);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(cam.x + cx, cam.y + cy, cam.z + cz));
        double t = (level.getGameTime() % 72000 + partial) * 0.018;
        for (int i = 0; i < MANY; i++) {
            double a = t * (1 + 0.06 * (i % 3)) + i * 2 * Math.PI / MANY, r = (2.1 + 0.9 * (i % 3)) * size;
            // A few beats now and then, and wings held up a little between them.
            double beat = Mth.sin((float) (t * 0.7 + i * 2)) > 0.8 ? Math.sin(t * 26) * 0.24 : 0.09;
            Flocks.bird(new Flocks.Pen(vc, cx + Math.cos(a) * r, cy + ((i % 3) - 1) * 0.7 * size, cz + Math.sin(a) * r, a, size, light), BACK, BELLY, ONE, beat, true);
        }
        buffers.endBatch(type);
    }
}

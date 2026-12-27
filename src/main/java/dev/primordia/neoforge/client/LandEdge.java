package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** The edge of the land round a Totem, as a thin line of light on the ground with a lit post every few blocks. Only drawn, never built. */
record LandEdge(List<Vec3[]> line, List<Vec3> posts) {
    private static final int EVERY = 6, UP = 10, DOWN = 16, R = 255, G = 206, B = 108;

    /** The edge of the chunks up to {@code radius} from the Totem's, on the ground as this game knows it. */
    static LandEdge of(Level level, BlockPos totem, int radius) {
        int x0 = (totem.getX() >> 4) - radius << 4, z0 = (totem.getZ() >> 4) - radius << 4, side = (2 * radius + 1) * 16;
        List<Vec3[]> line = new ArrayList<>();
        List<Vec3> posts = new ArrayList<>();
        for (int edge = 0; edge < 4; edge++) for (int i = 0; i < side; i++) {
            boolean along = edge < 2, far = edge % 2 == 1;
            // The land's own outermost blocks; the line lies on their outer side.
            int x = along ? x0 + i : far ? x0 + side - 1 : x0, z = along ? far ? z0 + side - 1 : z0 : z0 + i;
            Double y = ground(level, x, totem.getY(), z);
            if (y == null) continue;
            double ex = along ? x : far ? x + 1 : x, ez = along ? far ? z + 1 : z : z;
            line.add(new Vec3[]{new Vec3(ex, y, ez), new Vec3(along ? ex + 1 : ex, y, along ? ez : ez + 1)});
            if (i % EVERY == EVERY / 2) posts.add(new Vec3(x + 0.5, y, z + 0.5));
        }
        return new LandEdge(line, posts);
    }

    /** The top of the ground near a height, under trees; null where there is none or it isn't loaded. */
    @Nullable
    private static Double ground(Level level, int x, int near, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, near + UP, z);
        if (!level.isLoaded(at)) return null;
        for (int y = near + UP; y >= near - DOWN; y--) {
            var s = level.getBlockState(at.setY(y));
            if (!s.getFluidState().isEmpty()) return y + 0.9;
            if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) continue;
            var shape = s.getCollisionShape(level, at);
            if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return null;
    }

    /** The post to say something over: behind the Totem and to the viewer's left. */
    @Nullable
    Vec3 seen(double[] foot, double[] dir) {
        double x = -dir[0] * 0.86 - dir[1] * 0.5, z = -dir[1] * 0.86 + dir[0] * 0.5, best = -2;
        Vec3 out = null;
        for (Vec3 p : posts) {
            double dx = p.x - foot[0], dz = p.z - foot[2], good = (dx * x + dz * z) / Math.max(1, Math.hypot(dx, dz));
            if (good > best) {
                best = good;
                out = p;
            }
        }
        return out;
    }

    /** {@code bright}: 0 as it would be, 1 once it is so. */
    void draw(PoseStack pose, Vec3 cam, MultiBufferSource buffers, double bright) {
        VertexConsumer to = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (Vec3 p : posts) {
            pose.pushPose();
            pose.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
            new TotemBeam.Boxes(pose, to, LevelRenderer.getLightColor(net.minecraft.client.Minecraft.getInstance().level, BlockPos.containing(p.x, p.y + 0.5, p.z)))
                    .box("minecraft:block/dark_oak_log", 0xFFFFFFFF, -2, 0, -2, 4, 24, 4, false);
            new TotemBeam.Boxes(pose, to, LightTexture.FULL_BRIGHT).box("primordia:block/camp/cloth_plain", 0xFFFFE08A, -3, 24, -3, 6, 5, 6, false);
            pose.popPose();
        }
        VertexConsumer glow = buffers.getBuffer(RenderType.debugQuads());
        double high = 0.14 + 0.2 * bright, haze = 0.7 + 0.9 * bright;
        for (Vec3[] l : line) {
            wall(pose, glow, cam, l, 0.02, high, 235, 235);
            wall(pose, glow, cam, l, high, haze, 110, 0);
        }
    }

    private static void wall(PoseStack pose, VertexConsumer to, Vec3 cam, Vec3[] l, double low, double high, int foot, int top) {
        var m = pose.last();
        for (int i = 0; i < 4; i++) {
            Vec3 p = l[i == 1 || i == 2 ? 1 : 0].subtract(cam);
            to.addVertex(m, (float) p.x, (float) (p.y + (i < 2 ? low : high)), (float) p.z).setColor(R, G, B, i < 2 ? foot : top);
        }
    }
}

package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.List;

/**
 * A see-through copy of a finished building, drawn with the real block models (Sky: "it should show a translucent
 * version of the finished buildings"), as MineColonies' build tool does. Blocks with no block model of their own
 * (chests, beds and other block-entity blocks) get a thin outline instead. Lit at full brightness so the ghost reads
 * at night and underground.
 */
public final class GhostBlocks {
    private GhostBlocks() {}

    /** How see-through the ghost is (0 invisible, 1 solid). */
    public static final float ALPHA = 0.45f;
    private static final int FULL_BRIGHT = 0xF000F0;

    /** One block of the ghost: where, and what will stand there. */
    public record Ghost(BlockPos pos, BlockState state) {}

    /**
     * Draws the ghost blocks. The pose must already be in camera space (as the world-render event gives it); this
     * translates by the camera itself and ends its own batches.
     */
    public static void render(PoseStack pose, Vec3 cam, List<Ghost> ghosts, float alpha) { render(pose, cam, ghosts, alpha, 0xFFFFFF); }

    /** @param colour what the whole building is tinted with, white for none */
    public static void render(PoseStack pose, Vec3 cam, List<Ghost> ghosts, float alpha, int colour) {
        if (ghosts.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer faces = new Faded(buffers.getBuffer(Sheets.translucentCullBlockSheet()), alpha, colour);
        boolean outlines = false;
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (Ghost g : ghosts) {
            if (g.state().isAir()) continue;
            if (g.state().getRenderShape() != RenderShape.MODEL) {
                outlines = true;
                continue;
            }
            pose.pushPose();
            // A hair smaller, so the ghost's faces don't flicker against blocks already there.
            pose.translate(g.pos().getX() + 0.002, g.pos().getY() + 0.002, g.pos().getZ() + 0.002);
            pose.scale(0.996f, 0.996f, 0.996f);
            BakedModel model = blocks.getBlockModel(g.state());
            int tint = mc.getBlockColors().getColor(g.state(), mc.level, g.pos(), 0);
            float r = tint == -1 ? 1 : (tint >> 16 & 255) / 255f, gr = tint == -1 ? 1 : (tint >> 8 & 255) / 255f, b = tint == -1 ? 1 : (tint & 255) / 255f;
            blocks.getModelRenderer().renderModel(pose.last(), faces, g.state(), model, r, gr, b, FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ModelData.EMPTY, Sheets.translucentCullBlockSheet());
            pose.popPose();
        }
        buffers.endBatch(Sheets.translucentCullBlockSheet());
        if (outlines) {
            VertexConsumer lines = buffers.getBuffer(RenderType.lines());
            for (Ghost g : ghosts)
                if (!g.state().isAir() && g.state().getRenderShape() != RenderShape.MODEL)
                    LevelRenderer.renderLineBox(pose, lines, new AABB(g.pos()).deflate(0.1), 0.85f, 0.9f, 1.0f, alpha + 0.2f);
            buffers.endBatch(RenderType.lines());
        }
        pose.popPose();
    }

    /** Passes vertices through with their alpha scaled and their colour tinted, so a solid model draws see-through. */
    private record Faded(VertexConsumer to, float alpha, int colour) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            to.setColor(r * (colour >> 16 & 255) / 255, g * (colour >> 8 & 255) / 255, b * (colour & 255) / 255, Math.round(a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}

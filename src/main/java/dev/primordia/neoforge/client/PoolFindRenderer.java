package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.tidepool.PoolFinds;
import dev.primordia.neoforge.tidepool.PoolFind;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

/** Draws what can be opened in the pool as small blocks: a lump of food, turtle's eggs, or ice with a fish in it. */
public final class PoolFindRenderer extends EntityRenderer<PoolFind> {
    private final BlockRenderDispatcher blocks;

    public PoolFindRenderer(EntityRendererProvider.Context c) {
        super(c);
        blocks = c.getBlockRenderDispatcher();
        shadowRadius = 0.12f;
    }

    @Override
    public void render(PoolFind f, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        // The eggs' model takes up a part of its block only, so it is drawn larger to be as big as it is.
        float size = (float) f.find().size * f.shownSize() * (f.find() == PoolFinds.Find.EGGS ? 1.6f : 1);
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-f.getYRot()));
        if (f.find() == PoolFinds.Find.LUMP) {
            // Three pieces grown together, so that it is a lump and not a cube.
            piece(f, ps, buffers, light, size * 0.8f, 0, 0, 0, 12);
            piece(f, ps, buffers, light, size * 0.55f, 0.3f * size, 0.1f * size, 0.18f * size, 50);
            piece(f, ps, buffers, light, size * 0.5f, -0.28f * size, 0.2f * size, -0.12f * size, 75);
        } else {
            if (f.find() == PoolFinds.Find.ICE) {
                ps.pushPose();
                ps.scale(size * 0.45f, size * 0.45f, size * 0.45f);
                ps.translate(-0.5, 0.6, -0.5);
                blocks.renderSingleBlock(Blocks.TUBE_CORAL_BLOCK.defaultBlockState(), ps, buffers, light, OverlayTexture.NO_OVERLAY);
                ps.popPose();
            }
            piece(f, ps, buffers, light, size, 0, 0, 0, 0);
        }
        ps.popPose();
        super.render(f, yaw, partial, ps, buffers, light);
    }

    private void piece(PoolFind f, PoseStack ps, MultiBufferSource buffers, int light, float size, float x, float y, float z, float turn) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(Axis.YP.rotationDegrees(turn));
        ps.scale(size, size, size);
        ps.translate(-0.5, 0, -0.5);
        blocks.renderSingleBlock(f.look(), ps, buffers, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    @Override
    @SuppressWarnings("deprecation")
    public ResourceLocation getTextureLocation(PoolFind f) { return TextureAtlas.LOCATION_BLOCKS; }
}

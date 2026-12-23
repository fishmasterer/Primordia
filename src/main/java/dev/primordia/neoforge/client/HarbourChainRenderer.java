package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.civ.war.HarbourChainEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;

/** A length of harbour chain: a heavy chain on a log float. */
public class HarbourChainRenderer extends EntityRenderer<HarbourChainEntity> {
    private final BlockRenderDispatcher blocks;

    public HarbourChainRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        blocks = ctx.getBlockRenderDispatcher();
    }

    @Override
    public ResourceLocation getTextureLocation(HarbourChainEntity e) {
        return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public void render(HarbourChainEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.pushPose();
        pose.translate(-0.5, 0.05, -0.9);
        pose.scale(1, 1.8f, 1.8f);
        blocks.renderSingleBlock(Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.X), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.translate(-0.2, 0.1, -0.35);
        pose.scale(0.4f, 0.4f, 0.7f);
        blocks.renderSingleBlock(Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}

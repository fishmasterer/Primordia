package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.voyage.RelicCaseBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;

/** Shows a Relic Case's relic inside the glass, turning slowly and bobbing a little. */
public class RelicCaseRenderer implements BlockEntityRenderer<RelicCaseBlock.Entity> {
    public RelicCaseRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(RelicCaseBlock.Entity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.shown().isEmpty() || be.getLevel() == null) return;
        float t = be.getLevel().getGameTime() + partialTick;
        pose.pushPose();
        pose.translate(0.5, 0.55 + Math.sin(t / 20.0) * 0.03, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(t * 1.5f));
        pose.scale(0.5f, 0.5f, 0.5f);
        Minecraft.getInstance().getItemRenderer().renderStatic(be.shown(), ItemDisplayContext.FIXED, 0xF000F0, overlay, pose, buffers, be.getLevel(), (int) be.getBlockPos().asLong());
        pose.popPose();
    }
}

package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.remains.TrophyRackBlock;
import dev.primordia.neoforge.remains.TrophyRackBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Hangs a Trophy Rack's Keepsakes from its crossbar, facing out both ways. */
public class TrophyRackRenderer implements BlockEntityRenderer<TrophyRackBlockEntity> {
    public TrophyRackRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(TrophyRackBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var hung = be.hung();
        if (hung.isEmpty()) return;
        float yaw = -be.getBlockState().getValue(TrophyRackBlock.FACING).toYRot();
        for (int i = 0; i < hung.size(); i++) {
            ItemStack s = hung.get(i);
            pose.pushPose();
            pose.translate(0.5, 0.0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate(-0.3 + 0.3 * i, 0.58, 0);
            pose.scale(0.45f, 0.45f, 0.45f);
            Minecraft.getInstance().getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, light, overlay, pose, buffers, be.getLevel(), (int) be.getBlockPos().asLong() + i);
            pose.popPose();
        }
    }
}

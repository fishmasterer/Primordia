package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.goods.BarterStumpBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Shows what a Barter Stump sells (left, larger) and its price (right) lying on top of it. */
public class BarterStumpRenderer implements BlockEntityRenderer<BarterStumpBlockEntity> {
    public BarterStumpRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BarterStumpBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        item(be, be.lot(), -0.18, 0.42f, pose, buffers, light, overlay);
        item(be, be.price(), 0.22, 0.3f, pose, buffers, light, overlay);
    }

    private static void item(BarterStumpBlockEntity be, ItemStack stack, double dx, float scale, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        if (stack.isEmpty()) return;
        pose.pushPose();
        pose.translate(0.5 + dx, 12.2 / 16.0, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.mulPose(Axis.ZP.rotationDegrees(dx < 0 ? 20 : -15));
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers,
                be.getLevel(), (int) be.getBlockPos().asLong());
        pose.popPose();
    }
}

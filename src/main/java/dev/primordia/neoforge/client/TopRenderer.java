package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Tops;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** What lies on a table or a counter of a ship's rooms: a solid thing that stands there and never turns to follow whoever looks. */
final class TopRenderer implements BlockEntityRenderer<Tops.TopEntity> {
    private final ItemRenderer items;

    TopRenderer(BlockEntityRendererProvider.Context c) {
        items = c.getItemRenderer();
    }

    @Override
    public void render(Tops.TopEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ItemStack st = be.item();
        if (st.isEmpty() || !be.getBlockState().hasProperty(Interiors.PanelBlock.FACING)) return;
        boolean table = be.getBlockState().is(Interiors.TABLE.get()), solid = st.getItem() instanceof BlockItem && items.getModel(st, be.getLevel(), null, 0).isGui3d();
        pose.pushPose();
        pose.translate(0.5, (table ? 13.6 : 13) / 16, 0.5);
        // A little askew, each its own way, as things that were put down are.
        pose.mulPose(Axis.YP.rotationDegrees(180 - be.getBlockState().getValue(Interiors.PanelBlock.FACING).toYRot() + Math.floorMod(be.getBlockPos().hashCode(), 41) - 20));
        if (!table) pose.translate(0, 0, -1 / 16.0);
        if (solid) {
            pose.translate(0, 0.25, 0);
            pose.scale(1, 1, 1); // a block shown fixed is half a block wide
        } else {
            pose.translate(0, 0.3, 0);
            pose.scale(0.6f, 0.6f, 0.6f);
        }
        items.renderStatic(st, ItemDisplayContext.FIXED, light, overlay, pose, buffers, be.getLevel(), 0);
        pose.popPose();
    }
}

package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.war.LadderLean;
import dev.primordia.neoforge.civ.war.SiegeLadderEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Draws a siege ladder from {@link LadderLean}'s boxes, swung about its foot. */
public class SiegeLadderRenderer extends EntityRenderer<SiegeLadderEntity> {
    private static final VehicleDesign COLOURS = VehicleDesign.starter(VehicleLooks.DEFAULT);

    public SiegeLadderRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(SiegeLadderEntity e) {
        return CreatureRenderer.SKIN;
    }

    @Override
    public void render(SiegeLadderEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(0, 0.1, 0);
        pose.mulPose(Axis.XP.rotation(e.pitch(partial)));
        VehicleRenderer.drawAll(COLOURS, LadderLean.pieces(e.length()), pose, buffers, light, OverlayTexture.NO_OVERLAY, e.tickCount + partial);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}

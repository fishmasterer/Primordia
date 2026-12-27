package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.neoforge.civ.vehicle.WreckEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Draws a wreck: the vehicle with parts gone, down on one side, sunk a little and dark with soot. */
public class WreckRenderer extends EntityRenderer<WreckEntity> {
    /** The share of the light that soot lets it have. */
    private static final double SOOT = 0.55;

    public WreckRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.9f;
    }

    @Override
    public ResourceLocation getTextureLocation(WreckEntity w) {
        return CreatureRenderer.SKIN;
    }

    @Override
    public void render(WreckEntity w, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        VehicleDesign d = w.shown().orElse(null);
        if (d != null) {
            float size = d.frame() == null ? 1 : (float) FrameStats.size(d.frame().layout());
            int dark = LightTexture.pack((int) (LightTexture.block(light) * SOOT), (int) (LightTexture.sky(light) * SOOT));
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-w.getYRot()));
            pose.translate(0.15 * size, -0.2 * size, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-13));
            pose.mulPose(Axis.XP.rotationDegrees(6));
            pose.scale(size, size, size);
            if (d.frame() != null) {
                ShipClient.ShipRenderer.now = dev.primordia.core.voyage.ship.ShipAnim.Moment.STILL;
                VehicleRenderer.drawFrame(d.frame().layout(), pose, buffers, dark, OverlayTexture.NO_OVERLAY);
            } else VehicleRenderer.drawAll(d, VehicleMesh.pieces(d, 0, false, 0, 0), pose, buffers, dark, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        super.render(w, yaw, partial, pose, buffers, light);
    }
}

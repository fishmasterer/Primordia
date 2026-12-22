package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.war.EngineMesh;
import dev.primordia.neoforge.civ.war.SiegeEngineEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Draws a city's siege engine from {@link EngineMesh}'s boxes, in the vehicles' textures. */
public class SiegeEngineRenderer extends EntityRenderer<SiegeEngineEntity> {
    private static final VehicleDesign COLOURS = VehicleDesign.starter(VehicleLooks.DEFAULT);

    public SiegeEngineRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.7f;
    }

    @Override
    public ResourceLocation getTextureLocation(SiegeEngineEntity e) {
        return CreatureRenderer.SKIN;
    }

    /** Ticks an arm takes to swing, how long it stays there, and how long it takes to be loaded again. */
    private static final float SWING = 4, STAY = 16, LOAD = 40;

    @Override
    public void render(SiegeEngineEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        float since = e.sinceShot + partial;
        double shot = since < SWING ? since / SWING : since < STAY ? 1 : Math.max(0, 1 - (since - STAY) / LOAD);
        VehicleRenderer.drawAll(COLOURS, EngineMesh.pieces(e.kind(), shot, e.isOut()), pose, buffers, light, OverlayTexture.NO_OVERLAY, e.tickCount + partial);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}

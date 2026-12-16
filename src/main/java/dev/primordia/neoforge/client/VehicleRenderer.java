package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws a vehicle from {@link VehicleMesh}'s boxes on the plain creature skin, tinted: the body and cloth in the
 * design's two paints, stat parts in fixed materials. Flashes red when hit, like any mob.
 */
public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.9f;
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) {
        return CreatureRenderer.SKIN;
    }

    @Override
    public void render(VehicleEntity v, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float rot = Mth.rotLerp(partial, v.yRotO, v.getYRot());
        pose.mulPose(Axis.YP.rotationDegrees(-rot));
        double t = v.tickCount + partial;
        boolean moving = v.getDeltaMovement().horizontalDistanceSqr() > 1e-4 || v.walkDist != v.walkDistO;
        double arm = Math.min(1.0, (v.sinceThrow + partial) / 4.0);
        if (v.sinceThrow > 20) arm = Math.max(0, 1 - (v.sinceThrow - 20 + partial) / 40.0);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(v.hurtTime > 0));
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
        VertexConsumer glow = null;
        var last = pose.last();
        for (VehicleMesh.Piece p : VehicleMesh.pieces(v.design(), t, moving, arm)) {
            OrientedBox box = box(p);
            if (p.role() == VehicleMesh.Role.GLOW) {
                if (glow == null) glow = buffers.getBuffer(RenderType.eyes(CreatureRenderer.SKIN));
                CreatureRenderer.drawBox(glow, last, box, 0xFFFFD27A, 0xF000F0, overlay);
                vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
            } else {
                CreatureRenderer.drawBox(vc, last, box, colour(v, p.role()), light, overlay);
            }
        }
        pose.popPose();
        super.render(v, yaw, partial, pose, buffers, light);
    }

    static OrientedBox box(VehicleMesh.Piece p) {
        double c = Math.cos(p.turn()), s = Math.sin(p.turn());
        Vec3 ax = new Vec3(1, 0, 0), ay = new Vec3(0, c, s), az = new Vec3(0, -s, c);
        return new OrientedBox(new Vec3(p.x(), p.y(), p.z()), ax, ay, az, p.hx(), p.hy(), p.hz(), OrientedBox.Paint.BASE);
    }

    static int colour(VehicleEntity v, VehicleMesh.Role r) {
        int rgb = switch (r) {
            case PAINT -> v.design().looks().paint();
            case ACCENT -> v.design().looks().accent();
            case WOOD -> 0xA0784A;
            case DARK_WOOD -> 0x5C3E22;
            case IRON -> 0xB8BCC2;
            case DIAMOND -> 0x5FE3D6;
            case COPPER -> 0xC9744A;
            case REDSTONE -> 0xB0201A;
            case CREST -> crest(v.design().looks().paint());
            case GLOW -> 0xFFD27A;
        };
        return 0xFF000000 | rgb;
    }

    /** The crest shows as the body colour's opposite, so it reads on the cloth. */
    static int crest(int paint) {
        return 0xFFFFFF ^ paint;
    }
}
